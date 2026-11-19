package io.ib67.mods.storyteller.npc

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimplePreparableReloadListener
import net.minecraft.util.profiling.ProfilerFiller

class NpcRegistry : SimplePreparableReloadListener<Map<Identifier, NpcSpec>>() {

    private data class Snapshot(
        val specs: Map<Identifier, NpcSpec>,
        val byPlainName: Map<String, NpcSpec>,
    )

    private data class RawSpec(
        val name: NpcName?,
        val extendsId: Identifier?,
        val visible: Boolean?,
        val modelId: Identifier?,
        val voiceId: Identifier?,
        val attackCommand: String?,
        val interactCommand: String?,
    )

    @Volatile
    private var snapshot = Snapshot(emptyMap(), emptyMap())

    internal fun reset() {
        snapshot = Snapshot(emptyMap(), emptyMap())
    }

    fun get(id: Identifier): NpcSpec? = snapshot.specs[id]

    fun byPlainName(name: String): NpcSpec? = snapshot.byPlainName[name]

    fun styledName(name: String): Component? = snapshot.byPlainName[name]?.name?.component

    @Synchronized
    fun register(spec: NpcSpec) {
        check(spec.id !in snapshot.specs) { "Duplicate NPC ID: ${spec.id}" }
        snapshot = buildSnapshot(LinkedHashMap(snapshot.specs).apply { put(spec.id, spec) })
    }

    override fun prepare(manager: ResourceManager, profiler: ProfilerFiller): Map<Identifier, NpcSpec> =
        load(manager)

    override fun apply(
        preparations: Map<Identifier, NpcSpec>,
        manager: ResourceManager,
        profiler: ProfilerFiller,
    ) {
        snapshot = buildSnapshot(preparations)
    }

    internal fun load(manager: ResourceManager): Map<Identifier, NpcSpec> {
        val resources = manager.listResources(DIRECTORY) { id -> id.path.endsWith(EXTENSION) }
        val rawSpecs = LinkedHashMap<Identifier, RawSpec>()
        for ((identifier, resource) in resources) {
            val id = npcId(identifier)
            val json = JsonParser.parseString(resource.readAllAsString()).asJsonObject
            check(rawSpecs.put(id, parseRaw(id, json)) == null) { "Duplicate NPC ID: $id ($identifier)" }
        }
        val resolved = LinkedHashMap<Identifier, NpcSpec>()
        for (id in rawSpecs.keys) {
            resolved[id] = resolve(id, rawSpecs, mutableSetOf())
        }
        buildSnapshot(resolved)
        return resolved
    }

    private fun buildSnapshot(specs: Map<Identifier, NpcSpec>): Snapshot {
        val byPlainName = LinkedHashMap<String, NpcSpec>()
        for (spec in specs.values.sortedBy { it.id.toString() }) {
            spec.name?.let { name ->
                if (name.plain !in byPlainName) {
                    byPlainName[name.plain] = spec
                }
            }
        }
        return Snapshot(specs, byPlainName)
    }

    private fun resolve(
        id: Identifier,
        rawSpecs: Map<Identifier, RawSpec>,
        visiting: MutableSet<Identifier>,
    ): NpcSpec {
        check(visiting.add(id)) { "NPC extends cycle at $id" }
        val raw = checkNotNull(rawSpecs[id]) { "Unknown NPC definition: $id" }
        val parent = raw.extendsId?.let { parentId ->
            check(parentId in rawSpecs) { "Unknown parent NPC: $parentId (referenced by $id)" }
            resolve(parentId, rawSpecs, visiting)
        }
        visiting.remove(id)
        val name = raw.name ?: parent?.name
        val visible = raw.visible ?: parent?.visible ?: true
        val modelId = raw.modelId ?: parent?.modelId
        val voiceId = raw.voiceId ?: parent?.voiceId ?: NpcSpec.DEFAULT_VOICE
        val attackCommand = raw.attackCommand ?: parent?.attackCommand ?: ""
        val interactCommand = raw.interactCommand ?: parent?.interactCommand ?: ""
        if (modelId != null) {
            check(BuiltInRegistries.ENTITY_TYPE.containsKey(modelId)) {
                "Unknown entity type for NPC $id: $modelId"
            }
        }
        check(BuiltInRegistries.SOUND_EVENT.containsKey(voiceId)) {
            "Unknown sound event for NPC $id: $voiceId"
        }
        return NpcSpec(id, name, visible, modelId, voiceId, attackCommand, interactCommand)
    }

    private fun parseRaw(id: Identifier, json: JsonObject): RawSpec {
        val context = "NPC $id"
        checkKeys(json, ROOT_FIELDS, context)
        val name = stringField(json, "name", context)?.let(NpcName::parse)
        val extendsId = stringField(json, "extends", context)?.let(Identifier::parse)
        val visible = json.get("visible")?.let { element ->
            check(element.isJsonPrimitive && element.asJsonPrimitive.isBoolean) {
                "Field 'visible' must be a boolean in $context"
            }
            element.asBoolean
        }
        val voiceId = stringField(json, "voice", context)?.let(Identifier::parse)
        val modelId = objectField(json, "model", context)?.let { model ->
            val modelContext = "model in $context"
            checkKeys(model, MODEL_FIELDS, modelContext)
            val rawModelId = stringField(model, "id", modelContext)
                ?: throw IllegalArgumentException("model.id is required in $context")
            Identifier.parse(rawModelId)
        }
        val events = objectField(json, "events", context)
        val eventsContext = "events in $context"
        events?.let { checkKeys(it, EVENT_FIELDS, eventsContext) }
        val attackCommand = events?.let { stringField(it, "attack", eventsContext) }
        val interactCommand = events?.let { stringField(it, "interact", eventsContext) }
        return RawSpec(name, extendsId, visible, modelId, voiceId, attackCommand, interactCommand)
    }

    private fun npcId(identifier: Identifier): Identifier =
        Identifier.fromNamespaceAndPath(
            identifier.namespace,
            identifier.path.removePrefix("$DIRECTORY/").removeSuffix(EXTENSION),
        )

    companion object {
        val ID: Identifier = Identifier.fromNamespaceAndPath("storyteller", "npc_specs")

        private const val DIRECTORY = "npc"
        private const val EXTENSION = ".json"

        private val ROOT_FIELDS = setOf("name", "extends", "visible", "model", "voice", "events")
        private val MODEL_FIELDS = setOf("id")
        private val EVENT_FIELDS = setOf("attack", "interact")
    }
}

private fun checkKeys(json: JsonObject, allowed: Set<String>, context: String) {
    for (key in json.keySet()) {
        check(key in allowed) { "Unknown field '$key' in $context" }
    }
}

private fun stringField(json: JsonObject, name: String, context: String): String? {
    val element = json.get(name) ?: return null
    check(element.isJsonPrimitive && element.asJsonPrimitive.isString) {
        "Field '$name' must be a string in $context"
    }
    return element.asString
}

private fun objectField(json: JsonObject, name: String, context: String): JsonObject? {
    val element = json.get(name) ?: return null
    check(element.isJsonObject) { "Field '$name' must be an object in $context" }
    return element.asJsonObject
}
