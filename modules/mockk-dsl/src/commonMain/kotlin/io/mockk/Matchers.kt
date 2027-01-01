package io.mockk

import io.mockk.InternalPlatformDsl.toArray
import io.mockk.InternalPlatformDsl.toStr
import io.mockk.core.ValueClassSupport.boxedValue
import kotlin.math.min
import kotlin.reflect.KClass

/**
 * Matcher that checks equality. By reference and by value (equals method)
 */
data class EqMatcher<in T : Any>(
    private val valueArg: T,
    val ref: Boolean = false,
    val inverse: Boolean = false,
) : Matcher<T> {
    val value = InternalPlatformDsl.unboxChar(valueArg).boxedValue

    /** The class of the expected value, before a value class is unwrapped into [value]. */
    internal val valueClass: KClass<*> get() = valueArg::class

    override fun match(arg: T?): Boolean {
        val result =
            if (ref) {
                arg?.boxedValue === value
            } else {
                if (arg == null) {
                    false
                } else {
                    val unboxedArg = InternalPlatformDsl.unboxChar(arg).boxedValue
                    !isOtherValueClass(arg, unboxedArg) && matchesValue(unboxedArg, value)
                }
            }
        return if (inverse) !result else result
    }

    /**
     * Whether [arg] is a value class that the expected value is not made of. A parameter of a supertype
     * keeps the value class, so `UserId(1)`, `OrderId(1)` and a plain `1` are different arguments
     * although they wrap the same value.
     */
    private fun isOtherValueClass(
        arg: Any,
        unboxedArg: Any?,
    ): Boolean = unboxedArg !== arg && arg::class != valueClass && arg::class !in valueClass.boxedClassChain()

    override fun substitute(map: Map<Any, Any>) = copy(valueArg = valueArg.internalSubstitute(map))

    override fun toString(): String =
        if (ref) {
            "${if (inverse) "refNonEq" else "refEq"}(${value.toStr()})"
        } else {
            "${if (inverse) "nonEq" else "eq"}(${value.toStr()})"
        }

    companion object {
        // A primitive array keeps the per-thread value independent of the application's class loader.
        private val comparisonDepth = InternalPlatformDsl.threadLocal { IntArray(1) }

        /** Whether an equality matcher is comparing arguments on the current thread. */
        val isComparingArguments: Boolean get() = comparisonDepth.value[0] != 0

        private fun matchesValue(
            actual: Any?,
            expected: Any?,
        ): Boolean {
            if (actual === expected) return true
            val depth = comparisonDepth.value
            depth[0]++
            return try {
                InternalPlatformDsl.deepEquals(actual, expected)
            } finally {
                depth[0]--
            }
        }
    }
}

/**
 * Matcher that checks reference equality without calling equals/hashCode/toString on the value.
 *
 * Useful for matching mocked constructor arguments (e.g., with constructedWith),
 * where invoking equals/hashCode/toString on a mock can cause extra recorded calls.
 */
class SameInstanceMatcher<T : Any>(
    val valueArg: T,
) : Matcher<T> {
    override fun match(arg: T?): Boolean = arg === valueArg

    override fun substitute(map: Map<Any, Any>) = SameInstanceMatcher(valueArg.internalSubstitute(map))

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SameInstanceMatcher<*>) return false
        return other.valueArg === valueArg
    }

    override fun hashCode(): Int = InternalPlatformDsl.identityHashCode(valueArg)

    override fun toString(): String = "sameInstance(${valueArg::class.simpleName}@${hashCode()})"
}

/**
 * Matcher that always returns one same value.
 */
data class ConstantMatcher<in T : Any>(
    val constValue: Boolean,
) : Matcher<T> {
    override fun match(arg: T?): Boolean = constValue

    override fun toString(): String = if (constValue) "any()" else "none()"
}

/**
 * Delegates matching to lambda function
 */
data class FunctionMatcher<in T : Any>(
    val matchingFunc: (T) -> Boolean,
    override val argumentType: KClass<*>,
    private val assertionErrorLogger: (AssertionError) -> Unit = { e -> e.printStackTrace() },
) : Matcher<T>,
    TypedMatcher,
    EquivalentMatcher {
    override fun equivalent(): Matcher<Any> = ConstantMatcher(true)

    override fun match(arg: T?): Boolean =
        if (arg == null) {
            false
        } else {
            try {
                // A value-class argument arrives erased to its underlying value, as in the capture matchers
                matchingFunc(InternalPlatformDsl.boxCast(argumentType, arg))
            } catch (a: AssertionError) {
                assertionErrorLogger(a)
                false
            }
        }

    override fun toString(): String = "matcher<${argumentType.simpleName}>()"
}

