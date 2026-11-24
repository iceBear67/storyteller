package io.ib67.mods.storyteller.commands

import com.mojang.brigadier.Command
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.CommandSyntaxException
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.ib67.mods.storyteller.KnownKeys
import io.ib67.mods.storyteller.LOGGER
import io.ib67.mods.storyteller.Storyteller
import io.ib67.mods.storyteller.dialog.CommandTokenRegistry
import io.ib67.mods.storyteller.dialog.Condition
import io.ib67.mods.storyteller.dialog.DialogRef
import io.ib67.mods.storyteller.dialog.DialogScriptRegistry
import io.ib67.mods.storyteller.dialog.runner.ConditionEvaluationException
import io.ib67.mods.storyteller.dialog.runner.ConditionEvaluator
import io.ib67.mods.storyteller.dialog.runner.executeCommand
import io.ib67.mods.storyteller.dialog.session.DialogDirector
import io.ib67.mods.storyteller.state.StateManager
import io.ib67.mods.storyteller.state.StateView
import io.ib67.mods.storyteller.util.TypedKey
import io.ib67.mods.storyteller.util.TypedKeyMap
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.listenFabric
import net.minecraft.ChatFormatting
import java.util.concurrent.CompletableFuture
import net.minecraft.commands.CommandResultCallback
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer

