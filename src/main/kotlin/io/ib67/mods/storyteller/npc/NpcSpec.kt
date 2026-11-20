package io.ib67.mods.storyteller.npc

import net.minecraft.resources.Identifier
import com.google.gson.JsonObject
import net.minecraft.core.Holder
import net.minecraft.world.entity.ai.attributes.Attribute

/** 保存一个 NPC 的完整配置。注册表在解析继承关系后创建它，也可以接收手动注册的实例，供同一标识符的角色共用。 */
data class NpcSpec(
    val id: Identifier,
    val name: NpcName?,
    val visible: Boolean,
    val model: NpcModelSpec?,
    val voiceId: Identifier,
    val attackCommand: String,
    val interactCommand: String,
    val damageable: Boolean = false,
    val attributes: Map<Holder<Attribute>, Double> = emptyMap(),
    val inventory: List<JsonObject>? = null,
    val goals: List<NpcGoalSpec> = emptyList(),
) {

    companion object {
        val DEFAULT_VOICE: Identifier = Identifier.parse("minecraft:entity.villager.ambient")
    }
}

/** 保存 NPC 的外观来源，原版实体类型与 GeckoLib 模型互斥。 */
sealed interface NpcModelSpec {
    data class Vanilla(val entityType: Identifier) : NpcModelSpec
    data class Gecko(val model: NpcGeckoModel) : NpcModelSpec
}

/** 随 NPC 配置保存 GeckoLib 资源标识符，供服务端解析技能时间轴、客户端加载模型和纹理。 */
data class NpcGeckoModel(val geometry: Identifier, val texture: Identifier, val animations: Identifier)

/** 随 NPC 配置保存一项行为声明。注册表使用其参数绑定工厂，角色应用配置时按优先级安装行为。 */
data class NpcGoalSpec(val type: Identifier, val priority: Int, val target: Boolean, val args: JsonObject)
