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
import io.ib67.mods.storyteller.util.keysOnly
import io.ib67.mods.storyteller.util.number
import io.ib67.mods.storyteller.util.string
import net.minecraft.core.HolderLookup
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.resources.RegistryOps
import net.minecraft.world.item.ItemStack

/** 使用同一批脚本和资源，为本次重载及后续手动注册的 NPC 创建模板。 */
internal class NpcParser(
    private val items: CustomItemRegistry,
    private val registryAccess: HolderLookup.Provider,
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

    fun parse(spec: NpcSpec): NpcTemplate {
        val templateGoals = spec.goals.mapIndexed { order, goal -> goals.parse(spec, order, goal) }
        return NpcTemplate(spec, templateGoals, spec.inventory?.let { parseInventory(spec.id, it) })
    }

    private fun parseInventory(id: Identifier, entries: List<JsonObject>): Map<Int, ItemStack> {
        val slots = mutableMapOf<Int, ItemStack>()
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
        return slots
    }

    private fun parseStack(json: JsonObject, npc: Identifier, slot: Int): ItemStack {
        val item = Identifier.parse(json.string("id"))
        require(BuiltInRegistries.ITEM.containsKey(item) && item.toString() != "minecraft:air") {
            "Invalid inventory item $item in $npc, slot $slot"
        }
        require((json.get("count")?.number()?.intValueExact() ?: 1) > 0) { "Invalid item count in $npc, slot $slot" }
        val ops = RegistryOps.create(JsonOps.INSTANCE, registryAccess)
        val stack = ItemStack.CODEC.parse(ops, json).getOrThrow()
        return ItemStack.validateStrict(stack).getOrThrow()
    }

    private fun parseCustomItem(entry: JsonObject, npc: Identifier): ItemStack {
        val id = Identifier.parse(entry.string("customItem"))
        val item = requireNotNull(items.get(id)) { "Unknown custom item $id in $npc" }
        val count = entry.get("count")?.number()?.intValueExact() ?: 1
        require(count > 0)
        return item.createStack(count, RegistryOps.create(JsonOps.INSTANCE, registryAccess))
    }
}
