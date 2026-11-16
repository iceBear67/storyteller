package io.ib67.mods.storyteller.commands

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.ArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.ib67.mods.storyteller.item.CustomItemRegistry
import java.util.concurrent.CompletableFuture

class CustomItemArgument(
    private val items: CustomItemRegistry,
) : ArgumentType<String> {

    override fun parse(reader: StringReader): String = readCommandToken(reader)

    override fun <S> listSuggestions(
        context: CommandContext<S>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        val prefix = builder.remaining
        for (id in items.ids().map { it.toString() }.sorted()) {
            if (id.startsWith(prefix)) {
                builder.suggest(id)
            }
        }
        return builder.buildFuture()
    }

    override fun toString(): String = "custom_item"
}