class ScriptCommands(
    private val stateManager: StateManager,
    private val director: DialogDirector,
    private val dialogScripts: DialogScriptRegistry,
    private val conditionEvaluator: ConditionEvaluator,
    events: EventBus,
) {

    init {
        events.listenFabric(CommandRegistrationCallback { dispatcher, _, _ -> register(dispatcher) })
    }

    private fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("st")
                .then(
                    Commands.literal("expect")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes { context ->
                            expect(context)
                            Command.SINGLE_SUCCESS
                        }
                        .then(
                            Commands.argument("refs", StringArgumentType.greedyString())
                                .executes { context ->
                                    expect(context, StringArgumentType.getString(context, "refs"))
                                    Command.SINGLE_SUCCESS
                                },
                        ),
                )
                .then(
                    Commands.literal("check")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(
                            Commands.argument("expr", StringArgumentType.greedyString())
                                .executes { context ->
                                    check(context)
                                    Command.SINGLE_SUCCESS
                                },
                        ),
                )
                .then(
                    Commands.literal("goto")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(
                            Commands.argument("ref", DialogRefArgument(dialogScripts, director))
                                .executes { context ->
                                    goto(context)
                                    Command.SINGLE_SUCCESS
                                },
                        ),
                )
                .then(
                    Commands.literal("return")
                        .executes { context ->
                            returnDialog(context, all = false)
                            Command.SINGLE_SUCCESS
                        }
                        .then(
                            Commands.literal("all")
                                .executes { context ->
                                    returnDialog(context, all = true)
                                    Command.SINGLE_SUCCESS
                                },
                        ),
                )
                .then(
                    Commands.literal("reset")
                        .executes { context ->
                            reset(context)
                            Command.SINGLE_SUCCESS
                        }
                        .then(
                            Commands.literal("player")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes { context ->
                                    resetPlayers(context, listOf(context.source.playerOrException))
                                    Command.SINGLE_SUCCESS
                                }
                                .then(
                                    Commands.argument("targets", EntityArgument.players())
                                        .executes { context ->
                                            resetPlayers(context, EntityArgument.getPlayers(context, "targets"))
                                            Command.SINGLE_SUCCESS
                                        },
                                ),
                        )
                        .then(
                            Commands.literal("global")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes { context ->
                                    resetGlobal(context)
                                    Command.SINGLE_SUCCESS
                                },
                        )
                        .then(
                            Commands.literal("all")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes { context ->
                                    resetAll(context)
                                    Command.SINGLE_SUCCESS
                                },
                        ),
                )
                .then(
                    Commands.literal("try")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(
                            Commands.argument("command", StringArgumentType.greedyString())
                                .executes { context -> tryCommand(dispatcher, context) },
                        ),
                ),
        )
        dispatcher.register(
            Commands.literal("state")
                .then(
                    Commands.literal("set")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(
                            Commands.literal("global")
                                .then(keyAndValue(global = true) { context -> set(context, global = true) }),
                        )
                        .then(
                            Commands.literal("frame")
                                .then(frameKeyAndValue { context -> setFrame(context) }),
                        )
                        .then(keyAndValue(global = false) { context -> set(context, global = false) }),
                )
                .then(
                    Commands.literal("get")
                        .then(
                            Commands.literal("global")
                                .then(key(global = true) { context -> get(context, global = true) }),
                        )
                        .then(
                            Commands.literal("frame")
                                .then(frameKey { context -> getFrame(context) }),
                        )
                        .then(key(global = false) { context -> get(context, global = false) }),
                )
                .then(
                    Commands.literal("del")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(
                            Commands.literal("global")
                                .then(key(global = true) { context -> delete(context, global = true) }),
                        )
                        .then(key(global = false) { context -> delete(context, global = false) }),
                )
                .then(
                    Commands.literal("add")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(
                            Commands.literal("global")
                                .then(keyAndValue(global = true) { context -> add(context, global = true) }),
                        )
                        .then(keyAndValue(global = false) { context -> add(context, global = false) }),
                )
                .then(
                    Commands.literal("sub")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(
                            Commands.literal("global")
                                .then(keyAndValue(global = true) { context -> subtract(context, global = true) }),
                        )
                        .then(keyAndValue(global = false) { context -> subtract(context, global = false) }),
                )
                .then(
                    Commands.literal("size")
                        .then(
                            Commands.literal("global")
                                .then(key(global = true) { context -> size(context, global = true) }),
                        )
                        .then(key(global = false) { context -> size(context, global = false) }),
                ),
        )
    }

    private fun keyAndValue(
        global: Boolean,
        action: (CommandContext<CommandSourceStack>) -> Unit,
    ) =
        Commands.argument("key", StringArgumentType.word())
            .suggests { context, builder -> suggestKeys(context, builder, global) }
            .then(
                Commands.argument("value", StringArgumentType.greedyString())
                    .executes { context ->
                        action(context)
                        Command.SINGLE_SUCCESS
                    },
            )

    private fun key(
        global: Boolean,
        action: (CommandContext<CommandSourceStack>) -> Int,
    ) =
        Commands.argument("key", StringArgumentType.word())
            .suggests { context, builder -> suggestKeys(context, builder, global) }
            .executes { context -> action(context) }

    private fun frameKeyAndValue(
        action: (CommandContext<CommandSourceStack>) -> Unit,
    ) =
        Commands.argument("key", StringArgumentType.word())
            .suggests { _, builder -> suggestFrameKeys(builder) }
            .then(
                Commands.argument("value", StringArgumentType.greedyString())
                    .executes { context ->
                        action(context)
                        Command.SINGLE_SUCCESS
                    },
            )

    private fun frameKey(
        action: (CommandContext<CommandSourceStack>) -> Int,
    ) =
        Commands.argument("key", StringArgumentType.word())
            .suggests { _, builder -> suggestFrameKeys(builder) }
            .executes { context -> action(context) }

    private fun suggestFrameKeys(builder: SuggestionsBuilder): CompletableFuture<Suggestions> {
        val prefix = builder.remaining
        for (name in FRAME_KEY_NAMES) {
            if (name.startsWith(prefix)) {
                builder.suggest(name)
            }
        }
        return builder.buildFuture()
    }

    private fun suggestKeys(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
        global: Boolean,
    ): CompletableFuture<Suggestions> {
        val state = if (global) {
            stateManager.globalState
        } else {
            val player = context.source.player ?: return builder.buildFuture()
            stateManager.playerState(player)
        }
        val prefix = builder.remaining
        for (name in state.keys.sorted()) {
            if (name !in KnownKeys.INTERNAL_KEY_NAMES && name.startsWith(prefix)) {
                builder.suggest(name)
            }
        }
        return builder.buildFuture()
    }

    private fun expect(context: CommandContext<CommandSourceStack>, rawRefs: String = "") {
        val player = context.source.playerOrException
        val defaultScriptId = director.currentFrame(player)?.scriptId
            ?: throw NO_DIALOG_ERROR.create()
        val refs = rawRefs
            .split(WHITESPACE)
            .filter { it.isNotEmpty() }
        val resolved = refs.map { ref ->
            val dialogRef = try {
                parseDialogRef(ref, defaultScriptId)
            } catch (_: IllegalArgumentException) {
                throw INVALID_REF_ERROR.create()
            }
            requireDialog(dialogRef)
            dialogRef
        }
        director.setAllowedContinuation(player, resolved)
    }

    private fun set(context: CommandContext<CommandSourceStack>, global: Boolean) {
        val (key, target) = stateTarget(context, global)
        val value = parseLiteral(StringArgumentType.getString(context, "value"))
        target[TypedKey.of(key)] = value
    }

    private fun setFrame(context: CommandContext<CommandSourceStack>) {
        val key = StringArgumentType.getString(context, "key")
        val ticks = when (key) {
            FRAME_INTERVAL_TICKS -> when (val value = parseLiteral(StringArgumentType.getString(context, "value"))) {
                is Int -> value.toLong()
                is Long -> value
                else -> throw FRAME_INTEGER_ERROR.create()
            }
            else -> throw UNKNOWN_FRAME_KEY_ERROR.create()
        }
        if (ticks < 0) {
            throw NEGATIVE_INTERVAL_ERROR.create()
        }
        val state = stateManager.playerState(context.source.playerOrException)
        val frame = state.currentFrame ?: throw NO_DIALOG_ERROR.create()
        frame.intervalTicks = ticks
        state.markDirty()
    }

    private fun add(context: CommandContext<CommandSourceStack>, global: Boolean) {
        val (key, target) = stateTarget(context, global)
        val value = parseLiteral(StringArgumentType.getString(context, "value"))
        val current = stateReadView(context, global)[TypedKey.of<Any>(key)]
        val result = when (current) {
            null -> mutableListOf(value)
            is Number -> {
                if (value !is Number) {
                    throw NUMBER_VALUE_ERROR.create()
                }
                arithmetic(current, value, subtract = false)
            }
            is List<*> -> {
                @Suppress("UNCHECKED_CAST")
                val copy = ArrayList<Any>(current as List<Any>)
                copy.add(value)
                copy
            }
            else -> throw STATE_TYPE_ERROR.create()
        }
        target[TypedKey.of(key)] = result
    }

    private fun subtract(context: CommandContext<CommandSourceStack>, global: Boolean) {
        val (key, target) = stateTarget(context, global)
        val value = parseLiteral(StringArgumentType.getString(context, "value"))
        val current = stateReadView(context, global)[TypedKey.of<Any>(key)]
            ?: throw UNKNOWN_KEY_ERROR.create()
        val result = when (current) {
            is Number -> {
                if (value !is Number) {
                    throw NUMBER_VALUE_ERROR.create()
                }
                arithmetic(current, value, subtract = true)
            }
            is List<*> -> {
                @Suppress("UNCHECKED_CAST")
                val copy = ArrayList<Any>(current as List<Any>)
                val index = copy.indexOfFirst { it == value }
                if (index < 0) {
                    throw LIST_VALUE_ERROR.create()
                }
                copy.removeAt(index)
                copy
            }
            else -> throw STATE_TYPE_ERROR.create()
        }
        target[TypedKey.of(key)] = result
    }

    private fun size(context: CommandContext<CommandSourceStack>, global: Boolean): Int {
        val (key, _) = stateTarget(context, global)
        val value = stateReadView(context, global)[TypedKey.of(key)]
            ?: throw UNKNOWN_KEY_ERROR.create()
        val list = value as? List<*> ?: throw LIST_TYPE_ERROR.create()
        val count = list.size
        context.source.sendSuccess({ Component.literal(count.toString()) }, false)
        return count
    }

    private fun arithmetic(current: Number, delta: Number, subtract: Boolean): Number {
        if (current is Double || current is Float || delta is Double || delta is Float) {
            return if (subtract) current.toDouble() - delta.toDouble() else current.toDouble() + delta.toDouble()
        }
        val left = current.toLong()
        val right = delta.toLong()
        val result = try {
            if (subtract) Math.subtractExact(left, right) else Math.addExact(left, right)
        } catch (_: ArithmeticException) {
            throw NUMBER_OVERFLOW_ERROR.create()
        }
        val insideInt = current is Byte || current is Short || current is Int
        if (insideInt && delta is Int && result in Int.MIN_VALUE..Int.MAX_VALUE) {
            return result.toInt()
        }
        return result
    }

    private fun parseLiteral(raw: String): Any {
        if (raw.isEmpty()) {
            throw MISSING_VALUE_ERROR.create()
        }
        val text = raw.trim().removePairedQuotes()
        return try {
            when {
                text == "true" -> true
                text == "false" -> false
                INTEGER_LITERAL.matches(text) -> text.toIntOrNull() ?: text.toLongOrNull()
                    ?: throw IllegalArgumentException("Integer literal is out of range: $text")
                DECIMAL_LITERAL.matches(text) -> text.toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: throw IllegalArgumentException("Decimal literal is out of range: $text")
                else -> text
            }
        } catch (_: IllegalArgumentException) {
            throw INVALID_VALUE_ERROR.create()
        }
    }

    private fun get(context: CommandContext<CommandSourceStack>, global: Boolean): Int {
        val (key, _) = stateTarget(context, global)
        val value = stateReadView(context, global)[TypedKey.of(key)]
            ?: throw UNKNOWN_KEY_ERROR.create()
        context.source.sendSuccess({ Component.literal(value.toString()) }, false)
        return Command.SINGLE_SUCCESS
    }

    private fun getFrame(context: CommandContext<CommandSourceStack>): Int {
        val key = StringArgumentType.getString(context, "key")
        if (key != FRAME_INTERVAL_TICKS) {
            throw UNKNOWN_FRAME_KEY_ERROR.create()
        }
        val frame = stateManager.playerState(context.source.playerOrException).currentFrame
            ?: throw NO_DIALOG_ERROR.create()
        context.source.sendSuccess({ Component.literal(frame.intervalTicks.toString()) }, false)
        return Command.SINGLE_SUCCESS
    }

    private fun check(context: CommandContext<CommandSourceStack>) {
        val player = context.source.playerOrException
        val expression = StringArgumentType.getString(context, "expr")
        val passed = try {
            conditionEvaluator.evaluate(stateManager.view(player), Condition("Boolean($expression)"))
        } catch (exception: ConditionEvaluationException) {
            LOGGER.error("Check expression failed for {}: {}", player.gameProfile.name, expression, exception)
            if (Storyteller.debugToggle.enabled) {
                val message = Component.literal("[Storyteller] Check expression failed: $expression (${exception.message})")
                    .withStyle(ChatFormatting.RED)
                for (online in context.source.server.playerList.players) {
                    online.sendSystemMessage(message)
                }
            }
            throw SimpleCommandExceptionType(Component.literal("Check expression failed: $expression")).create()
        }
        if (!passed) {
            throw SimpleCommandExceptionType(Component.literal("Check failed: $expression")).create()
        }
    }

    private fun tryCommand(
        dispatcher: CommandDispatcher<CommandSourceStack>,
        context: CommandContext<CommandSourceStack>,
    ): Int {
        val raw = StringArgumentType.getString(context, "command").trim()
        if (raw.isEmpty()) {
            return Command.SINGLE_SUCCESS
        }
        val source = context.source
        val innerSource = source
            .withSource(FailureSuppressingCommandSource(source))
            .withCallback(CommandResultCallback.EMPTY)
        try {
            executeCommand(dispatcher, innerSource, raw)
        } catch (_: CommandSyntaxException) {
        } catch (_: RuntimeException) {
        }
        return Command.SINGLE_SUCCESS
    }

    private fun stateReadView(
        context: CommandContext<CommandSourceStack>,
        global: Boolean,
    ): StateView = if (global) {
        StateView(null, stateManager.globalState)
    } else {
        stateManager.view(context.source.playerOrException)
    }

    private fun stateTarget(
        context: CommandContext<CommandSourceStack>,
        global: Boolean,
    ): Pair<String, TypedKeyMap> {
        val key = StringArgumentType.getString(context, "key")
        if (key in KnownKeys.INTERNAL_KEY_NAMES) {
            throw RESERVED_KEY_ERROR.create()
        }
        val target = if (global) {
            stateManager.globalState
        } else {
            stateManager.playerState(context.source.playerOrException)
        }
        return key to target
    }

    private fun goto(context: CommandContext<CommandSourceStack>) {
        val player = context.source.playerOrException
        val text = context.getArgument("ref", String::class.java)
        val ref = try {
            parseDialogRef(text, director.currentFrame(player)?.scriptId)
        } catch (_: IllegalArgumentException) {
            throw INVALID_REF_ERROR.create()
        }
        requireDialog(ref)
        if (!director.canPushDialog(player, ref)) {
            throw NOT_ALLOWED_ERROR.create()
        }
        director.pushDialog(player, ref)
    }

    private fun delete(context: CommandContext<CommandSourceStack>, global: Boolean): Int {
        val (key, target) = stateTarget(context, global)
        target.remove(TypedKey.of(key))
        return Command.SINGLE_SUCCESS
    }

    private fun returnDialog(context: CommandContext<CommandSourceStack>, all: Boolean) {
        val player = context.source.playerOrException
        if (all) {
            director.clearDialogs(player)
            return
        }
        if (director.currentFrame(player) != null) {
            director.popDialog(player)
        }
    }

    private fun reset(context: CommandContext<CommandSourceStack>) {
        val player = context.source.playerOrException
        stateManager.playerState(player).resetDialogState(dialogScripts.scriptsChecksum)
        CommandTokenRegistry.clearAllowed(player.uuid)
    }

    private fun resetPlayers(
        context: CommandContext<CommandSourceStack>,
        targets: Collection<ServerPlayer>,
    ) {
        for (player in targets) {
            stateManager.resetPlayerState(player)
            CommandTokenRegistry.clearPlayer(player.uuid)
        }
        context.source.sendSuccess(
            { Component.literal("Reset state for ${targets.size} player(s)") },
            false,
        )
    }

    private fun resetGlobal(context: CommandContext<CommandSourceStack>) {
        stateManager.resetGlobalState()
        context.source.sendSuccess(
            { Component.literal("Reset global state") },
            false,
        )
    }

    private fun resetAll(context: CommandContext<CommandSourceStack>) {
        stateManager.resetAllStates()
        CommandTokenRegistry.clearAllPlayers()
        context.source.sendSuccess(
            { Component.literal("Reset all player and global state") },
            false,
        )
    }

    private fun requireDialog(ref: DialogRef): DialogRef {
        val script = dialogScripts.get(ref.scriptId)
            ?: throw UNKNOWN_SCRIPT_ERROR.create()
        if (script.resolve(ref.dialogId) == null) {
            throw UNKNOWN_DIALOG_ERROR.create()
        }
        return ref
    }

    internal companion object {

        const val FRAME_INTERVAL_TICKS = "intervalTicks"

        val FRAME_KEY_NAMES = setOf(FRAME_INTERVAL_TICKS)

        val WHITESPACE = Regex("\\s+")

        val INTEGER_LITERAL = Regex("[+-]?\\d+")

        val DECIMAL_LITERAL = Regex("[+-]?(?:(?:\\d+\\.\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?|\\d+[eE][+-]?\\d+)")

        val NO_DIALOG_ERROR = SimpleCommandExceptionType(Component.literal("No active dialog frame"))

        val UNKNOWN_FRAME_KEY_ERROR = SimpleCommandExceptionType(Component.literal("Unknown dialog frame key"))

        val FRAME_INTEGER_ERROR = SimpleCommandExceptionType(
            Component.literal("The dialog frame intervalTicks requires an integer value"),
        )

        val NEGATIVE_INTERVAL_ERROR = SimpleCommandExceptionType(
            Component.literal("Dialog interval cannot be negative"),
        )

        val INVALID_REF_ERROR = SimpleCommandExceptionType(Component.literal("Invalid dialog reference"))

        val UNKNOWN_SCRIPT_ERROR = SimpleCommandExceptionType(Component.literal("Unknown dialog script"))

        val UNKNOWN_DIALOG_ERROR = SimpleCommandExceptionType(Component.literal("Unknown dialog"))

        val NOT_ALLOWED_ERROR = SimpleCommandExceptionType(Component.literal("Dialog is not allowed by the current frame"))

        val RESERVED_KEY_ERROR = SimpleCommandExceptionType(Component.literal("Cannot access a reserved state key"))

        val UNKNOWN_KEY_ERROR = SimpleCommandExceptionType(Component.literal("Unknown state key"))

        val MISSING_VALUE_ERROR = SimpleCommandExceptionType(Component.literal("set requires a value"))

        val INVALID_VALUE_ERROR = SimpleCommandExceptionType(Component.literal("Invalid literal value"))

        val NUMBER_VALUE_ERROR = SimpleCommandExceptionType(
            Component.literal("The state key holds a number; add and sub require a numeric value"),
        )

        val STATE_TYPE_ERROR = SimpleCommandExceptionType(
            Component.literal("The state key does not hold a number or a list"),
        )

        val LIST_TYPE_ERROR = SimpleCommandExceptionType(Component.literal("The state key does not hold a list"))

        val LIST_VALUE_ERROR = SimpleCommandExceptionType(Component.literal("The state list does not contain the value"))

        val NUMBER_OVERFLOW_ERROR = SimpleCommandExceptionType(Component.literal("The state number is out of range"))
    }
}

