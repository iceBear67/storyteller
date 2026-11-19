package io.ib67.mods.storyteller.settings

import io.ib67.mods.storyteller.script.ScriptFunctionRegistry
import io.ib67.mods.storyteller.script.ScriptFunctionRunner
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimplePreparableReloadListener
import net.minecraft.util.profiling.ProfilerFiller
import org.graalvm.polyglot.PolyglotException

class StorytellerConfigLoader(
    private val settings: StorytellerSettingsRegistry,
    private val scripts: ScriptFunctionRegistry,
    private val runner: ScriptFunctionRunner,
) : SimplePreparableReloadListener<Unit>() {

    @Volatile
    var current: StorytellerConfig = StorytellerConfig(StorytellerSettings.DEFAULT.defaultAudienceSelector)
        private set

    internal var serverRunning = false

    internal fun reset() {
        serverRunning = false
        runner.reset()
        current = StorytellerConfig(StorytellerSettings.DEFAULT.defaultAudienceSelector)
    }

    override fun prepare(manager: ResourceManager, profiler: ProfilerFiller) = Unit

    override fun apply(preparations: Unit, manager: ResourceManager, profiler: ProfilerFiller) {
        // Initial pack loads can also run during world creation, before a server starts.
        if (!serverRunning) runner.reset()
        val config = StorytellerConfig(settings.current.defaultAudienceSelector)
        for (id in settings.current.load) {
            val function = scripts.get(id)
                ?: throw IllegalStateException("settings.json load references unknown script function: $id")
            try {
                runner.runConfig(function, config)
            } catch (exception: PolyglotException) {
                throw IllegalStateException("Script function '$id' failed while loading settings", exception)
            }
        }
        current = config
    }

    companion object {
        val ID: Identifier = Identifier.fromNamespaceAndPath("storyteller", "settings_load")
    }
}
