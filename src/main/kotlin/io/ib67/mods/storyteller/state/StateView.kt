package io.ib67.mods.storyteller.state

import io.ib67.mods.storyteller.KnownKeys
import io.ib67.mods.storyteller.util.TypedKey
import io.ib67.mods.storyteller.util.TypedKeyMap
import java.util.AbstractMap.SimpleEntry

class StateView(
    private val playerState: PlayerState?,
    private val globalState: TypedKeyMap?,
) : AbstractMap<String, Any>() {

    override val entries: Set<Map.Entry<String, Any>>
        get() = object : AbstractSet<Map.Entry<String, Any>>() {
            override val size: Int
                get() = keyNames().size

            override fun iterator(): Iterator<Map.Entry<String, Any>> =
                keyNames().asSequence()
                    .map { name -> SimpleEntry(name, get(name)!!) }
                    .iterator()
        }

    override fun get(key: String): Any? {
        if (key == KnownKeys.GLOBAL_SCOPE) {
            globalState?.let { return it }
        }
        if (key in INTERNAL_NAMES) {
            return null
        }
        frameValue(key)?.let { return it }
        return playerState?.get(key) ?: globalState?.get(key)
    }

    override fun containsKey(key: String): Boolean {
        if (key == KnownKeys.GLOBAL_SCOPE && globalState != null) {
            return true
        }
        if (key in INTERNAL_NAMES) {
            return false
        }
        if (frameValue(key) != null) {
            return true
        }
        return playerState?.containsKey(key) == true || globalState?.containsKey(key) == true
    }

    operator fun <V : Any> get(key: TypedKey<V>): V? =
        playerState?.get(key) ?: globalState?.get(key)

    fun contains(key: TypedKey<*>): Boolean =
        playerState?.contains(key) == true || globalState?.contains(key) == true

    private fun keyNames(): Set<String> {
        val names = LinkedHashSet<String>()
        globalState?.keys?.forEach { name ->
            if (name !in INTERNAL_NAMES && name != KnownKeys.GLOBAL_SCOPE) {
                names.add(name)
            }
        }
        playerState?.keys?.forEach { name ->
            if (name !in INTERNAL_NAMES && name != KnownKeys.GLOBAL_SCOPE) {
                names.add(name)
            }
        }
        if (playerState?.currentFrame != null) {
            for (name in FRAME_NAMES) {
                if (frameValue(name) != null) {
                    names.add(name)
                }
            }
        }
        if (globalState != null) {
            names.add(KnownKeys.GLOBAL_SCOPE)
        }
        return names
    }

    private fun frameValue(key: String): Any? {
        val frame = playerState?.currentFrame ?: return null
        return when (key) {
            KnownKeys.CURRENT_SCRIPT_ID -> frame.scriptId
            KnownKeys.CURRENT_DIALOG_ID -> frame.dialogId
            KnownKeys.ACTION_INDEX -> frame.actionIndex
            KnownKeys.ACTION_TICKS -> frame.actionTicks
            KnownKeys.SESSION_INTERVAL_TICKS -> frame.intervalTicks
            KnownKeys.SESSION_NEXT_ACTION_TICK -> frame.nextActionTick
            else -> null
        }
    }

    private companion object {

        val INTERNAL_NAMES = setOf(
            KnownKeys.DIALOG_STACK.name,
            KnownKeys.DIALOG_SCRIPT_CHECKSUM.name,
            KnownKeys.DIALOG_SUSPENDED.name,
        )

        val FRAME_NAMES = setOf(
            KnownKeys.CURRENT_SCRIPT_ID,
            KnownKeys.CURRENT_DIALOG_ID,
            KnownKeys.ACTION_INDEX,
            KnownKeys.ACTION_TICKS,
            KnownKeys.SESSION_INTERVAL_TICKS,
            KnownKeys.SESSION_NEXT_ACTION_TICK,
        )
    }
}
