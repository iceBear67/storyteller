package io.ib67.mods.storyteller

import io.ib67.kiwi.event.HierarchyEventBus
import io.ib67.mods.storyteller.event.listen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DebugToggleEventTest {

    @Test
    fun `toggle notifies listeners with the new state`() {
        val events = HierarchyEventBus()
        val event = DebugToggleEvent(events)
        val states = mutableListOf<Boolean>()
        events.listen<DebugToggled> { states += it.enabled }
        assertFalse(event.enabled)
        event.toggle()
        assertTrue(event.enabled)
        event.toggle()
        assertFalse(event.enabled)
        assertEquals(listOf(true, false), states)
    }
}
