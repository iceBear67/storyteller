package io.ib67.mods.storyteller.event

import io.ib67.kiwi.TypeToken
import io.ib67.kiwi.event.api.Event
import io.ib67.kiwi.event.api.EventBus
import io.ib67.kiwi.event.api.EventHandler
import io.ib67.kiwi.routine.Interruption
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KType
import kotlin.reflect.jvm.javaType
import kotlin.reflect.typeOf

@PublishedApi
internal class StoryEvent<T>(
    val value: T,
    private val token: TypeToken<StoryEvent<T>>,
) : Event {
    var failure: Exception? = null
    override fun type() = token

    companion object {
        private val types = ConcurrentHashMap<KType, TypeToken<*>>()

        @Suppress("UNCHECKED_CAST")
        fun <T> token(type: KType): TypeToken<StoryEvent<T>> =
            types.computeIfAbsent(type) { TypeToken.resolve<StoryEvent<T>>(it.javaType) } as TypeToken<StoryEvent<T>>
    }
}

inline fun <reified T> EventBus.listen(priority: Int = 0, crossinline listener: (T) -> Unit) {
    register(StoryEvent.token<T>(typeOf<StoryEvent<T>>()), object : EventHandler<StoryEvent<T>> {
        override fun priority() = priority

        override fun handle(event: StoryEvent<T>) {
            try {
                listener(event.value)
            } catch (stop: Interruption) {
                throw stop
            } catch (failure: Exception) {
                // Stop delivery so the publisher receives the original listener failure.
                event.failure = failure
                throw Interruption.INTERRUPTION
            }
        }
    })
}

inline fun <reified T> EventBus.publish(value: T) {
    val event = StoryEvent(value, StoryEvent.token(typeOf<StoryEvent<T>>()))
    post(event)
    event.failure?.let { throw it }
}
