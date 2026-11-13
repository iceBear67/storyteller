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
import org.junit.jupiter.api.Assertions.assertSame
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
    fun `load reads nested modules and derives ids from namespace and export names`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/root.mjs", "export function alpha() {}")
            write(root, "data/test/scripts/a/b.mjs", "export function beta() {}")
            write(root, "data/test/scripts/ignored.json", "{}")
            write(root, "data/test/scripts/ignored.js", "export function gamma() {}")

            withManager(root) { manager ->
                val scripts = registry.load(manager)
                assertEquals(setOf("test:alpha", "test:beta"), scripts.keys)
                assertEquals("test:beta", scripts.getValue("test:beta").id)
                assertEquals("beta", scripts.getValue("test:beta").exportName)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `load registers every exported function from one module`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/multi.mjs", "export function one() {}\nexport function two() {}")

            withManager(root) { manager ->
                val scripts = registry.load(manager)
                assertEquals(setOf("test:one", "test:two"), scripts.keys)
                assertSame(scripts.getValue("test:one").source, scripts.getValue("test:two").source)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `load allows the same export name in different namespaces`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/first/scripts/same.mjs", "export function same() {}")
            write(root, "data/second/scripts/same.mjs", "export function same() {}")

            withManager(root) { manager ->
                val scripts = registry.load(manager)
                assertEquals(setOf("first:same", "second:same"), scripts.keys)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `load rejects duplicate function ids within a namespace`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/first.mjs", "export function same() {}")
            write(root, "data/test/scripts/second.mjs", "export function same() {}")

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
            write(root, "data/test/scripts/broken.mjs", "export function broken() {")

            withManager(root) { manager ->
                val error = assertThrows(IllegalArgumentException::class.java) { registry.load(manager) }
                assertTrue(error.message!!.contains("broken"))
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `load rejects non-function exports`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/constant.mjs", "export const value = 1;")

            withManager(root) { manager ->
                val error = assertThrows(IllegalArgumentException::class.java) { registry.load(manager) }
                assertTrue(error.message!!.contains("value"))
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `load rejects modules without exports`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/empty.mjs", "const value = 1;")

            withManager(root) { manager ->
                assertThrows(IllegalArgumentException::class.java) { registry.load(manager) }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `load rejects default exports`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/default.mjs", "export default function () {}")

            withManager(root) { manager ->
                assertThrows(IllegalArgumentException::class.java) { registry.load(manager) }
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `apply installs the loaded snapshot`() {
        val root = Files.createTempDirectory("script-registry")
        try {
            write(root, "data/test/scripts/one.mjs", "export function one() {}")
            write(root, "data/test/scripts/nested/two.mjs", "export function two() {}")

            withManager(root) { manager ->
                registry.install(registry.load(manager))
                assertEquals(setOf("test:one", "test:two"), registry.ids())
                assertEquals("test:one", registry.get("test:one")!!.id)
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
