package io.ib67.mods.storyteller

import io.ib67.mods.storyteller.util.MapChangeListener
import net.fabricmc.fabric.api.event.Event
import net.fabricmc.fabric.api.event.EventFactory

internal fun <K, V> mapChangeEvent(): Event<MapChangeListener<K, V>> =
    EventFactory.createArrayBacked(MapChangeListener::class.java) { listeners ->
        MapChangeListener { event ->
            for (listener in listeners) {
                listener.onChanged(event)
            }
        }
    }
