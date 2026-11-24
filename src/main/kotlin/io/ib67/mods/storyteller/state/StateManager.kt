package io.ib67.mods.storyteller.state

import io.ib67.mods.storyteller.dialog.DialogScriptRegistry
import io.ib67.mods.storyteller.util.EventPublishingMap
import io.ib67.mods.storyteller.dialog.DialogScriptReloadEvent
import io.ib67.mods.storyteller.event.listen
import io.ib67.mods.storyteller.event.listenFabric
import io.ib67.mods.storyteller.event.publish
import io.ib67.mods.storyteller.util.TypedKeyMap
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.BeforeSave
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStarting
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStopped
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStopping
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.storage.LevelResource

private const val STATE_DIRECTORY = "storyteller"
private const val PLAYER_DIRECTORY = "players"
private const val GLOBAL_FILE = "global.nbt"

class StateManager(
    private val dialogScripts: DialogScriptRegistry,
) {

    private val playerStates = mutableMapOf<UUID, PlayerState>()

    private var worldDirectory: Path? = null

    private val events = dialogScripts.events

    var globalState: TypedKeyMap = TypedKeyMap(EventPublishingMap(events::publish))
        private set

    var checkCommandScope: Boolean = true

    init {
        installInternalStateGuards(events) { globalState }
        events.listenFabric(ServerStarting { openWorld(it.getWorldPath(LevelResource.DATA)) })
        events.listenFabric(BeforeSave { _, _, _ -> saveDirty() })
        events.listenFabric(ServerStopping { saveDirty() })
        events.listenFabric(ServerStopped { closeWorld() })
        events.listenFabric(ServerPlayConnectionEvents.Join { listener, _, _ -> onJoin(listener.player) })
        events.listenFabric(ServerPlayConnectionEvents.Disconnect { listener, _ -> onLeave(listener.player) })
        events.listen<DialogScriptReloadEvent> { onDialogScriptsReloaded(it.previousChecksum, it.currentChecksum) }
    }

    fun playerState(player: ServerPlayer): PlayerState = playerStates.getOrPut(player.uuid) {
        load(playerFile(checkNotNull(worldDirectory), player.uuid), PlayerState())
    }

    fun view(player: ServerPlayer): StateView = StateView(playerState(player), globalState)

    internal fun resetPlayerState(player: ServerPlayer) {
        playerState(player).resetAll(dialogScripts.scriptsChecksum)
    }

    internal fun resetGlobalState() {
        globalState.clear()
    }

    internal fun resetAllStates() {
        resetGlobalState()
        val checksum = dialogScripts.scriptsChecksum
        for (state in playerStates.values) {
            state.resetAll(checksum)
        }
        val playersDir = worldDirectory?.resolve(PLAYER_DIRECTORY) ?: return
        if (!Files.isDirectory(playersDir)) {
            return
        }
        val activeFiles = playerStates.keys.mapTo(HashSet()) { "$it.nbt" }
        Files.newDirectoryStream(playersDir, "*.nbt").use { stream ->
            for (file in stream) {
                if (file.fileName.toString() !in activeFiles) {
                    Files.deleteIfExists(file)
                }
            }
        }
    }

    internal fun openWorld(dataDirectory: Path) {
        val root = dataDirectory.resolve(STATE_DIRECTORY)
        Files.createDirectories(root.resolve(PLAYER_DIRECTORY))
        resetState()
        load(root.resolve(GLOBAL_FILE), globalState)
        worldDirectory = root
    }

    internal fun closeWorld() {
        worldDirectory = null
        resetState()
    }

    private fun resetState() {
        playerStates.clear()
        globalState = TypedKeyMap(EventPublishingMap(events::publish))
        checkCommandScope = true
    }

    private fun onJoin(player: ServerPlayer) {
        playerState(player).useScriptChecksum(dialogScripts.scriptsChecksum)
    }

    private fun onLeave(player: ServerPlayer) {
        val state = playerStates.remove(player.uuid) ?: return
        saveIfDirty(playerFile(checkNotNull(worldDirectory), player.uuid), state)
    }

    private fun onDialogScriptsReloaded(previousChecksum: String, currentChecksum: String) {
        if (previousChecksum == currentChecksum) {
            return
        }
        for (state in playerStates.values) {
            state.useScriptChecksum(currentChecksum)
        }
    }

    internal fun saveDirty() {
        val root = worldDirectory ?: return
        saveIfDirty(root.resolve(GLOBAL_FILE), globalState)
        for ((uuid, state) in playerStates) {
            saveIfDirty(playerFile(root, uuid), state)
        }
    }

    private fun playerFile(root: Path, uuid: UUID): Path = root.resolve(PLAYER_DIRECTORY).resolve("$uuid.nbt")

    private fun <T : TypedKeyMap> load(file: Path, target: T): T {
        if (Files.exists(file)) {
            val tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap())
            TypedKeyMapCodec.decodeInto(tag, target)
        }
        target.markClean()
        return target
    }

    private fun saveIfDirty(file: Path, state: TypedKeyMap) {
        if (!state.dirty) {
            return
        }
        val tag = TypedKeyMapCodec.encode(state)
        Files.createDirectories(file.parent)
        val temporary = file.resolveSibling("${file.fileName}.tmp")
        NbtIo.writeCompressed(tag, temporary)
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        state.markClean()
    }
}
