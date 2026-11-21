package io.ib67.mods.storyteller.settings

import com.google.gson.GsonBuilder
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path

data class StorytellerGlobalConfig(
    val announceWorld: Boolean = false,
) {

    companion object {
        private val GSON = GsonBuilder().setPrettyPrinting().create()

        fun load(
            path: Path = FabricLoader.getInstance().configDir.resolve("storyteller.json"),
        ): StorytellerGlobalConfig {
            if (Files.notExists(path)) {
                val defaults = StorytellerGlobalConfig()
                Files.createDirectories(path.parent)
                Files.writeString(path, GSON.toJson(defaults))
                return defaults
            }
            return GSON.fromJson(Files.readString(path), StorytellerGlobalConfig::class.java)
        }
    }
}
