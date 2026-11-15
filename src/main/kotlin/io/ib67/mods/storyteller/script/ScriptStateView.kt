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
    private val values: () -> Map<String, Any>,
    private val writeTarget: TypedKeyMap? = null,
    private val readOnlyNames: Set<String> = emptySet(),
) : AutoCloseable {

    private val proxies = IdentityHashMap<Any, Any>()
    private var expired = false

    fun proxy(): ProxyObject = object : ProxyObject {

        override fun getMember(key: String): Any? {
            checkActive()
            return values()[key]?.let { toGuest(it, 0) }
        }

        override fun getMemberKeys(): Any {
            checkActive()
            return ProxyArray.fromArray(*values().keys.toTypedArray())
        }

        override fun hasMember(key: String): Boolean {
            checkActive()
            return values().containsKey(key)
        }

        override fun putMember(key: String, value: Value) {
            checkActive()
            val target = requireWriteTarget()
            checkWritable(key)
            if (value.isNull) {
                target.remove(TypedKey.of<Any>(key))
            } else {
                target[TypedKey.of(key)] = toStateValue(value, 0)
            }
        }

        override fun removeMember(key: String): Boolean {
            checkActive()
            val target = requireWriteTarget()
            checkWritable(key)
            return target.remove(TypedKey.of(key)) != null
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

    private fun requireWriteTarget(): TypedKeyMap =
        checkNotNull(writeTarget) { "State view is read-only" }

    private fun markDirty() {
        requireWriteTarget().markDirty()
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
                val container = value as Map<String, Any>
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
                val container = value as List<Any>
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
        private val container: Map<String, Any>,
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
            requireWriteTarget()
            if (value.isNull) {
                removeMember(key)
            } else {
                mutableContainer()[key] = toStateValue(value, depth)
                markDirty()
            }
        }

        override fun removeMember(key: String): Boolean {
            checkActive()
            requireWriteTarget()
            val removed = mutableContainer().remove(key) != null
            if (removed) {
                markDirty()
            }
            return removed
        }

        @Suppress("UNCHECKED_CAST")
        private fun mutableContainer(): MutableMap<String, Any> = container as MutableMap<String, Any>
    }

    private inner class NestedListProxy(
        private val container: List<Any>,
        private val depth: Int,
    ) : ProxyArray {

        override fun get(index: Long): Any {
            checkActive()
            return toGuest(container[index.toInt()], depth)
        }

        override fun set(index: Long, value: Value) {
            checkActive()
            requireWriteTarget()
            check(!value.isNull) { "State lists cannot contain null" }
            val converted = toStateValue(value, depth)
            val mutable = mutableContainer()
            val position = index.toInt()
            if (position == mutable.size) {
                mutable.add(converted)
            } else {
                mutable[position] = converted
            }
            markDirty()
        }

        override fun remove(index: Long): Boolean {
            checkActive()
            requireWriteTarget()
            val position = index.toInt()
            if (position < 0 || position >= container.size) {
                return false
            }
            mutableContainer().removeAt(position)
            markDirty()
            return true
        }

        override fun getSize(): Long {
            checkActive()
            return container.size.toLong()
        }

        @Suppress("UNCHECKED_CAST")
        private fun mutableContainer(): MutableList<Any> = container as MutableList<Any>
    }
}
