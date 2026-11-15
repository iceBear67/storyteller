package io.ib67.mods.storyteller

import io.ib67.mods.storyteller.dialog.runner.ScriptConditionEvaluator
import io.ib67.mods.storyteller.dialog.session.DialogFrame
import io.ib67.mods.storyteller.state.PlayerState
import io.ib67.mods.storyteller.state.StateView
import io.ib67.mods.storyteller.util.TypedKey
import io.ib67.mods.storyteller.util.TypedKeyMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StateViewTest {

    @Test
    fun `player keys take priority over global keys`() {
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("shared")] = "global-value" }
        val player = PlayerState().apply { this[TypedKey.of<Any>("shared")] = "player-value" }
        val view = StateView(player, global)
        assertEquals("player-value", view["shared"])
        assertTrue(view.contains(TypedKey.of<Any>("shared")))
    }

    @Test
    fun `missing player keys read from the global state`() {
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("shared")] = "global-value" }
        val view = StateView(PlayerState(), global)
        assertEquals("global-value", view["shared"])
        assertTrue(view.contains(TypedKey.of<Any>("shared")))
    }

    @Test
    fun `entries merge global and player values`() {
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("globalKey")] = 1 }
        val player = PlayerState().apply { this[TypedKey.of<Any>("playerKey")] = 2 }
        val entries = StateView(player, global).entries.associate { (key, value) -> key to value }
        assertEquals(1, entries["globalKey"])
        assertEquals(2, entries["playerKey"])
    }

    @Test
    fun `internal keys are hidden`() {
        val global = TypedKeyMap().apply {
            this[KnownKeys.DIALOG_STACK] = emptyList<DialogFrame>()
            this[KnownKeys.DIALOG_SCRIPT_CHECKSUM] = "global-checksum"
            this[KnownKeys.DIALOG_SUSPENDED] = true
        }
        val player = PlayerState().apply {
            markSuspended()
            dialogScriptChecksum = "player-checksum"
        }
        val view = StateView(player, global)
        assertNull(view[KnownKeys.DIALOG_STACK.name])
        assertNull(view[KnownKeys.DIALOG_SCRIPT_CHECKSUM.name])
        assertNull(view[KnownKeys.DIALOG_SUSPENDED.name])
        assertFalse(view.containsKey(KnownKeys.DIALOG_STACK.name))
        assertFalse(view.containsKey(KnownKeys.DIALOG_SCRIPT_CHECKSUM.name))
        assertFalse(view.containsKey(KnownKeys.DIALOG_SUSPENDED.name))
        assertFalse(view.keys.contains(KnownKeys.DIALOG_STACK.name))
    }

    @Test
    fun `frame values override state keys`() {
        val frame = DialogFrame(
            scriptId = "frame-script",
            dialogId = "frame-dialog",
            actionIndex = 2,
            actionTicks = null,
            intervalTicks = 20L,
            nextActionTick = 100L,
        )
        val player = PlayerState().apply {
            this[TypedKey.of<Any>("currentScriptId")] = "stored-script"
            pushFrame(frame)
        }
        val view = StateView(player, null)
        assertEquals("frame-script", view["currentScriptId"])
        assertEquals("frame-dialog", view["currentDialogId"])
        assertEquals(2, view["actionIndex"])
        assertEquals(20L, view["sessionIntervalTicks"])
        assertEquals(100L, view["sessionNextActionTick"])
    }

    @Test
    fun `action ticks fall back to state keys`() {
        val frame = DialogFrame(
            scriptId = "frame-script",
            dialogId = "frame-dialog",
            actionIndex = 0,
            actionTicks = null,
            intervalTicks = 20L,
            nextActionTick = 0L,
        )
        val player = PlayerState().apply {
            this[TypedKey.of<Any>("actionTicks")] = 99
            pushFrame(frame)
        }
        val view = StateView(player, null)
        assertEquals(99, view["actionTicks"])
        assertTrue(view.containsKey("actionTicks"))
    }

    @Test
    fun `typed access ignores frame values and the global scope`() {
        val frame = DialogFrame(
            scriptId = "frame-script",
            dialogId = "frame-dialog",
            actionIndex = 0,
            actionTicks = null,
            intervalTicks = 20L,
            nextActionTick = 0L,
        )
        val player = PlayerState().apply { pushFrame(frame) }
        val view = StateView(player, TypedKeyMap())
        assertNull(view[TypedKey.of<Any>("currentScriptId")])
        assertFalse(view.contains(TypedKey.of<Any>("currentScriptId")))
        assertNull(view[TypedKey.of<Any>(KnownKeys.GLOBAL_SCOPE)])
        assertFalse(view.contains(TypedKey.of<Any>(KnownKeys.GLOBAL_SCOPE)))
    }

    @Test
    fun `merged view exposes the global scope`() {
        val global = TypedKeyMap()
        val view = StateView(PlayerState(), global)
        assertSame(global, view[KnownKeys.GLOBAL_SCOPE])
        assertTrue(view.containsKey(KnownKeys.GLOBAL_SCOPE))
        assertTrue(view.keys.contains(KnownKeys.GLOBAL_SCOPE))
    }

    @Test
    fun `player view does not expose the global scope`() {
        val view = StateView(PlayerState(), null)
        assertNull(view[KnownKeys.GLOBAL_SCOPE])
        assertFalse(view.containsKey(KnownKeys.GLOBAL_SCOPE))
    }

    @Test
    fun `view without a player contains only global values`() {
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("shared")] = 42 }
        val view = StateView(null, global)
        assertEquals(42, view["shared"])
        assertTrue(view.containsKey("shared"))
    }

    @Test
    fun `condition evaluator reads frame values and the global scope`() {
        val frame = DialogFrame(
            scriptId = "frame-script",
            dialogId = "frame-dialog",
            actionIndex = 0,
            actionTicks = null,
            intervalTicks = 20L,
            nextActionTick = 0L,
        )
        val player = PlayerState().apply {
            this[TypedKey.of<Any>("quest_done")] = true
            pushFrame(frame)
        }
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("chapter")] = 3 }
        val evaluator = ScriptConditionEvaluator()
        assertTrue(
            evaluator.evaluate(
                "quest_done === true && global.chapter === 3 && currentScriptId === 'frame-script'",
                StateView(player, global),
            ),
        )
    }

    @Test
    fun `condition evaluator reads global keys through the top level`() {
        val global = TypedKeyMap().apply { this[TypedKey.of<Any>("quest_done")] = true }
        val evaluator = ScriptConditionEvaluator()
        assertTrue(evaluator.evaluate("quest_done === true", StateView(PlayerState(), global)))
    }
}
