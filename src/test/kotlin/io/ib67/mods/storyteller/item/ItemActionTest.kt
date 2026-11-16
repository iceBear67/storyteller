package io.ib67.mods.storyteller.item

import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class ItemActionTest {

    @Test
    fun `codec round trips commands and cancel`() {
        val action = ItemAction("say hello; st goto quest:start", true)

        val encoded = ItemAction.CODEC.encodeStart(JsonOps.INSTANCE, action).getOrThrow()
        val decoded = ItemAction.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow()

        assertEquals(action, decoded)
    }

    @Test
    fun `cancel defaults to false`() {
        val decoded = ItemAction.CODEC.parse(
            JsonOps.INSTANCE,
            JsonParser.parseString("""{"commands":"say hello"}"""),
        ).getOrThrow()

        assertFalse(decoded.cancel)
    }

    @Test
    fun `empty commands are accepted`() {
        val decoded = ItemAction.CODEC.parse(
            JsonOps.INSTANCE,
            JsonParser.parseString("""{"commands":""}"""),
        ).getOrThrow()

        assertEquals("", decoded.commands)
    }

    @Test
    fun `missing commands are rejected`() {
        assertThrows(IllegalStateException::class.java) {
            ItemAction.CODEC.parse(
                JsonOps.INSTANCE,
                JsonParser.parseString("""{"cancel":true}"""),
            ).getOrThrow()
        }
    }
}
