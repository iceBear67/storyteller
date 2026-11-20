package io.ib67.mods.storyteller.entity

import io.ib67.mods.storyteller.npc.NpcRegistry
import io.ib67.mods.storyteller.npc.NpcSpec
import io.ib67.mods.storyteller.npc.NpcGeckoModel
import io.ib67.mods.storyteller.npc.NpcModelSpec
import io.ib67.mods.storyteller.npc.NpcTemplate
import com.geckolib.animatable.GeoEntity
import com.geckolib.animatable.manager.AnimatableManager
import com.geckolib.util.GeckoLibUtil
import com.google.gson.Gson
import com.mojang.serialization.Codec
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.ContainerHelper
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.PathfinderMob
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.ai.goal.Goal
import net.minecraft.world.entity.ai.goal.GoalSelector
import net.minecraft.world.entity.npc.InventoryCarrier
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

/** 服务端在动画开始时创建并同步给客户端的播放记录，包含起始游戏刻，播放结束时从活动列表移除。 */
data class CharacterAnimationState(
    val name: String,
    val clip: String,
    val sequence: Long,
    val start: Long,
    val loop: Boolean,
    val duration: Double,
    val order: Int,
    val localOrder: Int,
)

class Character(
    type: EntityType<Character>,
    level: Level,
    private val npcs: NpcRegistry,
) : PathfinderMob(type, level), InventoryCarrier, GeoEntity {

    private var npcId: Identifier? = null
    private var appliedTemplate: NpcTemplate? = null
    private var inventoryInitialized = false
    private var fillHealth = true
    private val originalAttributes = mutableMapOf<Identifier, Double>()
    private val installed = mutableListOf<Pair<GoalSelector, Goal>>()
    private var originalCanFloat: Boolean? = null

    private val animationCache by lazy { GeckoLibUtil.createInstanceCache(this) }
    private var sequence = 0L
    private val activeAnimations = linkedMapOf<String, CharacterAnimationState>()
    var animations: List<CharacterAnimationState> = emptyList()
        private set
    var geckoModel: NpcGeckoModel? = null
        private set

    internal var spec: NpcSpec? = null
        private set

    val modelId: String
        get() = entityData.get(DATA_MODEL)

    val voiceId: Identifier
        get() = spec?.voiceId ?: NpcSpec.DEFAULT_VOICE

    private val container: SimpleContainer = object : SimpleContainer(INVENTORY_SIZE) {
        override fun setChanged() {
            if (!inventoryInitialized && !isEmpty) inventoryInitialized = true
        }
    }

    init {
        isNoAi = true
        isNoGravity = true
        setPersistenceRequired()
        noPhysics = true
    }

    override fun registerGoals() {}
    override fun getInventory() = container
    override fun registerControllers(controllers: AnimatableManager.ControllerRegistrar) {}
    override fun getAnimatableInstanceCache() = animationCache

    override fun tick() {
        if (level() is ServerLevel) refreshTemplate()
        super.tick()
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
        builder.define(DATA_GECKO, "")
        builder.define(DATA_ANIMATIONS, "[]")
        builder.define(DATA_MOBILE, false)
        builder.define(DATA_DAMAGEABLE, false)
    }

    override fun onSyncedDataUpdated(key: EntityDataAccessor<*>) {
        super.onSyncedDataUpdated(key)
        when (key) {
            DATA_GECKO -> {
                val model = entityData.get(DATA_GECKO)
                geckoModel = if (model.isEmpty()) null else model.split('|').map(Identifier::parse).let {
                    NpcGeckoModel(it[0], it[1], it[2])
                }
            }
            DATA_ANIMATIONS -> {
                animations = ANIMATION_JSON.fromJson(entityData.get(DATA_ANIMATIONS), Array<CharacterAnimationState>::class.java).asList()
            }
            DATA_MOBILE -> noPhysics = !entityData.get(DATA_MOBILE)
        }
    }

    internal fun beginAnimation(name: String, clip: String, now: Long, loop: Boolean, duration: Double, order: Int, localOrder: Int): Long {
        val key = "$order/$name"
        activeAnimations[key] = CharacterAnimationState(key, clip, ++sequence, now, loop, duration, order, localOrder)
        syncAnimations()
        return sequence
    }

    internal fun endAnimation(name: String, order: Int, sequence: Long) {
        val key = "$order/$name"
        if (activeAnimations[key]?.sequence != sequence) return
        activeAnimations.remove(key)
        syncAnimations()
    }

    private fun syncAnimations() {
        val ordered = activeAnimations.values.sortedWith(compareBy({ it.order }, { it.localOrder }))
        entityData.set(DATA_ANIMATIONS, ANIMATION_JSON.toJson(ordered))
    }

    override fun readAdditionalSaveData(input: ValueInput) {
        clearGoals()
        super.readAdditionalSaveData(input)
        isNoAi = true
        isNoGravity = true
        setPersistenceRequired()
        noPhysics = true
        val rawId = input.getStringOr("npc", "")
        npcId = if (rawId.isEmpty()) null else Identifier.parse(rawId)
        val saved = input.child("StorytellerInventory")
        inventoryInitialized = saved.isPresent
        container.clearContent()
        saved.ifPresent { ContainerHelper.loadAllItems(it, container.items) }
        fillHealth = input.read("Health", Codec.FLOAT).isEmpty
        originalAttributes.clear()
        input.read("StorytellerAttributeBases", BASES_CODEC).ifPresent(originalAttributes::putAll)
        if (level() is ServerLevel) refreshTemplate(force = true)
    }

    override fun addAdditionalSaveData(output: ValueOutput) {
        super.addAdditionalSaveData(output)
        npcId?.let { output.putString("npc", it.toString()) }
        if (inventoryInitialized || !container.isEmpty) ContainerHelper.saveAllItems(output.child("StorytellerInventory"), container.items)
        if (originalAttributes.isNotEmpty()) output.store("StorytellerAttributeBases", BASES_CODEC, originalAttributes)
    }

    override fun fireImmune() = !entityData.get(DATA_DAMAGEABLE)
    override fun hurtServer(level: ServerLevel, source: DamageSource, amount: Float): Boolean =
        spec?.damageable == true && super.hurtServer(level, source, amount)

    override fun onRemoval(reason: RemovalReason) {
        // Removal may happen inside a goal callback while the selector is iterating.
        val owned = installed.mapTo(mutableSetOf()) { it.second }
        for (selector in listOf(targetSelector, goalSelector)) {
            for (wrapped in selector.availableGoals) {
                if (wrapped.isRunning && wrapped.goal in owned) wrapped.stop()
            }
        }
        appliedTemplate = null
        super.onRemoval(reason)
    }

    internal fun bindTemplate(template: NpcTemplate) {
        check(level() is ServerLevel) { "NPC templates are installed on the server" }
        npcId = template.spec.id
        clearTemplate()
        applyTemplate(template)
        appliedTemplate = template
    }

    private fun applyTemplate(template: NpcTemplate) {
        spec = template.spec
        for ((id, base) in originalAttributes.toMap()) {
            val attribute = BuiltInRegistries.ATTRIBUTE.get(id).orElseThrow()
            if (attribute !in template.spec.attributes) {
                getAttribute(attribute)!!.baseValue = base
                originalAttributes.remove(id)
            }
        }
        for ((attribute, value) in template.spec.attributes) {
            val instance = requireNotNull(getAttribute(attribute))
            originalAttributes.putIfAbsent(attribute.unwrapKey().orElseThrow().identifier(), instance.baseValue)
            instance.baseValue = value
        }
        health = if (fillHealth && Attributes.MAX_HEALTH in template.spec.attributes) {
            maxHealth
        } else {
            minOf(health, maxHealth)
        }
        fillHealth = false
        if (!inventoryInitialized) {
            template.inventory?.let { slots ->
                slots.forEach { (slot, stack) -> container.setItem(slot, stack.copy()) }
                inventoryInitialized = true
            }
        }
        val mobile = template.spec.goals.isNotEmpty()
        applyTemplateMovement(mobile)
        if (mobile) {
            template.spec.goals.forEachIndexed { index, goal ->
                val selector = selectorFor(goal.target)
                val behavior = template.goals[index](this)
                selector.addGoal(goal.priority, behavior)
                installed.add(selector to behavior)
            }
        }
        syncTemplateData(template.spec)
    }

    private fun clearTemplate() {
        clearGoals()
        for ((id, base) in originalAttributes.toMap()) {
            val attribute = BuiltInRegistries.ATTRIBUTE.get(id).orElseThrow()
            getAttribute(attribute)!!.baseValue = base
            originalAttributes.remove(id)
        }
        health = minOf(health, maxHealth)
        spec = null
        applyTemplateMovement(false)
        syncTemplateData(null)
    }

    private fun refreshTemplate(force: Boolean = false) {
        val template = npcId?.let(npcs::template)
        if (!force && template === appliedTemplate) {
            return
        }
        clearTemplate()
        if (template != null) {
            applyTemplate(template)
        }
        appliedTemplate = template
    }

    private fun clearGoals() {
        for ((selector, goal) in installed) selector.removeGoal(goal)
        if (installed.isNotEmpty()) {
            navigation.stop()
            target = null
        }
        installed.clear()
        originalCanFloat?.let(navigation::setCanFloat)
        originalCanFloat = null
    }

    private fun selectorFor(target: Boolean): GoalSelector = if (target) targetSelector else goalSelector

    private fun applyTemplateMovement(mobile: Boolean) {
        entityData.set(DATA_MOBILE, mobile)
        noPhysics = !mobile
        isNoAi = !mobile
        isNoGravity = !mobile
        if (mobile) originalCanFloat = navigation.canFloat()
    }

    private fun syncTemplateData(spec: NpcSpec?) {
        val gecko = (spec?.model as? NpcModelSpec.Gecko)?.model
        val modelId = (spec?.model as? NpcModelSpec.Vanilla)?.entityType
        entityData.set(DATA_GECKO, gecko?.let { "${it.geometry}|${it.texture}|${it.animations}" }.orEmpty())
        entityData.set(DATA_MODEL, modelId?.toString().orEmpty())
        entityData.set(DATA_NPC_NAME, Optional.ofNullable(spec?.name?.component))
        entityData.set(DATA_DAMAGEABLE, spec?.damageable == true)
        isInvisible = spec?.visible == false
    }

    companion object {
        internal fun fromTemplate(
            type: EntityType<Character>,
            level: Level,
            registry: NpcRegistry,
            template: NpcTemplate,
        ): Character = Character(type, level, registry).also { it.bindTemplate(template) }

        private val ANIMATION_JSON = Gson()
        const val INVENTORY_SIZE = 27
        internal val ATTRIBUTE_DEFAULTS = Mob.createMobAttributes().add(Attributes.ATTACK_DAMAGE).build()
        private val BASES_CODEC = Codec.unboundedMap(Identifier.CODEC, Codec.DOUBLE)
        private val DATA_GECKO = SynchedEntityData.defineId(Character::class.java, EntityDataSerializers.STRING)
        private val DATA_ANIMATIONS = SynchedEntityData.defineId(Character::class.java, EntityDataSerializers.STRING)
        private val DATA_MOBILE = SynchedEntityData.defineId(Character::class.java, EntityDataSerializers.BOOLEAN)
        private val DATA_DAMAGEABLE = SynchedEntityData.defineId(Character::class.java, EntityDataSerializers.BOOLEAN)
        private val DATA_MODEL: EntityDataAccessor<String> =
            SynchedEntityData.defineId(Character::class.java, EntityDataSerializers.STRING)

        private val DATA_NPC_NAME: EntityDataAccessor<Optional<Component>> =
            SynchedEntityData.defineId(Character::class.java, EntityDataSerializers.OPTIONAL_COMPONENT)
    }
}
