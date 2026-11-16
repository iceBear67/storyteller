package io.ib67.mods.storyteller.commands

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.exceptions.CommandSyntaxException
import io.ib67.mods.storyteller.DebugToggleEvent
import io.ib67.mods.storyteller.dialog.DialogScriptRegistry
import io.ib67.mods.storyteller.dialog.runner.CommandExecutor
import io.ib67.mods.storyteller.dialog.runner.ScriptConditionEvaluator
import io.ib67.mods.storyteller.dialog.session.DialogDirector
import io.ib67.mods.storyteller.script.ScriptFunctionRegistry
import io.ib67.mods.storyteller.script.ScriptFunctionRunner
import io.ib67.mods.storyteller.state.StateManager
import io.ib67.mods.storyteller.util.TypedKey
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Optional
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.EventFactory
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.ChatFormatting
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandBuildContext
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.core.RegistryAccess
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.TextColor
import net.minecraft.server.Bootstrap
import net.minecraft.server.packs.PackLocationInfo
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.PathPackResources
import net.minecraft.server.packs.repository.PackSource
import net.minecraft.server.packs.resources.MultiPackResourceManager
import net.minecraft.server.permissions.LevelBasedPermissionSet
import net.minecraft.world.flag.FeatureFlagSet
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class StorytellerCommandsTest {

    private val dialogScripts = DialogScriptRegistry()
    private val scriptFunctions = ScriptFunctionRegistry()
    private val scriptRunner = ScriptFunctionRunner()

    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @AfterEach
    fun closeScriptRunner() {
        scriptRunner.close()
    }

    @Test
    fun `debug subcommand toggles the state`() {
        val debugToggle = DebugToggleEvent()
        val dispatcher = dispatcher(debugToggle)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        assertEquals(1, dispatcher.execute("st debug", source))
        assertTrue(debugToggle.enabled)
        assertEquals(1, dispatcher.execute("st debug", source))
        assertFalse(debugToggle.enabled)
    }

    @Test
    fun `state dump wraps entries at fifty characters`() {
        val dump = formatStateDump(
            linkedMapOf(
                "alpha" to "1".repeat(25),
                "beta" to "2".repeat(25),
            ),
        )
        val lines = dump.string.split("\n")
        assertEquals(2, lines.size)
        assertTrue(lines.all { it.length <= 50 })
    }

    @Test
    fun `state dump styles keys white and values gray`() {
        val dump = formatStateDump(linkedMapOf("key" to "value"))
        assertEquals("key=value", dump.string)
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.WHITE), dump.siblings[0].style.color)
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.WHITE), dump.siblings[1].style.color)
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GRAY), dump.siblings[2].style.color)
    }

    @Test
    fun `empty state dump is marked`() {
        assertEquals("(empty)", formatStateDump(emptyMap()).string)
    }

    @Test
    fun `st and state keep player commands available without admin permission`() {
        val dispatcher = dispatcher(DebugToggleEvent())
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.ALL)
        fun nodes(command: String): Set<String> =
            dispatcher.parse(command, source).context.nodes.map { it.node.name }.toSet()
        assertTrue("get" in nodes("state get key"))
        assertTrue("frame" in nodes("state get frame intervalTicks"))
        assertTrue("size" in nodes("state size key"))
        assertTrue("return" in nodes("st return"))
        assertTrue("reset" in nodes("st reset"))
        assertTrue("run_action" in nodes("st run_action token"))
        assertFalse("check" in nodes("st check true"))
        assertFalse("set" in nodes("state set key value"))
        assertFalse("add" in nodes("state add key value"))
        assertFalse("sub" in nodes("state sub key value"))
        assertFalse("del" in nodes("state del key"))
        assertFalse("goto" in nodes("st goto script:dialog"))
        assertFalse("expect" in nodes("st expect"))
        assertFalse("debug" in nodes("st debug"))
        assertFalse("run" in nodes("st run foo"))
    }

    @Test
    fun `st expect parses without arguments`() {
        val dispatcher = dispatcher(DebugToggleEvent())
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        val parse = dispatcher.parse("st expect", source)
        assertFalse(parse.reader.canRead())
        assertTrue(parse.exceptions.isEmpty())
        assertTrue(parse.context.nodes.last().node.command != null)
    }

    @Test
    fun `st run suggests loaded scripts`() {
        installScripts("alpha" to "return 1;")
        val dispatcher = dispatcher(DebugToggleEvent())
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        val parse = dispatcher.parse("st run ", source)
        val texts = dispatcher.getCompletionSuggestions(parse).join().list.map { it.text }
        assertTrue("test:alpha" in texts)
    }

    @Test
    fun `st run executes a script and uses an empty param by default`() {
        installScripts("runme" to "return param.count === undefined ? 1 : 0;")
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        assertEquals(1, dispatcher.execute("st run test:runme", source))
    }

    @Test
    fun `st run passes the parameter object`() {
        installScripts("with-param" to "return param.count;")
        val dispatcher = dispatcher(DebugToggleEvent())
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        assertEquals(3, dispatcher.execute("st run test:with_param {count:3}", source))
    }

    @Test
    fun `st run rejects unknown scripts`() {
        val dispatcher = dispatcher(DebugToggleEvent())
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("st run missing", source)
        }
    }

    @Test
    fun `st run reports script errors as command failures`() {
        installScripts("broken" to "throw new Error('boom');")
        val dispatcher = dispatcher(DebugToggleEvent())
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("st run test:broken", source)
        }
    }

    private fun installScripts(vararg scripts: Pair<String, String>) {
        val root = Files.createTempDirectory("storyteller-scripts")
        try {
            for ((id, code) in scripts) {
                val functionName = id.replace('-', '_')
                val file = root.resolve("data/test/scripts/$functionName.mjs")
                Files.createDirectories(file.parent)
                Files.writeString(
                    file,
                    "export function $functionName({ player, global, view, param, ctx }) {\n$code\n}",
                    StandardCharsets.UTF_8,
                )
            }
            val location = PackLocationInfo("test", Component.literal("test"), PackSource.BUILT_IN, Optional.empty())
            MultiPackResourceManager(PackType.SERVER_DATA, listOf(PathPackResources(location, root))).use { manager ->
                scriptFunctions.install(scriptFunctions.load(manager))
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private fun dispatcher(
        debugToggle: DebugToggleEvent,
        state: StateManager = createStateManager(),
    ): CommandDispatcher<CommandSourceStack> {
        val registration = EventFactory.createArrayBacked(CommandRegistrationCallback::class.java) { listeners ->
            CommandRegistrationCallback { dispatcher, buildContext, selection ->
                for (listener in listeners) {
                    listener.register(dispatcher, buildContext, selection)
                }
            }
        }
        val director = DialogDirector(state, dialogScripts) { 20L }
        StorytellerCommands(debugToggle, state, director, registration)
        ScriptRunCommand(scriptFunctions, scriptRunner, state, registration)
        ScriptCommands(state, director, dialogScripts, ScriptConditionEvaluator(), registration)
        ActionCommands(CommandExecutor(), state, registration)
        val dispatcher = CommandDispatcher<CommandSourceStack>()
        registration.invoker().register(
            dispatcher,
            CommandBuildContext.simple(RegistryAccess.EMPTY, FeatureFlagSet.of()),
            Commands.CommandSelection.ALL,
        )
        return dispatcher
    }

    @Test
    fun `global state keys are suggested`() {
        val state = createStateManager()
        state.globalState[TypedKey.of("alpha")] = 1
        state.globalState[TypedKey.of("beta")] = true
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        val parse = dispatcher.parse("state set global ", source)
        val texts = dispatcher.getCompletionSuggestions(parse).join().list.map { it.text }
        assertTrue("alpha" in texts)
        assertTrue("beta" in texts)
    }

    @Test
    fun `frame keys are suggested`() {
        val dispatcher = dispatcher(DebugToggleEvent())
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        val parse = dispatcher.parse("state set frame ", source)
        val texts = dispatcher.getCompletionSuggestions(parse).join().list.map { it.text }
        assertTrue("intervalTicks" in texts)
    }

    @Test
    fun `frame commands parse under the state root`() {
        val dispatcher = dispatcher(DebugToggleEvent())
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        val setNodes = dispatcher.parse("state set frame intervalTicks 5", source)
            .context.nodes.map { it.node.name }.toSet()
        assertTrue("frame" in setNodes)
        val getNodes = dispatcher.parse("state get frame intervalTicks", source)
            .context.nodes.map { it.node.name }.toSet()
        assertTrue("frame" in getNodes)
    }

    @Test
    fun `state set writes literals to the global state`() {
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        dispatcher.execute("state set global number 1", source)
        dispatcher.execute("state set global decimal 1.5", source)
        dispatcher.execute("state set global flag true", source)
        dispatcher.execute("state set global name hello world", source)
        assertEquals(1, state.globalState[TypedKey.of<Any>("number")])
        assertEquals(1.5, state.globalState[TypedKey.of<Any>("decimal")])
        assertEquals(true, state.globalState[TypedKey.of<Any>("flag")])
        assertEquals("hello world", state.globalState[TypedKey.of<Any>("name")])
    }

    @Test
    fun `state del removes a key`() {
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        dispatcher.execute("state set global gone 1", source)
        dispatcher.execute("state del global gone", source)
        assertFalse(state.globalState.contains(TypedKey.of<Any>("gone")))
    }

    @Test
    fun `state add and sub follow numeric semantics`() {
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        dispatcher.execute("state set global score 1", source)
        dispatcher.execute("state add global score 2", source)
        assertEquals(3, state.globalState[TypedKey.of<Any>("score")])
        dispatcher.execute("state sub global score 1", source)
        assertEquals(2, state.globalState[TypedKey.of<Any>("score")])
        dispatcher.execute("state set global ratio 1.5", source)
        dispatcher.execute("state add global ratio 0.25", source)
        assertEquals(1.75, state.globalState[TypedKey.of<Any>("ratio")])
        dispatcher.execute("state sub global ratio 0.5", source)
        assertEquals(1.25, state.globalState[TypedKey.of<Any>("ratio")])
    }

    @Test
    fun `state add and sub modify lists`() {
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        dispatcher.execute("state add global items apple", source)
        dispatcher.execute("state add global items 3", source)
        assertEquals(listOf<Any>("apple", 3), state.globalState[TypedKey.of<Any>("items")])
        assertEquals(2, dispatcher.execute("state size global items", source))
        dispatcher.execute("state sub global items apple", source)
        assertEquals(listOf<Any>(3), state.globalState[TypedKey.of<Any>("items")])
        assertEquals(1, dispatcher.execute("state size global items", source))
    }

    @Test
    fun `state add and sub reject non numeric values for numeric keys`() {
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        dispatcher.execute("state set global score 1", source)
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("state add global score text", source)
        }
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("state sub global score text", source)
        }
    }

    @Test
    fun `state sub requires an existing list element`() {
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        dispatcher.execute("state add global items apple", source)
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("state sub global items pear", source)
        }
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("state sub global missing apple", source)
        }
    }

    @Test
    fun `state size requires a list`() {
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        dispatcher.execute("state set global score 1", source)
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("state size global score", source)
        }
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("state size global missing", source)
        }
    }

    @Test
    fun `state add rejects numeric overflow`() {
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        dispatcher.execute("state set global big 9223372036854775807", source)
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("state add global big 1", source)
        }
    }

    @Test
    fun `state set rejects non-finite decimals`() {
        val state = createStateManager()
        val dispatcher = dispatcher(DebugToggleEvent(), state)
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.OWNER)
        assertThrows(CommandSyntaxException::class.java) {
            dispatcher.execute("state set global huge 1e999", source)
        }
        assertFalse(state.globalState.contains(TypedKey.of<Any>("huge")))
    }

    private fun createStateManager(): StateManager {
        val started = EventFactory.createArrayBacked(ServerLifecycleEvents.ServerStarted::class.java) { listeners ->
            ServerLifecycleEvents.ServerStarted { server ->
                listeners.forEach { it.onServerStarted(server) }
            }
        }
        val beforeSave = EventFactory.createArrayBacked(ServerLifecycleEvents.BeforeSave::class.java) { listeners ->
            ServerLifecycleEvents.BeforeSave { server, flush, force ->
                listeners.forEach { it.onBeforeSave(server, flush, force) }
            }
        }
        val stopping = EventFactory.createArrayBacked(ServerLifecycleEvents.ServerStopping::class.java) { listeners ->
            ServerLifecycleEvents.ServerStopping { server ->
                listeners.forEach { it.onServerStopping(server) }
            }
        }
        val join = EventFactory.createArrayBacked(ServerPlayConnectionEvents.Join::class.java) { listeners ->
            ServerPlayConnectionEvents.Join { listener, sender, server ->
                listeners.forEach { it.onPlayReady(listener, sender, server) }
            }
        }
        val disconnect = EventFactory.createArrayBacked(ServerPlayConnectionEvents.Disconnect::class.java) { listeners ->
            ServerPlayConnectionEvents.Disconnect { listener, server ->
                listeners.forEach { it.onPlayDisconnect(listener, server) }
            }
        }
        return StateManager(started, beforeSave, stopping, join, disconnect, dialogScripts)
    }
}
