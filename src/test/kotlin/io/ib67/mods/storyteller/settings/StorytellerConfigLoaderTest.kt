package io.ib67.mods.storyteller.settings

import io.ib67.mods.storyteller.script.ScriptFunctionRegistry
import io.ib67.mods.storyteller.script.ScriptFunctionRunner
import io.ib67.mods.storyteller.util.TypedKeyMap
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.Bootstrap
import net.minecraft.server.packs.PackLocationInfo
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.PathPackResources
import net.minecraft.server.packs.repository.PackSource
import net.minecraft.server.packs.resources.MultiPackResourceManager
import net.minecraft.server.packs.resources.PreparableReloadListener
import net.minecraft.server.permissions.LevelBasedPermissionSet
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StorytellerConfigLoaderTest {

    private val settings = StorytellerSettingsRegistry()
    private val scripts = ScriptFunctionRegistry()
    private val runner = ScriptFunctionRunner()
    private val loader = StorytellerConfigLoader(settings, scripts, runner)
    private val source: CommandSourceStack = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)

    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @AfterEach
    fun closeRunner() {
        runner.close()
    }

    @Test
    fun `config scripts start with fresh globals and share them across live reloads`(@TempDir root: Path) {
        write(root, "data/storyteller/settings.json", """{"defaultAudienceSelector":"@s","load":["test:count"]}""")
        write(root, "data/test/scripts/counter.mjs", """
            export function count() { globalThis.loads = (globalThis.loads ?? 0) + 1; }
            export function read() { return globalThis.loads; }
        """.trimIndent())

        withManager(root) { manager ->
            fun count() = runner.run(checkNotNull(scripts.get("test:read")), null, TypedKeyMap(), CompoundTag(), source)
            reload(manager)
            reload(manager)
            loader.serverRunning = true
            assertEquals(1, count())
            reload(manager)
            assertEquals(2, count())

            loader.reset()
            reload(manager)
            assertEquals(1, count())
        }
    }

    @Test
    fun `load functions run in order with the same config object`() {
        val root = Files.createTempDirectory("storyteller-config-loader")
        try {
            write(
                root,
                "data/storyteller/settings.json",
                """{"defaultAudienceSelector":"@a","load":["test:first","test:second"]}""",
            )
            write(
                root,
                "data/test/scripts/config.mjs",
                """
                    export function first(config) {
                        globalThis.order = ['first'];
                        globalThis.firstConfig = config;
                    }
                    export function second(config) {
                        globalThis.order.push('second');
                        globalThis.sameConfig = globalThis.firstConfig === config;
                    }
                    export function read() {
                        return globalThis.order.join(',') === 'first,second' && globalThis.sameConfig ? 1 : 0;
                    }
                """.trimIndent(),
            )
            withManager(root) { manager ->
                reload(manager)
                assertEquals("@a", loader.current.defaultAudienceSelector.text)
                val function = scripts.get("test:read")
                assertTrue(function != null)
                assertEquals(1, runner.run(function!!, null, TypedKeyMap(), CompoundTag(), source))
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `unknown load function fails the reload`() {
        val root = Files.createTempDirectory("storyteller-config-loader-unknown")
        try {
            write(
                root,
                "data/storyteller/settings.json",
                """{"defaultAudienceSelector":"@a","load":["test:missing"]}""",
            )
            write(root, "data/test/scripts/config.mjs", "export function present() {}")
            withManager(root) { manager ->
                val error = assertThrows(IllegalStateException::class.java) { reload(manager) }
                assertTrue(error.message!!.contains("test:missing"))
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `failing load function keeps the previous config`() {
        val previousRoot = Files.createTempDirectory("storyteller-config-loader-previous")
        val failingRoot = Files.createTempDirectory("storyteller-config-loader-failing")
        try {
            write(
                previousRoot,
                "data/storyteller/settings.json",
                """{"defaultAudienceSelector":"@s","load":[]}""",
            )
            write(previousRoot, "data/test/scripts/config.mjs", "export function fail(config) { throw new Error('boom'); }")
            write(
                failingRoot,
                "data/storyteller/settings.json",
                """{"defaultAudienceSelector":"@s","load":["test:fail"]}""",
            )
            write(failingRoot, "data/test/scripts/config.mjs", "export function fail(config) { throw new Error('boom'); }")
            withManager(previousRoot) { manager ->
                reload(manager)
                val previous = loader.current
                withManager(failingRoot) { failingManager ->
                    assertThrows(IllegalStateException::class.java) { reload(failingManager) }
                }
                assertSame(previous, loader.current)
            }
        } finally {
            previousRoot.toFile().deleteRecursively()
            failingRoot.toFile().deleteRecursively()
        }
    }

    private fun reload(manager: MultiPackResourceManager) {
        val applyTasks = mutableListOf<Runnable>()
        val sharedState = PreparableReloadListener.SharedState(manager)
        val barrier = object : PreparableReloadListener.PreparationBarrier {
            override fun <T : Any> wait(value: T): CompletableFuture<T> = CompletableFuture.completedFuture(value)
        }
        val futures = listOf(settings, scripts, loader).map { listener ->
            listener.reload(sharedState, { task -> task.run() }, barrier, { task -> applyTasks += task })
        }
        applyTasks.forEach(Runnable::run)
        for (future in futures) {
            try {
                future.join()
            } catch (exception: CompletionException) {
                throw exception.cause ?: exception
            }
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
