package io.ib67.mods.storyteller.npc.goal

import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.npc.skill.SkillController
import java.util.EnumSet
import net.minecraft.world.entity.ai.goal.Goal

/** 保存脚本工厂解析出的行为参数与回调，由 [ScriptGoalFactory] 在角色安装行为时创建。 */
internal class ParameterizedGoal(
    private val entity: Character,
    private val controllers: Collection<SkillController>,
    flags: EnumSet<Flag>,
    private val everyTick: Boolean,
    private val interruptible: Boolean,
    private val canUseAction: () -> Boolean,
    private val startAction: (() -> Unit)?,
    private val tickAction: (() -> Unit)?,
    private val stopAction: (() -> Unit)?,
    private val canContinue: (() -> Boolean)?,
) : Goal() {

    init {
        if (flags.isNotEmpty()) setFlags(flags)
    }

    override fun requiresUpdateEveryTick() = everyTick

    override fun isInterruptable() = interruptible

    override fun canUse() = !entity.isRemoved && canUseAction()

    override fun canContinueToUse() = canContinue?.invoke() ?: super.canContinueToUse()

    override fun start() {
        controllers.forEach { it.enabled = true }
        startAction?.invoke()
    }

    override fun tick() {
        controllers.forEach { it.advance() }
        if (!entity.isRemoved) tickAction?.invoke()
    }

    override fun stop() {
        try {
            stopAction?.invoke()
        } finally {
            controllers.forEach {
                it.enabled = false
                it.stop()
            }
        }
    }
}
