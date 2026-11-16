package io.ib67.mods.storyteller.item

import net.minecraft.core.Registry
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey

class ItemInteractionComponents(
    val use: DataComponentType<ItemAction>,
    val useOnBlock: DataComponentType<ItemAction>,
    val useOnEntity: DataComponentType<ItemAction>,
    val attackEntity: DataComponentType<ItemAction>,
    val attackBlock: DataComponentType<ItemAction>,
    val consume: DataComponentType<ItemAction>,
) {

    companion object {

        fun register(): ItemInteractionComponents = ItemInteractionComponents(
            use = register("use"),
            useOnBlock = register("use_on_block"),
            useOnEntity = register("use_on_entity"),
            attackEntity = register("attack_entity"),
            attackBlock = register("attack_block"),
            consume = register("consume"),
        )

        private fun register(id: String): DataComponentType<ItemAction> {
            val key = ResourceKey.create(
                Registries.DATA_COMPONENT_TYPE,
                Identifier.fromNamespaceAndPath("storyteller", id),
            )
            return Registry.register(
                BuiltInRegistries.DATA_COMPONENT_TYPE,
                key,
                DataComponentType.builder<ItemAction>()
                    .persistent(ItemAction.CODEC)
                    .build(),
            )
        }
    }
}
