package io.ib67.mods.storyteller.item

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimplePreparableReloadListener
import net.minecraft.util.profiling.ProfilerFiller
import net.minecraft.world.item.Items

class CustomItemRegistry : SimplePreparableReloadListener<Map<Identifier, CustomItemSpec>>() {

    @Volatile
    private var snapshot: Map<Identifier, CustomItemSpec> = emptyMap()

    fun get(id: Identifier): CustomItemSpec? = snapshot[id]

    fun ids(): Set<Identifier> = snapshot.keys

    override fun prepare(
        manager: ResourceManager,
        profiler: ProfilerFiller,
    ): Map<Identifier, CustomItemSpec> = load(manager)

    override fun apply(
        preparations: Map<Identifier, CustomItemSpec>,
        manager: ResourceManager,
        profiler: ProfilerFiller,
    ) {
        install(preparations)
    }

    @Synchronized
    internal fun install(preparations: Map<Identifier, CustomItemSpec>) {
        snapshot = preparations.toMap()
    }

    internal fun load(manager: ResourceManager): Map<Identifier, CustomItemSpec> {
        val resources = manager.listResources(DIRECTORY) { id -> id.path.endsWith(EXTENSION) }
        val specs = LinkedHashMap<Identifier, CustomItemSpec>()
        for ((identifier, resource) in resources) {
            val id = itemId(identifier)
            val json = JsonParser.parseString(resource.readAllAsString()).asJsonObject
            check(specs.put(id, parseSpec(id, json)) == null) { "Duplicate item ID: $id ($identifier)" }
        }
        return specs
    }

    private fun parseSpec(id: Identifier, json: JsonObject): CustomItemSpec {
        val context = "item $id"
        for (key in json.keySet()) {
            check(key in ROOT_FIELDS) { "Unknown field '$key' in $context" }
        }
        val base = Identifier.parse(requireString(json, "base", context))
        val model = Identifier.parse(requireString(json, "model", context))
        check(BuiltInRegistries.ITEM.containsKey(base)) { "Unknown base item for $context: $base" }
        check(BuiltInRegistries.ITEM.getValue(base) != Items.AIR) {
            "Base item for $context must not be minecraft:air"
        }
        val componentsElement = json.get("components")
        val components = if (componentsElement == null) {
            JsonObject()
        } else {
            check(componentsElement.isJsonObject) { "Field 'components' must be an object in $context" }
            componentsElement.asJsonObject
        }
        validateComponentKeys(components, context)
        return CustomItemSpec(id, base, model, components)
    }

    private fun validateComponentKeys(components: JsonObject, context: String) {
        for (rawKey in components.keySet()) {
            val key = rawKey.removePrefix("!")
            val componentId = Identifier.tryParse(key)
                ?: throw IllegalArgumentException("Invalid component ID '$key' in $context")
            val type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(componentId)
                ?: throw IllegalArgumentException("Unknown component '$key' in $context")
            check(!type.isTransient) { "Component '$key' is not persistent in $context" }
            check(componentId != BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(DataComponents.ITEM_MODEL)) {
                "Use the 'model' field instead of the item_model component in $context"
            }
        }
    }

    private fun itemId(identifier: Identifier): Identifier =
        Identifier.fromNamespaceAndPath(
            identifier.namespace,
            identifier.path.removePrefix("$DIRECTORY/").removeSuffix(EXTENSION),
        )

    companion object {
        val ID: Identifier = Identifier.fromNamespaceAndPath("storyteller", "item_specs")

        private const val DIRECTORY = "item"
        private const val EXTENSION = ".json"

        private val ROOT_FIELDS = setOf("base", "model", "components")
    }
}

private fun requireString(json: JsonObject, name: String, context: String): String {
    val element = json.get(name) ?: throw IllegalArgumentException("Field '$name' is required in $context")
    check(element.isJsonPrimitive && element.asJsonPrimitive.isString) {
        "Field '$name' must be a string in $context"
    }
    return element.asString
}
