package io.ib67.mods.storyteller.dialog.runner

import io.ib67.mods.storyteller.dialog.DialogueAction
import io.ib67.mods.storyteller.dialog.TextSegment
import io.ib67.mods.storyteller.npc.NpcName
import io.ib67.mods.storyteller.npc.NpcRegistry
import io.ib67.mods.storyteller.npc.NpcSpec
import net.minecraft.ChatFormatting
import net.minecraft.SharedConstants
import net.minecraft.core.RegistryAccess
import net.minecraft.network.chat.TextColor
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class NpcDialogueTextRendererTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `npc names replace the speaker and keep the automatic color`() {
        val registry = NpcRegistry()
        registry.useRegistries(RegistryAccess.EMPTY)
        registry.register(
            NpcSpec(
                id = Identifier.parse("test:alice"),
                name = NpcName.parse("&6Alice"),
                visible = true,
                model = null,
                voiceId = NpcSpec.DEFAULT_VOICE,
                attackCommand = "",
                interactCommand = "",
            ),
        )
        val renderer = NpcDialogueTextRenderer(registry)
        val component = renderer.render(
            DialogueAction(
                condition = null,
                speaker = "Alice",
                text = listOf(TextSegment.Literal("hi")),
                clickCommand = null,
            ),
        ) { error("Inline command must not be called") }!!
        assertEquals("Alice: hi", component.string)
        val label = component.siblings[0]
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.AQUA), label.style.color)
        assertEquals(TextColor.fromLegacyFormat(ChatFormatting.GOLD), label.siblings[0].siblings[0].style.color)
    }

    @Test
    fun `unknown speakers fall back to the simple renderer`() {
        val renderer = NpcDialogueTextRenderer(NpcRegistry())
        val component = renderer.render(
            DialogueAction(
                condition = null,
                speaker = "Alice",
                text = listOf(TextSegment.Literal("hi")),
                clickCommand = null,
            ),
        ) { error("Inline command must not be called") }!!
        assertEquals("Alice: hi", component.string)
        assertEquals(2, component.siblings.size)
    }
}