data class FunctionWithNullableArgMatcher<in T : Any>(
    val matchingFunc: (T?) -> Boolean,
    override val argumentType: KClass<*>,
    private val assertionErrorLogger: (AssertionError) -> Unit = { e -> e.printStackTrace() },
) : Matcher<T>,
    TypedMatcher,
    EquivalentMatcher {
    override fun equivalent(): Matcher<Any> = ConstantMatcher(true)

    override fun match(arg: T?): Boolean =
        try {
            matchingFunc(arg?.let { InternalPlatformDsl.boxCast(argumentType, it) })
        } catch (a: AssertionError) {
            assertionErrorLogger(a)
            false
        }

    override fun checkType(arg: Any?): Boolean {
        if (arg == null) {
            return true
        }

        return super.checkType(arg)
    }

    override fun toString(): String = "matcher<${argumentType.simpleName}>()"
}

/**
 * Matcher capturing all results to the list.
 */
data class CaptureMatcher<T : Any>(
    val captureList: MutableList<T>,
    override val argumentType: KClass<*>,
) : Matcher<T>,
    CapturingMatcher,
    TypedMatcher,
    EquivalentMatcher {
    override fun equivalent(): Matcher<Any> = ConstantMatcher(true)

    override fun capture(arg: Any?) {
        if (arg != null) {
            captureList.add(InternalPlatformDsl.boxCast(argumentType, arg))
        }
    }

    override fun match(arg: T?): Boolean = true

    override fun toString(): String = "capture<${argumentType.simpleName}>()"
}

/**
 * Matcher capturing all results to the list. Allows nulls
 */
data class CaptureNullableMatcher<T : Any>(
    val captureList: MutableList<T?>,
    override val argumentType: KClass<*>,
) : Matcher<T>,
    CapturingMatcher,
    TypedMatcher,
    EquivalentMatcher {
    override fun equivalent(): Matcher<Any> = ConstantMatcher(true)

    @Suppress("UNCHECKED_CAST")
    override fun capture(arg: Any?) {
        if (arg == null) {
            captureList.add(null)
        } else {
            captureList.add(InternalPlatformDsl.boxCast(argumentType, arg))
        }
    }

    override fun match(arg: T?): Boolean = true

    override fun checkType(arg: Any?): Boolean {
        if (arg == null) {
            return true
        }

        return super.checkType(arg)
    }

    override fun toString(): String = "capture<${argumentType.simpleName}?>()"
}

/**
 * Matcher capturing one last NON nullable value to the [CapturingSlot]
 */
data class CapturingSlotMatcher<T : Any>(
    val captureSlot: CapturingSlot<T>,
    override val argumentType: KClass<*>,
) : Matcher<T>,
    CapturingMatcher,
    TypedMatcher,
    EquivalentMatcher {
    override fun equivalent(): Matcher<Any> = ConstantMatcher(true)

    override fun capture(arg: Any?) {
        // does not capture null values
        if (arg != null) {
            captureSlot.captured = InternalPlatformDsl.boxCast(argumentType, arg)
        }
    }

    override fun match(arg: T?): Boolean = true

    override fun toString(): String = "slotCapture<${argumentType.simpleName}>()"
}

/**
 * Matcher capturing one last nullable value to the [CapturingSlot]
 */
data class CapturingNullableSlotMatcher<T : Any>(
    val captureSlot: CapturingSlot<T?>,
    override val argumentType: KClass<*>,
) : Matcher<T>,
    CapturingMatcher,
    TypedMatcher,
    EquivalentMatcher {
    override fun equivalent(): Matcher<Any> = ConstantMatcher(true)

    override fun capture(arg: Any?) {
        if (arg == null) {
            captureSlot.captured = null
        } else {
            captureSlot.captured = InternalPlatformDsl.boxCast(argumentType, arg)
        }
    }

    override fun match(arg: T?): Boolean = true

    override fun checkType(arg: Any?): Boolean {
        if (arg == null) {
            return true
        }

        return super.checkType(arg)
    }

    override fun toString(): String = "slotCapture<${argumentType.simpleName}>()"
}

