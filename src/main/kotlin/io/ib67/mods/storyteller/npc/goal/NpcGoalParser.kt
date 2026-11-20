package io.ib67.mods.storyteller.npc.goal

import com.google.gson.JsonObject
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.npc.*
import io.ib67.mods.storyteller.npc.skill.ControllerDefinition
import io.ib67.mods.storyteller.npc.skill.SkillControllerParser
import io.ib67.mods.storyteller.util.boolean
import io.ib67.mods.storyteller.util.keysOnly
import io.ib67.mods.storyteller.util.number
import io.ib67.mods.storyteller.util.string
import io.ib67.mods.storyteller.util.text
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.goal.*
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal
import net.minecraft.world.entity.player.Player

private typealias GoalFactory = (Character) -> Goal

/** 同一批 NPC 定义共用脚本与控制器解析器，每项行为各自产生角色工厂。 */
internal class NpcGoalParser(
    scripts: Map<Identifier, ScriptGoalFactory>,
    private val controllers: SkillControllerParser,
    private val compileCondition: (expression: String, location: String) -> GoalCondition,
) {
    /** 保存当前行为声明的参数和来源，供该类型的解析方法读取。 */
    private class Arguments(val json: JsonObject, val model: NpcGeckoModel?, val order: Int, val location: String)

    private val parsers = buildMap<Identifier, Arguments.() -> GoalFactory> {
        for ((id, factory) in scripts) {
            put(id) { scriptGoal(json, order, factory) { controllers.parse(it, model, location) } }
        }
        put(Identifier.parse("minecraft:panic")) { panic(json, location) }
        put(Identifier.parse("minecraft:melee_attack")) { meleeAttack(json, location) }
        put(Identifier.parse("minecraft:random_stroll")) { randomStroll(json, location) }
        put(Identifier.parse("minecraft:look_at_player")) { lookAtPlayer(json) }
        put(Identifier.parse("minecraft:nearest_attackable_target")) { nearestAttackableTarget(json, location) }
        put(Identifier.parse("minecraft:hurt_by_target")) { withoutArgs(json) { HurtByTargetGoal(it) } }
        put(Identifier.parse("minecraft:float")) { withoutArgs(json, ::FloatGoal) }
        put(Identifier.parse("minecraft:random_look_around")) { withoutArgs(json, ::RandomLookAroundGoal) }
        put(Identifier.parse("storyteller:use_skill")) {
            val controller = controllers.parse(json.getAsJsonObject("controller"), model, location)
            UseSkillGoal.Parser(controller, compileCondition, location).parse(json, order)
        }
    }

    fun parse(npc: NpcSpec, order: Int, goal: NpcGoalSpec): GoalFactory {
        val location = "${npc.id}/goals/$order (${goal.type})"
        val parser = requireNotNull(parsers[goal.type]) { "Unknown goal in $location" }
        val gecko = (npc.model as? NpcModelSpec.Gecko)?.model
        return parser(Arguments(goal.args, gecko, order, location))
    }

    private fun speed(args: JsonObject, location: String): Double =
        requireNotNull(args.get("speedModifier")).number().toDouble().also {
            require(it.isFinite() && it > 0) { "Invalid speedModifier in $location" }
        }

    private fun panic(args: JsonObject, location: String): GoalFactory {
        args.keysOnly("speedModifier", "damageTypeTag")
        val speed = speed(args, location)
        val tag = args.get("damageTypeTag")?.let { TagKey.create(Registries.DAMAGE_TYPE, Identifier.parse(it.text())) }
        return { mob -> if (tag == null) PanicGoal(mob, speed) else PanicGoal(mob, speed, tag) }
    }

    private fun meleeAttack(args: JsonObject, location: String): GoalFactory {
        args.keysOnly("speedModifier", "followEvenIfNotSeen")
        val speed = speed(args, location)
        val follow = args.get("followEvenIfNotSeen")?.boolean() ?: false
        return { mob -> MeleeAttackGoal(mob, speed, follow) }
    }

    private fun randomStroll(args: JsonObject, location: String): GoalFactory {
        args.keysOnly("speedModifier", "interval")
        val speed = speed(args, location)
        val interval = args.get("interval")?.number()?.intValueExact() ?: RandomStrollGoal.DEFAULT_INTERVAL
        require(interval > 0)
        return { mob -> RandomStrollGoal(mob, speed, interval) }
    }

    private fun lookAtPlayer(args: JsonObject): GoalFactory {
        args.keysOnly("distance", "probability", "onlyHorizontal")
        val distance = requireNotNull(args.get("distance")).number().toFloat()
        val probability = args.get("probability")?.number()?.toFloat() ?: LookAtPlayerGoal.DEFAULT_PROBABILITY
        val horizontal = args.get("onlyHorizontal")?.boolean() ?: false
        require(distance.isFinite() && distance > 0 && probability in 0f..1f)
        return { mob -> LookAtPlayerGoal(mob, Player::class.java, distance, probability, horizontal) }
    }

    private fun nearestAttackableTarget(args: JsonObject, location: String): GoalFactory {
        args.keysOnly("targetType", "randomInterval", "mustSee", "mustReach")
        val id = Identifier.parse(args.string("targetType"))
        require(BuiltInRegistries.ENTITY_TYPE.containsKey(id)) { "Unknown targetType $id in $location" }
        val type = BuiltInRegistries.ENTITY_TYPE.getValue(id)
        val interval = args.get("randomInterval")?.number()?.intValueExact() ?: 10
        require(interval >= 0)
        val see = args.get("mustSee")?.boolean() ?: true
        val reach = args.get("mustReach")?.boolean() ?: false
        return { mob ->
            if (id.toString() == "minecraft:player") {
                NearestAttackableTargetGoal(mob, Player::class.java, interval, see, reach, null)
            } else {
                NearestAttackableTargetGoal(mob, LivingEntity::class.java, interval, see, reach) { target, _ -> target.type == type }
            }
        }
    }

    private fun withoutArgs(args: JsonObject, factory: GoalFactory): GoalFactory {
        args.keysOnly()
        return factory
    }

    private fun scriptGoal(
        args: JsonObject,
        order: Int,
        factory: ScriptGoalFactory,
        parseController: (JsonObject) -> ControllerDefinition,
    ): GoalFactory {
        val cache = mutableMapOf<JsonObject, ControllerDefinition>()
        return { mob ->
            val context = GoalCreationContext(mob, order) { json ->
                cache[json] ?: parseController(json).also { cache[json.deepCopy()] = it }
            }
            factory.create(mob, args, context)
        }
    }
}
