package io.ib67.mods.storyteller.npc.goal

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.npc.skill.ControllerDefinition
import io.ib67.mods.storyteller.npc.skill.SkillController
import java.util.EnumSet
import net.minecraft.world.entity.ai.goal.Goal
import org.graalvm.polyglot.Value

class GoalCreationContext internal constructor(
    private val entity: Character,
    private val order: Int,
    private val parse: (JsonObject) -> ControllerDefinition,
) {
    @JvmField val query = GoalQueries(entity)
    internal val controllers = linkedMapOf<String, SkillController>()
    private var initialized = false

    fun createSkillController(definition: Value): SkillController {
        val json = if (definition.isHostObject) definition.asHostObject<JsonObject>() else {
            val stringify = definition.context.eval("js", "JSON.stringify")
            JsonParser.parseString(stringify.execute(definition).asString()).asJsonObject
        }
        return create(parse(json))
    }

    internal fun create(definition: ControllerDefinition): SkillController {
        check(!initialized) { "Create controllers in the goal factory" }
        require(definition.name !in controllers) { "Duplicate controller ${definition.name}" }
        val controller = SkillController(entity, query, definition, order, controllers.size)
        controllers[definition.name] = controller
        return controller
    }

    internal fun markInitialized() {
        initialized = true
    }
}

/** 读取并执行 JavaScript 行为工厂，把返回对象转换成 [ParameterizedGoal]。实例由脚本配置注册时创建，每个行为条目共用一个。 */
internal class ScriptGoalFactory private constructor(private val factory: Value) {

    fun create(entity: Character, args: JsonObject, context: GoalCreationContext): ParameterizedGoal {
        val hooks = factory.execute(entity, args.deepCopy(), context)
        context.markInitialized()
        require(hooks.canInvokeMember("canUse")) { "Script goal requires canUse()" }
        for (method in listOf("start", "stop", "tick", "canContinueToUse")) {
            require(!hooks.hasMember(method) || hooks.canInvokeMember(method)) { "Expected function $method" }
        }
        val flags = EnumSet.noneOf(Goal.Flag::class.java)
        hooks.getMember("flags")?.let { values ->
            require(values.hasArrayElements())
            for (i in 0 until values.arraySize) flags.add(Goal.Flag.valueOf(values.getArrayElement(i).asString()))
        }
        val everyTick = context.controllers.isNotEmpty() ||
            hooks.getMember("requiresUpdateEveryTick")?.asBoolean() == true
        val interruptible = hooks.getMember("interruptible")?.asBoolean() ?: true
        val startAction: (() -> Unit)? = if (hooks.hasMember("start")) {
            { hooks.invokeMember("start") }
        } else {
            null
        }
        val tickAction: (() -> Unit)? = if (hooks.hasMember("tick")) {
            { hooks.invokeMember("tick") }
        } else {
            null
        }
        val stopAction: (() -> Unit)? = if (hooks.hasMember("stop")) {
            { hooks.invokeMember("stop") }
        } else {
            null
        }
        val canContinue: (() -> Boolean)? = if (hooks.hasMember("canContinueToUse")) {
            { hooks.invokeMember("canContinueToUse").asBoolean() }
        } else {
            null
        }
        return ParameterizedGoal(
            entity = entity,
            controllers = context.controllers.values,
            flags = flags,
            everyTick = everyTick,
            interruptible = interruptible,
            canUseAction = { hooks.invokeMember("canUse").asBoolean() },
            startAction = startAction,
            tickAction = tickAction,
            stopAction = stopAction,
            canContinue = canContinue,
        )
    }

    companion object {
        fun fromScript(value: Value): ScriptGoalFactory {
            require(value.canExecute()) { "Expected a goal factory" }
            return ScriptGoalFactory(value)
        }
    }
}
