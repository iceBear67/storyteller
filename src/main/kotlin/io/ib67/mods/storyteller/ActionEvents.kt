package io.ib67.mods.storyteller

import io.ib67.mods.storyteller.dialog.CommandInvocation
import io.ib67.mods.storyteller.dialog.CommandTokenRegistry
import io.ib67.mods.storyteller.dialog.DialogueAction
import io.ib67.mods.storyteller.dialog.runner.ActionRenderer
import io.ib67.mods.storyteller.dialog.runner.CommandExecutor
import io.ib67.mods.storyteller.dialog.session.ActionTickContext
import io.ib67.mods.storyteller.entity.Character
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.ClickEvent
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.component.SwingAnimation

fun renderDialogue(
    context: ActionTickContext,
    actionRenderer: ActionRenderer,
    debugActionRenderer: ActionRenderer,
    commandExecutor: CommandExecutor,
) {
    if (context.ticksSinceAction != 0) {
        return
    }
    val action = context.action
    val player = context.player
    val renderer = if (Storyteller.debugToggle.enabled) debugActionRenderer else actionRenderer
    val component = renderer.render(action) { commands -> commandExecutor.capture(player, commands) }
        ?: return
    val recipients = commandExecutor.findAudience(player, action.audienceSelector.selector)
    if (action is DialogueAction) {
        val clickCommand = action.clickCommand
        if (clickCommand != null) {
            val token = when (clickCommand) {
                is CommandInvocation.Tokenized -> clickCommand.token
                is CommandInvocation.Raw -> throw IllegalStateException("Click command is not tokenized")
            }
            for (recipient in recipients) {
                CommandTokenRegistry.allow(recipient.uuid, token)
                CommandTokenRegistry.resetConsumed(recipient.uuid, token)
            }
            component.style = component.style.withClickEvent(
                ClickEvent.RunCommand("st run_action $token"),
            )
        }
    }
    for (recipient in recipients) {
        recipient.sendSystemMessage(component.copy())
    }
}

fun playCharacterSpeech(context: ActionTickContext) {
    if (context.ticksSinceAction != 0) {
        return
    }
    val action = context.action as? DialogueAction ?: return
    val speaker = action.speaker ?: return
    val player = context.player
    val level = player.level()
    val character = level.getEntitiesOfClass(Character::class.java, player.boundingBox.inflate(32.0))
        .filter { it.effectivePlainName() == speaker }
        .minByOrNull { it.distanceToSqr(player) }
        ?: return
    character.lookAt(player, 10f, 10f)
    character.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT)
    val sound = checkNotNull(BuiltInRegistries.SOUND_EVENT.getValue(character.voiceId)) {
        "Unknown sound event: ${character.voiceId}"
    }
    level.playSound(null, character.x, character.y, character.z, sound, SoundSource.NEUTRAL, 1.0f, 1.0f)
}
