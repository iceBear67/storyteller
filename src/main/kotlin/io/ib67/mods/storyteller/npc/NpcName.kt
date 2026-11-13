package io.ib67.mods.storyteller.npc

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style

data class NpcName(
    val component: Component,
    val plain: String,
) {

    companion object {

        fun parse(raw: String): NpcName {
            require(raw.isNotEmpty()) { "NPC name cannot be empty" }
            val result = Component.empty()
            val plain = StringBuilder()
            var style = Style.EMPTY
            var index = 0
            while (index < raw.length) {
                val current = raw[index]
                if (current == '&' || current == '§') {
                    require(index + 1 < raw.length) { "Dangling formatting code in NPC name: $raw" }
                    val format = requireNotNull(ChatFormatting.getByCode(raw[index + 1])) {
                        "Invalid formatting code in NPC name: $raw"
                    }
                    style = if (format == ChatFormatting.RESET) Style.EMPTY else style.applyLegacyFormat(format)
                    index += 2
                    continue
                }
                var end = index
                while (end < raw.length && raw[end] != '&' && raw[end] != '§') {
                    end++
                }
                val text = raw.substring(index, end)
                plain.append(text)
                result.append(Component.literal(text).setStyle(style))
                index = end
            }
            require(plain.isNotEmpty()) { "NPC name cannot be empty" }
            return NpcName(result, plain.toString())
        }
    }
}
