package io.ib67.mods.storyteller.state

import io.ib67.mods.storyteller.dialog.DialogScriptRegistry
import io.ib67.mods.storyteller.util.TypedKey
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class StateManagerTest {
    @Test
    fun `switching worlds loads only the progress saved in each world`(@TempDir directory: Path) {
        val manager = StateManager(DialogScriptRegistry())
        val chapter = TypedKey.of<Int>("chapter")
        val first = directory.resolve("first")
        val second = directory.resolve("second")

        manager.openWorld(first)
        manager.globalState[chapter] = 7
        manager.checkCommandScope = false
        manager.saveDirty()
        manager.closeWorld()
        assertTrue(manager.globalState.isEmpty())
        assertTrue(manager.checkCommandScope)

        manager.globalState[chapter] = 99
        manager.saveDirty()
        manager.openWorld(second)
        assertNull(manager.globalState[chapter])
        manager.globalState[chapter] = 2
        manager.saveDirty()
        manager.closeWorld()

        manager.openWorld(first)
        assertEquals(7, manager.globalState[chapter])
        manager.closeWorld()
        manager.openWorld(second)
        assertEquals(2, manager.globalState[chapter])
        manager.closeWorld()
    }
}
