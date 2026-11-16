package io.ib67.mods.storyteller.dialog

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style

sealed interface Action {
    val condition: Condition?
    val audienceSelector: ParsedSelector
}

data class DividerAction(val name: String) : Action {

    override val condition: Condition?
        get() = null

    override val audienceSelector: ParsedSelector =
        ParsedSelector.parse(CommandCall.DEFAULT_SELECTOR)

    override fun toString(): String = "--- $name"
}

data class CommandCall(
    val commands: List<String>,
    val selector: String = DEFAULT_SELECTOR,
) {
    companion object {
        const val DEFAULT_SELECTOR: String = "@s"
    }
}

sealed interface CommandInvocation {
    data class Raw(val call: CommandCall) : CommandInvocation
    data class Tokenized(val token: String) : CommandInvocation
}

data class DialogueAction(
    override val condition: Condition?,
    val speaker: String?,
    val text: List<TextSegment>,
    val clickCommand: CommandInvocation?,
    val audience: String? = null,
    override val audienceSelector: ParsedSelector =
        audience?.let(ParsedSelector::parse) ?: ParsedSelector.parse(CommandCall.DEFAULT_SELECTOR),
) : Action {

    override fun toString(): String = buildString {
        condition?.let { append('(').append(it.expression).append(") ") }
        speaker?.let { append(it).append(": ") }
        for (segment in text) {
            when (segment) {
                is TextSegment.Literal -> append(segment.text)
                is TextSegment.Color -> append('&').append(segment.code)
                is TextSegment.InlineCommand -> append('$').append(segment.commands.joinToString("; ")).append('$')
            }
        }
        audience?.let { append(' ').append(it) }
        clickCommand?.let { invocation ->
            append(" [").append(invocation.renderText()).append(']')
        }
    }
}

data class CommandAction(
    val invocation: CommandInvocation,
    override val condition: Condition? = null,
    override val audienceSelector: ParsedSelector = when (invocation) {
        is CommandInvocation.Raw -> ParsedSelector.parse(invocation.call.selector)
        is CommandInvocation.Tokenized -> throw IllegalStateException("Command action is not raw")
    },
) : Action {

    override fun toString(): String = buildString {
        condition?.let { append('(').append(it.expression).append(") ") }
        append('[').append(invocation.renderText()).append(']')
    }
}

data class WaitAction(
    override val condition: Condition?,
    val timeoutTicks: Int?,
    val audience: String? = null,
    override val audienceSelector: ParsedSelector =
        audience?.let(ParsedSelector::parse) ?: ParsedSelector.parse(CommandCall.DEFAULT_SELECTOR),
) : Action {

    override fun toString(): String = buildString {
        condition?.let { append('(').append(it.expression).append(") ") }
        append("[wait")
        timeoutTicks?.let { append(' ').append(it) }
        append(']')
        audience?.let { append(' ').append(it) }
    }
}

private fun CommandCall.renderText(): String = buildString {
    append(commands.joinToString("; "))
    if (selector != CommandCall.DEFAULT_SELECTOR) {
        append(' ').append(selector)
    }
}

private fun CommandInvocation.renderText(): String =
    when (this) {
        is CommandInvocation.Raw -> call.renderText()
        is CommandInvocation.Tokenized -> CommandTokenRegistry.commandFor(token)?.renderText() ?: token
    }

@JvmInline
value class Condition(val expression: String)

sealed interface TextSegment {
    data class Literal(val text: String) : TextSegment
    data class Color(val code: Char) : TextSegment
    data class InlineCommand(val commands: List<String>) : TextSegment
}

fun List<TextSegment>.toComponent(
    baseStyle: Style,
    inlineOutput: (List<String>) -> String,
): MutableComponent {
    val result = Component.empty()
    var style = baseStyle
    for (segment in this) {
        when (segment) {
            is TextSegment.Literal -> result.append(Component.literal(segment.text).setStyle(style))
            is TextSegment.Color -> {
                val format = checkNotNull(ChatFormatting.getByCode(segment.code)) {
                    "Invalid color code: ${segment.code}"
                }
                style = if (format == ChatFormatting.RESET) baseStyle else style.applyLegacyFormat(format)
            }
            is TextSegment.InlineCommand -> result.append(
                Component.literal(inlineOutput(segment.commands)).setStyle(style),
            )
        }
    }
    return result
}
