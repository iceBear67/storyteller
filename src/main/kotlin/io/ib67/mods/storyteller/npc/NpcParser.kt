package io.ib67.mods.storyteller.npc

import com.google.gson.JsonObject
import com.mojang.serialization.JsonOps
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.item.CustomItemRegistry
import io.ib67.mods.storyteller.npc.goal.NpcGoalParser
import io.ib67.mods.storyteller.npc.skill.SkillControllerParser
import io.ib67.mods.storyteller.npc.skill.SkillResources
import io.ib67.mods.storyteller.script.ScriptFunctionRunner
import io.ib67.mods.storyteller.settings.StorytellerConfig
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.resources.RegistryOps
import net.minecraft.world.item.ItemStack

/** 使用同一批脚本和资源，为本次重载及后续手动注册的 NPC 创建定义。 */
internal class NpcParser(
    private val items: CustomItemRegistry,
    config: StorytellerConfig,
    resources: SkillResources,
    runner: ScriptFunctionRunner,
) {
    private val compileCondition = runner::compileGoalCondition
    private val goals = NpcGoalParser(
        config.goals,
        SkillControllerParser(resources, config.skills, compileCondition),
        compileCondition,
    )

    fun parse(spec: NpcSpec): NpcDefinition {
        val factories = spec.goals.mapIndexed { order, goal -> goals.parse(spec, order, goal) }
        return NpcDefinition(spec, factories, spec.inventory?.let { parseInventory(spec.id, it) })
    }

    private fun parseInventory(id: Identifier, entries: List<JsonObject>): (Character) -> Map<Int, ItemStack> {
        val slots = mutableMapOf<Int, (Character) -> ItemStack>()
        for (entry in entries) {
            entry.keysOnly("slot", "stack", "customItem", "count")
            val slot = requireNotNull(entry.get("slot")).number().intValueExact()
            require(slot in 0 until Character.INVENTORY_SIZE && slot !in slots) { "Invalid or duplicate slot $slot in $id" }
            require(entry.has("stack") != entry.has("customItem"))
            slots[slot] = if (entry.has("stack")) {
                require(!entry.has("count"))
                parseStack(entry.getAsJsonObject("stack"), id, slot)
            } else {
                parseCustomItem(entry, id)
            }
        }
        return { entity -> slots.mapValues { it.value(entity) } }
    }

    private fun parseStack(json: JsonObject, npc: Identifier, slot: Int): (Character) -> ItemStack {
        val item = Identifier.parse(json.string("id"))
        require(BuiltInRegistries.ITEM.containsKey(item) && item.toString() != "minecraft:air") {
            "Invalid inventory item $item in $npc, slot $slot"
        }
        require((json.get("count")?.number()?.intValueExact() ?: 1) > 0) { "Invalid item count in $npc, slot $slot" }
        return { entity ->
            val ops = RegistryOps.create(JsonOps.INSTANCE, entity.registryAccess())
            val stack = ItemStack.CODEC.parse(ops, json).getOrThrow()
            ItemStack.validateStrict(stack).getOrThrow()
        }
    }

    private fun parseCustomItem(entry: JsonObject, npc: Identifier): (Character) -> ItemStack {
        val id = Identifier.parse(entry.string("customItem"))
        val item = requireNotNull(items.get(id)) { "Unknown custom item $id in $npc" }
        val count = entry.get("count")?.number()?.intValueExact() ?: 1
        require(count > 0)
        return { entity -> item.createStack(count, RegistryOps.create(JsonOps.INSTANCE, entity.registryAccess())) }
    }
}
