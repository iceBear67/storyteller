package io.ib67.mods.storyteller.mixin

import io.ib67.mods.storyteller.item.ItemConsumeEvent
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.LivingEntity
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo

@Suppress("CAST_NEVER_SUCCEEDS")
@Mixin(LivingEntity::class)
abstract class LivingEntityCompleteUsingItemMixin {

    @Inject(method = ["completeUsingItem"], at = [At("HEAD")], cancellable = true)
    private fun storytellerCompleteUsingItem(callback: CallbackInfo) {
        val entity = this as Any as LivingEntity
        if (entity !is ServerPlayer) return
        if (entity.isSpectator || entity.hasDisconnected()) return
        if (!entity.isUsingItem) return
        val stack = entity.useItem
        if (stack.isEmpty) return
        if (stack != entity.getItemInHand(entity.usedItemHand)) return
        if (ItemConsumeEvent.EVENT.invoker().onConsume(entity, stack)) {
            entity.stopUsingItem()
            callback.cancel()
        }
    }
}
