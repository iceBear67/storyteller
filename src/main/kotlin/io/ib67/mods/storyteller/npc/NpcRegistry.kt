package io.ib67.mods.storyteller.npc

import io.ib67.mods.storyteller.item.CustomItemRegistry
import io.ib67.mods.storyteller.npc.skill.SkillResources
import io.ib67.mods.storyteller.script.ScriptFunctionRunner
import io.ib67.mods.storyteller.settings.StorytellerConfig
import io.ib67.mods.storyteller.settings.StorytellerSettings
import net.minecraft.core.HolderLookup
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimplePreparableReloadListener
import net.minecraft.util.profiling.ProfilerFiller
import java.util.WeakHashMap

/** 注册表在一次重载的准备阶段收集已解析继承关系的 NPC 配置和技能资源，供同次重载的应用阶段绑定工厂。 */
class NpcPack internal constructor(internal val specs: Map<Identifier, NpcSpec>, internal val skills: SkillResources)

class NpcRegistry(
    private val items: CustomItemRegistry = CustomItemRegistry(),
    private val runner: ScriptFunctionRunner = ScriptFunctionRunner(),
    private val config: () -> StorytellerConfig = { StorytellerConfig(StorytellerSettings.DEFAULT.defaultAudienceSelector) },
) : SimplePreparableReloadListener<NpcPack>() {

    /** 保存同一批 NPC 模板的标识符与名称索引。注册表在注册模板或接受重载结果时整体替换它。 */
    private data class Snapshot(
        val templates: Map<Identifier, NpcTemplate>,
        val byPlainName: Map<String, NpcSpec>,
        val parser: NpcParser? = null,
    )

    @Volatile
    private var snapshot = Snapshot(emptyMap(), emptyMap())
    private val pending = WeakHashMap<ResourceManager, Snapshot>()

    @Volatile
    private var registries: HolderLookup.Provider? = null

    /** 服务器开始运行后为 true。此时 apply 只暂存新快照，等 completeReload 收到成功的重载结果再安装。 */
    private var deferReloadResult = false

    @Synchronized
    internal fun reset() {
        deferReloadResult = false
        registries = null
        pending.clear()
        snapshot = Snapshot(emptyMap(), emptyMap())
    }

    @Synchronized
    internal fun beginRuntimeReloads() {
        deferReloadResult = true
    }

    @Synchronized
    internal fun useRegistries(registries: HolderLookup.Provider) {
        this.registries = registries
    }

    private fun requireRegistries(): HolderLookup.Provider =
        checkNotNull(registries) { "NPC registries are not initialized" }

    @Synchronized
    internal fun completeReload(manager: ResourceManager, success: Boolean) {
        val next = pending.remove(manager) ?: return
        if (success) snapshot = next
    }

    fun get(id: Identifier): NpcSpec? = template(id)?.spec

    internal fun template(id: Identifier): NpcTemplate? = snapshot.templates[id]

    fun byPlainName(name: String): NpcSpec? = snapshot.byPlainName[name]

    fun styledName(name: String): Component? = snapshot.byPlainName[name]?.name?.component

    @Synchronized
    fun register(spec: NpcSpec) {
        check(spec.id !in snapshot.templates) { "Duplicate NPC ID: ${spec.id}" }
        val parser = snapshot.parser ?: NpcParser(
            items,
            requireRegistries(),
            config(),
            SkillResources(emptyMap(), emptyMap()),
            runner,
        )
        val templates = LinkedHashMap(snapshot.templates)
        templates[spec.id] = parser.parse(spec)
        snapshot = buildSnapshot(templates, parser)
    }

    override fun prepare(manager: ResourceManager, profiler: ProfilerFiller): NpcPack =
        NpcPack(load(manager), SkillResources.load(manager))

    @Synchronized
    override fun apply(
        preparations: NpcPack,
        manager: ResourceManager,
        profiler: ProfilerFiller,
    ) {
        val parser = NpcParser(items, requireRegistries(), config(), preparations.skills, runner)
        val next = buildSnapshot(preparations.specs.mapValues { parser.parse(it.value) }, parser)
        if (deferReloadResult) pending[manager] = next else snapshot = next
    }

    internal fun load(manager: ResourceManager): Map<Identifier, NpcSpec> = NpcSpecParser(manager).parse()

    private fun buildSnapshot(templates: Map<Identifier, NpcTemplate>, parser: NpcParser): Snapshot {
        val byPlainName = LinkedHashMap<String, NpcSpec>()
        for ((_, template) in templates.entries.sortedBy { it.key.toString() }) {
            val spec = template.spec
            spec.name?.let { name ->
                if (name.plain !in byPlainName) {
                    byPlainName[name.plain] = spec
                }
            }
        }
        return Snapshot(templates, byPlainName, parser)
    }

    companion object {
        val ID: Identifier = Identifier.fromNamespaceAndPath("storyteller", "npc_specs")
    }
}
