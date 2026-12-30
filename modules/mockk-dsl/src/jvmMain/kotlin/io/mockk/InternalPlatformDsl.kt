package io.mockk

import kotlinx.coroutines.runBlocking
import java.lang.reflect.AccessibleObject
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.ParameterizedType
import java.lang.reflect.WildcardType
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.Continuation
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.KMutableProperty1
import kotlin.reflect.KProperty1
import kotlin.reflect.KType
import kotlin.reflect.KTypeParameter
import kotlin.reflect.full.allSuperclasses
import kotlin.reflect.full.functions
import kotlin.reflect.full.isSubclassOf
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.jvm.isAccessible
import kotlin.reflect.jvm.javaMethod
import kotlin.reflect.jvm.javaType
import kotlin.reflect.jvm.kotlinProperty

actual object InternalPlatformDsl {
    actual fun identityHashCode(obj: Any): Int = System.identityHashCode(obj)

    actual fun <T> runCoroutine(block: suspend () -> T): T =
        runBlocking {
            block()
        }

    actual fun Any?.toStr() =
        try {
            when (this) {
                null -> "null"
                is BooleanArray -> this.contentToString()
                is ByteArray -> this.contentToString()
                is CharArray -> this.contentToString()
                is ShortArray -> this.contentToString()
                is IntArray -> this.contentToString()
                is LongArray -> this.contentToString()
                is FloatArray -> this.contentToString()
                is DoubleArray -> this.contentToString()
                is Array<*> -> this.contentDeepToString()
                Void.TYPE.kotlin -> "void"
                kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED -> "SUSPEND_MARKER"
                is Continuation<*> -> "continuation {}"
                is KClass<*> -> this.simpleName ?: "<null name class>"
                is Method -> name + "(" + parameterTypes.joinToString { it.simpleName } + ")"
                is Function<*> -> "lambda {}"
                else -> toString()
            }
        } catch (thr: Throwable) {
            "<error \"$thr\">"
        }

    actual fun deepEquals(
        obj1: Any?,
        obj2: Any?,
    ): Boolean =
        when {
            obj1 === obj2 -> true

            obj1 == null || obj2 == null -> false

            obj1.javaClass.isArray && obj2.javaClass.isArray -> arrayDeepEquals(obj1, obj2)

            else -> obj1 == obj2
        }

    private fun arrayDeepEquals(
        obj1: Any,
        obj2: Any,
    ): Boolean {
        // Arrays of different types are not equal: an IntArray never equals a LongArray or an Array<Int>
        return when (obj1) {
            is BooleanArray -> obj2 is BooleanArray && obj1 contentEquals obj2
            is ByteArray -> obj2 is ByteArray && obj1 contentEquals obj2
            is CharArray -> obj2 is CharArray && obj1 contentEquals obj2
            is ShortArray -> obj2 is ShortArray && obj1 contentEquals obj2
            is IntArray -> obj2 is IntArray && obj1 contentEquals obj2
            is LongArray -> obj2 is LongArray && obj1 contentEquals obj2
            is FloatArray -> obj2 is FloatArray && obj1 contentEquals obj2
            is DoubleArray -> obj2 is DoubleArray && obj1 contentEquals obj2
            else -> obj2 is Array<*> && obj1 as Array<*> contentDeepEquals obj2
        }
    }

    actual fun unboxChar(value: Any): Any = value

    actual fun Any.toArray(): Array<*> =
        when (this) {
            is BooleanArray -> this.toTypedArray()
            is ByteArray -> this.toTypedArray()
            is CharArray -> this.toTypedArray()
            is ShortArray -> this.toTypedArray()
            is IntArray -> this.toTypedArray()
            is LongArray -> this.toTypedArray()
            is FloatArray -> this.toTypedArray()
            is DoubleArray -> this.toTypedArray()
            else -> this as Array<*>
        }

    actual fun classForName(name: String): Any = Class.forName(name).kotlin

    actual fun dynamicCall(
        self: Any,
        methodName: String,
        args: Array<out Any?>,
        anyContinuationGen: () -> Continuation<*>,
    ): Any? {
        val params = arrayOf(self, *args)
        val candidates =
            self::class
                .allAncestorFunctions()
                .filter { it.name == methodName && it.parameters.size == params.size }
        val func =
            candidates.filter { it.matchesDynamicCall(params, allowSuspendFallback = false) }.mostSpecific()
                ?: candidates.filter { it.matchesDynamicCall(params, allowSuspendFallback = true) }.mostSpecific()
                ?: throw MockKException(
                    "can't find function $methodName(${args.joinToString(", ")}) of class ${self.javaClass.name} for dynamic call.\n" +
                        "If you were trying to verify a private function, make sure to provide type information to exactly match the functions signature.",
                )

        func.javaMethod?.let { makeAccessible(it) }
        return if (func.isSuspend) {
            func.call(*params, anyContinuationGen())
        } else {
            func.call(*params)
        }
    }

    private fun KFunction<*>.matchesDynamicCall(
        params: Array<out Any?>,
        allowSuspendFallback: Boolean,
    ): Boolean =
        parameters.withIndex().all { (index, parameter) ->
            val value = params[index] ?: return@all acceptsNull(parameter.type)
            when (val classifier = parameter.type.classifier) {
                is KClass<*> -> classifier.isInstance(value)
                is KTypeParameter -> classifier.upperBounds.anyIsInstance(value)
                null -> allowSuspendFallback && parameter.type.matchesSuspendFunctionOnJvm(value)
                else -> false
            }
        }

    /**
     * The overload the compiler would choose for the same arguments: `log(String)` rather than
     * `log(Any)` for a string. If none is more specific than all the others, the first one is used.
     */
    private fun Sequence<KFunction<*>>.mostSpecific(): KFunction<*>? {
        val overloads = toList()
        return overloads.firstOrNull { overload -> overloads.all { overload.isAsSpecificAs(it) } } ?: overloads.firstOrNull()
    }

    private fun KFunction<*>.isAsSpecificAs(other: KFunction<*>): Boolean =
        parameters.zip(other.parameters).all { (parameter, otherParameter) ->
            val cls = parameter.type.upperClass() ?: return@all false
            val otherCls = otherParameter.type.upperClass() ?: return@all false
            cls.isSubclassOf(otherCls)
        }

    private fun KType.upperClass(): KClass<*>? =
        when (val classifier = classifier) {
            is KClass<*> -> classifier
            is KTypeParameter -> classifier.upperBounds.firstOrNull()?.classifier as? KClass<*>
            else -> null
        }

    private fun KFunction<*>.acceptsNull(type: KType): Boolean {
        val typeParameter = type.classifier as? KTypeParameter
        return type.isMarkedNullable ||
            typeParameter?.upperBounds?.all { it.isMarkedNullable } == true ||
            // Java types carry no nullability, so there only a primitive rules null out
            (isDeclaredInJava() && (type.javaType as? Class<*>)?.isPrimitive != true)
    }

    private fun KFunction<*>.isDeclaredInJava(): Boolean = javaMethod?.declaringClass?.isAnnotationPresent(Metadata::class.java) == false

    private fun KType.matchesSuspendFunctionOnJvm(value: Any?): Boolean {
        // Before Kotlin 2.3 (KT-79206), suspend function types have no classifier.
        // Their JVM function signature still includes the extra Continuation argument.
        val signature = javaType as? ParameterizedType ?: return false
        val functionClass = signature.rawType as? Class<*> ?: return false
        if (!Function::class.java.isAssignableFrom(functionClass) || !functionClass.isInstance(value)) return false

        val arguments = signature.actualTypeArguments
        val continuationArgument = arguments.getOrNull(arguments.size - 2)
        val continuationType = (continuationArgument as? WildcardType)?.lowerBounds?.singleOrNull() ?: continuationArgument
        return (continuationType as? ParameterizedType)?.rawType == Continuation::class.java
    }

    private fun KClass<*>.allAncestorFunctions(): Sequence<KFunction<*>> = membersInHierarchy { functions }

    /**
     * The members [members] lists for this class, then for each of its supertypes.
     *
     * kotlin-reflect cannot list the members of a Java class that overrides a Kotlin suspend
     * function ("Incorrect resolution sequence for Java method"). A subclass proxy of a mocked
     * interface or abstract class is such a class, as it carries no Kotlin `@Metadata`, so it
     * contributes nothing here and the members it overrides are found on the mocked type.
     */
    private fun <T> KClass<*>.membersInHierarchy(members: KClass<*>.() -> Collection<T>): Sequence<T> =
        (sequenceOf(this) + this.allSuperclasses.asSequence())
            .flatMap { cls -> runCatching { cls.members() }.getOrDefault(emptyList()) }

    private fun List<KType>.anyIsInstance(value: Any?): Boolean =
        any { bound ->
            val classifier = bound.classifier
            if (classifier is KClass<*>) {
                classifier.isInstance(value)
            } else {
                false
            }
        }

    actual fun dynamicGet(
        self: Any,
        name: String,
    ): Any? {
        val property =
            self::class
                .membersInHierarchy { memberProperties }
                .filterIsInstance<KProperty1<Any, Any?>>()
                .firstOrNull {
                    it.name == name
                } ?: throw MockKException("can't find property $name for dynamic property get")

        property.isAccessible = true
        return property.get(self)
    }

    actual fun dynamicSet(
        self: Any,
        name: String,
        value: Any?,
    ) {
        val property =
            self::class
                .membersInHierarchy { memberProperties }
                .filterIsInstance<KMutableProperty1<Any, Any?>>()
                .firstOrNull {
                    it.name == name
                } ?: throw MockKException("can't find property $name for dynamic property set")

        property.isAccessible = true
        return property.set(self, value)
    }

    actual fun dynamicSetField(
        self: Any,
        name: String,
        value: Any?,
    ) {
        dynamicSetFieldIfPresent(self, name, value)
    }

    actual fun dynamicSetFieldIfPresent(
        self: Any,
        name: String,
        value: Any?,
    ): Boolean {
        // The property backing a stubbed getter is often declared in a superclass of the
        // mocked class (issue #1371): the compiler reads such a field directly, bypassing the
        // getter, so the value has to be written where the field actually lives.
        var clazz: Class<*>? = self.javaClass
        while (clazz != null) {
            val field = clazz.declaredFields.firstOrNull { it.name == name }
            if (field != null) {
                makeAccessible(field)
                field.set(self, field.unboxValueClass(value))
                return true
            }
            clazz = clazz.superclass
        }
        return false
    }

    /**
     * The field of a property with a value-class type usually holds the underlying value.
     */
    private fun Field.unboxValueClass(value: Any?): Any? {
        if (value == null || type == value.javaClass || value.javaClass.getAnnotation(JvmInline::class.java) == null) return value
        if (kotlinProperty?.returnType?.classifier != value::class) return value
        return value.javaClass
            .getDeclaredMethod("unbox-impl")
            .also(::makeAccessible)
            .invoke(value)
    }

    fun makeAccessible(obj: AccessibleObject) {
        try {
            obj.isAccessible = true
        } catch (ex: Throwable) {
            // skip
        }
    }

    actual fun <T> threadLocal(initializer: () -> T): InternalRef<T> {
        class TL :
            ThreadLocal<T>(),
            InternalRef<T> {
            override fun initialValue(): T = initializer()

            override val value: T
                get() = get()
        }
        return TL()
    }

    actual fun counter() =
        object : InternalCounter {
            val atomicValue = AtomicLong()

            override val value: Long
                get() = atomicValue.get()

            override fun increment() = atomicValue.getAndIncrement()
        }

    actual fun <T> coroutineCall(lambda: suspend () -> T): CoroutineCall<T> = JvmCoroutineCall(lambda)

    @Suppress("UNCHECKED_CAST")
    internal actual fun <T : Any> boxCast(
        cls: KClass<*>,
        arg: Any,
    ): T {
        return if (cls.isJvmInlineValueClass()) {
            if (cls.isInstance(arg)) return arg as T

            val constructor = cls.primaryConstructor!!.apply { isAccessible = true }
            val value =
                constructor.parameters
                    .singleOrNull()
                    ?.type
                    ?.classifier
                    .let { boxedClass ->
                        if (boxedClass is KClass<*> && boxedClass.isValue && !boxedClass.isInstance(arg)) {
                            boxCast<Any>(boxedClass, arg)
                        } else {
                            arg
                        }
                    }

            constructor.call(value) as T
        } else {
            arg as T
        }
    }

    internal actual fun boxNullPayload(cls: KClass<*>): Any? {
        if (!cls.isJvmInlineValueClass()) return null
        val constructor = cls.primaryConstructor ?: return null
        val type = constructor.parameters.singleOrNull()?.type ?: return null
        val value =
            when {
                type.isMarkedNullable -> null
                else -> boxNullPayload(type.classifier as? KClass<*> ?: return null) ?: return null
            }
        return constructor.apply { isAccessible = true }.call(value)
    }

    internal actual fun substituteArrayElements(
        value: Any,
        substituteElement: (Any?) -> Any?,
    ): Any {
        if (value !is Array<*>) return value
        var changed = false
        val elements =
            value.map { element ->
                val substituted = substituteElement(element)
                if (substituted !== element) changed = true
                substituted
            }
        if (!changed) return value
        val result =
            java.lang.reflect.Array
                .newInstance(value.javaClass.componentType, elements.size)
        for ((index, element) in elements.withIndex()) {
            java.lang.reflect.Array
                .set(result, index, element)
        }
        return result
    }
}

class JvmCoroutineCall<T>(
    private val lambda: suspend () -> T,
) : CoroutineCall<T> {
    companion object {
        val callMethod: Method = JvmCoroutineCall::class.java.getMethod("callCoroutine", Continuation::class.java)
    }

    suspend fun callCoroutine() = lambda()

    override fun callWithContinuation(continuation: Continuation<*>): T =
        try {
            @Suppress("UNCHECKED_CAST")
            callMethod.invoke(this, continuation) as T
        } catch (ex: InvocationTargetException) {
            throw ex.targetException
        }
}

// Only an @JvmInline value class carries the synthetic unbox/box members the boxing helpers
// rely on. Kotlin 2.5 "full" value classes report isValue = true but compile to regular
// classes and must be handled as such (issue #1788).
private fun KClass<*>.isJvmInlineValueClass(): Boolean = java.isAnnotationPresent(JvmInline::class.java) && isValue
