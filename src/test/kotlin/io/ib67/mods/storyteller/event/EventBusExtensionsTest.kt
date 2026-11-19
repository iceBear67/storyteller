package io.ib67.mods.storyteller.event

import io.ib67.kiwi.event.HierarchyEventBus
import io.ib67.mods.storyteller.DebugToggleEvent
import io.ib67.mods.storyteller.DebugToggled
import io.ib67.mods.storyteller.util.EventPublishingMap
import io.ib67.mods.storyteller.util.MapChangeEvent
import java.util.function.Supplier
import net.minecraft.world.InteractionResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class EventBusExtensionsTest {
    private val events = HierarchyEventBus()

    @Test
    fun `maps with different value types notify their own listeners`() {
        val counts = EventPublishingMap<String, Int>(events::publish)
        val names = EventPublishingMap<String, String>(events::publish)
        val countChanges = mutableListOf<MapChangeEvent<String, Int>>()
        val nameChanges = mutableListOf<MapChangeEvent<String, String>>()
        events.listen<MapChangeEvent<String, Int>> { countChanges += it }
        events.listen<MapChangeEvent<String, String>> { nameChanges += it }

        counts["count"] = 2
        names["name"] = "Alex"

        assertEquals(listOf(MapChangeEvent.Put("count", null, 2)), countChanges)
        assertEquals(listOf(MapChangeEvent.Put("name", null, "Alex")), nameChanges)
    }

    @Test
    fun `a listener failure reaches the publisher once and stops later listeners`() {
        val observed = mutableListOf<Int>()
        val failure = IllegalStateException("listener failed")
        events.listen<DebugToggled> { observed += 1 }
        events.listen<DebugToggled> {
            observed += 2
            assertEquals(2, observed.size)
            throw failure
        }
        events.listen<DebugToggled> { observed += 3 }

        assertSame(failure, assertThrows(IllegalStateException::class.java) { DebugToggleEvent(events).toggle() })
        assertEquals(listOf(1, 2), observed)
    }

    @Test
    fun `interaction stops at the first result different from the callback default`() {
        val observed = mutableListOf<Int>()
        events.listenFabric(Supplier<InteractionResult> {
            observed += 2
            InteractionResult.SUCCESS
        })
        events.listenFabric(Supplier<InteractionResult> {
            observed += 1
            InteractionResult.PASS
        }, priority = -1)
        events.listenFabric(Supplier<InteractionResult> { throw AssertionError("interaction continued") })

        assertSame(InteractionResult.SUCCESS, events.interact(InteractionResult.PASS, Supplier<InteractionResult>::get))
        assertEquals(listOf(1, 2), observed)
        observed.clear()
        assertSame(InteractionResult.PASS, events.interact(null, Supplier<InteractionResult>::get))
        assertEquals(listOf(1), observed)
    }
}