/**
 * Matcher comparing values
 */
data class ComparingMatcher<T : Comparable<T>>(
    val value: T,
    val cmpFunc: Int,
    override val argumentType: KClass<T>,
) : Matcher<T>,
    TypedMatcher {
    override fun match(arg: T?): Boolean {
        if (arg == null) return false
        // A value-class argument arrives erased to its underlying value, as in the capture matchers
        val n = InternalPlatformDsl.boxCast<T>(argumentType, arg).compareTo(value)
        return when (cmpFunc) {
            2 -> n >= 0
            1 -> n > 0
            0 -> n == 0
            -1 -> n < 0
            -2 -> n <= 0
            else -> throw MockKException("Bad comparison function")
        }
    }

    override fun substitute(map: Map<Any, Any>) = copy(value = value.internalSubstitute(map))

    override fun toString(): String =
        when (cmpFunc) {
            -2 -> "lessAndEquals($value)"
            -1 -> "less($value)"
            0 -> "cmpEq($value)"
            1 -> "more($value)"
            2 -> "moreAndEquals($value)"
            else -> throw MockKException("Bad comparison function")
        }
}

/**
 * Boolean logic "AND" and "OR" matcher composed of two other matchers
 */
data class AndOrMatcher<T : Any>(
    val and: Boolean,
    val first: T,
    val second: T,
) : Matcher<T>,
    CompositeMatcher<T>,
    CapturingMatcher {
    override val operandValues: List<T>
        get() = listOf(first, second)

    override var subMatchers: List<Matcher<T>>? = null

    override fun match(arg: T?): Boolean =
        if (and) {
            subMatchers!![0].matchOperand(arg) && subMatchers!![1].matchOperand(arg)
        } else {
            subMatchers!![0].matchOperand(arg) || subMatchers!![1].matchOperand(arg)
        }

    override fun substitute(map: Map<Any, Any>): Matcher<T> {
        val matcher =
            copy(
                first = first.internalSubstitute(map),
                second = second.internalSubstitute(map),
            )
        val sm = subMatchers
        if (sm != null) {
            matcher.subMatchers = sm.map { it.substitute(map) }
        }
        return matcher
    }

    override fun capture(arg: Any?) {
        captureSubMatchers(arg)
    }

    override fun equals(other: Any?): Boolean = this === other || (other is AndOrMatcher<*> && and == other.and && hasSameOperands(other))

    override fun hashCode(): Int = 31 * and.hashCode() + operandsHashCode()

    override fun toString(): String {
        val sm = subMatchers
        val op = if (and) "and" else "or"
        return if (sm != null) {
            "$op(${sm[0]}, ${sm[1]})"
        } else {
            "$op()"
        }
    }
}

/**
 * Boolean logic "NOT" matcher composed of one matcher
 */
data class NotMatcher<T : Any>(
    val value: T,
) : Matcher<T>,
    CompositeMatcher<T>,
    CapturingMatcher {
    override val operandValues: List<T>
        get() = listOf(value)

    override var subMatchers: List<Matcher<T>>? = null

    override fun match(arg: T?): Boolean = !subMatchers!![0].matchOperand(arg)

    override fun substitute(map: Map<Any, Any>): Matcher<T> {
        val matcher = copy(value = value.internalSubstitute(map))
        val sm = subMatchers
        if (sm != null) {
            matcher.subMatchers = sm.map { it.substitute(map) }
        }
        return matcher
    }

    override fun capture(arg: Any?) {
        captureSubMatchers(arg)
    }

    override fun equals(other: Any?): Boolean = this === other || (other is NotMatcher<*> && hasSameOperands(other))

    override fun hashCode(): Int = operandsHashCode()

    override fun toString(): String {
        val sm = subMatchers
        return if (sm != null) {
            "not(${sm[0]})"
        } else {
            "not()"
        }
    }
}

/**
 * Checks if argument is null or non-null
 */
data class NullCheckMatcher<in T : Any>(
    val inverse: Boolean = false,
) : Matcher<T> {
    override fun match(arg: T?): Boolean = if (inverse) arg != null else arg == null

    override fun toString(): String =
        if (inverse) {
            "notNull()"
        } else {
            "null()"
        }
}

