package io.ib67.mods.storyteller.item

import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import net.minecraft.SharedConstants
import net.minecraft.core.component.DataComponentMap
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.Items
import net.minecraft.world.item.Rarity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class CustomItemSpecTest {

    private val paper = BuiltInRegistries.ITEM.wrapAsHolder(Items.PAPER)

    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
            bindPaper()
            bindIronSword()
        }

        private fun bindPaper() {
            val components = DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 64)
                .set(DataComponents.ITEM_NAME, Component.literal("Paper"))
                .set(DataComponents.ITEM_MODEL, Identifier.parse("minecraft:paper"))
                .build()
            BuiltInRegistries.ITEM.get(Identifier.parse("minecraft:paper")).orElseThrow().bindComponents(components)
        }

        private fun bindIronSword() {
            val components = DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 1)
                .set(DataComponents.MAX_DAMAGE, 250)
                .set(DataComponents.DAMAGE, 0)
                .set(DataComponents.ITEM_NAME, Component.literal("Iron Sword"))
                .set(DataComponents.ITEM_MODEL, Identifier.parse("minecraft:iron_sword"))
                .build()
            BuiltInRegistries.ITEM.get(Identifier.parse("minecraft:iron_sword")).orElseThrow()
                .bindComponents(components)
        }
    }

    @Test
    fun `stack inherits base components and applies overrides`() {
        val spec = spec(
            base = "minecraft:iron_sword",
            model = "test:staff",
            components = """{"minecraft:item_name":{"text":"Elder Staff"},"minecraft:rarity":"epic"}""",
        )

        val stack = spec.createStack(paper, 1, JsonOps.INSTANCE)

        assertEquals(Items.PAPER, stack.item)
        assertEquals(1, stack.maxStackSize)
        assertTrue(stack.has(DataComponents.MAX_DAMAGE))
        assertEquals(Rarity.EPIC, stack.get(DataComponents.RARITY))
        assertEquals("Elder Staff", stack.hoverName.string)
        assertEquals(Identifier.parse("test:staff"), stack.get(DataComponents.ITEM_MODEL))
    }

    @Test
    fun `removal keys drop inherited components`() {
        val spec = spec(
            base = "minecraft:iron_sword",
            model = "test:plain",
            components = """{"!minecraft:max_damage":{},"minecraft:max_stack_size":3}""",
        )

        val stack = spec.createStack(paper, 1, JsonOps.INSTANCE)

        assertFalse(stack.has(DataComponents.MAX_DAMAGE))
        assertEquals(3, stack.maxStackSize)
        assertEquals(Identifier.parse("test:plain"), stack.get(DataComponents.ITEM_MODEL))
    }

    @Test
    fun `custom data carries definition id and keeps author data`() {
        val spec = spec(
            base = "minecraft:paper",
            model = "test:marker",
            components = """{"minecraft:custom_data":{"quest":"elder"}}""",
        )

        val stack = spec.createStack(paper, 1, JsonOps.INSTANCE)
        val tag = stack.get(DataComponents.CUSTOM_DATA)!!.copyTag()

        assertEquals("test:item", tag.getString(CustomItem.DEFINITION_KEY).orElse(null))
        assertEquals("elder", tag.getString("quest").orElse(null))
    }

    @Test
    fun `damageable and stackable definition is rejected`() {
        val spec = spec(
            base = "minecraft:paper",
            model = "test:bad",
            components = """{"minecraft:max_damage":100}""",
        )

        val error = assertThrows(IllegalArgumentException::class.java) {
            spec.createStack(paper, 1, JsonOps.INSTANCE)
        }

        assertTrue(error.message!!.contains("test:item"))
    }

    @Test
    fun `invalid component value is rejected`() {
        val spec = spec(
            base = "minecraft:paper",
            model = "test:bad",
            components = """{"minecraft:max_stack_size":"nope"}""",
        )

        assertThrows(IllegalArgumentException::class.java) {
            spec.createStack(paper, 1, JsonOps.INSTANCE)
        }
    }

    private fun spec(base: String, model: String, components: String): CustomItemSpec =
        CustomItemSpec(
            id = Identifier.parse("test:item"),
            base = Identifier.parse(base),
            model = Identifier.parse(model),
            components = JsonParser.parseString(components).asJsonObject,
        )
}
