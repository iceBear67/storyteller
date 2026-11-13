package io.ib67.mods.storyteller.commands

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.exceptions.CommandSyntaxException

internal fun readCommandToken(reader: StringReader): String {
    val start = reader.cursor
    while (reader.canRead() && !reader.peek().isWhitespace()) {
        reader.skip()
    }
    if (reader.cursor == start) {
        throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(reader)
    }
    return reader.string.substring(start, reader.cursor)
}
