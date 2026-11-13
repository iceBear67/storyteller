package io.ib67.mods.storyteller.commands

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.ArgumentType

class ScriptFunctionArgument : ArgumentType<String> {

    override fun parse(reader: StringReader): String = readCommandToken(reader)

    override fun toString(): String = "script_function"
}
