package io.ib67.mods.storyteller.npc.goal

import io.ib67.mods.storyteller.entity.Character

class GoalQueries internal constructor(private val entity: Character) {
    fun targetWithin(distance: Double): Boolean {
        require(distance >= 0 && distance.isFinite())
        val target = entity.target ?: return false
        return target.isAlive && entity.distanceToSqr(target) <= distance * distance
    }
}
