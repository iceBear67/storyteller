package io.ib67.mods.storyteller

import io.ib67.mods.storyteller.dialog.session.DialogFrame
import io.ib67.mods.storyteller.state.PlayerState
import io.ib67.mods.storyteller.util.TypedKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayerStateTest {

    @Test
    fun `values are stored in the player state`() {
        val state = PlayerState()
        state[TypedKey.of<Any>("shared")] = "player-value"
        assertEquals("player-value", state[TypedKey.of<Any>("shared")])
        assertTrue(state.contains(TypedKey.of<Any>("shared")))
    }

    @Test
    fun `missing keys return null`() {
        assertNull(PlayerState()[TypedKey.of<Any>("missing")])
    }

    @Test
    fun `dialog helpers use the frame list`() {
        val frame = DialogFrame(
            scriptId = "player-state",
            dialogId = "player-state",
            actionIndex = 0,
            actionTicks = null,
            intervalTicks = 20L,
            nextActionTick = 0L,
        )
        val state = PlayerState()
        state.pushFrame(frame)
        assertEquals(frame, state.currentFrame)
        assertEquals(listOf(frame), state.dialogFrames)
    }
}
