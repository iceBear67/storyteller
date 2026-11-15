package io.ib67.mods.storyteller.entity

import io.ib67.mods.storyteller.npc.NpcRegistry
import io.ib67.mods.storyteller.npc.NpcSpec
import java.util.Optional
import net.minecraft.network.chat.Component
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.material.PushReaction
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.Vec3

class Character(
    type: EntityType<Character>,
    level: Level,
    private val npcs: NpcRegistry,
) : Mob(type, level) {

    private var npcId: Identifier? = null
    private var appliedSpec: NpcSpec? = null

    internal var spec: NpcSpec? = null
        private set

    val modelId: String
        get() = entityData.get(DATA_MODEL)

    val voiceId: Identifier
        get() = spec?.voiceId ?: NpcSpec.DEFAULT_VOICE

    init {
        isNoAi = true
        isNoGravity = true
        setPersistenceRequired()
        noPhysics = true
    }

    override fun registerGoals() {}

    override fun tick() {
        super.tick()
        refreshSpec()
    }

    internal fun effectivePlainName(): String? =
        customName?.string ?: entityData.get(DATA_NPC_NAME).orElse(null)?.string

    override fun getName(): Component =
        customName ?: entityData.get(DATA_NPC_NAME).orElse(null) ?: super.getName()

    override fun shouldShowName(): Boolean = customName != null || entityData.get(DATA_NPC_NAME).isPresent

    override fun isPickable(): Boolean = true

    override fun isPushable(): Boolean = false

    override fun isPushedByFluid(): Boolean = false

    override fun getPistonPushReaction(): PushReaction = PushReaction.IGNORE_ENTITY

    override fun isIgnoringBlockTriggers(): Boolean = true

    override fun interact(player: Player, hand: InteractionHand, location: Vec3): InteractionResult =
        InteractionResult.SUCCESS

    override fun defineSynchedData(builder: SynchedEntityData.Builder) {
        super.defineSynchedData(builder)
        builder.define(DATA_MODEL, "")
        builder.define(DATA_NPC_NAME, Optional.empty())
    }

    override fun readAdditionalSaveData(input: ValueInput) {
        super.readAdditionalSaveData(input)
        isNoAi = true
        isNoGravity = true
        setPersistenceRequired()
        noPhysics = true
        val rawId = input.getStringOr("npc", "")
        npcId = if (rawId.isEmpty()) null else Identifier.parse(rawId)
        refreshSpec()
    }

    override fun addAdditionalSaveData(output: ValueOutput) {
        super.addAdditionalSaveData(output)
        npcId?.let { output.putString("npc", it.toString()) }
    }

    override fun hurtServer(level: ServerLevel, source: DamageSource, amount: Float): Boolean = false

    private fun refreshSpec() {
        val current = npcId?.let(npcs::get)
        if (current === appliedSpec) {
            return
        }
        appliedSpec = current
        spec = current
        entityData.set(DATA_MODEL, current?.modelId?.toString().orEmpty())
        entityData.set(DATA_NPC_NAME, Optional.ofNullable(current?.name?.component))
        isInvisible = current?.visible == false
    }

    companion object {
        private val DATA_MODEL: EntityDataAccessor<String> =
            SynchedEntityData.defineId(Character::class.java, EntityDataSerializers.STRING)

        private val DATA_NPC_NAME: EntityDataAccessor<Optional<Component>> =
            SynchedEntityData.defineId(Character::class.java, EntityDataSerializers.OPTIONAL_COMPONENT)
    }
}
