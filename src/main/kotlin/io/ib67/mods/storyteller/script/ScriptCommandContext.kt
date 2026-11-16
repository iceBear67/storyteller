package io.ib67.mods.storyteller.script

import io.ib67.mods.storyteller.dialog.session.DialogFrame
import io.ib67.mods.storyteller.state.PlayerState
import net.minecraft.commands.CommandSourceStack
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyArray
import org.graalvm.polyglot.proxy.ProxyObject

class ScriptCommandContext(
    private val source: CommandSourceStack,
    private val player: ServerPlayer?,
    private val playerState: PlayerState?,
    private val scriptId: String,
) : ProxyObject {

    private val frame: DialogFrame? = playerState?.currentFrame

    val server: MinecraftServer?
        get() = source.server

    override fun getMember(key: String): Any? = when (key) {
        "source" -> source
        "player" -> player
        "server" -> server
        "scriptId" -> scriptId
        "frame" -> frame?.let { FrameView(it, playerState) }
        else -> null
    }

    override fun getMemberKeys(): Any = ProxyArray.fromArray("source", "player", "server", "scriptId", "frame")

    override fun hasMember(key: String): Boolean = key in MEMBERS

    override fun putMember(key: String, value: Value) {
        throw IllegalStateException("ctx is read-only")
    }

    override fun removeMember(key: String): Boolean {
        throw IllegalStateException("ctx is read-only")
    }

    private class FrameView(
        private val frame: DialogFrame,
        private val playerState: PlayerState?,
    ) : ProxyObject {

        override fun getMember(key: String): Any? = when (key) {
            "scriptId" -> frame.scriptId
            "dialogId" -> frame.dialogId
            "actionIndex" -> frame.actionIndex
            "actionTicks" -> frame.actionTicks
            "intervalTicks" -> frame.intervalTicks
            "nextActionTick" -> frame.nextActionTick
            else -> null
        }

        override fun getMemberKeys(): Any = ProxyArray.fromArray(*FRAME_MEMBERS.toTypedArray())

        override fun hasMember(key: String): Boolean = key in FRAME_MEMBERS

        override fun putMember(key: String, value: Value) {
            check(key == "intervalTicks") { "Dialog frame member is read-only: $key" }
            check(value.isNumber && value.fitsInLong()) { "Dialog frame intervalTicks requires an integer value" }
            val ticks = value.asLong()
            check(ticks >= 0) { "Dialog interval cannot be negative" }
            frame.intervalTicks = ticks
            // The frame is stored inside PlayerState, so direct mutation must mark the owning state dirty.
            playerState?.markDirty()
        }

        override fun removeMember(key: String): Boolean {
            throw IllegalStateException("Dialog frame members cannot be removed")
        }

        private companion object {
            val FRAME_MEMBERS = listOf(
                "scriptId",
                "dialogId",
                "actionIndex",
                "actionTicks",
                "intervalTicks",
                "nextActionTick",
            )
        }
    }

    private companion object {
        val MEMBERS = setOf("source", "player", "server", "scriptId", "frame")
    }
}
