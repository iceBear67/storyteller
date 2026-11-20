package io.ib67.mods.storyteller.npc

import io.ib67.mods.storyteller.entity.Character
import net.minecraft.world.entity.ai.goal.Goal
import net.minecraft.world.item.ItemStack

/** 保存一次重载解析出的 NPC 配置、行为工厂与物品栏原型。注册表在重载或手动注册时创建它，同一配置的角色共用实例。 */
internal class NpcTemplate(
    val spec: NpcSpec,
    val goals: List<(Character) -> Goal>,
    val inventory: Map<Int, ItemStack>? = null,
) {

    init {
        require(goals.size == spec.goals.size)
    }
}
