package io.ib67.mods.storyteller.script

import io.ib67.mods.storyteller.KnownKeys
import io.ib67.mods.storyteller.util.TypedKey
import io.ib67.mods.storyteller.util.TypedKeyMap
import java.util.IdentityHashMap
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyArray
import org.graalvm.polyglot.proxy.ProxyObject

internal const val SCRIPT_MAX_DEPTH = 64

internal val PLAYER_STATE_READ_ONLY_KEYS: Set<String> = setOf(
    KnownKeys.DIALOG_STACK.name,
    KnownKeys.DIALOG_SCRIPT_CHECKSUM.name,
    KnownKeys.DIALOG_SUSPENDED.name,
    KnownKeys.CURRENT_SCRIPT_ID,
    KnownKeys.CURRENT_DIALOG_ID,
    KnownKeys.ACTION_INDEX,
    KnownKeys.ACTION_TICKS,
    KnownKeys.SESSION_INTERVAL_TICKS,
    KnownKeys.SESSION_NEXT_ACTION_TICK,
)

internal class ScriptStateView(
    private val map: TypedKeyMap,
    private val readOnlyNames: Set<String>,
) : AutoCloseable {

    private val proxies = IdentityHashMap<Any, Any>()
    private var expired = false

    fun proxy(): ProxyObject = object : ProxyObject {

        override fun getMember(key: String): Any? {
            checkActive()
            return map.namedValues()[key]?.let { toGuest(it, 0) }
        }

        override fun getMemberKeys(): Any {
            checkActive()
            return ProxyArray.fromArray(*map.namedValues().keys.toTypedArray())
        }

        override fun hasMember(key: String): Boolean {
            checkActive()
            return key in map.namedValues()
        }

        override fun putMember(key: String, value: Value) {
            checkActive()
            checkWritable(key)
            if (value.isNull) {
                map.remove(TypedKey.of<Any>(key))
            } else {
                map[TypedKey.of<Any>(key)] = toStateValue(value, 0)
            }
        }

        override fun removeMember(key: String): Boolean {
            checkActive()
            checkWritable(key)
            return map.remove(TypedKey.of<Any>(key)) != null
        }
    }

    override fun close() {
        expired = true
        proxies.clear()
    }

    private fun checkActive() {
        check(!expired) { "script state view expired" }
    }

    private fun checkWritable(key: String) {
        check(key !in readOnlyNames) { "Cannot write read-only state key: $key" }
    }

    private fun markDirty() {
        map.markDirty()
    }

    private fun toGuest(value: Any, depth: Int): Any {
        check(depth <= SCRIPT_MAX_DEPTH) { "State value exceeds maximum depth $SCRIPT_MAX_DEPTH" }
        return when (value) {
            is Boolean, is String, is Number -> value
            is Map<*, *> -> {
                val cached = proxies[value]
                if (cached != null) {
                    return cached
                }
                @Suppress("UNCHECKED_CAST")
                val container = value as MutableMap<String, Any>
                val proxy = NestedMapProxy(container, depth + 1)
                proxies[value] = proxy
                proxy
            }
            is List<*> -> {
                val cached = proxies[value]
                if (cached != null) {
                    return cached
                }
                @Suppress("UNCHECKED_CAST")
                val container = value as MutableList<Any>
                val proxy = NestedListProxy(container, depth + 1)
                proxies[value] = proxy
                proxy
            }
            else -> throw IllegalStateException(
                "Unsupported state value type: ${value::class.qualifiedName}",
            )
        }
    }

    private fun toStateValue(value: Value, depth: Int): Any {
        check(depth <= SCRIPT_MAX_DEPTH) { "State value exceeds maximum depth $SCRIPT_MAX_DEPTH" }
        return when {
            value.isBoolean -> value.asBoolean()
            value.isString -> value.asString()
            value.isNumber -> toStateNumber(value)
            value.hasArrayElements() -> {
                val result = ArrayList<Any>()
                for (index in 0 until value.arraySize) {
                    val element = value.getArrayElement(index)
                    check(!element.isNull) { "State lists cannot contain null" }
                    result.add(toStateValue(element, depth + 1))
                }
                result
            }
            value.hasMembers() && !value.canExecute() && !value.isHostObject -> {
                val result = LinkedHashMap<String, Any>()
                for (key in value.memberKeys) {
                    val member = value.getMember(key)
                    if (member.isNull) {
                        continue
                    }
                    result[key] = toStateValue(member, depth + 1)
                }
                result
            }
            else -> throw IllegalStateException("Unsupported state value: $value")
        }
    }

    private fun toStateNumber(value: Value): Number {
        val number = value.asDouble()
        check(number.isFinite()) { "State numbers must be finite" }
        return when {
            value.fitsInInt() -> value.asInt()
            value.fitsInLong() -> value.asLong()
            else -> number
        }
    }

    private inner class NestedMapProxy(
        private val container: MutableMap<String, Any>,
        private val depth: Int,
    ) : ProxyObject {

        override fun getMember(key: String): Any? {
            checkActive()
            return container[key]?.let { toGuest(it, depth) }
        }

        override fun getMemberKeys(): Any {
            checkActive()
            return ProxyArray.fromArray(*container.keys.toTypedArray())
        }

        override fun hasMember(key: String): Boolean {
            checkActive()
            return container.containsKey(key)
        }

        override fun putMember(key: String, value: Value) {
            checkActive()
            if (value.isNull) {
                removeMember(key)
            } else {
                container[key] = toStateValue(value, depth)
                markDirty()
            }
        }

        override fun removeMember(key: String): Boolean {
            checkActive()
            val removed = container.remove(key) != null
            if (removed) {
                markDirty()
            }
            return removed
        }
    }

    private inner class NestedListProxy(
        private val container: MutableList<Any>,
        private val depth: Int,
    ) : ProxyArray {

        override fun get(index: Long): Any? {
            checkActive()
            return toGuest(container[index.toInt()], depth)
        }

        override fun set(index: Long, value: Value) {
            checkActive()
            check(!value.isNull) { "State lists cannot contain null" }
            val converted = toStateValue(value, depth)
            val position = index.toInt()
            if (position == container.size) {
                container.add(converted)
            } else {
                container[position] = converted
            }
            markDirty()
        }

        override fun remove(index: Long): Boolean {
            checkActive()
            val position = index.toInt()
            if (position < 0 || position >= container.size) {
                return false
            }
            container.removeAt(position)
            markDirty()
            return true
        }

        override fun getSize(): Long {
            checkActive()
            return container.size.toLong()
        }
    }
}
