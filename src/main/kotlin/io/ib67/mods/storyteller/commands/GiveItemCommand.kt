package io.ib67.mods.storyteller.commands

import com.mojang.brigadier.Command
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.CommandSyntaxException
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType
import com.mojang.serialization.JsonOps
import io.ib67.mods.storyteller.item.CustomItem
import io.ib67.mods.storyteller.item.CustomItemRegistry
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.Event
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.core.Holder
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.resources.RegistryOps
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.item.Item

class GiveItemCommand(
    private val items: CustomItemRegistry,
    commandRegistration: Event<CommandRegistrationCallback>,
) {

    init {
        commandRegistration.register { dispatcher, _, _ -> register(dispatcher) }
    }

    private fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("st").then(
                Commands.literal("give")
                    .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                    .then(
                        Commands.argument("targets", EntityArgument.players())
                            .then(
                                Commands.argument("item", CustomItemArgument(items))
                                    .executes { context -> give(context, 1) }
                                    .then(
                                        Commands.argument("count", IntegerArgumentType.integer(1))
                                            .executes { context ->
                                                give(context, IntegerArgumentType.getInteger(context, "count"))
                                            },
                                    ),
                            ),
                    ),
            ),
        )
    }

    private fun give(context: CommandContext<CommandSourceStack>, count: Int): Int {
        val players = EntityArgument.getPlayers(context, "targets")
        val id = Identifier.parse(context.getArgument("item", String::class.java))
        val spec = items.get(id) ?: throw unknownItem(id)
        val ops = RegistryOps.create(JsonOps.INSTANCE, context.source.server.registryAccess())
        val prototype = spec.createStack(customItemHolder(), 1, ops)
        val maxStackSize = prototype.maxStackSize
        val maxAllowedCount = maxStackSize * 100
        if (count > maxAllowedCount) {
            throw TOO_MANY_ITEMS.create(maxAllowedCount, prototype.hoverName.string)
        }
        for (player in players) {
            var remaining = count
            while (remaining > 0) {
                val size = minOf(maxStackSize, remaining)
                remaining -= size
                val stack = prototype.copyWithCount(size)
                val added = player.inventory.add(stack)
                if (added && stack.isEmpty) {
                    val drop = player.createItemStackToDrop(prototype.copy(), false, false)
                    if (drop != null) {
                        drop.makeFakeItem()
                        drop.level().addFreshEntity(drop)
                    }
                    player.level().playSound(
                        null,
                        player.x,
                        player.y,
                        player.z,
                        SoundEvents.ITEM_PICKUP,
                        SoundSource.PLAYERS,
                        0.2F,
                        (player.random.nextFloat() - player.random.nextFloat()) * 0.7F + 1.0F,
                    )
                    player.containerMenu.broadcastChanges()
                } else {
                    val drop = player.createItemStackToDrop(stack, false, false)
                    if (drop != null) {
                        drop.setNoPickUpDelay()
                        drop.setTarget(player.uuid)
                        drop.level().addFreshEntity(drop)
                    }
                }
            }
        }
        context.source.sendSuccess(
            { Component.literal("Gave $count ${prototype.hoverName.string} to ${players.size} player(s)") },
            false,
        )
        return Command.SINGLE_SUCCESS
    }

    private fun customItemHolder(): Holder<Item> =
        BuiltInRegistries.ITEM.get(CustomItem.ID)
            .orElseThrow { IllegalStateException("Custom item '${CustomItem.ID}' is not registered") }

    private fun unknownItem(id: Identifier): CommandSyntaxException =
        SimpleCommandExceptionType(Component.literal("Unknown custom item: $id")).create()

    private companion object {

        val TOO_MANY_ITEMS = Dynamic2CommandExceptionType { maxCount, itemName ->
            Component.literal("Too many items: maximum is $maxCount for $itemName")
        }
    }
}
