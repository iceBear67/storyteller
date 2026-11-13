package io.ib67.mods.storyteller.dialog.runner

import io.ib67.mods.storyteller.npc.NpcRegistry
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

class NpcDialogueTextRenderer(
    private val npcs: NpcRegistry,
) : SimpleDialogueTextRenderer() {

    override fun speakerLabel(speaker: String): MutableComponent {
        val name = npcs.styledName(speaker) ?: return super.speakerLabel(speaker)
        return Component.empty().append(name.copy()).append(Component.literal(": "))
    }
}
