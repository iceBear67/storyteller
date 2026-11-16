package io.ib67.mods.storyteller.item

import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item

class CustomItem(properties: Properties) : Item(properties) {

    companion object {
        val ID: Identifier = Identifier.fromNamespaceAndPath("storyteller", "custom_item")
        const val DEFINITION_KEY = "storyteller:item"
    }
}