/**
 * Command source wrapper for `/st try` that drops failure feedback while forwarding success output.
 */
private class FailureSuppressingCommandSource(
    private val delegate: CommandSourceStack,
) : CommandSource {

    override fun sendSystemMessage(message: Component) {
        delegate.sendSuccess({ message }, false)
    }

    override fun acceptsSuccess(): Boolean = !delegate.isSilent

    override fun acceptsFailure(): Boolean = false

    override fun shouldInformAdmins(): Boolean = false
}

internal fun parseDialogRef(text: String, defaultScriptId: String?): DialogRef {
    val trimmed = text.trim()
    val separator = trimmed.indexOf(':')
    val scriptId: String
    val dialogId: String
    if (separator < 0) {
        scriptId = defaultScriptId
            ?: throw IllegalArgumentException("Dialog reference '$trimmed' has no script")
        dialogId = trimmed
    } else {
        val explicitScriptId = trimmed.substring(0, separator)
        scriptId = explicitScriptId.ifEmpty {
            defaultScriptId
                ?: throw IllegalArgumentException("Dialog reference '$trimmed' has no script")
        }
        dialogId = trimmed.substring(separator + 1)
    }
    require(dialogId.isNotEmpty()) { "Dialog reference '$trimmed' has an empty dialog id" }
    return DialogRef(scriptId, dialogId)
}

private fun String.removePairedQuotes(): String {
    if (length >= 2 && (first() == '"' && last() == '"' || first() == '\'' && last() == '\'')) {
        return substring(1, length - 1)
    }
    return this
}
