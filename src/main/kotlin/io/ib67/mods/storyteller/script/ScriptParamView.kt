package io.ib67.mods.storyteller.script

import net.minecraft.nbt.CollectionTag
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyArray
import org.graalvm.polyglot.proxy.ProxyObject

internal class ScriptParamView(private val tag: CompoundTag) {

    fun proxy(): ProxyObject = ParamObjectProxy(tag, 0)
}

private class ParamObjectProxy(
    private val tag: CompoundTag,
    private val depth: Int,
) : ProxyObject {

    override fun getMember(key: String): Any? = tag.get(key)?.let { toParamGuest(it, depth) }

    override fun getMemberKeys(): Any = ProxyArray.fromArray(*tag.keySet().toTypedArray())

    override fun hasMember(key: String): Boolean = tag.get(key) != null

    override fun putMember(key: String, value: Value) {
        throw IllegalStateException("param is read-only")
    }

    override fun removeMember(key: String): Boolean {
        throw IllegalStateException("param is read-only")
    }
}

private class ParamArrayProxy(
    private val tag: CollectionTag,
    private val depth: Int,
) : ProxyArray {

    override fun get(index: Long): Any? {
        val position = index.toInt()
        check(position >= 0 && position < tag.size()) { "param array index out of bounds: $index" }
        return toParamGuest(tag.get(position), depth)
    }

    override fun set(index: Long, value: Value) {
        throw IllegalStateException("param is read-only")
    }

    override fun remove(index: Long): Boolean {
        throw IllegalStateException("param is read-only")
    }

    override fun getSize(): Long = tag.size().toLong()
}

private fun toParamGuest(tag: Tag, depth: Int): Any {
    check(depth <= SCRIPT_MAX_DEPTH) { "param exceeds maximum depth $SCRIPT_MAX_DEPTH" }
    val number = tag.asNumber().orElse(null)
    if (number != null) {
        return when (number) {
            is Byte, is Short, is Int -> number.toInt()
            is Long -> number
            else -> number.toDouble()
        }
    }
    val string = tag.asString().orElse(null)
    if (string != null) {
        return string
    }
    return when (tag) {
        is CompoundTag -> ParamObjectProxy(tag, depth + 1)
        is CollectionTag -> ParamArrayProxy(tag, depth + 1)
        else -> throw IllegalStateException("Unsupported param tag type: ${tag::class.qualifiedName}")
    }
}
