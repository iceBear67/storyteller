package io.ib67.mods.storyteller.npc.goal

import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.npc.skill.SkillController
import io.ib67.mods.storyteller.npc.skill.SkillPlayback

/** 行为定义保存的条件，每次判定时读取当前角色、控制器和播放进度。 */
internal fun interface GoalCondition {
    fun test(entity: Character, query: GoalQueries, controller: SkillController, playback: SkillPlayback?): Boolean
}
