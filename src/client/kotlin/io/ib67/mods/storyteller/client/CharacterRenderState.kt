package io.ib67.mods.storyteller.client

import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState

class CharacterRenderState : EntityRenderState() {

    var modelId: String = ""
    var visible: Boolean = true
    var proxyState: EntityRenderState? = null
    var geoState: LivingEntityRenderState? = null
}
