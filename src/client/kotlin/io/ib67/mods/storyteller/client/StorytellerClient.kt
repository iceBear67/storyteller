package io.ib67.mods.storyteller.client

import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.net.DebugStatePayload
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.minecraft.client.renderer.entity.EntityRenderers
import net.minecraft.client.renderer.entity.NoopRenderer
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType

class StorytellerClient : ClientModInitializer {

    private val debugState = DebugState()

    override fun onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(DebugStatePayload.TYPE) { payload, _ ->
            debugState.set(payload.enabled)
        }
        registerNoopRenderer("collision_trigger")
        registerNoopRenderer("interact_trigger")
        registerNoopRenderer("block_trigger")
        registerCharacterRenderer()
        TriggerDebugRenderer(debugState, LevelRenderEvents.BEFORE_GIZMOS)
    }

    @Suppress("UNCHECKED_CAST")
    private fun registerCharacterRenderer() {
        val type = BuiltInRegistries.ENTITY_TYPE.getValue(
            Identifier.fromNamespaceAndPath("storyteller", "character"),
        ) as EntityType<Character>
        EntityRenderers.register(type) { context -> CharacterRenderer(context, debugState) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun registerNoopRenderer(id: String) {
        val type = BuiltInRegistries.ENTITY_TYPE.getValue(
            Identifier.fromNamespaceAndPath("storyteller", id),
        ) as EntityType<Entity>
        EntityRenderers.register(type) { context -> NoopRenderer(context) }
    }
}
