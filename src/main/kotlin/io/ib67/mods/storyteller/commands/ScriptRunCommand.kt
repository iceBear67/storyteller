package io.ib67.mods.storyteller.commands

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.ib67.mods.storyteller.LOGGER
import io.ib67.mods.storyteller.script.ScriptFunctionRegistry
import io.ib67.mods.storyteller.script.ScriptFunctionRunner
import io.ib67.mods.storyteller.state.StateManager
import java.util.concurrent.CompletableFuture
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.Event
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.CompoundTagArgument
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import org.graalvm.polyglot.PolyglotException

class ScriptRunCommand(
    private val scripts: ScriptFunctionRegistry,
    private val runner: ScriptFunctionRunner,
    private val stateManager: StateManager,
    commandRegistration: Event<CommandRegistrationCallback>,
) {

    init {
        commandRegistration.register { dispatcher, _, _ -> register(dispatcher) }
    }

    private fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("st").then(
                Commands.literal("run")
                    .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                    .then(
                        Commands.argument("script", StringArgumentType.string())
                            .suggests(::suggestScripts)
                            .executes { context -> run(context, CompoundTag()) }
                            .then(
                                Commands.argument("param", CompoundTagArgument.compoundTag())
                                    .executes { context ->
                                        run(context, CompoundTagArgument.getCompoundTag(context, "param"))
                                    },
                            ),
                    ),
            ),
        )
    }

    private fun run(context: CommandContext<CommandSourceStack>, param: CompoundTag): Int {
        val scriptId = StringArgumentType.getString(context, "script")
        val script = scripts.get(scriptId) ?: throw UNKNOWN_SCRIPT_ERROR.create()
        val source = context.source
        val state = source.player?.let(stateManager::playerState)
        return try {
            runner.run(script, state, stateManager.globalState, param, source)
        } catch (exception: PolyglotException) {
            LOGGER.error("Script function '{}' failed", scriptId, exception)
            throw SimpleCommandExceptionType(
                Component.literal("Script function '$scriptId' failed: ${exception.message}"),
            ).create()
        }
    }

    private fun suggestScripts(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        val prefix = builder.remaining.trim('"', '\'')
        for (id in scripts.ids().sorted()) {
            if (id.startsWith(prefix)) {
                builder.suggest(if (id.any { it.isWhitespace() }) "\"$id\"" else id)
            }
        }
        return builder.buildFuture()
    }

    private companion object {

        val UNKNOWN_SCRIPT_ERROR = SimpleCommandExceptionType(
            Component.literal("Unknown script function"),
        )
    }
}
