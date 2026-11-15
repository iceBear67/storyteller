package io.ib67.mods.storyteller.util

@Suppress("UNCHECKED_CAST")
class TypedKey<V : Any>(
    val name: String,
    val convert: (Any) -> V? = { it as V },
) {

    init {
        require(name.isNotEmpty()) { "TypedKey name cannot be empty" }
    }

    override fun toString(): String = "TypedKey($name)"

    companion object {
        fun <V : Any> of(name: String): TypedKey<V> = TypedKey(name)

        fun ofLong(name: String): TypedKey<Long> = TypedKey(name) { (it as? Number)?.toLong() }
    }
}

open class TypedKeyMap(
    private val underlyingMap: MutableMap<String, Any> = LinkedHashMap(),
) : Map<String, Any> by underlyingMap {

    var dirty: Boolean = false
        private set

    open fun contains(key: TypedKey<*>): Boolean = underlyingMap.containsKey(key.name)

    open operator fun <V : Any> get(key: TypedKey<V>): V? {
        val value = underlyingMap[key.name] ?: return null
        return key.convert(value)
    }

    operator fun <V : Any> set(key: TypedKey<V>, value: V) = put(key, value)

    fun <V : Any> remove(key: TypedKey<V>): V? {
        if (!underlyingMap.containsKey(key.name)) {
            return null
        }
        @Suppress("UNCHECKED_CAST")
        val previous = underlyingMap.remove(key.name) as V?
        dirty = true
        return previous
    }

    fun clear() {
        if (underlyingMap.isEmpty()) {
            return
        }
        underlyingMap.clear()
        dirty = true
    }

    fun markClean() {
        dirty = false
    }

    internal fun markDirty() {
        dirty = true
    }

    open fun namedValues(): Map<String, Any> = LinkedHashMap(underlyingMap)

    internal fun put(key: TypedKey<*>, value: Any) {
        underlyingMap[key.name] = value
        dirty = true
    }
}
