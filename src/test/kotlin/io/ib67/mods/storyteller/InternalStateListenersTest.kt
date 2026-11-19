package io.ib67.mods.storyteller

import io.ib67.mods.storyteller.KnownKeys.DIALOG_INTERVAL_TICKS
import io.ib67.kiwi.event.HierarchyEventBus
import io.ib67.mods.storyteller.event.publish
import io.ib67.mods.storyteller.state.installInternalStateGuards
import io.ib67.mods.storyteller.util.EventPublishingMap
import io.ib67.mods.storyteller.util.TypedKey
import io.ib67.mods.storyteller.util.TypedKeyMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class InternalStateListenersTest {

    private val changes = HierarchyEventBus()
    private val state = TypedKeyMap(EventPublishingMap(changes::publish))

    init {
        installInternalStateGuards(changes) { state }
    }

    @Test
    fun `fractional numbers are truncated`() {
        write(1.5)
        assertEquals(1L, state[DIALOG_INTERVAL_TICKS])
    }

    @Test
    fun `negative numbers become zero`() {
        write(-5)
        assertEquals(0L, state[DIALOG_INTERVAL_TICKS])
    }

    @Test
    fun `numbers are stored as long`() {
        write(20)
        assertEquals(20L, state[DIALOG_INTERVAL_TICKS])
    }

    @Test
    fun `non numeric values are removed`() {
        write(listOf(1))
        assertFalse(state.contains(DIALOG_INTERVAL_TICKS))
        assertNull(state[DIALOG_INTERVAL_TICKS])
    }

    @Test
    fun `valid long values are kept`() {
        write(40L)
        assertEquals(40L, state[DIALOG_INTERVAL_TICKS])
    }

    private fun write(value: Any) {
        state[TypedKey.of(DIALOG_INTERVAL_TICKS.name)] = value
    }
}
