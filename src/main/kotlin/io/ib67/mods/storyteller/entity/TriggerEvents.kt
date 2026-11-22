package io.ib67.mods.storyteller.entity

import io.ib67.mods.storyteller.DebugToggled
import io.ib67.mods.storyteller.commands.formatStateDump
import io.ib67.mods.storyteller.dialog.CommandCall
import io.ib67.mods.storyteller.dialog.runner.CommandExecutor
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.listen
import io.ib67.mods.storyteller.event.listenFabric
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.fabricmc.fabric.api.event.player.BlockEvents
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult

class TriggerEvents(
    private val commandExecutor: CommandExecutor,
    events: EventBus,
) {

    private var server: MinecraftServer? = null

    init {
        events.listenFabric(ServerLifecycleEvents.ServerStarted { server = it })
        events.listenFabric(ServerLifecycleEvents.ServerStopped { server = null })
        events.listen<DebugToggled> { onDebugToggle(it.enabled) }
        events.listenFabric(UseEntityCallback(::onUseEntity))
        events.listenFabric(AttackEntityCallback(::onAttackEntity))
        events.listenFabric(PlayerBlockBreakEvents.Before(::onBeforeBlockBreak))
        events.listenFabric(PlayerBlockBreakEvents.After(::onAfterBlockBreak))
        events.listen<BlockPlaceBeforeEvent>(listener = ::onBeforeBlockPlace)
        events.listen<BlockPlaceAfterEvent>(listener = ::onAfterBlockPlace)
        events.listenFabric(BlockEvents.UseItemOnCallback(::onUseItemOn))
    }

    private fun onUseEntity(
        player: Player,
        level: Level,
        hand: InteractionHand,
        entity: Entity,
        hitResult: EntityHitResult?,
    ): InteractionResult = handleTriggerInteraction(player, level, hand, entity) { it.interactCommand }

    private fun onAttackEntity(
        player: Player,
        level: Level,
        hand: InteractionHand,
        entity: Entity,
        hitResult: EntityHitResult?,
    ): InteractionResult = handleTriggerInteraction(player, level, hand, entity) { it.attackCommand }

    private fun handleTriggerInteraction(
        player: Player,
        level: Level,
        hand: InteractionHand,
        entity: Entity,
        command: (InteractTrigger) -> String,
    ): InteractionResult {
        if (level !is ServerLevel || player !is ServerPlayer) {
            return InteractionResult.PASS
        }
        if (player.isSpectator || !player.isWithinEntityInteractionRange(entity.boundingBox, 3.0)) {
            return InteractionResult.PASS
        }
        if (isTrigger(entity) && player.getItemInHand(hand).item == Items.DEBUG_STICK) {
            showProperties(player, entity)
            return InteractionResult.SUCCESS
        }
        if (entity !is InteractTrigger) {
            return InteractionResult.PASS
        }
        runCommand(player, command(entity))
        return InteractionResult.SUCCESS
    }

    private fun onBeforeBlockBreak(
        level: Level,
        player: Player,
        pos: BlockPos,
        state: BlockState,
        blockEntity: BlockEntity?,
    ): Boolean {
        if (level !is ServerLevel || player !is ServerPlayer || player.isSpectator) {
            return true
        }
        return !evaluateBeforeBlockTriggers(level, player, pos) { it.breakCommand }
    }

    private fun onAfterBlockBreak(
        level: Level,
        player: Player,
        pos: BlockPos,
        state: BlockState,
        blockEntity: BlockEntity?,
    ) {
        if (level !is ServerLevel || player !is ServerPlayer || player.isSpectator) {
            return
        }
        runAfterBlockTriggers(level, player, pos) { it.breakCommand }
    }

    private fun onBeforeBlockPlace(event: BlockPlaceBeforeEvent) {
        if (evaluateBeforeBlockTriggers(event.level, event.player, event.pos) { it.placeCommand }) {
            event.cancel()
        }
    }

    private fun onAfterBlockPlace(event: BlockPlaceAfterEvent) {
        runAfterBlockTriggers(event.level, event.player, event.pos) { it.placeCommand }
    }

    private fun evaluateBeforeBlockTriggers(
        level: ServerLevel,
        player: ServerPlayer,
        pos: BlockPos,
        command: (BlockTrigger) -> String,
    ): Boolean {
        for (trigger in blockTriggersAt(level, pos)) {
            val strategy = trigger.cancelStrategy
            if (strategy == BlockCancelStrategy.NEVER) {
                continue
            }
            val raw = command(trigger)
            val hasCommand = raw.isNotBlank()
            val succeeded = if (hasCommand) runCommand(player, raw) else true
            if (strategy.shouldCancel(hasCommand, succeeded)) {
                return true
            }
        }
        return false
    }

    private fun runAfterBlockTriggers(
        level: ServerLevel,
        player: ServerPlayer,
        pos: BlockPos,
        command: (BlockTrigger) -> String,
    ) {
        for (trigger in blockTriggersAt(level, pos)) {
            if (trigger.cancelStrategy == BlockCancelStrategy.NEVER) {
                runCommand(player, command(trigger))
            }
        }
    }

    private fun onUseItemOn(
        stack: ItemStack,
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hand: InteractionHand,
        hitResult: BlockHitResult,
    ): InteractionResult? {
        if (level !is ServerLevel || player !is ServerPlayer || stack.item != Items.DEBUG_STICK) {
            return null
        }
        val triggers = blockTriggersAt(level, pos)
        if (triggers.isEmpty()) {
            return null
        }
        for (trigger in triggers) {
            showProperties(player, trigger)
        }
        return InteractionResult.SUCCESS
    }

    private fun onDebugToggle(enabled: Boolean) {
        val server = server ?: return
        for (level in server.allLevels) {
            for (entity in level.allEntities) {
                when (entity) {
                    is CollisionTrigger -> entity.isDebugMode = enabled
                    is InteractTrigger -> entity.isDebugMode = enabled
                    is BlockTrigger -> entity.isDebugMode = enabled
                }
            }
        }
    }

    private fun isTrigger(entity: Entity): Boolean =
        entity is CollisionTrigger || entity is InteractTrigger || entity is BlockTrigger

    private fun showProperties(player: ServerPlayer, entity: Entity) {
        val entries = when (entity) {
            is CollisionTrigger -> linkedMapOf(
                "type" to "collision_trigger",
                "x1" to entity.x1.toString(),
                "y1" to entity.y1.toString(),
                "z1" to entity.z1.toString(),
                "x2" to entity.x2.toString(),
                "y2" to entity.y2.toString(),
                "z2" to entity.z2.toString(),
                "enter" to entity.enterCommand,
                "leave" to entity.leaveCommand,
            )
            is InteractTrigger -> linkedMapOf(
                "type" to "interact_trigger",
                "runAttack" to entity.attackCommand,
                "runInteract" to entity.interactCommand,
            )
            is BlockTrigger -> linkedMapOf(
                "type" to "block_trigger",
                "pos" to "${entity.blockPosition().x}, ${entity.blockPosition().y}, ${entity.blockPosition().z}",
                "runPlace" to entity.placeCommand,
                "runBreak" to entity.breakCommand,
                "cancel" to entity.cancelStrategy.serializedName,
            )
            else -> return
        }
        player.sendSystemMessage(formatStateDump(entries.toSortedMap()))
    }

    private fun blockTriggersAt(level: ServerLevel, pos: BlockPos): List<BlockTrigger> =
        level.getEntitiesOfClass(BlockTrigger::class.java, AABB(pos).inflate(1.0)) {
            it.blockPosition() == pos
        }

    private fun runCommand(player: ServerPlayer, command: String): Boolean {
        if (command.isEmpty() || player.hasDisconnected()) {
            return false
        }
        return commandExecutor.run(player, CommandCall.DEFAULT_SELECTOR, command)
    }
}
