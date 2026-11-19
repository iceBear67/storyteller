package io.ib67.mods.storyteller.client

import io.ib67.mods.storyteller.entity.BlockTrigger
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.entity.CollisionTrigger
import io.ib67.mods.storyteller.entity.InteractTrigger
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.listenFabric
import net.minecraft.client.Minecraft
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos

class TriggerDebugRenderer(
    private val debugState: DebugState,
    events: EventBus,
) {

    init {
        events.listenFabric(LevelRenderEvents.BeforeGizmos { render() })
    }

    private fun render() {
        if (!debugState.enabled) {
            return
        }
        val level = Minecraft.getInstance().level ?: return
        for (entity in level.entitiesForRendering()) {
            when (entity) {
                is CollisionTrigger -> Gizmos.cuboid(entity.debugBox(), COLLISION_STYLE)
                is InteractTrigger -> Gizmos.cuboid(entity.debugBox(), INTERACT_STYLE)
                is BlockTrigger -> Gizmos.cuboid(entity.debugBox(), BLOCK_STYLE)
                is Character -> Gizmos.cuboid(entity.boundingBox, CHARACTER_STYLE)
            }
        }
    }

    companion object {
        private val COLLISION_STYLE: GizmoStyle = GizmoStyle.stroke(0xFFFF4040.toInt())
        private val INTERACT_STYLE: GizmoStyle = GizmoStyle.stroke(0xFF40FF40.toInt())
        private val BLOCK_STYLE: GizmoStyle = GizmoStyle.stroke(0xFF4090FF.toInt())
        private val CHARACTER_STYLE: GizmoStyle = GizmoStyle.stroke(0xFFFFC800.toInt())
    }
}
