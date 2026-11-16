package io.ib67.mods.storyteller.item

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder

data class ItemAction(
    val commands: String,
    val cancel: Boolean = false,
) {

    companion object {
        val CODEC: Codec<ItemAction> = RecordCodecBuilder.create { instance ->
            instance.group(
                Codec.STRING.fieldOf("commands").forGetter(ItemAction::commands),
                Codec.BOOL.optionalFieldOf("cancel", false).forGetter(ItemAction::cancel),
            ).apply(instance, ::ItemAction)
        }
    }
}
