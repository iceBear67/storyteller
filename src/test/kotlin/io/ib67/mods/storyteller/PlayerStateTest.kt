package io.ib67.mods.storyteller

import io.ib67.mods.storyteller.KnownKeys.DIALOG_SCRIPT_CHECKSUM
import io.ib67.mods.storyteller.KnownKeys.DIALOG_STACK
import io.ib67.mods.storyteller.KnownKeys.DIALOG_SUSPENDED
import io.ib67.mods.storyteller.state.PlayerState
import io.ib67.mods.storyteller.util.TypedKey
import io.ib67.mods.storyteller.util.TypedKeyMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayerStateTest {

    @Test
    fun `missing player keys are read from the global state`() {
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("shared")] = "global-value" }
        val state = PlayerState(global)
        assertEquals("global-value", state[TypedKey.of<Any>("shared")])
        assertTrue(state.contains(TypedKey.of<Any>("shared")))
        assertEquals("global-value", state.namedValues()["shared"])
    }

    @Test
    fun `player values take priority over global values`() {
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("shared")] = "global-value" }
        val state = PlayerState(global).apply { this[TypedKey.of<Any>("shared")] = "player-value" }
        assertEquals("player-value", state[TypedKey.of<Any>("shared")])
        assertEquals("player-value", state.namedValues()["shared"])
    }

    @Test
    fun `writes stay in the player state`() {
        val global = TypedKeyMap()
        val state = PlayerState(global)
        state[TypedKey.of<Any>("key")] = 1
        assertNull(global[TypedKey.of<Any>("key")])
        assertFalse(global.contains(TypedKey.of<Any>("key")))
    }

    @Test
    fun `internal keys do not use the global state`() {
        val global = TypedKeyMap().apply {
            this[DIALOG_STACK] = emptyList()
            this[DIALOG_SCRIPT_CHECKSUM] = "global-checksum"
            this[DIALOG_SUSPENDED] = true
        }
        val state = PlayerState(global)
        assertFalse(state.contains(DIALOG_STACK))
        assertTrue(state.dialogFrames.isEmpty())
        assertNull(state.dialogScriptChecksum)
        assertFalse(state.isSuspended)
        assertFalse(state.namedValues().containsKey(DIALOG_STACK.name))
        assertFalse(state.namedValues().containsKey(DIALOG_SCRIPT_CHECKSUM.name))
        assertFalse(state.namedValues().containsKey(DIALOG_SUSPENDED.name))
    }
}
