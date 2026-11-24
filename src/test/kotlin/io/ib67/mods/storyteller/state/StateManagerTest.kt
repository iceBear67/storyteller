package io.ib67.mods.storyteller.state

import io.ib67.mods.storyteller.dialog.DialogScriptRegistry
import io.ib67.mods.storyteller.util.TypedKey
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import net.minecraft.nbt.NbtIo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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

    @Test
    fun `resetGlobalState clears global state and persists empty file`(@TempDir directory: Path) {
        val manager = StateManager(DialogScriptRegistry())
        val chapter = TypedKey.of<Int>("chapter")

        manager.openWorld(directory)
        manager.globalState[chapter] = 4
        manager.saveDirty()

        manager.resetGlobalState()
        assertTrue(manager.globalState.isEmpty())
        assertTrue(manager.globalState.dirty)
        manager.saveDirty()
        manager.closeWorld()

        manager.openWorld(directory)
        assertTrue(manager.globalState.isEmpty())
        manager.closeWorld()
    }

    @Test
    fun `resetAllStates clears global state and removes offline player saves`(@TempDir directory: Path) {
        val manager = StateManager(DialogScriptRegistry())
        val chapter = TypedKey.of<Int>("chapter")
        val offlinePlayerId = UUID.fromString("00000000-0000-0000-0000-000000000010")
        val offlineFile = directory.resolve("storyteller/players/$offlinePlayerId.nbt")

        manager.openWorld(directory)
        manager.globalState[chapter] = 5
        val offlineState = PlayerState().apply { this[TypedKey.of<Int>("coins")] = 50 }
        NbtIo.writeCompressed(TypedKeyMapCodec.encode(offlineState), offlineFile)
        assertTrue(Files.exists(offlineFile))

        manager.resetAllStates()
        assertTrue(manager.globalState.isEmpty())
        assertFalse(Files.exists(offlineFile))
        manager.saveDirty()
        manager.closeWorld()

        manager.openWorld(directory)
        assertTrue(manager.globalState.isEmpty())
        manager.closeWorld()
    }
}
