package io.ib67.mods.storyteller

import com.google.gson.JsonObject
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.StandardSocketOptions
import java.nio.charset.StandardCharsets
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.listenFabric
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.minecraft.SharedConstants
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.storage.LevelResource

class WorldAnnouncementBroadcaster(
    events: EventBus,
) {

    private var ticksUntilAnnouncement = 0

    private var socket: MulticastSocket? = null

    init {
        events.listenFabric(ServerTickEvents.EndTick(::onServerTick))
        events.listenFabric(ServerLifecycleEvents.ServerStopped {
            socket?.close()
            socket = null
            ticksUntilAnnouncement = 0
        })
    }

    private fun onServerTick(server: MinecraftServer) {
        if (!Storyteller.debugToggle.enabled) {
            ticksUntilAnnouncement = 0
            return
        }
        if (ticksUntilAnnouncement > 0) {
            ticksUntilAnnouncement--
            return
        }
        ticksUntilAnnouncement = 20
        announce(server)
    }

    private fun announce(server: MinecraftServer) {
        val message = JsonObject().apply {
            addProperty("type", "storyteller.world")
            addProperty("worldName", server.worldData.levelName)
            addProperty("worldPath", server.getWorldPath(LevelResource.ROOT).toAbsolutePath().toString())
            addProperty("gameVersion", SharedConstants.getCurrentVersion().name())
        }
        val bytes = message.toString().toByteArray(StandardCharsets.UTF_8)
        multicastSocket().send(
            DatagramPacket(bytes, bytes.size, InetAddress.getByName("239.255.67.83"), 25585),
        )
    }

    private fun multicastSocket(): MulticastSocket {
        socket?.let { return it }
        val created = MulticastSocket().apply {
            networkInterface = requireNotNull(
                NetworkInterface.getByInetAddress(InetAddress.getByName("127.0.0.1")),
            ) { "Loopback network interface is unavailable" }
            timeToLive = 0
            setOption(StandardSocketOptions.IP_MULTICAST_LOOP, false)
        }
        socket = created
        return created
    }
}
