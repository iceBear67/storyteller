package io.ib67.mods.storyteller.npc

import net.minecraft.resources.Identifier

data class NpcSpec(
    val id: Identifier,
    val name: NpcName?,
    val visible: Boolean,
    val modelId: Identifier?,
    val voiceId: Identifier,
    val attackCommand: String,
    val interactCommand: String,
) {

    companion object {
        val DEFAULT_VOICE: Identifier = Identifier.parse("minecraft:entity.villager.ambient")
    }
}
