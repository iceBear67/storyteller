package io.ib67.mods.storyteller.entity

import io.ib67.mods.storyteller.dialog.CommandCall
import io.ib67.mods.storyteller.dialog.runner.CommandExecutor
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.listenFabric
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
    events: EventBus,
) {

    init {
        events.listenFabric(UseEntityCallback(::onUseEntity))
        events.listenFabric(AttackEntityCallback(::onAttackEntity))
    }

    private fun onUseEntity(
        player: Player,
        level: Level,
        hand: InteractionHand,
        entity: Entity,
        hitResult: EntityHitResult?,
    ): InteractionResult = handleCharacterInteraction(player, level, entity) { it.spec?.interactCommand.orEmpty() }

    private fun onAttackEntity(
        player: Player,
        level: Level,
        hand: InteractionHand,
        entity: Entity,
        hitResult: EntityHitResult?,
    ): InteractionResult {
        val result = handleCharacterInteraction(player, level, entity) { it.spec?.attackCommand.orEmpty() }
        return if (entity is Character && entity.spec?.damageable == true) InteractionResult.PASS else result
    }

    private fun handleCharacterInteraction(
        player: Player,
        level: Level,
        entity: Entity,
        command: (Character) -> String,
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
        runCommand(player, command(entity))
        return InteractionResult.SUCCESS
    }

    private fun runCommand(player: ServerPlayer, command: String) {
        if (command.isEmpty() || player.hasDisconnected()) {
            return
        }
        commandExecutor.run(player, CommandCall.DEFAULT_SELECTOR, command)
    }
}
