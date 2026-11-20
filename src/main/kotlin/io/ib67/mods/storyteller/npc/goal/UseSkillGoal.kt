package io.ib67.mods.storyteller.npc.goal

import com.google.gson.JsonObject
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.npc.*
import io.ib67.mods.storyteller.npc.skill.ControllerDefinition
import io.ib67.mods.storyteller.npc.skill.SkillController
import io.ib67.mods.storyteller.npc.skill.SkillPlayback
import io.ib67.mods.storyteller.util.keysOnly
import io.ib67.mods.storyteller.util.string
import io.ib67.mods.storyteller.util.text
import java.util.EnumSet
import net.minecraft.world.entity.ai.goal.Goal

internal class UseSkillGoal private constructor(
    private val entity: Character,
    private val query: GoalQueries,
    private val controller: SkillController,
    private val definition: Definition,
) : Goal() {
    /** 编译状态配置时保存的目标状态与条件，行为运行期间按声明顺序检查。 */
    private data class Transition(val to: String, val condition: GoalCondition)

    /** 随行为定义保存一个状态的技能及可用转换，每次进入该状态时读取。 */
    private data class State(val skill: String, val transitions: List<Transition>)

    /** 工厂编译配置时创建的状态机定义，由该工厂为各个角色创建的行为实例共享。 */
    private data class Definition(val entry: String, val condition: GoalCondition?, val states: Map<String, State>, val flags: EnumSet<Flag>)
    private var state = definition.states.getValue(definition.entry)
    private var playback: SkillPlayback? = null
    private var done = false
    private var lastEntry = Long.MIN_VALUE

    init { setFlags(definition.flags) }

    override fun canUse(): Boolean =
        !entity.isRemoved && controller.canPlay(definition.states.getValue(definition.entry).skill) &&
            definition.condition?.test(entity, query, controller, null) != false

    override fun canContinueToUse() = !done
    override fun requiresUpdateEveryTick() = true

    override fun start() {
        state = definition.states.getValue(definition.entry)
        controller.enabled = true
        playback = controller.play(state.skill)
        lastEntry = entity.level().gameTime
        done = playback == null
    }

    override fun tick() {
        controller.advance()
        if (playback?.wasInterrupted() == true) done = true
        if (done || entity.isRemoved || lastEntry == entity.level().gameTime) return
        for (transition in state.transitions) {
            if (!transition.condition.test(entity, query, controller, playback)) continue
            val next = definition.states.getValue(transition.to)
            val nextPlayback = controller.replace(next.skill) ?: continue
            state = next
            playback = nextPlayback
            lastEntry = entity.level().gameTime
            return
        }
        done = playback?.isPlaying() != true
    }

    override fun stop() {
        controller.enabled = false
        controller.stop()
        playback = null
        done = true
    }

    /** 使用当前控制器的技能和脚本条件生成行为工厂。 */
    internal class Parser(
        private val controller: ControllerDefinition,
        private val compileCondition: (expression: String, location: String) -> GoalCondition,
        private val location: String,
    ) {
        fun parse(args: JsonObject, order: Int): (Character) -> Goal {
            args.keysOnly("flags", "entry", "states", "when", "controller")
            val entry = args.string("entry")
            val flags = EnumSet.noneOf(Flag::class.java)
            args.getAsJsonArray("flags")?.forEach { flags.add(Flag.valueOf(it.text())) }
            val states = args.getAsJsonObject("states").entrySet().associate { (name, element) ->
                name to parseState(element.asJsonObject, "$location/$name")
            }
            require(entry in states && states.values.all { state -> state.transitions.all { it.to in states } }) {
                "Unknown state in $location"
            }
            val definition = Definition(entry, args.get("when")?.let { compileCondition(it.text(), "$location/when") }, states, flags)
            return { entity ->
                val query = GoalQueries(entity)
                UseSkillGoal(entity, query, SkillController(entity, query, controller, order, 0), definition)
            }
        }

        private fun parseState(json: JsonObject, path: String): State {
            json.keysOnly("play", "transitions")
            val skill = json.string("play")
            require(skill in controller.skills) { "Unknown action $skill in $path" }
            val transitions = json.getAsJsonArray("transitions")?.mapIndexed { index, item ->
                parseTransition(item.asJsonObject, "$path/transitions/$index")
            }.orEmpty()
            return State(skill, transitions)
        }

        private fun parseTransition(json: JsonObject, path: String): Transition {
            json.keysOnly("to", "when")
            return Transition(json.string("to"), compileCondition(json.string("when"), path))
        }
    }
}
