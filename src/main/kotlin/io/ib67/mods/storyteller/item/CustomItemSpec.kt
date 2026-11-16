package io.ib67.mods.storyteller.item

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.mojang.serialization.DynamicOps
import net.minecraft.core.component.DataComponentPatch
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData

data class CustomItemSpec(
    val id: Identifier,
    val base: Identifier,
    val model: Identifier,
    val components: JsonObject,
) {

    fun createStack(count: Int, ops: DynamicOps<JsonElement>): ItemStack {
        val baseItem = BuiltInRegistries.ITEM.get(base)
            .orElseThrow { IllegalArgumentException("Unknown base item for item $id: $base") }
        val definitionPatch = DataComponentPatch.CODEC.parse(ops, components)
            .getOrThrow { message -> IllegalArgumentException("Invalid components for item $id: $message") }
        val stack = ItemStack(baseItem, count, definitionPatch)
        val marker = (stack.get(DataComponents.CUSTOM_DATA) ?: CustomData.EMPTY)
            .update { tag -> tag.putString(DEFINITION_KEY, id.toString()) }
        stack.set(DataComponents.CUSTOM_DATA, marker)
        stack.set(DataComponents.ITEM_MODEL, model)
        return ItemStack.validateStrict(stack).getOrThrow { message ->
            IllegalArgumentException("Invalid item definition $id: $message")
        }
    }

    companion object {
        const val DEFINITION_KEY = "storyteller:item"
    }
}
