package io.ib67.mods.storyteller.npc

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.TextColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class NpcNameTest {

    @Test
    fun `plain text drops formatting codes`() {
        val name = NpcName.parse("&6Elder &lBob")
        assertEquals("Elder Bob", name.plain)
        assertEquals("Elder Bob", name.component.string)
    }

    @Test
    fun `formatting codes style the component`() {
        val name = NpcName.parse("&6Elder &lBob")
        val color = TextColor.fromLegacyFormat(ChatFormatting.GOLD)
        assertEquals(color, name.component.siblings[0].style.color)
        assertEquals(color, name.component.siblings[1].style.color)
        assertEquals(true, name.component.siblings[1].style.isBold)
    }

    @Test
    fun `reset code restores the default style`() {
        val name = NpcName.parse("&6Elder &rBob")
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GOLD), name.component.siblings[0].style.color)
        assertEquals(null, name.component.siblings[1].style.color)
    }

    @Test
    fun `invalid codes are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { NpcName.parse("&zName") }
    }

    @Test
    fun `dangling codes are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { NpcName.parse("Name&") }
    }
}
