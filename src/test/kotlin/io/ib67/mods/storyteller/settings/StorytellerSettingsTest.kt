package io.ib67.mods.storyteller.settings

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import net.minecraft.SharedConstants
import net.minecraft.network.chat.Component
import net.minecraft.server.Bootstrap
import net.minecraft.server.packs.PackLocationInfo
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.PathPackResources
import net.minecraft.server.packs.repository.PackSource
import net.minecraft.server.packs.resources.MultiPackResourceManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class StorytellerSettingsTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `settings file provides the default audience selector`() {
        val root = Files.createTempDirectory("storyteller-settings")
        try {
            val file = root.resolve("data/storyteller/settings.json")
            Files.createDirectories(file.parent)
            Files.writeString(file, """{"defaultAudienceSelector": "@a"}""", StandardCharsets.UTF_8)
            withManager(root) { manager ->
                val settings = StorytellerSettingsRegistry().load(manager)
                assertEquals("@a", settings.defaultAudienceSelector.text)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `settings file provides the load function list`() {
        val root = Files.createTempDirectory("storyteller-settings-load")
        try {
            val file = root.resolve("data/storyteller/settings.json")
            Files.createDirectories(file.parent)
            Files.writeString(
                file,
                """{"defaultAudienceSelector":"@a","load":["test:first","test:second"]}""",
                StandardCharsets.UTF_8,
            )
            withManager(root) { manager ->
                val settings = StorytellerSettingsRegistry().load(manager)
                assertEquals(listOf("test:first", "test:second"), settings.load)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `missing load field uses an empty list`() {
        val root = Files.createTempDirectory("storyteller-settings-load-default")
        try {
            val file = root.resolve("data/storyteller/settings.json")
            Files.createDirectories(file.parent)
            Files.writeString(file, """{"defaultAudienceSelector":"@a"}""", StandardCharsets.UTF_8)
            withManager(root) { manager ->
                val settings = StorytellerSettingsRegistry().load(manager)
                assertEquals(emptyList<String>(), settings.load)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `invalid load lists are rejected`() {
        val contents = listOf(
            """{"defaultAudienceSelector":"@a","load":{}}""",
            """{"defaultAudienceSelector":"@a","load":["test:first",1]}""",
            """{"defaultAudienceSelector":"@a","load":[""]}""",
            """{"defaultAudienceSelector":"@a","load":["test:first","test:first"]}""",
        )
        for (content in contents) {
            val root = Files.createTempDirectory("storyteller-settings-load-invalid")
            try {
                val file = root.resolve("data/storyteller/settings.json")
                Files.createDirectories(file.parent)
                Files.writeString(file, content, StandardCharsets.UTF_8)
                withManager(root) { manager ->
                    assertThrows(IllegalArgumentException::class.java) {
                        StorytellerSettingsRegistry().load(manager)
                    }
                }
            } finally {
                root.toFile().deleteRecursively()
            }
        }
    }

    @Test
    fun `missing settings file uses the built-in default`() {
        val root = Files.createTempDirectory("storyteller-settings-missing")
        try {
            withManager(root) { manager ->
                val settings = StorytellerSettingsRegistry().load(manager)
                assertEquals(StorytellerSettings.DEFAULT.defaultAudienceSelector, settings.defaultAudienceSelector)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private fun withManager(root: Path, action: (MultiPackResourceManager) -> Unit) {
        val location = PackLocationInfo("test", Component.literal("test"), PackSource.BUILT_IN, Optional.empty())
        MultiPackResourceManager(PackType.SERVER_DATA, listOf(PathPackResources(location, root))).use(action)
    }
}
