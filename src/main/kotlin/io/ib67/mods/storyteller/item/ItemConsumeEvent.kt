package io.ib67.mods.storyteller.item

import net.fabricmc.fabric.api.event.Event
import net.fabricmc.fabric.api.event.EventFactory
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack

fun interface ItemConsumeCallback {
    fun onConsume(player: ServerPlayer, stack: ItemStack): Boolean
}

class ItemConsumeEvent {

    companion object {

        val EVENT: Event<ItemConsumeCallback> = EventFactory.createArrayBacked(
            ItemConsumeCallback::class.java,
        ) { listeners ->
            ItemConsumeCallback { player, stack ->
                var cancel = false
                for (listener in listeners) {
                    if (listener.onConsume(player, stack)) {
                        cancel = true
                    }
                }
                cancel
            }
        }
    }
}
