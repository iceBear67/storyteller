package io.ib67.mods.storyteller.settings

import com.google.gson.JsonSyntaxException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StorytellerGlobalConfigTest {

    @Test
    fun `missing file writes the default config`() {
        val root = Files.createTempDirectory("storyteller-global-config")
        try {
            val path = root.resolve("config/storyteller.json")
            val config = StorytellerGlobalConfig.load(path)
            assertFalse(config.announceWorld)
            assertEquals(
                """
                {
                  "announceWorld": false
                }
                """.trimIndent(),
                Files.readString(path),
            )
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `announce world is read from the config file`() {
        val root = Files.createTempDirectory("storyteller-global-config-enabled")
        try {
            val path = root.resolve("config/storyteller.json")
            Files.createDirectories(path.parent)
            Files.writeString(path, """{"announceWorld": true}""", StandardCharsets.UTF_8)
            assertTrue(StorytellerGlobalConfig.load(path).announceWorld)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `missing field uses the default value`() {
        val root = Files.createTempDirectory("storyteller-global-config-default")
        try {
            val path = root.resolve("config/storyteller.json")
            Files.createDirectories(path.parent)
            Files.writeString(path, "{}", StandardCharsets.UTF_8)
            assertFalse(StorytellerGlobalConfig.load(path).announceWorld)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `invalid announce world value is rejected`() {
        val root = Files.createTempDirectory("storyteller-global-config-invalid")
        try {
            val path = root.resolve("config/storyteller.json")
            Files.createDirectories(path.parent)
            Files.writeString(path, """{"announceWorld": 1}""", StandardCharsets.UTF_8)
            assertThrows(JsonSyntaxException::class.java) {
                StorytellerGlobalConfig.load(path)
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
