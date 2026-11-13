package io.ib67.mods.storyteller.script

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import net.minecraft.SharedConstants
import net.minecraft.network.chat.Component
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

class ScriptFunctionRegistryTest {

    private val registry = ScriptFunctionRegistry()

    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `load reads nested js files and derives ids from relative paths`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/root.js", "return 1")
            write(root, "data/test/scripts/a/b.js", "return 2")
            write(root, "data/test/scripts/ignored.json", "{}")

            withManager(root) { manager ->
                val scripts = registry.load(manager)
                assertEquals(setOf("root", "a/b"), scripts.keys)
                assertEquals("a/b", scripts.getValue("a/b").id)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `load rejects duplicate ids from different namespaces`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/first/scripts/same.js", "return 1")
            write(root, "data/second/scripts/same.js", "return 2")

            withManager(root) { manager ->
                assertThrows(IllegalStateException::class.java) { registry.load(manager) }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `load rejects scripts with syntax errors`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/broken.js", "return (")

            withManager(root) { manager ->
                val error = assertThrows(IllegalArgumentException::class.java) { registry.load(manager) }
                assertTrue(error.message!!.contains("broken"))
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `apply installs the loaded snapshot`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/one.js", "return 1")
            write(root, "data/test/scripts/nested/two.js", "return 2")

            withManager(root) { manager ->
                registry.install(registry.load(manager))
                assertEquals(setOf("one", "nested/two"), registry.ids())
                assertEquals("one", registry.get("one")!!.id)
                assertNull(registry.get("missing"))
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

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
