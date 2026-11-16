package io.ib67.mods.storyteller.commands

import com.google.gson.JsonObject
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.StringReader
import com.mojang.brigadier.exceptions.CommandSyntaxException
import io.ib67.mods.storyteller.item.CustomItemRegistry
import io.ib67.mods.storyteller.item.CustomItemSpec
import net.minecraft.SharedConstants
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.server.permissions.LevelBasedPermissionSet
import net.minecraft.server.permissions.PermissionLevel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class CustomItemArgumentTest {

    private val registry = CustomItemRegistry().apply {
        install(
            mapOf(
                Identifier.parse("test:staff") to spec("test:staff"),
                Identifier.parse("test:sword") to spec("test:sword"),
            ),
        )
    }
    private val argument = CustomItemArgument(registry)

    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `namespaced item is parsed`() {
        assertEquals("test:staff", argument.parse(StringReader("test:staff")))
    }

    @Test
    fun `missing item is rejected`() {
        assertThrows(CommandSyntaxException::class.java) {
            argument.parse(StringReader(""))
        }
    }

    @Test
    fun `registry ids are suggested`() {
        val source = Commands.createCompilationContext(LevelBasedPermissionSet.forLevel(PermissionLevel.ALL))
        val dispatcher = CommandDispatcher<CommandSourceStack>()
        dispatcher.register(Commands.literal("give").then(Commands.argument("item", argument)))
        val parse = dispatcher.parse("give test:", source)
        val texts = dispatcher.getCompletionSuggestions(parse).join().list.map { it.text }
        assertEquals(listOf("test:staff", "test:sword"), texts)
    }

    private fun spec(id: String): CustomItemSpec =
        CustomItemSpec(
            id = Identifier.parse(id),
            base = Identifier.parse("minecraft:paper"),
            model = Identifier.parse("test:model"),
            components = JsonObject(),
        )
}
