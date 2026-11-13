package io.ib67.mods.storyteller.script

import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimplePreparableReloadListener
import net.minecraft.util.profiling.ProfilerFiller
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.PolyglotException
import org.graalvm.polyglot.Source

private const val SCRIPT_DIRECTORY = "scripts"
private const val SCRIPT_EXTENSION = ".js"

class ScriptFunction internal constructor(
    val id: String,
    val source: Source,
)

class ScriptFunctionRegistry : SimplePreparableReloadListener<Map<String, ScriptFunction>>() {

    @Volatile
    private var snapshot: Map<String, ScriptFunction> = emptyMap()

    override fun prepare(manager: ResourceManager, profiler: ProfilerFiller): Map<String, ScriptFunction> =
        load(manager)

    internal fun load(manager: ResourceManager): Map<String, ScriptFunction> {
        val loaded = linkedMapOf<String, ScriptFunction>()
        val origins = mutableMapOf<String, Identifier>()
        val resources = manager.listResources(SCRIPT_DIRECTORY) { it.path.endsWith(SCRIPT_EXTENSION) }
        val validationContext = Context.newBuilder("js")
            .allowExperimentalOptions(true)
            .option("engine.WarnInterpreterOnly", "false")
            .build()
        try {
            for ((identifier, resource) in resources) {
                val id = identifier.path
                    .removePrefix("$SCRIPT_DIRECTORY/")
                    .removeSuffix(SCRIPT_EXTENSION)
                val wrapped = "(function (state, globalState, param, ctx) {\"use strict\";\n" +
                    resource.readAllAsString() +
                    "\n})"
                val source = Source.newBuilder("js", wrapped, "script:$id").buildLiteral()
                try {
                    validationContext.parse(source)
                } catch (exception: PolyglotException) {
                    val location = exception.sourceLocation
                    val position = if (location == null) {
                        ""
                    } else {
                        " at line ${location.startLine}, column ${location.startColumn}"
                    }
                    throw IllegalArgumentException(
                        "Invalid script function '$id'$position: ${exception.message}",
                        exception,
                    )
                }
                val previous = loaded.put(id, ScriptFunction(id, source))
                check(previous == null) {
                    "Duplicate script function ID: $id (${origins[id]}, $identifier)"
                }
                origins[id] = identifier
            }
        } finally {
            validationContext.close()
        }
        return loaded
    }

    @Synchronized
    override fun apply(
        preparations: Map<String, ScriptFunction>,
        manager: ResourceManager,
        profiler: ProfilerFiller,
    ) {
        install(preparations)
    }

    @Synchronized
    internal fun install(preparations: Map<String, ScriptFunction>) {
        snapshot = preparations.toMap()
    }

    fun get(id: String): ScriptFunction? = snapshot[id]

    fun ids(): Set<String> = snapshot.keys

    companion object {
        val ID: Identifier = Identifier.fromNamespaceAndPath("storyteller", "script_functions")
    }
}
