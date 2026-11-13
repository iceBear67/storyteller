package io.ib67.mods.storyteller.dialog.session

import io.ib67.mods.storyteller.dialog.Action
import net.minecraft.server.level.ServerPlayer

data class ActionTickContext(
    val player: ServerPlayer,
    val frame: DialogFrame,
    val action: Action,
    val ticksSinceAction: Int,
)

fun interface ActionTickListener {
    fun onActionTick(context: ActionTickContext)
}

class ActionTickEvent {

    private val listeners = mutableListOf<ActionTickListener>()

    fun register(listener: ActionTickListener) {
        listeners += listener
    }

    internal fun fire(context: ActionTickContext) {
        for (listener in listeners) {
            listener.onActionTick(context)
        }
    }
}
