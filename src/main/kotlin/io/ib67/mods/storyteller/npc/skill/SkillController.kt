package io.ib67.mods.storyteller.npc.skill

import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.npc.goal.GoalCondition
import io.ib67.mods.storyteller.npc.goal.GoalQueries
import java.math.BigDecimal

/** 控制器定义为一个动作名称保存的时间轴、冷却时长与使用条件，供每次尝试播放时查询。 */
internal data class SkillChoice(val timeline: SkillTimeline, val cooldown: Long, val conditions: List<GoalCondition>)

/** 解析控制器配置时建立的动作表，使用该配置的 [SkillController] 实例共享它，各自记录播放进度与冷却时间。 */
internal data class ControllerDefinition(val name: String, val skills: Map<String, SkillChoice>)

/** 控制器每次开始播放技能时创建，用于推进关键帧。调用方可以在播放结束后查询它是正常完成还是被中断。 */
class SkillPlayback internal constructor(
    private val timeline: SkillTimeline,
    private val start: Long,
    internal val sequence: Long,
) {
    private enum class Status { PLAYING, FINISHED, INTERRUPTED }
    private var status = Status.PLAYING
    private var nextFrame = 0
    private var cycle = BigDecimal.ZERO
    private var lastTick = start
    fun isPlaying() = status == Status.PLAYING
    fun isFinished() = status == Status.FINISHED
    fun wasInterrupted() = status == Status.INTERRUPTED
    internal fun interrupt() {
        if (isPlaying()) status = Status.INTERRUPTED
    }

    internal fun advance(now: Long, dispatch: (SkillFrame) -> Unit) {
        if (now - lastTick > 1 || now < lastTick) interrupt()
        lastTick = now
        if (timeline.loop && timeline.frames.isEmpty()) return
        val elapsed = BigDecimal.valueOf(now - start)
        while (isPlaying()) {
            val localTime = elapsed - cycle
            while (nextFrame < timeline.frames.size) {
                val frame = timeline.frames[nextFrame]
                if (frame.time > localTime) return
                nextFrame++
                dispatch(frame)
                if (!isPlaying()) return
            }
            if (localTime < timeline.length) return
            if (!timeline.loop) {
                status = Status.FINISHED
                return
            }
            cycle += timeline.length
            nextFrame = 0
        }
    }
}

class SkillController internal constructor(
    private val entity: Character,
    private val query: GoalQueries,
    private val definition: ControllerDefinition,
    private val order: Int,
    private val localOrder: Int,
) {
    private val cooldowns = mutableMapOf<String, Long>()
    private var run: SkillPlayback? = null
    internal var enabled = false

    private fun eligible(name: String): Boolean {
        val choice = definition.skills.getValue(name)
        return entity.level().gameTime >= (cooldowns[name] ?: 0L) &&
            choice.conditions.all { it.test(entity, query, this, run) }
    }

    fun canPlay(name: String): Boolean = run == null && eligible(name)

    fun play(name: String): SkillPlayback? {
        if (run != null) return null
        return replace(name)
    }

    fun replace(name: String): SkillPlayback? {
        check(enabled) { "Cannot start a skill outside a running goal: ${definition.name}" }
        if (!eligible(name)) return null
        val choice = definition.skills.getValue(name)
        val now = entity.level().gameTime
        val readyAt = Math.addExact(now, choice.cooldown)
        stop()
        val timeline = choice.timeline
        val sequence = entity.beginAnimation(definition.name, timeline.clip, now, timeline.loop, timeline.length.toDouble(), order, localOrder)
        val current = SkillPlayback(timeline, now, sequence)
        run = current
        cooldowns[name] = readyAt
        advance()
        return current
    }

    fun stop() {
        val current = run ?: return
        current.interrupt()
        run = null
        entity.endAnimation(definition.name, order, current.sequence)
    }

    internal fun advance() {
        val current = run ?: return
        if (entity.isRemoved) {
            stop()
            return
        }
        current.advance(entity.level().gameTime) { frame ->
            frame.callback.executeVoid(entity, frame.time.toDouble())
            if (entity.isRemoved) current.interrupt()
        }
        if (current === run && !current.isPlaying()) {
            run = null
            entity.endAnimation(definition.name, order, current.sequence)
        }
    }
}
