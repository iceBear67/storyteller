package io.ib67.mods.storyteller.client

import com.geckolib.animatable.manager.AnimatableManager
import com.geckolib.animation.AnimationController
import com.geckolib.animation.RawAnimation
import com.geckolib.animation.`object`.LoopType
import com.geckolib.constant.dataticket.DataTicket
import com.geckolib.model.GeoModel
import com.geckolib.renderer.GeoEntityRenderer
import com.geckolib.renderer.base.GeoRenderState
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.entity.CharacterAnimationState
import io.ib67.mods.storyteller.npc.NpcGeckoModel
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState

private class CharacterGeoModel : GeoModel<Character>() {
    private val appearance = DataTicket.create("storyteller_character_model", NpcGeckoModel::class.java)

    override fun addAdditionalStateData(animatable: Character, relatedObject: Any?, renderState: GeoRenderState) {
        renderState.addGeckolibData(appearance, requireNotNull(animatable.geckoModel))
    }

    override fun getModelResource(renderState: GeoRenderState) = renderState.getGeckolibData(appearance)!!.geometry
    override fun getTextureResource(renderState: GeoRenderState) = renderState.getGeckolibData(appearance)!!.texture
    override fun getAnimationResource(animatable: Character) = requireNotNull(animatable.geckoModel).animations
}

private class SkillAnimationController(
    val playback: CharacterAnimationState,
    animation: RawAnimation = RawAnimation.begin().then(playback.clip, if (playback.loop) LoopType.LOOP else LoopType.PLAY_ONCE),
) : AnimationController<Character>(playback.name, 0, { it.setAndContinue(animation) }) {
    init {
        // Skill instructions run at the corresponding server game tick.
        setCustomInstructionKeyframeHandler { }
    }

    override fun checkControllerState(
        animatable: Character, renderState: GeoRenderState, manager: AnimatableManager<Character>, geoModel: GeoModel<Character>,
    ): Boolean {
        val elapsed = (animatable.level().gameTime - playback.start + renderState.partialTick.toDouble()).coerceAtLeast(0.0)
        if (!playback.loop && elapsed >= playback.duration) return false
        val baked = geoModel.getBakedAnimation(animatable, playback.clip)
        if (animationPoint != null && animationPoint!!.animation() !== baked) reset()
        super.checkControllerState(animatable, renderState, manager, geoModel)
        val activeTimeline = timeline ?: return false
        val tick = if (playback.loop) elapsed % playback.duration else elapsed
        timelineTime = (tick / 20).coerceAtMost(activeTimeline.lastAnimationEndTime())
        animationPoint = activeTimeline.createAnimationPoint(timelineTime, animationPoint, easingOverride)
        return true
    }
}

internal class CharacterGeoRenderer(context: EntityRendererProvider.Context) :
    GeoEntityRenderer<Character, LivingEntityRenderState>(context, CharacterGeoModel()) {

    override fun addRenderData(animatable: Character, relatedObject: Void?, renderState: LivingEntityRenderState, partialTick: Float) {
        val manager = animatable.animatableInstanceCache.getManagerForId<Character>(animatable.id.toLong())
        val controllers = manager.animationControllers
        val active = animatable.animations
        if (controllers.size == active.size && controllers.values.zip(active).all { (controller, playback) ->
                controller is SkillAnimationController && controller.playback == playback
            }) return
        val previous = controllers.toMap()
        for (name in previous.keys) manager.removeController(name)
        for (playback in active) {
            val controller = previous[playback.name] as? SkillAnimationController
            manager.addController(if (controller?.playback == playback) controller else SkillAnimationController(playback))
        }
    }
}
