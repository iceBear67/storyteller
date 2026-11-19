package io.ib67.mods.storyteller.state

import io.ib67.mods.storyteller.KnownKeys.DIALOG_INTERVAL_TICKS
import io.ib67.mods.storyteller.util.MapChangeEvent
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.listen
import io.ib67.mods.storyteller.util.TypedKeyMap

internal fun installInternalStateGuards(
    events: EventBus,
    globalState: () -> TypedKeyMap,
) {
    events.listen<MapChangeEvent<String, Any>> { event ->
        if (event !is MapChangeEvent.Put<*, *> || event.key != DIALOG_INTERVAL_TICKS.name) {
            return@listen
        }
        val value = event.newValue ?: return@listen
        if (value !is Number) {
            globalState().remove(DIALOG_INTERVAL_TICKS)
            return@listen
        }
        val ticks = value.toLong().coerceAtLeast(0)
        if (value is Long && value == ticks) {
            return@listen
        }
        globalState()[DIALOG_INTERVAL_TICKS] = ticks
    }
}
