package io.ib67.mods.storyteller.npc.goal

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.npc.skill.ControllerDefinition
import io.ib67.mods.storyteller.npc.skill.SkillController
import java.util.EnumSet
import net.minecraft.world.entity.ai.goal.Goal
import org.graalvm.polyglot.Value

class GoalQueries internal constructor(private val entity: Character) {
    fun targetWithin(distance: Double): Boolean {
        require(distance >= 0 && distance.isFinite())
        val target = entity.target ?: return false
        return target.isAlive && entity.distanceToSqr(target) <= distance * distance
    }
}

class GoalContext internal constructor(
    private val entity: Character,
    private val order: Int,
    private val parse: (JsonObject) -> ControllerDefinition,
) {
    @JvmField val query = GoalQueries(entity)
    internal val controllers = linkedMapOf<String, SkillController>()
    internal var initialized = false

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
}

internal class ScriptGoal(
    private val entity: Character,
    args: JsonObject,
    private val context: GoalContext,
    factory: Value,
) : Goal() {
    private val hooks = factory.execute(entity, args.deepCopy(), context)
    private val everyTick: Boolean
    private val interruptible: Boolean

    init {
        context.initialized = true
        require(hooks.canInvokeMember("canUse")) { "Script goal requires canUse()" }
        for (method in listOf("start", "stop", "tick", "canContinueToUse")) {
            require(!hooks.hasMember(method) || hooks.canInvokeMember(method)) { "Expected function $method" }
        }
        hooks.getMember("flags")?.let { flags ->
            require(flags.hasArrayElements())
            val controls = EnumSet.noneOf(Flag::class.java)
            for (i in 0 until flags.arraySize) controls.add(Flag.valueOf(flags.getArrayElement(i).asString()))
            setFlags(controls)
        }
        everyTick = context.controllers.isNotEmpty() || hooks.getMember("requiresUpdateEveryTick")?.asBoolean() == true
        interruptible = hooks.getMember("interruptible")?.asBoolean() ?: true
    }

    override fun requiresUpdateEveryTick() = everyTick
    override fun isInterruptable() = interruptible
    override fun canUse() = !entity.isRemoved && hooks.invokeMember("canUse").asBoolean()
    override fun canContinueToUse() = if (hooks.hasMember("canContinueToUse")) {
        hooks.invokeMember("canContinueToUse").asBoolean()
    } else super.canContinueToUse()

    override fun start() {
        context.controllers.values.forEach { it.enabled = true }
        if (hooks.hasMember("start")) hooks.invokeMember("start")
    }

    override fun tick() {
        context.controllers.values.forEach { it.advance() }
        if (!entity.isRemoved && hooks.hasMember("tick")) hooks.invokeMember("tick")
    }

    override fun stop() {
        try {
            if (hooks.hasMember("stop")) hooks.invokeMember("stop")
        } finally {
            context.controllers.values.forEach {
                it.enabled = false
                it.stop()
            }
        }
    }
}
