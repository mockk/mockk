package io.mockk

import kotlin.coroutines.Continuation
import kotlin.reflect.KClass

expect object InternalPlatformDsl {
    fun identityHashCode(obj: Any): Int

    fun <T> runCoroutine(block: suspend () -> T): T

    fun Any?.toStr(): String

    fun deepEquals(
        obj1: Any?,
        obj2: Any?,
    ): Boolean

    fun unboxChar(value: Any): Any

    fun Any.toArray(): Array<*>

    fun classForName(name: String): Any

    fun dynamicCall(
        self: Any,
        methodName: String,
        args: Array<out Any?>,
        anyContinuationGen: () -> Continuation<*>,
    ): Any?

    fun dynamicGet(
        self: Any,
        name: String,
    ): Any?

    fun dynamicSet(
        self: Any,
        name: String,
        value: Any?,
    )

    fun dynamicSetField(
        self: Any,
        name: String,
        value: Any?,
    )

    /** Returns false if the field is absent. Errors writing an existing field still propagate. */
    fun dynamicSetFieldIfPresent(
        self: Any,
        name: String,
        value: Any?,
    ): Boolean

    fun <T> threadLocal(initializer: () -> T): InternalRef<T>

    fun counter(): InternalCounter

    fun <T> coroutineCall(lambda: suspend () -> T): CoroutineCall<T>

    /**
     * Normally this simply casts [arg] to `T`
     *
     * However, if `T` is a `value class` (of type [cls]) this will construct a new instance of the
     * value class, and set [arg] as the value — but only when [arg] is not already an instance of
     * the value class, i.e. only when [arg] actually holds an unboxed value. An already boxed
     * argument is captured as-is instead of being boxed a second time.
     */
    internal fun <T : Any> boxCast(
        cls: KClass<*>,
        arg: Any,
    ): T

    /**
     * Returns the instance of the value class [cls] whose innermost underlying value is `null`,
     * such as `Name(null)` for `value class Name(val value: String?)`, or `null` when [cls] is
     * not a value class that can wrap `null`.
     */
    internal fun boxNullPayload(cls: KClass<*>): Any?

    /**
     * Rebuilds an array [value] with every element passed through [substituteElement]; the
     * original array instance comes back untouched when [value] is not an array or when no
     * element was replaced.
     */
    internal fun substituteArrayElements(
        value: Any,
        substituteElement: (Any?) -> Any?,
    ): Any
}

interface CoroutineCall<T> {
    fun callWithContinuation(continuation: Continuation<*>): T
}

interface InternalRef<T> {
    val value: T
}

interface InternalCounter {
    val value: Long

    fun increment(): Long
}
