package io.ib67.mods.storyteller.net

import io.ib67.mods.storyteller.DebugToggleEvent
import net.fabricmc.fabric.api.event.Event
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.server.MinecraftServer

class DebugStateBroadcaster(
    private val debugToggle: DebugToggleEvent,
    serverStarted: Event<ServerLifecycleEvents.ServerStarted>,
    join: Event<ServerPlayConnectionEvents.Join>,
) {

    private var server: MinecraftServer? = null

    init {
        serverStarted.register { server = it }
        debugToggle.register(::broadcast)
        join.register { listener, _, _ ->
            ServerPlayNetworking.send(listener.getPlayer(), DebugStatePayload(debugToggle.enabled))
        }
    }

    private fun broadcast(enabled: Boolean) {
        val current = server ?: return
        for (player in current.playerList.players) {
            ServerPlayNetworking.send(player, DebugStatePayload(enabled))
        }
    }
}
