package io.ib67.mods.storyteller.mixin

import com.llamalad7.mixinextras.injector.wrapoperation.Operation
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.ib67.mods.storyteller.Storyteller
import io.ib67.mods.storyteller.entity.BlockPlaceAfterEvent
import io.ib67.mods.storyteller.entity.BlockPlaceBeforeEvent
import io.ib67.mods.storyteller.event.publish
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.block.state.BlockState
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable

@Mixin(BlockItem::class)
abstract class BlockItemPlaceMixin {

    @WrapOperation(
        method = ["place"],
        at = [
            At(
                value = "INVOKE",
                target = "Lnet/minecraft/world/item/BlockItem;placeBlock(Lnet/minecraft/world/item/context/BlockPlaceContext;Lnet/minecraft/world/level/block/state/BlockState;)Z",
            ),
        ],
    )
    private fun storytellerBeforeBlockPlace(
        instance: BlockItem,
        context: BlockPlaceContext,
        state: BlockState,
        original: Operation<Boolean>,
    ): Boolean {
        val level = context.level as? ServerLevel ?: return original.call(instance, context, state)
        val player = context.player as? ServerPlayer ?: return original.call(instance, context, state)
        if (player.isSpectator || player.hasDisconnected()) {
            return original.call(instance, context, state)
        }
        val pos = context.clickedPos
        val event = BlockPlaceBeforeEvent(level, player, pos, state, context.itemInHand)
        Storyteller.events.publish(event)
        if (event.cancelled) {
            player.connection.send(ClientboundBlockUpdatePacket(level, pos))
            player.inventoryMenu.sendAllDataToRemote()
            return false
        }
        return original.call(instance, context, state)
    }

    @Inject(
        method = ["place"],
        at = [
            At(
                value = "INVOKE",
                target = "Lnet/minecraft/world/item/ItemStack;consume(ILnet/minecraft/world/entity/LivingEntity;)V",
                shift = At.Shift.AFTER,
            ),
        ],
    )
    private fun storytellerAfterBlockPlace(
        placeContext: BlockPlaceContext,
        cir: CallbackInfoReturnable<InteractionResult>,
        @Local pos: BlockPos,
    ) {
        val level = placeContext.level as? ServerLevel ?: return
        val player = placeContext.player as? ServerPlayer ?: return
        if (player.isSpectator || player.hasDisconnected()) {
            return
        }
        val placedState = level.getBlockState(pos)
        Storyteller.events.publish(BlockPlaceAfterEvent(level, player, pos, placedState, placeContext.itemInHand))
    }
}
