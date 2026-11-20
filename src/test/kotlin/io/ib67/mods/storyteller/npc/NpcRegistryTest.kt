package io.ib67.mods.storyteller.npc

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import net.minecraft.SharedConstants
import net.minecraft.core.RegistryAccess
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.server.packs.PackLocationInfo
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.PathPackResources
import net.minecraft.server.packs.repository.PackSource
import net.minecraft.server.packs.resources.MultiPackResourceManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class NpcRegistryTest {

    private val registry = NpcRegistry().also { it.useRegistries(RegistryAccess.EMPTY) }

    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `load reads nested json files with namespaced ids`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(root, "data/test/npc/elder.json", """{"name":"Elder"}""")
            write(root, "data/test/npc/a/b/c/deep.json", """{"name":"Deep"}""")
            write(root, "data/test/npc/ignored.txt", "")

            withManager(root) { manager ->
                val specs = registry.load(manager)
                assertEquals(
                    setOf(
                        Identifier.parse("test:elder"),
                        Identifier.parse("test:a/b/c/deep"),
                    ),
                    specs.keys,
                )
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `extends inherits fields and allows overrides`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(
                root,
                "data/test/npc/base.json",
                """
                {
                  "name": "&6Elder",
                  "visible": false,
                  "model": {"id": "minecraft:villager"},
                  "voice": "minecraft:entity.villager.ambient",
                  "events": {"attack": "say attack", "interact": "say interact"}
                }
                """.trimIndent(),
            )
            write(root, "data/test/npc/child.json", """{"extends":"test:base","visible":true}""")

            withManager(root) { manager ->
                val specs = registry.load(manager)
                val child = specs.getValue(Identifier.parse("test:child"))
                assertEquals("Elder", child.name?.plain)
                assertEquals(true, child.visible)
                assertEquals(Identifier.parse("minecraft:villager"), (child.model as NpcModelSpec.Vanilla).entityType)
                assertEquals(Identifier.parse("minecraft:entity.villager.ambient"), child.voiceId)
                assertEquals("say attack", child.attackCommand)
                assertEquals("say interact", child.interactCommand)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `missing model uses the default mannequin`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(root, "data/test/npc/plain.json", """{"name":"Plain"}""")

            withManager(root) { manager ->
                val spec = registry.load(manager).getValue(Identifier.parse("test:plain"))
                assertNull(spec.model)
                assertEquals(NpcSpec.DEFAULT_VOICE, spec.voiceId)
                assertEquals("", spec.attackCommand)
                assertEquals("", spec.interactCommand)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `duplicate plain names keep the first id`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(root, "data/test/npc/first.json", """{"name":"&6Same"}""")
            write(root, "data/test/npc/second.json", """{"name":"Same"}""")

            withManager(root) { manager ->
                val specs = registry.load(manager)
                assertEquals("Same", specs.getValue(Identifier.parse("test:first")).name?.plain)
                assertEquals("Same", specs.getValue(Identifier.parse("test:second")).name?.plain)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `unknown parents are rejected`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(root, "data/test/npc/child.json", """{"extends":"test:missing"}""")

            withManager(root) { manager ->
                assertThrows(IllegalStateException::class.java) { registry.load(manager) }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `extends cycles are rejected`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(root, "data/test/npc/a.json", """{"extends":"test:b"}""")
            write(root, "data/test/npc/b.json", """{"extends":"test:a"}""")

            withManager(root) { manager ->
                assertThrows(IllegalStateException::class.java) { registry.load(manager) }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `unknown fields are rejected`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(root, "data/test/npc/bad.json", """{"name":"Bad","unexpected":true}""")

            withManager(root) { manager ->
                assertThrows(IllegalStateException::class.java) { registry.load(manager) }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `unknown models are rejected`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(root, "data/test/npc/bad.json", """{"model":{"id":"minecraft:missing"}}""")

            withManager(root) { manager ->
                assertThrows(IllegalStateException::class.java) { registry.load(manager) }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `unknown voices are rejected`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(root, "data/test/npc/bad.json", """{"voice":"minecraft:missing"}""")

            withManager(root) { manager ->
                assertThrows(IllegalStateException::class.java) { registry.load(manager) }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `manual registration requires registries`() {
        val uninitialized = NpcRegistry()
        assertThrows(IllegalStateException::class.java) { uninitialized.register(spec("test:first")) }
    }

    @Test
    fun `register exposes specs by id and plain name`() {
        val spec = NpcSpec(
            id = Identifier.parse("test:elder"),
            name = NpcName.parse("&6Elder"),
            visible = true,
            model = null,
            voiceId = NpcSpec.DEFAULT_VOICE,
            attackCommand = "",
            interactCommand = "",
        )
        registry.register(spec)
        assertEquals(spec, registry.get(Identifier.parse("test:elder")))
        assertEquals(spec, registry.byPlainName("Elder"))
        assertEquals("Elder", registry.styledName("Elder")?.string)
        assertThrows(IllegalStateException::class.java) { registry.register(spec) }
    }

    @Test
    fun `registered specs with duplicate names keep the first id`() {
        val first = spec("test:first")
        registry.register(first)
        registry.register(spec("test:second"))
        assertEquals(first, registry.byPlainName("Same"))
    }

    @Test
    fun `visible defaults to true`() {
        val root = Files.createTempDirectory("npc-registry")
        try {
            write(root, "data/test/npc/plain.json", """{"name":"Plain"}""")

            withManager(root) { manager ->
                val spec = registry.load(manager).getValue(Identifier.parse("test:plain"))
                assertTrue(spec.visible)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private fun spec(id: String): NpcSpec =
        NpcSpec(
            id = Identifier.parse(id),
            name = NpcName.parse("Same"),
            visible = true,
            model = null,
            voiceId = NpcSpec.DEFAULT_VOICE,
            attackCommand = "",
            interactCommand = "",
        )

    private fun withManager(root: Path, action: (MultiPackResourceManager) -> Unit) {
        val location = PackLocationInfo("test", Component.literal("test"), PackSource.BUILT_IN, Optional.empty())
        MultiPackResourceManager(PackType.SERVER_DATA, listOf(PathPackResources(location, root))).use(action)
    }

    private fun write(root: Path, relativePath: String, content: String) {
        val file = root.resolve(relativePath)
        Files.createDirectories(file.parent)
        Files.writeString(file, content, StandardCharsets.UTF_8)
    }
}
