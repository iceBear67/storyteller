package io.ib67.mods.storyteller.state

import io.ib67.mods.storyteller.KnownKeys.DIALOG_INTERVAL_TICKS
import io.ib67.mods.storyteller.util.MapChangeEvent
import io.ib67.mods.storyteller.util.MapChangeListener
import io.ib67.mods.storyteller.util.TypedKeyMap
import net.fabricmc.fabric.api.event.Event

internal fun installInternalStateGuards(
    changes: Event<MapChangeListener<String, Any>>,
    globalState: () -> TypedKeyMap,
) {
    changes.register { event ->
        if (event !is MapChangeEvent.Put<*, *> || event.key != DIALOG_INTERVAL_TICKS.name) {
            return@register
        }
        val value = event.newValue ?: return@register
        if (value !is Number) {
            globalState().remove(DIALOG_INTERVAL_TICKS)
            return@register
        }
        val ticks = value.toLong().coerceAtLeast(0)
        if (value is Long && value == ticks) {
            return@register
        }
        globalState()[DIALOG_INTERVAL_TICKS] = ticks
    }
}