/**
 * Checks matcher data type
 */
data class OfTypeMatcher<in T : Any>(
    val cls: KClass<*>,
) : Matcher<T>,
    TypedMatcher {
    override val argumentType: KClass<*>
        get() = cls

    // A value-class argument arrives erased to its underlying value. The type check of TypedMatcher
    // accepts that value only when the parameter has the value-class type.
    override fun match(arg: T?): Boolean = arg != null && (cls.isInstance(arg) || cls.boxedClassChain().drop(1).any { it.isInstance(arg) })

    override fun toString() = "ofType(${cls.simpleName})"
}

/**
 * Matcher to replace all unspecified argument matchers to any()
 * Handled by logic in a special way
 */
class AllAnyMatcher<T> : Matcher<T> {
    override fun match(arg: T?): Boolean = true

    override fun toString() = "allAny()"
}

/**
 * Invokes lambda of a call that matches. Arguments can be matched several times and for calls that
 * do not match in the end, so the lambda is invoked when the arguments of the matched call are captured.
 */
class InvokeMatcher<in T : Any>(
    val block: (T) -> Unit,
) : Matcher<T>,
    CapturingMatcher,
    EquivalentMatcher {
    override fun equivalent(): Matcher<Any> = ConstantMatcher(true)

    @Suppress("UNCHECKED_CAST")
    override fun capture(arg: Any?) {
        if (arg != null) {
            block(arg as T)
        }
    }

    override fun match(arg: T?): Boolean = true

    override fun toString(): String = "coInvoke()"
}

/**
 * Matcher that can match arrays via provided matchers for each element.
 * An argument that is not an array does not match.
 */
data class ArrayMatcher<in T : Any>(
    val matchers: List<Matcher<Any>>,
) : Matcher<T>,
    CapturingMatcher {
    override fun capture(arg: Any?) {
        if (arg == null || !arg.isArray()) {
            return
        }

        val arr = arg.toArray()

        repeat(min(arr.size, matchers.size)) { i ->
            val matcher = matchers[i]
            if (matcher is CapturingMatcher) {
                matcher.capture(arr[i])
            }
        }
    }

    override fun match(arg: T?): Boolean {
        if (arg == null || !arg.isArray()) {
            return false
        }

        val arr = arg.toArray()

        if (arr.size != matchers.size) {
            return false
        }

        repeat(arr.size) { i ->
            if (!matchers[i].matchOperand(arr[i])) {
                return false
            }
        }

        return true
    }

    override fun substitute(map: Map<Any, Any>) = copy(matchers = matchers.map { it.substitute(map) })

    override fun toString(): String = matchers.joinToString(prefix = "[", postfix = "]")
}

private fun Any.isArray(): Boolean =
    this is Array<*> ||
        this is BooleanArray ||
        this is ByteArray ||
        this is CharArray ||
        this is ShortArray ||
        this is IntArray ||
        this is LongArray ||
        this is FloatArray ||
        this is DoubleArray

class VarargArrayMatcher(
    private val predicate: (Array<*>) -> Boolean,
) : Matcher<Any> {
    override fun match(arg: Any?): Boolean = arg != null && predicate(arg.toArray())

    override fun toString(): String = "varargArray()"
}

