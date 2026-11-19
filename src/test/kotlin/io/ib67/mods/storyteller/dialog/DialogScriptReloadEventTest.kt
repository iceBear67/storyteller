package io.ib67.mods.storyteller.dialog

import io.ib67.kiwi.event.HierarchyEventBus
import io.ib67.mods.storyteller.event.listen
import io.ib67.mods.storyteller.event.publish

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DialogScriptReloadEventTest {

    @Test
    fun `event forwards previous and current checksums`() {
        val events = HierarchyEventBus()
        var observed: Pair<String, String>? = null
        events.listen<DialogScriptReloadEvent> { observed = it.previousChecksum to it.currentChecksum }
        events.publish(DialogScriptReloadEvent("old-checksum", "new-checksum"))
        assertEquals("old-checksum" to "new-checksum", observed)
    }
}
