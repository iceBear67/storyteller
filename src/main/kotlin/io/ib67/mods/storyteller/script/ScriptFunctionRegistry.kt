package io.ib67.mods.storyteller.script

import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimplePreparableReloadListener
import net.minecraft.util.profiling.ProfilerFiller
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.PolyglotException
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.io.IOAccess

private const val SCRIPT_DIRECTORY = "scripts"
private const val SCRIPT_EXTENSION = ".mjs"
private const val MODULE_MIME_TYPE = "application/javascript+module"
private const val DEFAULT_EXPORT = "default"

class ScriptFunction internal constructor(
    val id: String,
    val source: Source,
    val exportName: String,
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
            .allowIO(IOAccess.NONE)
            .option("engine.WarnInterpreterOnly", "false")
            .option("js.esm-eval-returns-exports", "true")
            .build()
        try {
            for ((identifier, resource) in resources) {
                val source = Source.newBuilder(
                    "js",
                    resource.readAllAsString(),
                    "script:${identifier.namespace}/${identifier.path}",
                ).mimeType(MODULE_MIME_TYPE)
                    .buildLiteral()
                val exports = try {
                    validationContext.eval(source)
                } catch (exception: PolyglotException) {
                    val location = exception.sourceLocation
                    val position = if (location == null) {
                        ""
                    } else {
                        " at line ${location.startLine}, column ${location.startColumn}"
                    }
                    throw IllegalArgumentException(
                        "Invalid script module '$identifier'$position: ${exception.message}",
                        exception,
                    )
                }
                val exportNames = exports.memberKeys
                require(exportNames.isNotEmpty()) {
                    "Script module '$identifier' exports no functions"
                }
                for (exportName in exportNames) {
                    require(exportName != DEFAULT_EXPORT) {
                        "Script module '$identifier' uses a default export; use a named export instead"
                    }
                    val exported = exports.getMember(exportName)
                    require(exported != null && exported.canExecute()) {
                        "Export '$exportName' in script module '$identifier' is not a function"
                    }
                    val id = "${identifier.namespace}:$exportName"
                    val previous = loaded.put(id, ScriptFunction(id, source, exportName))
                    check(previous == null) {
                        "Duplicate script function ID: $id (${origins[id]}, $identifier)"
                    }
                    origins[id] = identifier
                }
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
