package io.ib67.mods.storyteller.util

import com.google.gson.JsonElement
import com.google.gson.JsonObject

internal fun JsonObject.keysOnly(vararg allowed: String) {
    require(keySet().all { it in allowed }) { "Unexpected fields: ${keySet() - allowed.toSet()}" }
}

internal fun JsonElement.text(): String {
    require(isJsonPrimitive && asJsonPrimitive.isString) { "Expected a string: $this" }
    return asString
}

internal fun JsonObject.string(name: String): String = requireNotNull(get(name)) { "Missing $name" }.text()

internal fun JsonElement.boolean(): Boolean {
    require(isJsonPrimitive && asJsonPrimitive.isBoolean) { "Expected a boolean: $this" }
    return asBoolean
}

internal fun JsonElement.number(): java.math.BigDecimal {
    require(isJsonPrimitive && asJsonPrimitive.isNumber) { "Expected a number: $this" }
    return asBigDecimal
}