data class VarargMatcher<T : Any>(
    private val all: Boolean,
    private val matcher: MockKMatcherScope.MockKVarargScope.(T?) -> Boolean,
    val prefix: List<Matcher<T>> = listOf(),
    val postfix: List<Matcher<T>> = listOf(),
) : Matcher<Any>,
    CapturingMatcher {
    @Suppress("UNCHECKED_CAST")
    override fun match(arg: Any?): Boolean {
        if (arg == null) {
            return false
        }

        val arr = arg.toArray()

        if (arr.size < prefix.size + postfix.size) {
            return false
        }

        repeat(prefix.size) {
            val el = arr[it] as T?
            if (!prefix[it].matchOperand(el)) {
                return false
            }
        }

        repeat(postfix.size) {
            val el = arr[arr.size - postfix.size + it] as T?
            if (!postfix[it].matchOperand(el)) {
                return false
            }
        }

        val centralPartSize = arr.size - postfix.size - prefix.size

        if (all) {
            repeat(centralPartSize) {
                val position = it + prefix.size
                val el = arr[position] as T?
                val scope = MockKMatcherScope.MockKVarargScope(position, arr.size)
                if (!scope.matcher(el)) {
                    return false
                }
            }
            return true
        } else {
            repeat(centralPartSize) {
                val position = it + prefix.size
                val el = arr[position] as T?
                val scope = MockKMatcherScope.MockKVarargScope(position, arr.size)
                if (scope.matcher(el)) {
                    return true
                }
            }
            return false
        }
    }

    @Suppress("UNCHECKED_CAST")
    override fun capture(arg: Any?) {
        if (arg == null) {
            return
        }

        val arr = arg.toArray()

        if (arr.size < prefix.size + postfix.size) {
            return
        }

        repeat(prefix.size) {
            val el = arr[it] as T?
            val elMatcher = prefix[it]
            if (elMatcher is CapturingMatcher) {
                elMatcher.capture(el)
            }
        }

        repeat(postfix.size) {
            val el = arr[arr.size - postfix.size + it] as T?
            val elMatcher = postfix[it]
            if (elMatcher is CapturingMatcher) {
                elMatcher.capture(el)
            }
        }
    }

    override fun substitute(map: Map<Any, Any>): Matcher<Any> =
        copy(
            prefix = prefix.map { it.substitute(map) },
            postfix = postfix.map { it.substitute(map) },
        )

    override fun toString() = "VarargMatcher(all=$all, prefix=$prefix, postfix=$postfix, centralPart=lambda)"
}

/**
 * Tells whether [arg] has a type that this operand of `and`, `or` or `not`, or this matcher of one
 * vararg element, accepts. A typed operand gets the type check that a top-level typed matcher gets,
 * so an argument of another type neither matches it nor is captured by it, instead of reaching it
 * and failing with a ClassCastException.
 * The parameter type is not known here, so a value class operand also accepts the underlying
 * value, as for a top-level matcher on a parameter of that value class.
 */
private fun Any.acceptsOperandType(arg: Any?): Boolean =
    arg == null || this !is TypedMatcher || checkTypeWithParameterType(arg, argumentType)

private fun <T> Matcher<T>.matchOperand(arg: T?): Boolean = acceptsOperandType(arg) && match(arg)

/**
 * Compares the operands of two composite matchers by their matchers.
 * An operand value is what the operand matcher returned while the call was recorded. For a matcher
 * such as `match { }` that is a placeholder instance created without running a constructor, so its
 * own `equals` and `hashCode` cannot be relied on, and may throw.
 */
private fun CompositeMatcher<*>.hasSameOperands(other: CompositeMatcher<*>): Boolean {
    val matchers = subMatchers
    val otherMatchers = other.subMatchers
    if (matchers != null && otherMatchers != null) {
        return matchers == otherMatchers
    }
    val values = operandValues
    val otherValues = other.operandValues
    return matchers == null && otherMatchers == null &&
        values.size == otherValues.size &&
        values.indices.all { values[it] === otherValues[it] }
}

private fun CompositeMatcher<*>.operandsHashCode(): Int = subMatchers?.hashCode() ?: 0

fun CompositeMatcher<*>.captureSubMatchers(arg: Any?) {
    subMatchers?.let {
        it
            .filterIsInstance<CapturingMatcher>()
            .filter { matcher -> matcher.acceptsOperandType(arg) }
            .forEach { matcher -> matcher.capture(arg) }
    }
}

/**
 * any<T>() that carries type information so InvocationMatcher can apply checkType()
 *
 * This matcher matches any value, but its type-checking is important for verification/stubbing.
 * It also supports Kotlin value classes where the runtime argument may be represented by the
 * underlying type (boxed/unboxed forms).
 */
data class AnyTypedMatcher(
    override val argumentType: KClass<*>,
) : Matcher<Any>,
    TypedMatcher,
    EquivalentMatcher {
    override fun match(arg: Any?): Boolean = true

    override fun equivalent(): Matcher<Any> = this

    override fun checkType(arg: Any?): Boolean {
        if (arg == null) return true
        if (argumentType.simpleName == null) return true

        return argumentType.valueClassAwareIsInstance(arg, null)
    }

    override fun toString(): String = "any<${argumentType.simpleName}>()"
}
