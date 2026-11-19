package io.ib67.mods.storyteller.dialog.session

import io.ib67.mods.storyteller.dialog.Action
import net.minecraft.server.level.ServerPlayer

data class ActionTickContext(
    val player: ServerPlayer,
    val frame: DialogFrame,
    val action: Action,
    val ticksSinceAction: Int,
)

