package io.ib67.mods.storyteller.script

import io.ib67.mods.storyteller.state.PlayerState
import io.ib67.mods.storyteller.util.TypedKeyMap
import net.minecraft.commands.CommandSourceStack
import net.minecraft.nbt.CompoundTag
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.HostAccess
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value

class ScriptFunctionRunner : AutoCloseable {

    private val context: Context = Context.newBuilder("js")
        .allowExperimentalOptions(true)
        .option("engine.WarnInterpreterOnly", "false")
        .allowHostAccess(hostAccess)
        .build()

    private val cache = mutableMapOf<String, CachedScript>()

    fun run(
        script: ScriptFunction,
        state: PlayerState?,
        globalState: TypedKeyMap,
        param: CompoundTag,
        source: CommandSourceStack,
    ): Int {
        val function = functionFor(script)
        val stateView = state?.let { ScriptStateView(it, PLAYER_STATE_READ_ONLY_KEYS) }
        val globalView = ScriptStateView(globalState, emptySet())
        try {
            val result = function.execute(
                stateView?.proxy(),
                globalView.proxy(),
                ScriptParamView(param).proxy(),
                ScriptCommandContext(source, source.player, script.id),
            )
            return toCommandResult(result)
        } finally {
            stateView?.close()
            globalView.close()
        }
    }

    override fun close() {
        context.close()
    }

    private fun functionFor(script: ScriptFunction): Value {
        val cached = cache[script.id]
        if (cached != null && cached.source === script.source) {
            return cached.function
        }
        val function = context.eval(script.source)
        check(function.canExecute()) { "Script function '${script.id}' did not evaluate to a function" }
        cache[script.id] = CachedScript(script.source, function)
        return function
    }

    private fun toCommandResult(result: Value): Int = when {
        result.isNull -> 1
        result.isBoolean -> if (result.asBoolean()) 1 else 0
        result.isNumber && result.fitsInInt() -> result.asInt()
        else -> throw IllegalArgumentException(
            "Script function must return an integer, a boolean, or nothing (result: $result)",
        )
    }

    private class CachedScript(
        val source: Source,
        val function: Value,
    )

    private companion object {

        val hostAccess: HostAccess = HostAccess.newBuilder()
            .allowPublicAccess(true)
            .denyAccess(Class::class.java)
            .denyAccess(ClassLoader::class.java)
            .denyAccess(Runtime::class.java)
            .denyAccess(System::class.java)
            .denyAccess(Thread::class.java)
            .build()
    }
}
