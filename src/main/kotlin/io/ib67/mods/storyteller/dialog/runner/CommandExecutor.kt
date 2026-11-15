package io.ib67.mods.storyteller.dialog.runner

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.context.ContextChain
import com.mojang.brigadier.exceptions.CommandSyntaxException
import io.ib67.mods.storyteller.LOGGER
import io.ib67.mods.storyteller.commands.CheckFailedException
import io.ib67.mods.storyteller.dialog.DialogParser
import net.minecraft.commands.CommandResultCallback
import net.minecraft.commands.CommandSource
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.commands.arguments.selector.EntitySelector
import net.minecraft.commands.execution.ExecutionContext
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.permissions.LevelBasedPermissionSet

class CommandExecutor {

    fun run(player: ServerPlayer, selector: String, command: String): Boolean =
        run(player, selector, DialogParser.splitCommands(command).filter { it.isNotEmpty() })

    fun run(player: ServerPlayer, selector: String, commands: List<String>): Boolean {
        if (commands.isEmpty()) {
            return true
        }
        val parsed = try {
            EntityArgument.entities().parse(StringReader(selector))
        } catch (exception: CommandSyntaxException) {
            handle(exception, player)
            return true
        } catch (exception: RuntimeException) {
            LOGGER.error("Command selector failed for {}: {}", player.gameProfile.name, selector, exception)
            player.sendSystemMessage(Component.literal(exception.message ?: "Command selector failed"))
            return true
        }
        return run(player, parsed, commands)
    }

    fun run(player: ServerPlayer, selector: EntitySelector, command: String): Boolean =
        run(player, selector, listOf(command))

    fun run(player: ServerPlayer, selector: EntitySelector, commands: List<String>): Boolean {
        val source = scriptSource(player)
        val entities = try {
            selector.findEntities(source)
        } catch (exception: CommandSyntaxException) {
            handle(exception, player)
            return true
        } catch (exception: RuntimeException) {
            LOGGER.error("Command selector failed for {}: {}", player.gameProfile.name, selector, exception)
            player.sendSystemMessage(Component.literal(exception.message ?: "Command selector failed"))
            return true
        }
        for (entity in entities) {
            val entitySource = source.withEntity(entity)
            for (command in commands) {
                try {
                    execute(entitySource, command)
                } catch (exception: CommandSyntaxException) {
                    handle(exception, player)
                } catch (exception: CheckFailedException) {
                    player.sendSystemMessage(Component.literal(exception.message ?: "Check failed"))
                    return false
                } catch (exception: RuntimeException) {
                    LOGGER.error("Command execution failed for {}: {}", player.gameProfile.name, command, exception)
                    player.sendSystemMessage(Component.literal(exception.message ?: "Command execution failed"))
                    return false
                }
            }
        }
        return true
    }

    fun findAudience(player: ServerPlayer, selector: EntitySelector): List<ServerPlayer> {
        val source = scriptSource(player)
        val entities = try {
            selector.findEntities(source)
        } catch (exception: CommandSyntaxException) {
            handle(exception, player)
            return emptyList()
        } catch (exception: RuntimeException) {
            LOGGER.error("Audience selector failed for {}: {}", player.gameProfile.name, selector, exception)
            player.sendSystemMessage(Component.literal(exception.message ?: "Audience selector failed"))
            return emptyList()
        }
        return entities.filterIsInstance<ServerPlayer>()
    }

    fun capture(player: ServerPlayer, commands: List<String>): String {
        val capturingSource = CapturingCommandSource()
        val source = scriptSource(player).withSource(capturingSource)
        for (command in commands) {
            try {
                execute(source, command)
            } catch (exception: CommandSyntaxException) {
                capturingSource.sendSystemMessage(Component.literal(exception.message ?: "Invalid command"))
            } catch (exception: RuntimeException) {
                LOGGER.error("Inline command failed for {}: {}", player.gameProfile.name, command, exception)
                capturingSource.sendSystemMessage(Component.literal(exception.message ?: "Command execution failed"))
            }
        }
        return capturingSource.text()
    }

    private fun scriptSource(player: ServerPlayer): CommandSourceStack =
        player.createCommandSourceStack()
            .withPermission(LevelBasedPermissionSet.GAMEMASTER)

    private fun handle(exception: CommandSyntaxException, player: ServerPlayer) {
        player.sendSystemMessage(Component.literal(exception.message ?: "Invalid command"))
    }

    private fun execute(source: CommandSourceStack, command: String) {
        val dispatcher = source.server.commands.dispatcher
        val prefixTrimmed = Commands.trimOptionalPrefix(command)
        val trimmed = prefixTrimmed.trimStart()
        val firstWord = trimmed.takeWhile { !it.isWhitespace() }
        val normalized = when (firstWord) {
            in ST_COMMAND_NAMES -> "st $trimmed"
            in STATE_COMMAND_NAMES -> "state $trimmed"
            else -> prefixTrimmed
        }
        val parseResults = dispatcher.parse(normalized, source)
        Commands.validateParseResults(parseResults)
        val commandChain = ContextChain.tryFlatten(parseResults.context.build(normalized))
            .orElseThrow {
                CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand()
                    .createWithContext(parseResults.reader)
            }
        Commands.executeCommandInContext(source) { executionContext ->
            ExecutionContext.queueInitialCommandExecution(
                executionContext,
                normalized,
                commandChain,
                source,
                CommandResultCallback.EMPTY,
            )
        }
    }
}

private val ST_COMMAND_NAMES = setOf("expect", "check", "goto", "return")

private val STATE_COMMAND_NAMES = setOf("set", "get", "del", "add", "sub", "size")

private class CapturingCommandSource : CommandSource {

    private val messages = mutableListOf<Component>()

    override fun sendSystemMessage(message: Component) {
        messages += message
    }

    override fun acceptsSuccess(): Boolean = true

    override fun acceptsFailure(): Boolean = true

    override fun shouldInformAdmins(): Boolean = false

    fun text(): String = messages.joinToString("") { it.string }
}
