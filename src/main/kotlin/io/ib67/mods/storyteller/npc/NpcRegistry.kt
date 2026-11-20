package io.ib67.mods.storyteller.npc

import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.item.CustomItemRegistry
import io.ib67.mods.storyteller.npc.skill.SkillResources
import io.ib67.mods.storyteller.script.ScriptFunctionRunner
import io.ib67.mods.storyteller.settings.StorytellerConfig
import io.ib67.mods.storyteller.settings.StorytellerSettings
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimplePreparableReloadListener
import net.minecraft.util.profiling.ProfilerFiller
import net.minecraft.world.entity.ai.goal.Goal
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/** 注册表在一次重载的准备阶段收集已解析继承关系的 NPC 配置和技能资源，供同次重载的应用阶段绑定工厂。 */
class NpcPack internal constructor(internal val specs: Map<Identifier, NpcSpec>, internal val skills: SkillResources)

/** 注册表在重载或手动注册时为一个 NPC 配置绑定行为和物品栏工厂。同一配置的角色共享该定义，重载后各自在刷新时取得新定义。 */
internal class NpcDefinition(
    val spec: NpcSpec,
    val goalFactories: List<(Character) -> Goal>,
    val inventoryFactory: ((Character) -> Map<Int, ItemStack>)? = null,
)

class NpcRegistry(
    private val items: CustomItemRegistry = CustomItemRegistry(),
    private val runner: ScriptFunctionRunner = ScriptFunctionRunner(),
    private val config: () -> StorytellerConfig = { StorytellerConfig(StorytellerSettings.DEFAULT.defaultAudienceSelector) },
) : SimplePreparableReloadListener<NpcPack>() {

    /** 保存同一批 NPC 定义的标识符与名称索引。注册表在注册定义或接受重载结果时整体替换它。 */
    private data class Snapshot(
        val definitions: Map<Identifier, NpcDefinition>,
        val byPlainName: Map<String, NpcSpec>,
        val parser: NpcParser? = null,
    )

    @Volatile
    private var snapshot = Snapshot(emptyMap(), emptyMap())
    private val pending = WeakHashMap<ResourceManager, Snapshot>()
    internal var serverRunning = false

    @Synchronized
    internal fun reset() {
        serverRunning = false
        pending.clear()
        snapshot = Snapshot(emptyMap(), emptyMap())
    }

    @Synchronized
    internal fun acceptReload(manager: ResourceManager) {
        pending.remove(manager)?.let { snapshot = it }
    }

    fun get(id: Identifier): NpcSpec? = definition(id)?.spec

    internal fun definition(id: Identifier): NpcDefinition? = snapshot.definitions[id]

    fun byPlainName(name: String): NpcSpec? = snapshot.byPlainName[name]

    fun styledName(name: String): Component? = snapshot.byPlainName[name]?.name?.component

    @Synchronized
    fun register(spec: NpcSpec) {
        check(spec.id !in snapshot.definitions) { "Duplicate NPC ID: ${spec.id}" }
        val parser = snapshot.parser ?: NpcParser(items, config(), SkillResources(emptyMap(), emptyMap()), runner)
        val definitions = LinkedHashMap(snapshot.definitions)
        definitions[spec.id] = parser.parse(spec)
        snapshot = buildSnapshot(definitions, parser)
    }

    override fun prepare(manager: ResourceManager, profiler: ProfilerFiller): NpcPack =
        NpcPack(load(manager), SkillResources.load(manager))

    @Synchronized
    override fun apply(
        preparations: NpcPack,
        manager: ResourceManager,
        profiler: ProfilerFiller,
    ) {
        val parser = NpcParser(items, config(), preparations.skills, runner)
        val next = buildSnapshot(preparations.specs.mapValues { parser.parse(it.value) }, parser)
        if (serverRunning) pending[manager] = next else snapshot = next
    }

    internal fun load(manager: ResourceManager): Map<Identifier, NpcSpec> = NpcSpecParser(manager).parse()

    private fun buildSnapshot(definitions: Map<Identifier, NpcDefinition>, parser: NpcParser): Snapshot {
        val byPlainName = LinkedHashMap<String, NpcSpec>()
        for ((_, definition) in definitions.entries.sortedBy { it.key.toString() }) {
            val spec = definition.spec
            spec.name?.let { name ->
                if (name.plain !in byPlainName) {
                    byPlainName[name.plain] = spec
                }
            }
        }
        return Snapshot(definitions, byPlainName, parser)
    }

    companion object {
        val ID: Identifier = Identifier.fromNamespaceAndPath("storyteller", "npc_specs")
    }
}
