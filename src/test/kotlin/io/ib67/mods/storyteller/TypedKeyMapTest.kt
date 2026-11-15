package io.ib67.mods.storyteller

import io.ib67.mods.storyteller.util.EventPublishingMap
import io.ib67.mods.storyteller.util.MapChangeEvent
import io.ib67.mods.storyteller.util.TypedKey
import io.ib67.mods.storyteller.util.TypedKeyMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TypedKeyMapTest {

    private val nameKey = TypedKey.of<String>("name")
    private val countKey = TypedKey.of<Int>("count")

    @Test
    fun `values are stored by key`() {
        val map = TypedKeyMap()
        map[nameKey] = "Alice"
        map[countKey] = 3
        assertEquals("Alice", map[nameKey])
        assertEquals(3, map[countKey])
    }

    @Test
    fun `missing key returns null`() {
        assertNull(TypedKeyMap()[nameKey])
    }

    @Test
    fun `remove returns previous value`() {
        val map = TypedKeyMap()
        map[nameKey] = "Alice"
        assertEquals("Alice", map.remove(nameKey))
        assertFalse(map.contains(nameKey))
        assertNull(map[nameKey])
    }

    @Test
    fun `contains and size reflect stored keys`() {
        val map = TypedKeyMap()
        assertTrue(map.isEmpty())
        map[nameKey] = "Alice"
        assertTrue(map.contains(nameKey))
        assertEquals(1, map.size)
        map.clear()
        assertTrue(map.isEmpty())
    }

    @Test
    fun `equal names resolve to the same value`() {
        val map = TypedKeyMap()
        map[TypedKey.of("count")] = 3
        assertEquals(3, map[TypedKey.of("count")])
    }

    @Test
    fun `named values expose stored values`() {
        val map = TypedKeyMap()
        map[countKey] = 3
        assertEquals(mapOf("count" to 3), map.namedValues())
    }

    @Test
    fun `dirty flag follows modifications`() {
        val map = TypedKeyMap()
        assertFalse(map.dirty)
        map[countKey] = 3
        assertTrue(map.dirty)
        map.markClean()
        assertFalse(map.dirty)
        map.remove(countKey)
        assertTrue(map.dirty)
    }

    @Test
    fun `mark dirty sets the dirty flag`() {
        val map = TypedKeyMap()
        map.markClean()
        map.markDirty()
        assertTrue(map.dirty)
    }

    @Test
    fun `clear removes named values`() {
        val map = TypedKeyMap()
        map[countKey] = 3
        map.clear()
        assertTrue(map.namedValues().isEmpty())
    }

    @Test
    fun `long keys convert stored numbers`() {
        val storage = linkedMapOf<String, Any>("count" to 3, "ratio" to 2.9, "text" to "value")
        val map = TypedKeyMap(storage)
        assertEquals(3L, map[TypedKey.ofLong("count")])
        assertEquals(2L, map[TypedKey.ofLong("ratio")])
        assertNull(map[TypedKey.ofLong("text")])
    }

    @Test
    fun `map interface delegates to the underlying map`() {
        val storage = LinkedHashMap<String, Any>()
        val map = TypedKeyMap(storage)
        map[countKey] = 3
        assertEquals(3, map["count"])
        assertEquals(setOf("count"), map.keys)
        assertEquals(1, map.size)
        assertEquals(mapOf("count" to 3), map.entries.associate { (key, value) -> key to value })
        storage["external"] = 4
        assertEquals(4, map["external"])
    }

    @Test
    fun `facade writes through the provided map`() {
        val storage = LinkedHashMap<String, Any>()
        val map = TypedKeyMap(storage)
        map[countKey] = 3
        assertEquals(3, storage["count"])
        assertEquals("count", map.namedValues().keys.single())
        map.remove(countKey)
        assertTrue(storage.isEmpty())
    }

    @Test
    fun `facade publishes changes through the event publishing map`() {
        val changes = mutableListOf<MapChangeEvent<String, Any>>()
        val event = mapChangeEvent<String, Any>()
        event.register { changes += it }
        val map = TypedKeyMap(EventPublishingMap(event))
        map[countKey] = 3
        map.remove(countKey)
        map[countKey] = 5
        map.clear()
        assertEquals(
            listOf(
                MapChangeEvent.Put("count", null, 3),
                MapChangeEvent.Removed("count", 3),
                MapChangeEvent.Put("count", null, 5),
                MapChangeEvent.Cleared(mapOf("count" to 5)),
            ),
            changes,
        )
    }
}
