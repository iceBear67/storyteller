package io.ib67.mods.storyteller.item

import io.ib67.mods.storyteller.dialog.CommandCall
import io.ib67.mods.storyteller.dialog.runner.CommandExecutor
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.listen
import io.ib67.mods.storyteller.event.listenFabric
import net.fabricmc.fabric.api.event.player.AttackBlockCallback
import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponentType
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult

@Suppress("UNUSED_PARAMETER")
class ItemInteractionEvents(
    private val components: ItemInteractionComponents,
    private val commandExecutor: CommandExecutor,
    events: EventBus,
) {

    init {
        events.listenFabric(UseItemCallback(::onUseItem))
        events.listenFabric(UseBlockCallback(::onUseBlock))
        // A held item can consume the interaction before the target entity handles it.
        events.listenFabric(UseEntityCallback(::onUseEntity), priority = -1)
        events.listenFabric(AttackEntityCallback(::onAttackEntity), priority = -1)
        events.listenFabric(AttackBlockCallback(::onAttackBlock))
        events.listen<ItemConsumeEvent> { if (onConsume(it.player, it.stack)) it.cancel() }
    }

    private fun onUseItem(player: Player, level: Level, hand: InteractionHand): InteractionResult =
        act(player, player.getItemInHand(hand), components.use)

    private fun onUseBlock(
        player: Player,
        level: Level,
        hand: InteractionHand,
        hitResult: BlockHitResult,
    ): InteractionResult = act(player, player.getItemInHand(hand), components.useOnBlock)

    private fun onUseEntity(
        player: Player,
        level: Level,
        hand: InteractionHand,
        entity: Entity,
        hitResult: EntityHitResult,
    ): InteractionResult = act(player, player.getItemInHand(hand), components.useOnEntity)

    private fun onAttackEntity(
        player: Player,
        level: Level,
        hand: InteractionHand,
        entity: Entity,
        hitResult: EntityHitResult?,
    ): InteractionResult = act(player, player.getItemInHand(hand), components.attackEntity)

    private fun onAttackBlock(
        player: Player,
        level: Level,
        hand: InteractionHand,
        pos: BlockPos,
        direction: Direction,
    ): InteractionResult = act(player, player.getItemInHand(hand), components.attackBlock)

    private fun onConsume(player: ServerPlayer, stack: ItemStack): Boolean {
        if (player.isSpectator || player.hasDisconnected()) return false
        val action = stack.get(components.consume) ?: return false
        execute(player, action)
        return action.cancel
    }

    private fun act(
        player: Player,
        stack: ItemStack,
        type: DataComponentType<ItemAction>,
    ): InteractionResult {
        if (player !is ServerPlayer) return InteractionResult.PASS
        if (player.isSpectator || player.hasDisconnected()) return InteractionResult.PASS
        val action = stack.get(type) ?: return InteractionResult.PASS
        execute(player, action)
        return if (action.cancel) InteractionResult.SUCCESS else InteractionResult.PASS
    }

    private fun execute(player: ServerPlayer, action: ItemAction) {
        if (action.commands.isNotEmpty()) {
            commandExecutor.run(player, CommandCall.DEFAULT_SELECTOR, action.commands)
        }
    }
}
