package io.ib67.mods.storyteller.settings

import io.ib67.mods.storyteller.dialog.ParsedSelector
import io.ib67.mods.storyteller.npc.goal.ScriptGoalFactory
import io.ib67.mods.storyteller.npc.skill.SkillDefinition
import net.minecraft.resources.Identifier
import org.graalvm.polyglot.Value

data class StorytellerConfig(
    var defaultAudienceSelector: ParsedSelector,
) {
    internal val goals = mutableMapOf<Identifier, ScriptGoalFactory>()
    internal val skills = mutableMapOf<Identifier, SkillDefinition>()

    fun registerGoal(id: String, factory: Value) {
        require(factory.canExecute()) { "Expected a goal factory for $id" }
        val parsed = ScriptGoalFactory.fromScript(factory)
        require(goals.putIfAbsent(Identifier.parse(id), parsed) == null) { "Duplicate goal $id" }
    }

    fun registerSkill(id: String, definition: Value) {
        val skill = SkillDefinition.fromScript(definition)
        require(skills.putIfAbsent(Identifier.parse(id), skill) == null) { "Duplicate skill $id" }
    }
}
