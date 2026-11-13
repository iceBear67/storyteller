package io.ib67.mods.storyteller.entity

import io.ib67.mods.storyteller.dialog.CommandCall
import io.ib67.mods.storyteller.dialog.runner.CommandExecutor
import net.fabricmc.fabric.api.event.Event
import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.phys.EntityHitResult

class CharacterEvents(
    private val commandExecutor: CommandExecutor,
    useEntity: Event<UseEntityCallback>,
    attackEntity: Event<AttackEntityCallback>,
) {

    init {
        useEntity.register(::onUseEntity)
        attackEntity.register(::onAttackEntity)
    }

    private fun onUseEntity(
        player: Player,
        level: Level,
        hand: InteractionHand,
        entity: Entity,
        hitResult: EntityHitResult?,
    ): InteractionResult {
        if (level !is ServerLevel || player !is ServerPlayer) {
            return InteractionResult.PASS
        }
        if (player.isSpectator || !player.isWithinEntityInteractionRange(entity.boundingBox, 3.0)) {
            return InteractionResult.PASS
        }
        if (entity !is Character) {
            return InteractionResult.PASS
        }
        runCommand(player, entity.spec?.interactCommand.orEmpty())
        return InteractionResult.SUCCESS
    }

    private fun onAttackEntity(
        player: Player,
        level: Level,
        hand: InteractionHand,
        entity: Entity,
        hitResult: EntityHitResult?,
    ): InteractionResult {
        if (level !is ServerLevel || player !is ServerPlayer) {
            return InteractionResult.PASS
        }
        if (player.isSpectator || !player.isWithinEntityInteractionRange(entity.boundingBox, 3.0)) {
            return InteractionResult.PASS
        }
        if (entity !is Character) {
            return InteractionResult.PASS
        }
        runCommand(player, entity.spec?.attackCommand.orEmpty())
        return InteractionResult.SUCCESS
    }

    private fun runCommand(player: ServerPlayer, command: String) {
        if (command.isEmpty() || player.hasDisconnected()) {
            return
        }
        commandExecutor.run(player, CommandCall.DEFAULT_SELECTOR, command)
    }
}
