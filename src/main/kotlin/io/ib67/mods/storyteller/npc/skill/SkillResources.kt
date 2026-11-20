package io.ib67.mods.storyteller.npc.skill

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.npc.*
import io.ib67.mods.storyteller.util.keysOnly
import io.ib67.mods.storyteller.util.number
import io.ib67.mods.storyteller.util.string
import io.ib67.mods.storyteller.util.text
import java.math.BigDecimal
import java.math.RoundingMode
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import org.graalvm.polyglot.Value

/** 技能时间轴到期时执行的回调，由 [SkillDefinition.fromScript] 从脚本函数创建。 */
internal fun interface SkillEventCallback {
    fun invoke(entity: Character, animationTick: Double)
}

/** 加载数据包或注册脚本技能时创建的动作定义，供引用该技能的控制器将事件回调绑定到模型动画。 */
internal data class SkillDefinition(
    val clip: String,
    val playback: String,
    val events: Map<String, SkillEventCallback>,
    val condition: String? = null,
) {
    init {
        require(clip.isNotBlank() && playback in setOf("once", "loop")) { "Invalid skill clip or playback: $clip, $playback" }
    }

    companion object {
        fun fromScript(value: Value): SkillDefinition {
            require(value.hasMembers() && value.memberKeys.all { it in setOf("clip", "playback", "events", "when") })
            val clip = requireNotNull(value.getMember("clip")).asString()
            val events = value.getMember("events")
            require(events == null || events.hasMembers())
            val callbacks = events?.memberKeys?.associateWith { name ->
                val callback = requireNotNull(events.getMember(name))
                require(callback.canExecute()) { "Skill events must be functions: $clip" }
                SkillEventCallback { entity, tick -> callback.executeVoid(entity, tick) }
            }.orEmpty()
            return SkillDefinition(
                clip,
                value.getMember("playback")?.asString() ?: "once",
                callbacks,
                value.getMember("when")?.asString(),
            )
        }
    }
}

/** 时间轴保存的单个事件，以动画开始后的游戏刻记录回调时间，每次播放到达该时间时执行。 */
internal data class SkillFrame(val time: BigDecimal, val callback: SkillEventCallback)

/** 技能绑定到模型动画后生成的时间轴，按动画资源和技能标识符缓存，供多次播放共用。 */
internal data class SkillTimeline(val clip: String, val loop: Boolean, val length: BigDecimal, val frames: List<SkillFrame>)

internal class SkillResources(
    val definitions: Map<Identifier, SkillDefinition>,
    private val animations: Map<Identifier, JsonObject>,
) {
    fun bind(id: Identifier, definition: SkillDefinition, model: NpcGeckoModel): SkillTimeline {
        val location = "skill $id, animation ${model.animations}, clip ${definition.clip}"
        val clip = requireNotNull(animations[model.animations]?.getAsJsonObject(definition.clip)) { "Missing $location" }
        val length = requireNotNull(clip.get("animation_length")) { "Missing animation_length in $location" }
            .number().multiply(BigDecimal.valueOf(20))
        require(length.signum() > 0) { "Invalid animation_length in $location" }
        length.setScale(0, RoundingMode.CEILING).longValueExact()
        val frames = mutableListOf<SkillFrame>()
        val times = sortedSetOf<BigDecimal>()
        val used = mutableSetOf<String>()
        for ((key, entry) in clip.getAsJsonObject("timeline")?.entrySet().orEmpty()) {
            val time = key.toBigDecimal().multiply(BigDecimal.valueOf(20))
            require(time.signum() >= 0 && time <= length && times.add(time)) { "Invalid time $key in $location" }
            val instructions = if (entry.isJsonArray) entry.asJsonArray.map { it.text() } else listOf(entry.text())
            for (line in instructions.flatMap { it.lines() }.map(String::trim)) {
                if (line.substringBefore(' ') != "storyteller:emit") continue
                val name = line.removePrefix("storyteller:emit").trim()
                val callback = requireNotNull(definition.events[name]) { "Unbound event '$name' at $key in $location" }
                used.add(name)
                frames.add(SkillFrame(time, callback))
            }
        }
        require(used.containsAll(definition.events.keys)) { "Missing markers ${definition.events.keys - used} in $location" }
        return SkillTimeline(definition.clip, definition.playback == "loop", length, frames.sortedBy { it.time })
    }

    companion object {
        fun load(manager: ResourceManager): SkillResources {
            fun files(directory: String): Map<Identifier, JsonObject> {
                val result = mutableMapOf<Identifier, JsonObject>()
                for ((path, resource) in manager.listResources(directory) { it.path.endsWith(".json") }) {
                    var name = path.path.removePrefix("$directory/").removeSuffix(".json")
                    if (directory == "animation") name = name.removeSuffix(".animations").removeSuffix(".animation")
                    val id = path.withPath(name)
                    require(result.put(id, JsonParser.parseString(resource.readAllAsString()).asJsonObject) == null) {
                        "Duplicate $directory resource $id"
                    }
                }
                return result
            }
            val skills = files("skill").mapValues { (_, json) ->
                json.keysOnly("clip", "playback", "when")
                SkillDefinition(json.string("clip"), json.get("playback")?.text() ?: "once", emptyMap(), json.get("when")?.text())
            }
            return SkillResources(skills, files("animation").mapValues { (id, json) ->
                requireNotNull(json.getAsJsonObject("animations")) { "Missing animations in $id" }
            })
        }
    }
}
