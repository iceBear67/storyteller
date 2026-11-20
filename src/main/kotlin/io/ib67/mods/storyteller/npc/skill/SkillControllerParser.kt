package io.ib67.mods.storyteller.npc.skill

import com.google.gson.JsonObject
import io.ib67.mods.storyteller.npc.*
import io.ib67.mods.storyteller.npc.goal.GoalCondition
import io.ib67.mods.storyteller.util.keysOnly
import io.ib67.mods.storyteller.util.number
import io.ib67.mods.storyteller.util.string
import io.ib67.mods.storyteller.util.text
import net.minecraft.resources.Identifier

/** 同一次重载中的控制器共享技能条件，以及按动画资源和技能保存的时间轴。 */
internal class SkillControllerParser(
    private val resources: SkillResources,
    scriptSkills: Map<Identifier, SkillDefinition>,
    private val compileCondition: (expression: String, location: String) -> GoalCondition,
) {
    private val skills = resources.definitions + scriptSkills
    private val conditions = skills.mapValues { (id, skill) ->
        skill.condition?.let { compileCondition(it, "skill $id/when") }
    }
    private val timelines = mutableMapOf<Pair<Identifier, Identifier>, SkillTimeline>()

    init {
        require(skills.size == resources.definitions.size + scriptSkills.size) { "Duplicate skill in script and data pack" }
    }

    fun parse(json: JsonObject, model: NpcGeckoModel?, location: String): ControllerDefinition {
        json.keysOnly("name", "skills")
        requireNotNull(model) { "A GeckoLib model is required by $location" }
        val name = json.string("name")
        require(name.isNotBlank())
        val choices = json.getAsJsonObject("skills").entrySet().associate { (alias, entry) ->
            alias to parseChoice(entry.asJsonObject, model, location, name, alias)
        }
        return ControllerDefinition(name, choices)
    }

    private fun parseChoice(
        choice: JsonObject, model: NpcGeckoModel, location: String, controller: String, alias: String,
    ): SkillChoice {
        choice.keysOnly("id", "cooldownTicks", "when")
        val id = Identifier.parse(choice.string("id"))
        val skill = requireNotNull(skills[id]) { "Unknown skill $id in $location" }
        val cooldown = choice.get("cooldownTicks")?.number()?.longValueExact() ?: 0L
        require(cooldown >= 0)
        val timeline = timelines.getOrPut(model.animations to id) { resources.bind(id, skill, model) }
        val condition = choice.get("when")?.let { compileCondition(it.text(), "$location/$controller/$alias/when") }
        return SkillChoice(timeline, cooldown, listOfNotNull(conditions[id], condition))
    }
}
