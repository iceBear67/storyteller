package io.ib67.mods.storyteller.dialog.runner

import io.ib67.mods.storyteller.dialog.Action
import io.ib67.mods.storyteller.dialog.DialogueAction
import io.ib67.mods.storyteller.dialog.toComponent
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style

open class SimpleDialogueTextRenderer : ActionRenderer {

    private val speakerColors = mutableMapOf<String, ChatFormatting>()
    private var nextSpeakerColor = 0

    internal fun reset() {
        speakerColors.clear()
        nextSpeakerColor = 0
    }

    override fun render(action: Action, inlineOutput: (List<String>) -> String): MutableComponent? {
        val dialogue = action as? DialogueAction ?: return null
        val result = Component.empty()
        val baseStyle = Style.EMPTY.applyLegacyFormat(
            if (dialogue.speaker == null) ChatFormatting.GRAY else ChatFormatting.WHITE,
        )
        dialogue.speaker?.let { speaker ->
            result.append(speakerLabel(speaker).withStyle(speakerColor(speaker)))
        }
        result.append(dialogue.text.toComponent(baseStyle, inlineOutput))
        return result
    }

    protected open fun speakerLabel(speaker: String): MutableComponent = Component.literal("$speaker: ")

    private fun speakerColor(speaker: String): ChatFormatting =
        speakerColors.getOrPut(speaker) {
            SPEAKER_COLORS[nextSpeakerColor++ % SPEAKER_COLORS.size]
        }

    private companion object {
        val SPEAKER_COLORS = listOf(
            ChatFormatting.AQUA,
            ChatFormatting.GOLD,
            ChatFormatting.GREEN,
            ChatFormatting.LIGHT_PURPLE,
            ChatFormatting.RED,
            ChatFormatting.YELLOW,
            ChatFormatting.BLUE,
        )
    }
}
