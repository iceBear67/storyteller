package io.ib67.mods.storyteller

import io.ib67.kiwi.event.HierarchyEventBus
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.publish

data class DebugToggled(val enabled: Boolean)

class DebugToggleEvent(private val events: EventBus = HierarchyEventBus()) {

    @Volatile
    var enabled: Boolean = false
        private set

    internal fun reset() {
        enabled = false
    }

    fun toggle() {
        enabled = !enabled
        events.publish(DebugToggled(enabled))
    }
}
