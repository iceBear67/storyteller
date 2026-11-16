package io.ib67.mods.storyteller.item

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import net.minecraft.SharedConstants
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.server.packs.PackLocationInfo
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.PathPackResources
import net.minecraft.server.packs.repository.PackSource
import net.minecraft.server.packs.resources.MultiPackResourceManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class CustomItemRegistryTest {

    private val registry = CustomItemRegistry()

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
        withTempPack(
            "data/test/item/staff.json" to """{"base":"minecraft:paper","model":"test:staff"}""",
            "data/test/item/a/b/deep.json" to """{"base":"minecraft:paper","model":"test:deep"}""",
            "data/test/item/ignored.snbt" to "",
        ) { manager ->
            val specs = registry.load(manager)
            assertEquals(
                setOf(Identifier.parse("test:staff"), Identifier.parse("test:a/b/deep")),
                specs.keys,
            )
        }
    }

    @Test
    fun `components accept json objects and removal keys`() {
        withTempPack(
            "data/test/item/staff.json" to
                """{"base":"minecraft:paper","model":"test:staff","components":{"minecraft:max_stack_size":16,"!minecraft:max_damage":{}}}""",
        ) { manager ->
            val spec = registry.load(manager).getValue(Identifier.parse("test:staff"))
            assertEquals(16, spec.components.get("minecraft:max_stack_size").asInt)
            assertTrue(spec.components.has("!minecraft:max_damage"))
        }
    }

    @Test
    fun `unknown fields are rejected`() {
        assertRejected(
            IllegalStateException::class.java,
            """{"base":"minecraft:paper","model":"test:staff","unexpected":true}""",
        )
    }

    @Test
    fun `missing base is rejected`() {
        assertRejected(IllegalArgumentException::class.java, """{"model":"test:staff"}""")
    }

    @Test
    fun `missing model is rejected`() {
        assertRejected(IllegalArgumentException::class.java, """{"base":"minecraft:paper"}""")
    }

    @Test
    fun `unknown base items are rejected`() {
        assertRejected(
            IllegalStateException::class.java,
            """{"base":"minecraft:missing","model":"test:staff"}""",
        )
    }

    @Test
    fun `air base is rejected`() {
        assertRejected(
            IllegalStateException::class.java,
            """{"base":"minecraft:air","model":"test:staff"}""",
        )
    }

    @Test
    fun `components must be an object`() {
        assertRejected(
            IllegalStateException::class.java,
            """{"base":"minecraft:paper","model":"test:staff","components":"{}"}""",
        )
    }

    @Test
    fun `unknown component keys are rejected`() {
        assertRejected(
            IllegalArgumentException::class.java,
            """{"base":"minecraft:paper","model":"test:staff","components":{"minecraft:missing":{}}}""",
        )
    }

    @Test
    fun `item_model component is rejected`() {
        assertRejected(
            IllegalStateException::class.java,
            """{"base":"minecraft:paper","model":"test:staff","components":{"minecraft:item_model":"test:staff"}}""",
        )
    }

    @Test
    fun `transient components are rejected`() {
        assertRejected(
            IllegalStateException::class.java,
            """{"base":"minecraft:paper","model":"test:staff","components":{"minecraft:creative_slot_lock":{}}}""",
        )
    }

    private fun assertRejected(expected: Class<out Throwable>, json: String) {
        withTempPack("data/test/item/bad.json" to json) { manager ->
            assertThrows(expected) { registry.load(manager) }
        }
    }

    private fun withTempPack(vararg files: Pair<String, String>, action: (MultiPackResourceManager) -> Unit) {
        val root: Path = Files.createTempDirectory("custom-item-registry")
        try {
            for ((relativePath, content) in files) {
                val file = root.resolve(relativePath)
                Files.createDirectories(file.parent)
                Files.writeString(file, content, StandardCharsets.UTF_8)
            }
            val location = PackLocationInfo("test", Component.literal("test"), PackSource.BUILT_IN, Optional.empty())
            MultiPackResourceManager(PackType.SERVER_DATA, listOf(PathPackResources(location, root))).use(action)
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
