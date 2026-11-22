package io.ib67.mods.storyteller.entity

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BlockCancelStrategyTest {

    @Test
    fun `empty string defaults to never`() {
        assertEquals(BlockCancelStrategy.NEVER, BlockCancelStrategy.parse(""))
    }

    @Test
    fun `serialized names round trip`() {
        for (strategy in BlockCancelStrategy.entries) {
            assertEquals(strategy, BlockCancelStrategy.parse(strategy.serializedName))
        }
    }

    @Test
    fun `unknown strategy name throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            BlockCancelStrategy.parse("onFail")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BlockCancelStrategy.parse("NEVER")
        }
    }

    @Test
    fun `never does not cancel`() {
        assertFalse(BlockCancelStrategy.NEVER.shouldCancel(hasCommand = false, succeeded = true))
        assertFalse(BlockCancelStrategy.NEVER.shouldCancel(hasCommand = false, succeeded = false))
        assertFalse(BlockCancelStrategy.NEVER.shouldCancel(hasCommand = true, succeeded = true))
        assertFalse(BlockCancelStrategy.NEVER.shouldCancel(hasCommand = true, succeeded = false))
    }

    @Test
    fun `always cancels regardless of command presence or outcome`() {
        assertTrue(BlockCancelStrategy.ALWAYS.shouldCancel(hasCommand = false, succeeded = true))
        assertTrue(BlockCancelStrategy.ALWAYS.shouldCancel(hasCommand = false, succeeded = false))
        assertTrue(BlockCancelStrategy.ALWAYS.shouldCancel(hasCommand = true, succeeded = true))
        assertTrue(BlockCancelStrategy.ALWAYS.shouldCancel(hasCommand = true, succeeded = false))
    }

    @Test
    fun `onFailure cancels only when a command ran and failed`() {
        assertFalse(BlockCancelStrategy.ON_FAILURE.shouldCancel(hasCommand = false, succeeded = true))
        assertFalse(BlockCancelStrategy.ON_FAILURE.shouldCancel(hasCommand = false, succeeded = false))
        assertFalse(BlockCancelStrategy.ON_FAILURE.shouldCancel(hasCommand = true, succeeded = true))
        assertTrue(BlockCancelStrategy.ON_FAILURE.shouldCancel(hasCommand = true, succeeded = false))
    }

    @Test
    fun `onSuccess cancels only when a command ran and succeeded`() {
        assertFalse(BlockCancelStrategy.ON_SUCCESS.shouldCancel(hasCommand = false, succeeded = true))
        assertFalse(BlockCancelStrategy.ON_SUCCESS.shouldCancel(hasCommand = false, succeeded = false))
        assertTrue(BlockCancelStrategy.ON_SUCCESS.shouldCancel(hasCommand = true, succeeded = true))
        assertFalse(BlockCancelStrategy.ON_SUCCESS.shouldCancel(hasCommand = true, succeeded = false))
    }
}
