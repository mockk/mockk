package io.mockk.impl

import io.mockk.MethodDescription
import io.mockk.StackElement
import kotlin.reflect.KClass

expect object InternalPlatform {
    fun time(): Long

    fun ref(obj: Any): Ref

    fun hkd(obj: Any): String

    fun isPassedByValue(cls: KClass<*>): Boolean

    fun <K, V> MutableMap<K, V>.customComputeIfAbsent(
        key: K,
        valueFunc: (K) -> V,
    ): V

    fun <K, V> weakMap(): WeakMap<K, V>

    fun <K, V> identityMap(): MutableMap<K, V>

    fun <T> synchronizedMutableList(): MutableList<T>

    fun <K, V> synchronizedMutableMap(): MutableMap<K, V>

    fun packRef(arg: Any?): Any?

    fun prettifyRecordingException(ex: Throwable): Throwable

    fun <T : Any> copyFields(
        to: T,
        from: T,
    )

    fun captureStackTrace(): () -> List<StackElement>

    fun weakRef(value: Any): WeakRef

    fun multiNotifier(): MultiNotifier

    inline fun <T> synchronized(
        obj: Any,
        block: () -> T,
    ): T

    fun getMockKeys(mocks: List<Any>): List<Any>

    /**
     * The class [mockedType] gives to the type parameter [method] returns, or `null` when the method
     * returns no type parameter or the platform cannot tell.
     */
    internal fun boundReturnType(
        mockedType: KClass<*>,
        method: MethodDescription,
    ): KClass<*>?
}

interface Ref {
    val value: Any
}

interface WeakRef {
    val value: Any?
}

interface MultiNotifier {
    fun notify(key: Any)

    fun openSession(
        keys: List<Any>,
        timeout: Long,
    ): Session

    interface Session {
        fun wait(): Boolean

        fun close()
    }
}

interface WeakMap<K, V> : MutableMap<K, V> {
    fun removeIf(predicate: (K, V) -> Boolean)
}
