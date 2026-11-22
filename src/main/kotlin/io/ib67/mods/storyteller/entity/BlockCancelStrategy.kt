package io.ib67.mods.storyteller.entity

/**
 * Cancellation policy for a [BlockTrigger] entity, persisted in entity NBT under `cancel`.
 */
enum class BlockCancelStrategy(val serializedName: String) {
    NEVER("never"),
    ALWAYS("always"),
    ON_FAILURE("onFailure"),
    ON_SUCCESS("onSuccess");

    fun shouldCancel(hasCommand: Boolean, succeeded: Boolean): Boolean = when (this) {
        NEVER -> false
        ALWAYS -> true
        ON_FAILURE -> hasCommand && !succeeded
        ON_SUCCESS -> hasCommand && succeeded
    }

    companion object {
        fun parse(raw: String): BlockCancelStrategy {
            if (raw.isEmpty()) {
                return NEVER
            }
            return entries.firstOrNull { it.serializedName == raw }
                ?: throw IllegalArgumentException("Unknown block trigger cancel strategy: $raw")
        }
    }
}
