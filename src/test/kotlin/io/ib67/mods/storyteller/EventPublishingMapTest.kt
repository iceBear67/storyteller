package io.ib67.mods.storyteller

import io.ib67.mods.storyteller.util.EventPublishingMap
import io.ib67.mods.storyteller.util.MapChangeEvent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EventPublishingMapTest {

    private val events = mutableListOf<MapChangeEvent<String, Any>>()
    private val map = EventPublishingMap(
        mapChangeEvent<String, Any>().apply { register { events += it } },
    )

    @Test
    fun `insert publishes a put event`() {
        map["key"] = 1
        assertEquals(listOf(MapChangeEvent.Put("key", null, 1)), events)
    }

    @Test
    fun `update publishes the previous value`() {
        map["key"] = 1
        events.clear()
        map["key"] = 2
        assertEquals(listOf(MapChangeEvent.Put("key", 1, 2)), events)
    }

    @Test
    fun `equal value is stored without an event`() {
        map["key"] = mutableListOf(1)
        events.clear()
        val replacement = mutableListOf(1)
        map["key"] = replacement
        assertTrue(events.isEmpty())
        assertTrue(map["key"] === replacement)
    }

    @Test
    fun `remove publishes only for an existing key`() {
        map["key"] = 1
        events.clear()
        assertNull(map.remove("missing"))
        assertTrue(events.isEmpty())
        assertEquals(1, map.remove("key"))
        assertEquals(listOf(MapChangeEvent.Removed("key", 1)), events)
    }

    @Test
    fun `remove with value publishes only when the value matches`() {
        map["key"] = 1
        events.clear()
        assertFalse(map.remove("key", 2))
        assertTrue(events.isEmpty())
        assertTrue(map.remove("key", 1))
        assertEquals(listOf(MapChangeEvent.Removed("key", 1)), events)
    }

    @Test
    fun `clear publishes the removed values once`() {
        map["first"] = 1
        map["second"] = 2
        events.clear()
        map.clear()
        assertEquals(listOf(MapChangeEvent.Cleared(mapOf("first" to 1, "second" to 2))), events)
        assertTrue(map.isEmpty())
    }

    @Test
    fun `clear on an empty map publishes nothing`() {
        map.clear()
        assertTrue(events.isEmpty())
    }

    @Test
    fun `put all publishes one event per changed entry`() {
        map.putAll(mapOf("first" to 1, "second" to 2))
        assertEquals(
            listOf(
                MapChangeEvent.Put("first", null, 1),
                MapChangeEvent.Put("second", null, 2),
            ),
            events,
        )
    }

    @Test
    fun `reads reflect the wrapped map`() {
        val delegate = linkedMapOf<String, Any>("key" to 1)
        val observing = EventPublishingMap(mapChangeEvent(), delegate)
        assertEquals(1, observing["key"])
        assertEquals(setOf("key"), observing.keys)
        observing["other"] = 2
        assertEquals(2, delegate["other"])
    }
}
