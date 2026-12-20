package io.mockk

import io.mockk.core.ValueClassSupport.boxedClass
import kotlin.reflect.KClass

internal fun KClass<*>.innermostBoxedClass(): KClass<*> = boxedClassChain().last()

internal fun KClass<*>.boxedClassChain(): List<KClass<*>> {
    val result = mutableListOf<KClass<*>>()
    val visited = mutableSetOf<KClass<*>>()
    var current = this

    while (visited.add(current)) {
        result += current
        val boxed = runCatching { current.boxedClass }.getOrElse { return result }
        if (boxed == current) return result
        current = boxed
    }

    return result
}

internal fun KClass<*>.valueClassAwareIsInstance(
    arg: Any?,
    parameterType: KClass<*>?,
): Boolean {
    if (arg == null) return false
    if (isInstance(arg)) return true

    if (parameterType == null) return false

    val chain = boxedClassChain()
    if (parameterType !in chain) return false

    return chain.any { boxedType -> boxedType.isInstance(arg) }
}

/**
 * The argument that a `null` passed for a parameter of type [parameterType] stands for, when a
 * value of this class is expected.
 *
 * The compiler erases a non-nullable value-class parameter to its underlying type, so a value
 * class wrapping `null`, such as `Name(null)` for `value class Name(val value: String?)`, reaches
 * the mock as a plain `null`. A nullable value-class parameter keeps the value class type, so a
 * `null` there stays `null`.
 */
internal fun KClass<*>.nullArgument(parameterType: KClass<*>?): Any? =
    if (parameterType == null || parameterType == this || parameterType !in boxedClassChain()) {
        null
    } else {
        InternalPlatformDsl.boxNullPayload(this)
    }
