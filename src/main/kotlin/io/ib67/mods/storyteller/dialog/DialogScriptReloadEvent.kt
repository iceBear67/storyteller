package io.ib67.mods.storyteller.dialog

data class DialogScriptReloadEvent(val previousChecksum: String, val currentChecksum: String)
