package io.ib67.mods.storyteller.script

import io.ib67.mods.storyteller.KnownKeys
import io.ib67.mods.storyteller.npc.goal.GoalCondition
import io.ib67.mods.storyteller.settings.StorytellerConfig
import io.ib67.mods.storyteller.state.PlayerState
import io.ib67.mods.storyteller.state.StateView
import io.ib67.mods.storyteller.util.TypedKeyMap
import net.minecraft.commands.CommandSourceStack
import net.minecraft.nbt.CompoundTag
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.HostAccess
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.io.IOAccess
import org.graalvm.polyglot.proxy.ProxyArray
import org.graalvm.polyglot.proxy.ProxyObject

class ScriptFunctionRunner : AutoCloseable {

    private val contextBuilder = Context.newBuilder("js")
        .allowExperimentalOptions(true)
        .allowIO(IOAccess.NONE)
        .option("engine.WarnInterpreterOnly", "false")
        .option("js.esm-eval-returns-exports", "true")
        .allowHostAccess(hostAccess)

    private var context = lazy(contextBuilder::build)

    private val cache = mutableMapOf<String, CachedModule>()

    fun run(
        script: ScriptFunction,
        playerState: PlayerState?,
        globalState: TypedKeyMap,
        param: CompoundTag,
        source: CommandSourceStack,
    ): Int {
        val function = functionFor(script)
        val playerReadView = playerState?.let { StateView(it, null) }
        val mergedView = StateView(playerState, globalState)
        val playerView = playerReadView?.let {
            ScriptStateView(
                it,
                writeTarget = playerState,
                readOnlyNames = KnownKeys.PLAYER_READ_ONLY_KEY_NAMES,
            )
        }
        val globalView = ScriptStateView(globalState, writeTarget = globalState)
        val view = ScriptStateView(mergedView)
        try {
            val result = function.execute(
                arguments(
                    playerView?.proxy(),
                    globalView.proxy(),
                    view.proxy(),
                    ScriptParamView(param).proxy(),
                    ScriptCommandContext(source, source.player, playerState, script.id),
                ),
            )
            return toCommandResult(result)
        } finally {
            playerView?.close()
            globalView.close()
            view.close()
        }
    }

    fun runConfig(script: ScriptFunction, config: StorytellerConfig) {
        functionFor(script).execute(config)
    }

    internal fun compileGoalCondition(expression: String, location: String): GoalCondition {
        val code = "(entity, query, controller, playback) => (\n$expression\n)"
        val closure = context.value.eval(Source.newBuilder("js", code, location).buildLiteral())
        return closure.`as`(GoalCondition::class.java)
    }

    private fun arguments(
        player: ProxyObject?,
        global: ProxyObject,
        view: ProxyObject,
        param: ProxyObject,
        ctx: ProxyObject,
    ): ProxyObject = object : ProxyObject {

        override fun getMember(key: String): Any? = when (key) {
            "player" -> player
            "global" -> global
            "view" -> view
            "param" -> param
            "ctx" -> ctx
            else -> null
        }

        override fun getMemberKeys(): Any = ProxyArray.fromArray(*ARGUMENT_NAMES.toTypedArray())

        override fun hasMember(key: String): Boolean = key in ARGUMENT_NAMES

        override fun putMember(key: String, value: Value) {
            throw IllegalStateException("Script arguments are read-only")
        }

        override fun removeMember(key: String): Boolean {
            throw IllegalStateException("Script arguments are read-only")
        }
    }

    override fun close() {
        context.value.close()
    }

    internal fun reset() {
        cache.clear()
        if (context.isInitialized()) close()
        context = lazy(contextBuilder::build)
    }

    private fun functionFor(script: ScriptFunction): Value {
        val function = moduleFor(script).getMember(script.exportName)
        check(function != null && function.canExecute()) {
            "Script module '${script.source.name}' does not export a function named '${script.exportName}'"
        }
        return function
    }

    private fun moduleFor(script: ScriptFunction): Value {
        val cached = cache[script.source.name]
        if (cached != null && cached.source === script.source) {
            return cached.exports
        }
        val exports = context.value.eval(script.source)
        cache[script.source.name] = CachedModule(script.source, exports)
        return exports
    }

    private fun toCommandResult(result: Value): Int = when {
        result.isNull -> 1
        result.isBoolean -> if (result.asBoolean()) 1 else 0
        result.isNumber && result.fitsInInt() -> result.asInt()
        else -> throw IllegalArgumentException(
            "Script function must return an integer, a boolean, or nothing (result: $result)",
        )
    }

    private class CachedModule(
        val source: Source,
        val exports: Value,
    )

    private companion object {

        val ARGUMENT_NAMES = setOf("player", "global", "view", "param", "ctx")

        val hostAccess: HostAccess = HostAccess.newBuilder()
            .allowPublicAccess(true)
            .allowImplementations(GoalCondition::class.java)
            .denyAccess(Class::class.java)
            .denyAccess(ClassLoader::class.java)
            .denyAccess(Runtime::class.java)
            .denyAccess(System::class.java)
            .denyAccess(Thread::class.java)
            .build()
    }
}
