package io.ib67.mods.storyteller.npc

import io.ib67.mods.storyteller.item.CustomItemRegistry
import io.ib67.mods.storyteller.npc.skill.SkillPlayback
import io.ib67.mods.storyteller.npc.skill.SkillResources
import io.ib67.mods.storyteller.script.ScriptFunctionRegistry
import io.ib67.mods.storyteller.script.ScriptFunctionRunner
import io.ib67.mods.storyteller.settings.StorytellerConfigLoader
import io.ib67.mods.storyteller.settings.StorytellerSettingsRegistry
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import net.minecraft.SharedConstants
import net.minecraft.core.RegistryAccess
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.server.packs.PackLocationInfo
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.PathPackResources
import net.minecraft.server.packs.repository.PackSource
import net.minecraft.server.packs.resources.MultiPackResourceManager
import net.minecraft.server.packs.resources.SimpleReloadInstance
import net.minecraft.world.entity.ai.attributes.Attributes
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class BehaviorPackTest {
    @TempDir lateinit var root: Path

    companion object {
        @JvmStatic @BeforeAll fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    private fun write(path: String, contents: String) {
        val file = root.resolve("data/$path")
        Files.createDirectories(file.parent)
        Files.writeString(file, contents)
    }

    private fun manager(): MultiPackResourceManager {
        val location = PackLocationInfo("theatre", Component.literal("Theatre"), PackSource.BUILT_IN, Optional.empty())
        return MultiPackResourceManager(PackType.SERVER_DATA, listOf(PathPackResources(location, root)))
    }

    private fun writeDefinitions() {
        write("storyteller/settings.json", """{"defaultAudienceSelector":"@s","load":["theatre:configure"]}""")
        write("theatre/scripts/skills.mjs", """
            export function configure(config) {
                config.registerGoal("theatre:watch", (entity, args, context) => ({
                    canUse() { return context.query.targetWithin(args.get("range").getAsDouble()) }
                }))
                config.registerSkill("theatre:signal", {
                    clip: "signal",
                    playback: "loop",
                    events: {
                        first(entity, tick) { entity.setGlowingTag(true) },
                        second(entity, tick) { entity.setGlowingTag(false) }
                    }
                })
            }
        """.trimIndent())
        write("theatre/animation/guard.animation.json", """
            {"animations":{"signal":{"animation_length":0.125,"timeline":{
                "0.125":"storyteller:emit second","0":"storyteller:emit first",
                "0.075":["storyteller:emit second","storyteller:emit first"]}},"wave":{"animation_length":1}}}
        """.trimIndent())
        write("theatre/skill/wave.json", """{"clip":"wave","when":"entity.isAlive()"}""")
        write("theatre/npc/guard.json", """
            {"model":{"gecko":{"geometry":"theatre:guard","texture":"theatre:textures/guard.png","animations":"theatre:guard"}},
             "damageable":true,"attributes":{"minecraft:attack_damage":5},"inventory":[{"slot":12,"stack":{"id":"minecraft:paper"}}],
             "goals":[
                {"type":"minecraft:melee_attack","priority":2,"args":{"speedModifier":1.1}},
                {"type":"minecraft:panic","priority":0,"args":{"speedModifier":1.2}},
                {"type":"minecraft:hurt_by_target","selector":"target","priority":0},
                {"type":"theatre:watch","priority":6,"args":{"range":6}},
                {"type":"storyteller:use_skill","priority":1,"args":{
                    "flags":["LOOK"],"when":"query.targetWithin(2.5)","entry":"signal",
                    "controller":{"name":"body","skills":{"signal":{"id":"theatre:signal"},"wave":{"id":"theatre:wave"}}},
                    "states":{"signal":{"play":"signal","transitions":[{"to":"wave","when":"!query.targetWithin(2.5)"}]},
                              "wave":{"play":"wave"}}}}]}
        """.trimIndent())
        write("theatre/npc/child.json", """{"extends":"theatre:guard","goals":[],"inventory":[],
            "model":{"id":"minecraft:villager"},"attributes":{"minecraft:movement_speed":0.3}}""")
    }

    @Test fun `reload binds native goals scripts animated states and inherited attributes together`() {
        writeDefinitions()
        ScriptFunctionRunner().use { runner ->
            val settings = StorytellerSettingsRegistry()
            val scripts = ScriptFunctionRegistry()
            val items = CustomItemRegistry()
            val config = StorytellerConfigLoader(settings, scripts, runner)
            val npcs = NpcRegistry(items, runner) { config.current }
            npcs.useRegistries(RegistryAccess.EMPTY)
            val listeners = listOf(settings, scripts, config, items, npcs)
            fun reload() = manager().use { resources ->
                SimpleReloadInstance.of(resources, listeners, Runnable::run, Runnable::run,
                    CompletableFuture.completedFuture(net.minecraft.util.Unit.INSTANCE)).done().join()
            }
            reload()
            val id = Identifier.parse("theatre:guard")
            val guard = requireNotNull(npcs.get(id))
            val guardTemplate = requireNotNull(npcs.template(id))
            val child = requireNotNull(npcs.get(Identifier.parse("theatre:child")))
            assertEquals(5, guardTemplate.goals.size)
            assertEquals(1, guardTemplate.inventory!!.getValue(12).count)
            assertTrue(guard.goals[2].target)
            assertTrue(child.damageable)
            assertEquals(5.0, child.attributes[Attributes.ATTACK_DAMAGE])
            assertEquals(0.3, child.attributes[Attributes.MOVEMENT_SPEED])
            assertTrue(child.model is NpcModelSpec.Vanilla)
            assertTrue(child.inventory!!.isEmpty())
            assertTrue(child.goals.isEmpty())
            config.serverRunning = true
            npcs.beginRuntimeReloads()
            write("theatre/npc/guard.json", """{"name":"Usher","goals":[]}""")
            manager().use { resources ->
                SimpleReloadInstance.of(resources, listeners, Runnable::run, Runnable::run,
                    CompletableFuture.completedFuture(net.minecraft.util.Unit.INSTANCE)).done().join()
                assertSame(guard, npcs.get(id))
                npcs.completeReload(resources, true)
            }
            val replacement = requireNotNull(npcs.get(id))
            assertEquals("Usher", replacement.name?.plain)
            write("theatre/skill/wave.json", """{"clip":"wave","when":"query."}""")
            assertThrows(CompletionException::class.java) { reload() }
            assertSame(replacement, npcs.get(id))
        }
    }

    @Test fun `manual registration uses reloaded script goals and gives built-in parsers precedence`() {
        write("storyteller/settings.json", """{"defaultAudienceSelector":"@s","load":["theatre:configure"]}""")
        write("theatre/scripts/goals.mjs", """
            export function configure(config) {
                const watch = (entity, args, context) => ({
                    canUse() { return context.query.targetWithin(args.get("range").getAsDouble()) }
                })
                config.registerGoal("theatre:watch", watch)
                config.registerGoal("minecraft:float", watch)
            }
        """.trimIndent())
        write("theatre/npc/watcher.json", """{"goals":[{"type":"theatre:watch","priority":1,"args":{"range":6}}]}""")
        ScriptFunctionRunner().use { runner ->
            val settings = StorytellerSettingsRegistry()
            val scripts = ScriptFunctionRegistry()
            val config = StorytellerConfigLoader(settings, scripts, runner)
            val npcs = NpcRegistry(runner = runner, config = { config.current })
            npcs.useRegistries(RegistryAccess.EMPTY)
            manager().use { resources ->
                SimpleReloadInstance.of(resources, listOf(settings, scripts, config, npcs), Runnable::run, Runnable::run,
                    CompletableFuture.completedFuture(net.minecraft.util.Unit.INSTANCE)).done().join()
            }
            val watcher = requireNotNull(npcs.get(Identifier.parse("theatre:watcher")))
            val copy = watcher.copy(id = Identifier.parse("theatre:second"))
            npcs.register(copy)
            assertSame(copy, npcs.get(copy.id))

            val float = watcher.goals.single().copy(type = Identifier.parse("minecraft:float"))
            val invalid = watcher.copy(id = Identifier.parse("theatre:invalid"), goals = listOf(float))
            val error = assertThrows(IllegalArgumentException::class.java) { npcs.register(invalid) }
            assertTrue(error.message.orEmpty().contains("range"))
            assertNull(npcs.get(invalid.id))
        }
    }

    @Test fun `ordered events at fractional ticks and loop ends run once per crossing`() {
        writeDefinitions()
        ScriptFunctionRunner().use { runner ->
            manager().use { manager ->
                val settings = StorytellerSettingsRegistry()
                val scripts = ScriptFunctionRegistry()
                val loader = StorytellerConfigLoader(settings, scripts, runner)
                SimpleReloadInstance.of(manager, listOf(settings, scripts, loader), Runnable::run, Runnable::run,
                    CompletableFuture.completedFuture(net.minecraft.util.Unit.INSTANCE)).done().join()
                val resources = SkillResources.load(manager)
                val id = Identifier.parse("theatre:signal")
                val model = Identifier.parse("theatre:guard")
                val skill = loader.current.skills.getValue(id)
                val timeline = resources.bind(id, skill, NpcGeckoModel(model, model, model))
                val events = mutableListOf<String>()
                val playback = SkillPlayback(timeline, 1000, 1)
                for (tick in listOf(1000L, 1000, 1001, 1002, 1003, 1004, 1005)) {
                    playback.advance(tick) { frame ->
                        val event = skill.events.entries.single { it.value === frame.callback }.key
                        events.add("${tick - 1000}:$event@${frame.time.toDouble()}")
                    }
                }
                assertEquals(listOf("0:first@0.0", "2:second@1.5", "2:first@1.5", "3:second@2.5",
                    "3:first@0.0", "4:second@1.5", "4:first@1.5", "5:second@2.5", "5:first@0.0"), events)
                playback.advance(1008) { fail("Missed ticks cannot dispatch overdue events") }
                assertTrue(playback.wasInterrupted())

                val once = SkillPlayback(timeline.copy(loop = false), 8, 2)
                val frames = mutableListOf<Double>()
                for (tick in 8L..11L) once.advance(tick) { frames.add(it.time.toDouble()) }
                assertTrue(once.isFinished())
                assertEquals(listOf(0.0, 1.5, 1.5, 2.5), frames)

                val cancel = SkillPlayback(timeline, 0, 3)
                val beforeCancel = mutableListOf<Double>()
                for (tick in 0L..3L) cancel.advance(tick) {
                    beforeCancel.add(it.time.toDouble())
                    if (it.time.signum() > 0) cancel.interrupt()
                }
                assertEquals(listOf(0.0, 1.5), beforeCancel)
            }
        }
    }
}
