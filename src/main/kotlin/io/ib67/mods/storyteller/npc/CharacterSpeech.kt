package io.ib67.mods.storyteller.npc

import io.ib67.mods.storyteller.dialog.DialogueAction
import io.ib67.mods.storyteller.dialog.session.ActionTickContext
import io.ib67.mods.storyteller.dialog.session.ActionTickEvent
import io.ib67.mods.storyteller.dialog.session.ActionTickListener
import io.ib67.mods.storyteller.entity.Character
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.component.SwingAnimation

class CharacterSpeech(
    actionTick: ActionTickEvent,
) : ActionTickListener {

    init {
        actionTick.register(this)
    }

    override fun onActionTick(context: ActionTickContext) {
        if (context.ticksSinceAction != 0) {
            return
        }
        val action = context.action as? DialogueAction ?: return
        val speaker = action.speaker ?: return
        val player = context.player
        val level = player.level()
        val character = level.getEntitiesOfClass(Character::class.java, player.boundingBox.inflate(SPEECH_RADIUS))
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

    private companion object {
        const val SPEECH_RADIUS = 32.0
    }
}
