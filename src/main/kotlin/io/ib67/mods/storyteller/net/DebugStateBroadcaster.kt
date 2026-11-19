package io.ib67.mods.storyteller.net

import io.ib67.mods.storyteller.DebugToggleEvent
import io.ib67.mods.storyteller.DebugToggled
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.listen
import io.ib67.mods.storyteller.event.listenFabric
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.server.MinecraftServer

class DebugStateBroadcaster(
    private val debugToggle: DebugToggleEvent,
    events: EventBus,
) {

    private var server: MinecraftServer? = null

    init {
        events.listenFabric(ServerLifecycleEvents.ServerStarted { server = it })
        events.listenFabric(ServerLifecycleEvents.ServerStopped { server = null })
        events.listen<DebugToggled> { broadcast(it.enabled) }
        events.listenFabric(ServerPlayConnectionEvents.Join { listener, _, _ ->
            ServerPlayNetworking.send(listener.getPlayer(), DebugStatePayload(debugToggle.enabled))
        })
    }

    private fun broadcast(enabled: Boolean) {
        val current = server ?: return
        for (player in current.playerList.players) {
            ServerPlayNetworking.send(player, DebugStatePayload(enabled))
        }
    }
}
