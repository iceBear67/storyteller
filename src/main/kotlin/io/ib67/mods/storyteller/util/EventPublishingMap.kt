package io.ib67.mods.storyteller.util

import net.fabricmc.fabric.api.event.Event

sealed interface MapChangeEvent<out K, out V> {
    data class Put<K, V>(val key: K, val oldValue: V?, val newValue: V) : MapChangeEvent<K, V>
    data class Removed<K, V>(val key: K, val oldValue: V?) : MapChangeEvent<K, V>
    data class Cleared<K, V>(val removedValues: Map<K, V>) : MapChangeEvent<K, V>
}

fun interface MapChangeListener<K, V> {
    fun onChanged(event: MapChangeEvent<K, V>)
}

class EventPublishingMap<K, V>(
    private val changes: Event<MapChangeListener<K, V>>,
    private val delegate: MutableMap<K, V> = LinkedHashMap(),
) : MutableMap<K, V> by delegate {

    override fun put(key: K, value: V): V? {
        val existed = delegate.containsKey(key)
        val previous = delegate.put(key, value)
        if (!existed || previous != value) {
            publish(MapChangeEvent.Put(key, previous, value))
        }
        return previous
    }

    override fun putAll(from: Map<out K, V>) {
        for ((key, value) in from) {
            put(key, value)
        }
    }

    override fun remove(key: K): V? {
        if (!delegate.containsKey(key)) {
            return null
        }
        val previous = delegate.remove(key)
        publish(MapChangeEvent.Removed(key, previous))
        return previous
    }

    override fun remove(key: K, value: V): Boolean {
        if (!delegate.containsKey(key) || delegate[key] != value) {
            return false
        }
        remove(key)
        return true
    }

    override fun clear() {
        if (delegate.isEmpty()) {
            return
        }
        val removed = LinkedHashMap(delegate)
        delegate.clear()
        publish(MapChangeEvent.Cleared(removed))
    }

    private fun publish(event: MapChangeEvent<K, V>) {
        changes.invoker().onChanged(event)
    }
}
