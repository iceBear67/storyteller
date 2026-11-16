package io.ib67.mods.storyteller.script

import io.ib67.mods.storyteller.dialog.session.DialogFrame
import io.ib67.mods.storyteller.state.PlayerState
import io.ib67.mods.storyteller.state.TypedKeyMapCodec
import io.ib67.mods.storyteller.util.TypedKey
import io.ib67.mods.storyteller.util.TypedKeyMap
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.IntArrayTag
import net.minecraft.nbt.IntTag
import net.minecraft.nbt.ListTag
import net.minecraft.network.chat.Component
import net.minecraft.server.Bootstrap
import net.minecraft.server.packs.PackLocationInfo
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.PathPackResources
import net.minecraft.server.packs.repository.PackSource
import net.minecraft.server.packs.resources.MultiPackResourceManager
import net.minecraft.server.permissions.LevelBasedPermissionSet
import org.graalvm.polyglot.PolyglotException
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class ScriptFunctionRunnerTest {

    private val registry = ScriptFunctionRegistry()
    private val runner = ScriptFunctionRunner()
    private val source: CommandSourceStack = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
    private val functionIds = mutableMapOf<String, String>()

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
    fun `return values become command results`() {
        install(
            "empty" to "",
            "undefined" to "return;",
            "true" to "return true;",
            "false" to "return false;",
            "number" to "return 5;",
        )
        assertEquals(1, run("empty"))
        assertEquals(1, run("undefined"))
        assertEquals(1, run("true"))
        assertEquals(0, run("false"))
        assertEquals(5, run("number"))
    }

    @Test
    fun `unsupported return values are rejected`() {
        install(
            "decimal" to "return 2.5;",
            "string" to "return 'x';",
            "object" to "return {};",
            "large" to "return 2147483648;",
        )
        assertThrows(IllegalArgumentException::class.java) { run("decimal") }
        assertThrows(IllegalArgumentException::class.java) { run("string") }
        assertThrows(IllegalArgumentException::class.java) { run("object") }
        assertThrows(IllegalArgumentException::class.java) { run("large") }
    }

    @Test
    fun `player reads and writes the player state`() {
        install("increment" to "player.count = (player.count ?? 0) + 1;")
        val state = PlayerState().apply { this[TypedKey.of("count")] = 1 }
        run("increment", state = state)
        assertEquals(2, state[TypedKey.of<Int>("count")])
        assertTrue(state.dirty)
    }

    @Test
    fun `view reads the merged state`() {
        install(
            "read" to "return view.shared === 42 ? 1 : 0;",
            "override" to "return view.shared === 7 ? 1 : 0;",
            "isolated" to "return player.shared === undefined ? 1 : 0;",
        )
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("shared")] = 42 }
        val state = PlayerState()
        assertEquals(1, run("read", state = state, global = global))
        assertEquals(1, run("isolated", state = state, global = global))
        state[TypedKey.of<Any>("shared")] = 7
        assertEquals(1, run("override", state = state, global = global))
    }

    @Test
    fun `global writes the global state`() {
        install("global" to "global.flag = true;")
        val global = TypedKeyMap()
        run("global", global = global)
        assertEquals(true, global[TypedKey.of<Boolean>("flag")])
        assertTrue(global.dirty)
    }

    @Test
    fun `nested containers are written back`() {
        install(
            "nested" to """
                player.obj = {a: 1};
                player.obj.a = 2;
                player.list = [1];
                player.list.push(2);
                return player.obj === player.obj ? 1 : 0;
            """.trimIndent(),
        )
        val state = PlayerState()
        assertEquals(1, run("nested", state = state))
        assertEquals(2, (state[TypedKey.of<Map<String, Any>>("obj")]!!)["a"])
        assertEquals(listOf(1, 2), state[TypedKey.of<List<Int>>("list")])

        val decoded = TypedKeyMapCodec.decodeInto(TypedKeyMapCodec.encode(state), PlayerState())
        assertEquals(2, (decoded[TypedKey.of<Map<String, Any>>("obj")]!!)["a"])
        assertEquals(listOf(1, 2), decoded[TypedKey.of<List<Int>>("list")])
    }

    @Test
    fun `view is read only`() {
        install(
            "top" to "view.flag = 1;",
            "nested-map" to "view.obj.a = 2;",
            "nested-list" to "view.list[0] = 2;",
            "push" to "view.list.push(2);",
        )
        val state = PlayerState().apply {
            this[TypedKey.of<Any>("obj")] = linkedMapOf<String, Any>("a" to 1)
            this[TypedKey.of<Any>("list")] = mutableListOf<Any>(1)
        }
        assertThrows(PolyglotException::class.java) { run("top", state = state) }
        assertThrows(PolyglotException::class.java) { run("nested-map", state = state) }
        assertThrows(PolyglotException::class.java) { run("nested-list", state = state) }
        assertThrows(PolyglotException::class.java) { run("push", state = state) }
    }

    @Test
    fun `view exposes the read only global scope`() {
        install(
            "read" to "return view.global.shared === 42 ? 1 : 0;",
            "write" to "view.global.shared = 1;",
        )
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("shared")] = 42 }
        assertEquals(1, run("read", global = global))
        assertThrows(PolyglotException::class.java) { run("write", global = global) }
    }

    @Test
    fun `undefined deletes a state key`() {
        install("remove" to "player.count = undefined;")
        val state = PlayerState().apply { this[TypedKey.of("count")] = 1 }
        run("remove", state = state)
        assertFalse(state.contains(TypedKey.of<Any>("count")))
    }

    @Test
    fun `internal and derived keys are read only`() {
        install(
            "suspended" to "player.dialogSuspended = true;",
            "derived" to "player.actionIndex = 3;",
        )
        assertThrows(PolyglotException::class.java) { run("suspended", state = PlayerState()) }
        assertThrows(PolyglotException::class.java) { run("derived", state = PlayerState()) }
    }

    @Test
    fun `derived frame values are readable`() {
        install("frame" to "return player.currentScriptId === 'frame-script' ? 1 : 0;")
        val state = PlayerState().apply {
            pushFrame(
                DialogFrame(
                    scriptId = "frame-script",
                    dialogId = "frame-dialog",
                    actionIndex = 0,
                    actionTicks = null,
                    intervalTicks = 20L,
                    nextActionTick = 0L,
                ),
            )
        }
        assertEquals(1, run("frame", state = state))
    }

    @Test
    fun `param is converted and read only`() {
        install(
            "param" to """
                return param.a === 1 && param.nested.b === 2 && param.list[0] === 3 && param.array[1] === 5 ? 1 : 0;
            """.trimIndent(),
            "write" to "param.a = 2;",
        )
        val param = CompoundTag().apply {
            putInt("a", 1)
            put("nested", CompoundTag().apply { putInt("b", 2) })
            put("list", ListTag().apply { add(IntTag.valueOf(3)) })
            put("array", IntArrayTag(intArrayOf(4, 5)))
        }
        assertEquals(1, run("param", param = param))
        assertThrows(PolyglotException::class.java) { run("write", param = param) }
    }

    @Test
    fun `command context is exposed`() {
        install(
            "script-id" to "return ctx.scriptId === 'test:f0' ? 1 : 0;",
            "source" to "return ctx.source !== null ? 1 : 0;",
            "server" to "return ctx.server === null ? 1 : 0;",
            "player" to "return ctx.player === null ? 1 : 0;",
            "frame" to "return ctx.frame === null ? 1 : 0;",
        )
        assertEquals(1, run("script-id"))
        assertEquals(1, run("source"))
        assertEquals(1, run("server"))
        assertEquals(1, run("player"))
        assertEquals(1, run("frame"))
    }

    @Test
    fun `command context exposes the current frame`() {
        install(
            "read" to "return ctx.frame !== null && ctx.frame.intervalTicks === 20 ? 1 : 0;",
            "write" to "ctx.frame.intervalTicks = 5; return ctx.frame.intervalTicks === 5 ? 1 : 0;",
        )
        val state = PlayerState().apply {
            pushFrame(
                DialogFrame(
                    scriptId = "frame-script",
                    dialogId = "frame-dialog",
                    actionIndex = 0,
                    actionTicks = null,
                    intervalTicks = 20L,
                    nextActionTick = 0L,
                ),
            )
        }
        assertEquals(1, run("read", state = state))
        state.markClean()
        assertEquals(1, run("write", state = state))
        assertEquals(5L, state.currentFrame!!.intervalTicks)
        assertTrue(state.dirty)
    }

    @Test
    fun `player is null without a player state`() {
        install("state" to "return player === null && view.shared === 42 ? 1 : 0;")
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("shared")] = 42 }
        assertEquals(1, run("state", state = null, global = global))
    }

    @Test
    fun `scripts are recompiled when the source changes`() {
        val first = Files.createTempDirectory("script-runner")
        val second = Files.createTempDirectory("script-runner")
        try {
            write(first, "data/test/scripts/changing.mjs", "export function changing() { return 1; }")
            write(second, "data/test/scripts/changing.mjs", "export function changing() { return 2; }")
            installFrom(first)
            assertEquals(1, runFunction("test:changing"))
            installFrom(second)
            assertEquals(2, runFunction("test:changing"))
        } finally {
            first.toFile().deleteRecursively()
            second.toFile().deleteRecursively()
        }
    }

    @Test
    fun `one module can export several functions`() {
        val root = Files.createTempDirectory("script-runner")
        try {
            write(
                root,
                "data/test/scripts/multi.mjs",
                "export function one() { return 1; }\nexport function two() { return 2; }",
            )
            installFrom(root)
            assertEquals(1, runFunction("test:one"))
            assertEquals(2, runFunction("test:two"))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `module top level code runs once`() {
        val root = Files.createTempDirectory("script-runner")
        try {
            write(
                root,
                "data/test/scripts/stateful.mjs",
                """
                    globalThis.moduleRuns = (globalThis.moduleRuns ?? 0) + 1;
                    export function first() { return globalThis.moduleRuns; }
                    export function second() { return globalThis.moduleRuns; }
                """.trimIndent(),
            )
            installFrom(root)
            assertEquals(1, runFunction("test:first"))
            assertEquals(1, runFunction("test:second"))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `script errors become polyglot exceptions`() {
        install("error" to "throw new Error('boom');")
        assertThrows(PolyglotException::class.java) { run("error") }
    }

    @Test
    fun `state views expire after the run`() {
        install(
            "save" to "globalThis.savedView = view;",
            "read" to "return globalThis.savedView.count;",
        )
        val state = PlayerState().apply { this[TypedKey.of("count")] = 1 }
        run("save", state = state)
        assertThrows(PolyglotException::class.java) { run("read", state = PlayerState()) }
    }

    private fun run(
        id: String,
        state: PlayerState? = PlayerState(),
        global: TypedKeyMap = TypedKeyMap(),
        param: CompoundTag = CompoundTag(),
    ): Int = runFunction(functionIds.getValue(id), state, global, param)

    private fun runFunction(
        functionId: String,
        state: PlayerState? = PlayerState(),
        global: TypedKeyMap = TypedKeyMap(),
        param: CompoundTag = CompoundTag(),
    ): Int {
        val function = registry.get(functionId)
        assertTrue(function != null)
        return runner.run(function!!, state, global, param, source)
    }

    private fun install(vararg scripts: Pair<String, String>) {
        val root = Files.createTempDirectory("script-runner")
        try {
            functionIds.clear()
            val module = buildString {
                for ((index, script) in scripts.withIndex()) {
                    functionIds[script.first] = "test:f$index"
                    append("export function f$index({ player, global, view, param, ctx }) {\n")
                    append(script.second)
                    append("\n}\n")
                }
            }
            write(root, "data/test/scripts/functions.mjs", module)
            installFrom(root)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private fun installFrom(root: Path) {
        val location = PackLocationInfo("test", Component.literal("test"), PackSource.BUILT_IN, Optional.empty())
        MultiPackResourceManager(PackType.SERVER_DATA, listOf(PathPackResources(location, root))).use { manager ->
            registry.install(registry.load(manager))
        }
    }

    private fun write(root: Path, relativePath: String, content: String) {
        val file = root.resolve(relativePath)
        Files.createDirectories(file.parent)
        Files.writeString(file, content, StandardCharsets.UTF_8)
    }
}
