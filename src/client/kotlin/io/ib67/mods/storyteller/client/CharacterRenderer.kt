package io.ib67.mods.storyteller.client

import com.mojang.blaze3d.vertex.PoseStack
import io.ib67.mods.storyteller.entity.Character
import net.minecraft.client.entity.ClientMannequin
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.Level

class CharacterRenderer(
    context: EntityRendererProvider.Context,
    private val debugState: DebugState,
) : EntityRenderer<Character, CharacterRenderState>(context) {

    private val skinCache = context.playerSkinRenderCache
    private val geoRenderer = CharacterGeoRenderer(context)
    private val proxies = mutableMapOf<String, Entity>()
    private var proxyLevel: Level? = null

    override fun createRenderState(): CharacterRenderState = CharacterRenderState()

    override fun extractRenderState(entity: Character, state: CharacterRenderState, partialTicks: Float) {
        super.extractRenderState(entity, state, partialTicks)
        state.modelId = entity.modelId
        state.visible = !entity.isInvisible
        if (debugState.enabled) {
            state.outlineColor = ARGB.opaque(entity.teamColor)
        }
        state.geoState = null;
        state.proxyState = null
         if (state.visible && entity.geckoModel != null) {
             state.geoState = geoRenderer.createRenderState(entity, partialTicks).also {
                it.nameTag = null
                it.scoreText = null
                it.outlineColor = state.outlineColor
            }
        }
        if (state.visible && state.geoState == null) {
            state.proxyState = extractProxy(entity, state, partialTicks)
        }
        if (!state.visible) {
            state.nameTag = null
        }
    }

    override fun submit(
        state: CharacterRenderState,
        poseStack: PoseStack,
        submitNodeCollector: SubmitNodeCollector,
        camera: CameraRenderState,
    ) {
        state.proxyState?.let {
            entityRenderDispatcher.submit(it, camera, 0.0, 0.0, 0.0, poseStack, submitNodeCollector)
        }
        state.geoState?.let { geoRenderer.submit(it, poseStack, submitNodeCollector, camera) }
        super.submit(state, poseStack, submitNodeCollector, camera)
    }

    private fun extractProxy(
        entity: Character,
        state: CharacterRenderState,
        partialTicks: Float,
    ): EntityRenderState {
        val proxy = proxyFor(state.modelId, entity.level())
        proxy.setPos(state.x, state.y, state.z)
        proxy.tickCount = entity.tickCount
        proxy.yRot = entity.getYRot(partialTicks)
        proxy.xRot = entity.getXRot(partialTicks)
        if (proxy is LivingEntity) {
            proxy.setYBodyRot(entity.yBodyRot)
            proxy.setYHeadRot(entity.getYHeadRot())
        }
        proxy.setOldPosAndRot()
        val proxyState = entityRenderDispatcher.extractEntity(proxy, partialTicks)
        proxyState.nameTag = null
        proxyState.scoreText = null
        if (state.outlineColor != 0) {
            proxyState.outlineColor = state.outlineColor
        }
        if (proxyState is ArmedEntityRenderState) {
            proxyState.currentSwing = entity.currentSwing
            proxyState.swingAnimation = entity.getSwingAnimation(partialTicks)
        }
        return proxyState
    }

    private fun proxyFor(modelId: String, level: Level): Entity {
        if (proxyLevel !== level) {
            proxies.clear()
            proxyLevel = level
        }
        val key = if (
            modelId.isEmpty() ||
            modelId == "minecraft:player" ||
            modelId == "minecraft:mannequin"
        ) {
            MANNEQUIN_KEY
        } else {
            modelId
        }
        return proxies.getOrPut(key) {
            if (key == MANNEQUIN_KEY) {
                ClientMannequin(level, skinCache)
            } else {
                val id = Identifier.tryParse(key)
                    ?: throw IllegalStateException("Invalid character model: $key")
                val type = checkNotNull(BuiltInRegistries.ENTITY_TYPE.getValue(id)) {
                    "Unknown character model: $key"
                }
                checkNotNull(type.create(level, EntitySpawnReason.COMMAND)) {
                    "Cannot create character model: $key"
                }
            }
        }
    }

    private companion object {
        const val MANNEQUIN_KEY = ""
    }
}
