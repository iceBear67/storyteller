package io.ib67.mods.storyteller.event

import io.ib67.kiwi.event.api.EventBus
import io.ib67.kiwi.routine.Interruption
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.event.player.AttackBlockCallback
import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.fabricmc.fabric.api.event.player.BlockEvents
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.world.InteractionResult

@PublishedApi
internal class FabricCall<C>(val invoke: (C) -> Unit)

inline fun <reified C> EventBus.listenFabric(callback: C, priority: Int = 0) =
    listen<FabricCall<C>>(priority) { it.invoke(callback) }

inline fun <reified C> EventBus.publishFabric(noinline invoke: (C) -> Unit) =
    publish(FabricCall(invoke))

internal inline fun <reified C, R> EventBus.interact(
    pass: R,
    crossinline invoke: (C) -> R,
): R {
    var result = pass
    publishFabric<C> {
        result = invoke(it)
        if (result != pass) throw Interruption.INTERRUPTION
    }
    return result
}

internal class FabricEvents(events: EventBus) {
    init {
        ServerLifecycleEvents.SERVER_STARTING.register { server ->
            events.publishFabric<ServerLifecycleEvents.ServerStarting> { it.onServerStarting(server) }
        }
        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            events.publishFabric<ServerLifecycleEvents.ServerStarted> { it.onServerStarted(server) }
        }
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register { server, manager, success ->
            events.publishFabric<ServerLifecycleEvents.EndDataPackReload> { it.endDataPackReload(server, manager, success) }
        }
        ServerLifecycleEvents.BEFORE_SAVE.register { server, flush, force ->
            events.publishFabric<ServerLifecycleEvents.BeforeSave> { it.onBeforeSave(server, flush, force) }
        }
        ServerLifecycleEvents.SERVER_STOPPING.register { server ->
            events.publishFabric<ServerLifecycleEvents.ServerStopping> { it.onServerStopping(server) }
        }
        ServerLifecycleEvents.SERVER_STOPPED.register { server ->
            events.publishFabric<ServerLifecycleEvents.ServerStopped> { it.onServerStopped(server) }
        }
        ServerTickEvents.END_SERVER_TICK.register { server ->
            events.publishFabric<ServerTickEvents.EndTick> { it.onEndTick(server) }
        }
        ServerPlayConnectionEvents.JOIN.register { handler, sender, server ->
            events.publishFabric<ServerPlayConnectionEvents.Join> { it.onPlayReady(handler, sender, server) }
        }
        ServerPlayConnectionEvents.DISCONNECT.register { handler, server ->
            events.publishFabric<ServerPlayConnectionEvents.Disconnect> { it.onPlayDisconnect(handler, server) }
        }
        CommandRegistrationCallback.EVENT.register { dispatcher, context, selection ->
            events.publishFabric<CommandRegistrationCallback> { it.register(dispatcher, context, selection) }
        }
        PlayerBlockBreakEvents.BEFORE.register { level, player, pos, state, entity ->
            events.interact(true) { it: PlayerBlockBreakEvents.Before -> it.beforeBlockBreak(level, player, pos, state, entity) }
        }
        PlayerBlockBreakEvents.AFTER.register { level, player, pos, state, entity ->
            events.publishFabric<PlayerBlockBreakEvents.After> { it.afterBlockBreak(level, player, pos, state, entity) }
        }
        UseItemCallback.EVENT.register { player, level, hand ->
            events.interact(InteractionResult.PASS) { it: UseItemCallback -> it.interact(player, level, hand) }
        }
        UseBlockCallback.EVENT.register { player, level, hand, hit ->
            events.interact(InteractionResult.PASS) { it: UseBlockCallback -> it.interact(player, level, hand, hit) }
        }
        UseEntityCallback.EVENT.register { player, level, hand, entity, hit ->
            events.interact(InteractionResult.PASS) { it: UseEntityCallback -> it.interact(player, level, hand, entity, hit) }
        }
        AttackEntityCallback.EVENT.register { player, level, hand, entity, hit ->
            events.interact(InteractionResult.PASS) { it: AttackEntityCallback -> it.interact(player, level, hand, entity, hit) }
        }
        AttackBlockCallback.EVENT.register { player, level, hand, pos, direction ->
            events.interact(InteractionResult.PASS) { it: AttackBlockCallback -> it.interact(player, level, hand, pos, direction) }
        }
        BlockEvents.USE_ITEM_ON.register { stack, state, level, pos, player, hand, hit ->
            events.interact(null) { it: BlockEvents.UseItemOnCallback -> it.useItemOn(stack, state, level, pos, player, hand, hit) }
        }
    }
}
