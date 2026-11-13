package io.ib67.mods.storyteller.commands

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.ArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.ib67.mods.storyteller.dialog.DialogScriptRegistry
import io.ib67.mods.storyteller.dialog.session.DialogDirector
import java.util.concurrent.CompletableFuture
import net.minecraft.commands.CommandSourceStack

class DialogRefArgument(
    private val dialogScripts: DialogScriptRegistry,
    private val director: DialogDirector? = null,
) : ArgumentType<String> {

    override fun parse(reader: StringReader): String = readCommandToken(reader)

    override fun <S> listSuggestions(
        context: CommandContext<S>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        val prefix = builder.remaining
        val currentScriptId = (context.source as? CommandSourceStack)
            ?.player
            ?.let { director?.currentFrame(it)?.scriptId }
        val refs = mutableSetOf<String>()
        for ((scriptId, script) in dialogScripts.scriptsSnapshot()) {
            if (scriptId == currentScriptId) {
                refs += script.defaultDialog.id
                refs += script.subDialogs.keys
            }
            refs += "$scriptId:${script.defaultDialog.id}"
            for (dialogId in script.subDialogs.keys) {
                refs += "$scriptId:$dialogId"
            }
        }
        for (ref in refs) {
            if (ref.startsWith(prefix)) {
                builder.suggest(ref)
            }
        }
        return builder.buildFuture()
    }

    override fun toString(): String = "dialog_ref"
}
