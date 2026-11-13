package io.ib67.mods.storyteller.client

class DebugState {

    @Volatile
    var enabled: Boolean = false
        private set

    fun set(enabled: Boolean) {
        this.enabled = enabled
    }
}
