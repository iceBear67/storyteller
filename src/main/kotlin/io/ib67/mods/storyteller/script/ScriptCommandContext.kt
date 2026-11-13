package io.ib67.mods.storyteller.script

import net.minecraft.commands.CommandSourceStack
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyArray
import org.graalvm.polyglot.proxy.ProxyObject

class ScriptCommandContext(
    private val source: CommandSourceStack,
    private val player: ServerPlayer?,
    private val scriptId: String,
) : ProxyObject {

    val server: MinecraftServer?
        get() = source.server

    override fun getMember(key: String): Any? = when (key) {
        "source" -> source
        "player" -> player
        "server" -> server
        "scriptId" -> scriptId
        else -> null
    }

    override fun getMemberKeys(): Any = ProxyArray.fromArray("source", "player", "server", "scriptId")

    override fun hasMember(key: String): Boolean = key in MEMBERS

    override fun putMember(key: String, value: Value) {
        throw IllegalStateException("ctx is read-only")
    }

    override fun removeMember(key: String): Boolean {
        throw IllegalStateException("ctx is read-only")
    }

    private companion object {
        val MEMBERS = setOf("source", "player", "server", "scriptId")
    }
}
