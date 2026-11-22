package io.ib67.mods.storyteller.entity

import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState

/**
 * Published synchronously before a server player places a block via `BlockItem.place`.
 * Listeners may call [cancel] to prevent block placement and item consumption.
 */
class BlockPlaceBeforeEvent(
    val level: ServerLevel,
    val player: ServerPlayer,
    val pos: BlockPos,
    val state: BlockState,
    val stack: ItemStack,
) {
    var cancelled = false
        private set

    fun cancel() {
        cancelled = true
    }
}

/**
 * Published synchronously after a server player completes placing a block via `BlockItem.place`.
 */
class BlockPlaceAfterEvent(
    val level: ServerLevel,
    val player: ServerPlayer,
    val pos: BlockPos,
    val state: BlockState,
    val stack: ItemStack,
)
