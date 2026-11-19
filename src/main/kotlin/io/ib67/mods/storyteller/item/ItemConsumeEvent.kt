package io.ib67.mods.storyteller.item

import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack

class ItemConsumeEvent(val player: ServerPlayer, val stack: ItemStack) {
    var cancelled = false
        private set

    fun cancel() {
        cancelled = true
    }
}
