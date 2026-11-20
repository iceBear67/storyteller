package io.ib67.mods.storyteller.npc

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.util.boolean
import io.ib67.mods.storyteller.util.keysOnly
import io.ib67.mods.storyteller.util.number
import io.ib67.mods.storyteller.util.string
import io.ib67.mods.storyteller.util.text
import net.minecraft.core.Holder
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.world.entity.ai.attributes.Attribute

/** 读取一次重载中的 NPC 文件，解析父级配置后生成各个 NPC 的配置。 */
internal class NpcSpecParser(private val manager: ResourceManager) {

    /** 读取单个 NPC 文件时保留未指定的字段，供本次加载解析继承关系并生成 [NpcSpec]。 */
    private data class RawSpec(
        val name: NpcName?,
        val extendsId: Identifier?,
        val visible: Boolean?,
        val model: NpcModelSpec?,
        val voiceId: Identifier?,
        val attackCommand: String?,
        val interactCommand: String?,
        val damageable: Boolean?,
        val fields: JsonObject,
    )

    fun parse(): Map<Identifier, NpcSpec> {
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
        return resolved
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
        return resolveFields(id, raw, parent)
    }

    private fun resolveFields(id: Identifier, raw: RawSpec, parent: NpcSpec?): NpcSpec {
        val name = raw.name ?: parent?.name
        val visible = raw.visible ?: parent?.visible ?: true
        val model = raw.model ?: parent?.model
        val voiceId = raw.voiceId ?: parent?.voiceId ?: NpcSpec.DEFAULT_VOICE
        val attackCommand = raw.attackCommand ?: parent?.attackCommand ?: ""
        val interactCommand = raw.interactCommand ?: parent?.interactCommand ?: ""
        if (model is NpcModelSpec.Vanilla) {
            check(BuiltInRegistries.ENTITY_TYPE.containsKey(model.entityType)) {
                "Unknown entity type for NPC $id: ${model.entityType}"
            }
        }
        check(BuiltInRegistries.SOUND_EVENT.containsKey(voiceId)) {
            "Unknown sound event for NPC $id: $voiceId"
        }
        val attributes = parseAttributes(id, raw.fields.getAsJsonObject("attributes"), parent?.attributes.orEmpty())
        val goals = raw.fields.getAsJsonArray("goals")?.map { parseGoal(id, it.asJsonObject) } ?: parent?.goals.orEmpty()
        val inventory = raw.fields.getAsJsonArray("inventory")?.map { it.asJsonObject } ?: parent?.inventory
        return NpcSpec(
            id = id,
            name = name,
            visible = visible,
            model = model,
            voiceId = voiceId,
            attackCommand = attackCommand,
            interactCommand = interactCommand,
            damageable = raw.damageable ?: parent?.damageable ?: false,
            attributes = attributes,
            inventory = inventory,
            goals = goals,
        )
    }

    private fun parseAttributes(
        id: Identifier, fields: JsonObject?, inherited: Map<Holder<Attribute>, Double>,
    ): Map<Holder<Attribute>, Double> {
        val attributes = inherited.toMutableMap()
        for ((key, element) in fields?.entrySet().orEmpty()) {
            val attribute = BuiltInRegistries.ATTRIBUTE.get(Identifier.parse(key)).orElseThrow()
            val value = element.number().toDouble()
            require(Character.ATTRIBUTE_DEFAULTS.hasAttribute(attribute) && value.isFinite() && attribute.value().sanitizeValue(value) == value) {
                "Invalid attribute $key=$value in $id"
            }
            attributes[attribute] = value
        }
        return attributes
    }

    private fun parseGoal(id: Identifier, goal: JsonObject): NpcGoalSpec {
        goal.keysOnly("type", "priority", "args", "selector")
        val selector = goal.get("selector")?.text() ?: "goal"
        val priority = requireNotNull(goal.get("priority")).number().intValueExact()
        require(priority >= 0 && selector in setOf("goal", "target")) { "Invalid goal priority or selector in $id" }
        return NpcGoalSpec(Identifier.parse(goal.string("type")), priority, selector == "target", goal.getAsJsonObject("args") ?: JsonObject())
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
        val model = objectField(json, "model", context)?.let { parseModel(it, context) }
        val events = objectField(json, "events", context)
        val eventsContext = "events in $context"
        events?.let { checkKeys(it, EVENT_FIELDS, eventsContext) }
        val attackCommand = events?.let { stringField(it, "attack", eventsContext) }
        val interactCommand = events?.let { stringField(it, "interact", eventsContext) }
        return RawSpec(name, extendsId, visible, model, voiceId, attackCommand, interactCommand, json.get("damageable")?.boolean(), json)
    }

    private fun parseModel(model: JsonObject, context: String): NpcModelSpec {
        val modelContext = "model in $context"
        checkKeys(model, MODEL_FIELDS, modelContext)
        require(model.has("id") != model.has("gecko")) { "Expected one model in $context" }
        if (model.has("id")) {
            return NpcModelSpec.Vanilla(Identifier.parse(requireNotNull(stringField(model, "id", modelContext))))
        }
        val gecko = model.getAsJsonObject("gecko")
        gecko.keysOnly("geometry", "texture", "animations")
        return NpcModelSpec.Gecko(
            NpcGeckoModel(
                Identifier.parse(gecko.string("geometry")),
                Identifier.parse(gecko.string("texture")),
                Identifier.parse(gecko.string("animations")),
            ),
        )
    }

    private fun npcId(identifier: Identifier): Identifier =
        Identifier.fromNamespaceAndPath(
            identifier.namespace,
            identifier.path.removePrefix("$DIRECTORY/").removeSuffix(EXTENSION),
        )

    companion object {
        private const val DIRECTORY = "npc"
        private const val EXTENSION = ".json"

        private val ROOT_FIELDS = setOf("name", "extends", "visible", "model", "voice", "events", "damageable", "attributes", "goals", "inventory")
        private val MODEL_FIELDS = setOf("id", "gecko")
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
