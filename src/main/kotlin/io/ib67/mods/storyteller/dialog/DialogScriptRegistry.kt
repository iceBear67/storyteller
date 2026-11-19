package io.ib67.mods.storyteller.dialog

import io.ib67.mods.storyteller.dialog.pass.CommandTokenPass
import io.ib67.mods.storyteller.dialog.pass.DialogScriptPass
import io.ib67.mods.storyteller.dialog.pass.WaitActionPass
import io.ib67.mods.storyteller.settings.StorytellerSettings
import io.ib67.kiwi.event.HierarchyEventBus
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.publish
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimplePreparableReloadListener
import net.minecraft.util.profiling.ProfilerFiller

class DialogScriptRegistry(
    internal val events: EventBus,
    private val settingsSource: (ResourceManager) -> StorytellerSettings,
) : SimplePreparableReloadListener<Map<String, DialogScript>>() {

    constructor(settingsSource: (ResourceManager) -> StorytellerSettings = { StorytellerSettings.DEFAULT }) :
        this(HierarchyEventBus(), settingsSource)

    private data class Snapshot(
        val rawScripts: Map<String, DialogScript>,
        val scripts: Map<String, DialogScript>,
        val checksum: String,
    )

    @Volatile
    private var snapshot = EMPTY

    @Synchronized
    internal fun reset() {
        snapshot = EMPTY
    }

    internal val scriptsChecksum: String
        get() = snapshot.checksum

    @Synchronized
    fun register(script: DialogScript) {
        check(script.id !in snapshot.rawScripts) { "Duplicate DialogScript ID: ${script.id}" }
        install(LinkedHashMap(snapshot.rawScripts).apply { put(script.id, script) })
    }

    fun get(id: String): DialogScript? = snapshot.scripts[id]

    internal fun scriptsSnapshot(): Map<String, DialogScript> = snapshot.scripts

    override fun prepare(manager: ResourceManager, profiler: ProfilerFiller): Map<String, DialogScript> =
        load(manager)

    @Synchronized
    override fun apply(preparations: Map<String, DialogScript>, manager: ResourceManager, profiler: ProfilerFiller) {
        install(preparations)
    }

    private fun install(rawScripts: Map<String, DialogScript>) {
        val checksum = DialogScriptChecksum.compute(rawScripts)
        val builder = CommandTokenRegistry.builder()
        val scripts = applyPasses(rawScripts, builder)
        val previous = snapshot.checksum
        events.publish(DialogScriptReloadEvent(previous, checksum))
        CommandTokenRegistry.install(builder)
        snapshot = Snapshot(rawScripts, scripts, checksum)
    }

    private fun applyPasses(
        rawScripts: Map<String, DialogScript>,
        builder: CommandTokenRegistry.Builder,
    ): Map<String, DialogScript> {
        val passes: List<DialogScriptPass> =
            listOf(WaitActionPass(), CommandTokenPass(builder))
                .sortedByDescending { it.priority }
        return rawScripts.mapValues { (_, script) ->
            passes.fold(script) { current, pass -> pass.apply(current) }
        }
    }

    internal fun load(manager: ResourceManager): Map<String, DialogScript> {
        // ResourceLoader.addListenerOrdering 仅约束 apply 阶段的执行顺序，各监听器的 prepare 阶段并发运行；
        // 在此处直接从当前 ResourceManager 同步读取设置后再构造解析器，确保脚本解析始终使用本轮重载的设置。
        val settings = settingsSource(manager)
        val parser = DialogParser { settings.defaultAudienceSelector }
        val loaded = linkedMapOf<String, DialogScript>()
        val resources = manager.listResources(DIALOG_DIRECTORY) { id -> id.path.endsWith(DIALOG_EXTENSION) }
        for ((identifier, resource) in resources) {
            val id = scriptId(identifier)
            val script = parser.parseDialogs(resource.readAllAsString(), id)
            check(loaded.put(id, script) == null) { "Duplicate DialogScript ID: $id ($identifier)" }
        }
        return loaded
    }

    private fun scriptId(identifier: Identifier): String =
        identifier.path
            .removePrefix("$DIALOG_DIRECTORY/")
            .removeSuffix(DIALOG_EXTENSION)

    private companion object {
        val EMPTY = Snapshot(emptyMap(), emptyMap(), DialogScriptChecksum.compute(emptyMap()))
        const val DIALOG_DIRECTORY = "dialog"
        const val DIALOG_EXTENSION = ".txt"
    }
}
