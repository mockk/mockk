package io.mockk.impl.instantiation

import io.mockk.BackingFieldValue
import io.mockk.BackingFieldValueProvider
import io.mockk.InternalPlatformDsl
import io.mockk.MethodDescription
import io.mockk.MockKException
import io.mockk.core.ValueClassSupport.boxedValue
import io.mockk.core.ValueClassSupport.innermostBoxedClass
import io.mockk.core.ValueClassSupport.isBoxedWhenNullable
import io.mockk.core.ValueClassSupport.maybeBoxValueForMethodReturn
import io.mockk.impl.InternalPlatform
import io.mockk.impl.stub.Stub
import io.mockk.impl.stub.StubRepository
import io.mockk.proxy.MockKInvocationHandler
import io.mockk.proxy.MockKOriginalCallWithArgs
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.TypeVariable
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Callable
import kotlin.coroutines.Continuation
import kotlin.reflect.KClass
import kotlin.reflect.KMutableProperty
import kotlin.reflect.KParameter
import kotlin.reflect.KProperty1
import kotlin.reflect.KType
import kotlin.reflect.KTypeParameter
import kotlin.reflect.full.allSuperclasses
import kotlin.reflect.full.allSupertypes
import kotlin.reflect.full.memberProperties
import kotlin.reflect.jvm.javaField
import kotlin.reflect.jvm.javaMethod
import kotlin.reflect.jvm.jvmErasure
import kotlin.reflect.jvm.kotlinFunction

object JvmMockFactoryHelper {
    fun mockHandler(stub: Stub): MockKInvocationHandler = mockHandler(stub, null)

    /**
     * @param registerSelfRepository when set, the handled instance is registered with this
     * repository before the first invocation reaches it. Spies built through the real default
     * constructor (`spyk(Cls::class)`) dispatch calls made from field initializers and the
     * Kotlin `init` block to this handler while the instance is still being constructed,
     * i.e. before [io.mockk.impl.instantiation.AbstractMockFactory] can add it to the
     * repository, and the recorder resolves the stub by looking the instance up (#1288).
     */
    internal fun mockHandler(
        stub: Stub,
        registerSelfRepository: StubRepository?,
    ) = object : MockKInvocationHandler {
        override fun invocation(
            self: Any,
            method: Method?,
            originalCall: Callable<*>?,
            args: Array<Any?>,
        ) = stdFunctions(self, method!!, args) {
            if (registerSelfRepository != null && registerSelfRepository[self] == null) {
                registerSelfRepository.add(self, stub)
            }

            if (method.isKotlinInline()) {
                throw MockKException("Mocking Kotlin inline functions is not supported")
            }

            if (method.isResumedBy(args)) {
                return@stdFunctions handleOriginalCall(originalCall, method, stub)
            }

            stub.handleInvocation(
                self,
                method.toDescription(),
                {
                    handleOriginalCall(originalCall, method, stub)
                },
                originalCallWithArgs(originalCall, method, stub),
                args,
                findBackingField(self, method),
            )
        }
    }

    /**
     * A re-invocation of the original method with caller-supplied arguments, used by the
     * answer scope's `coCallOriginal()` and the guarded `callOriginal()` path to substitute
     * the continuation a suspend original is invoked with (#1215). Only the instrumented
     * mock maker's callable supports that; `null` everywhere else, so the answer scope
     * falls back to the plain original call or reports the missing support.
     */
    private fun originalCallWithArgs(
        originalMethod: Callable<*>?,
        method: Method,
        stub: Stub,
    ): ((List<Any?>) -> Any?)? =
        (originalMethod as? MockKOriginalCallWithArgs)?.let { callable ->
            { newArgs: List<Any?> ->
                handleOriginalCall({ callable.callWithArgs(newArgs.toTypedArray()) }, method, stub)
            }
        }

    private fun findBackingField(
        clazz: KClass<*>,
        method: Method,
    ): KProperty1<*, *>? =
        runCatching {
            /**
             * `runCatching()` is used to avoid crashes when analyzing unsupported types as
             * top-file extension function resulting into
             * `Packages and file facades are not yet supported in Kotlin reflection.`
             *
             * Also, the functional types are unsupported, we skip them early.
             */

            if (Function::class.java.isAssignableFrom(clazz.java)) {
                return null
            }

            // A subclass proxy that overrides a suspend function cannot be listed by kotlin-reflect,
            // so the supertypes, where the property is declared, are searched as well.
            return (sequenceOf(clazz) + clazz.allSuperclasses)
                .flatMap { cls -> runCatching { cls.memberProperties }.getOrDefault(emptyList()) }
                .firstOrNull {
                    it.getter.javaMethod == method ||
                        (it is KMutableProperty<*> && it.setter.javaMethod == method)
                }
        }.getOrNull()

    private fun findBackingField(
        self: Any,
        method: Method,
    ): BackingFieldValueProvider =
        {
            val property = findBackingField(self::class, method)
            property?.javaField?.let { field ->
                BackingFieldValue(
                    property.name,
                    {
                        InternalPlatformDsl.makeAccessible(field)
                        val value = field.get(self)
                        property.getter.javaMethod?.let { getter -> maybeBoxValueForMethodReturn(getter, value) } ?: value
                    },
                    {
                        InternalPlatformDsl.makeAccessible(field)
                        field.set(self, property.unboxForField(field, it))
                    },
                )
            }
        }

    /**
     * The field of a property with a value-class type usually holds the underlying value.
     */
    private fun KProperty1<*, *>.unboxForField(
        field: Field,
        value: Any?,
    ): Any? {
        val type = returnType.jvmErasure
        return if (value != null && type.java != field.type && type.isInstance(value)) value.boxedValue else value
    }

    private inline fun stdFunctions(
        self: Any,
        method: Method,
        args: Array<Any?>,
        otherwise: () -> Any?,
    ): Any? {
        if (self is Class<*>) {
            if (method.isHashCode()) {
                return System.identityHashCode(self)
            } else if (method.isEquals()) {
                return self === args[0]
            }
        }
        return otherwise()
    }

    private fun handleOriginalCall(
        originalMethod: Callable<*>?,
        method: Method,
        stub: Stub,
    ): Any? {
        if (originalMethod == null) {
            throw MockKException("No way to call original method ${method.toDescription()}")
        }

        return handleOriginalCall({ originalMethod.call() }, method, stub)
    }

    private fun handleOriginalCall(
        invokeOriginal: () -> Any?,
        method: Method,
        stub: Stub,
    ): Any? =
        try {
            invokeOriginal()
        } catch (ex: InvocationTargetException) {
            val cause = ex.cause ?: throw ex

            throw if (cause.isAndroidNotMockedStubException()) {
                MockKException(androidNotMockedStubMessage(cause, method.toDescription(), stub), cause)
            } else {
                cause
            }
        }

    /**
     * Unit tests on the JVM get their android.jar classes from the mockable jar the Android
     * Gradle Plugin generates: unless the build sets `returnDefaultValues = true`, every method
     * body there is replaced with `throw new RuntimeException("Method <name> in <class> not
     * mocked. See ...")`. Mocks that fall through to the original implementation (static mocks,
     * object mocks, spies) hit exactly that body when no answer matched the call, and the raw
     * exception reads as if the mocking setup was ignored altogether — although usually the
     * answers are there and it is just a sibling overload that carries them (#1250).
     *
     * The pattern is specific enough that real code throwing it is implausible; if that ever
     * happens, the original exception stays attached as the cause, so nothing is lost.
     */
    private fun Throwable.isAndroidNotMockedStubException(): Boolean {
        if (this !is RuntimeException) return false
        val text = message ?: return false
        return text.startsWith("Method ") && " not mocked" in text
    }

    private fun androidNotMockedStubMessage(
        cause: Throwable,
        description: MethodDescription,
        stub: Stub,
    ): String {
        val configured =
            stub
                .matcherUsages()
                .keys
                .map { "${it.method.declaringClass.simpleName}.${it.method}" }
                .distinct()
                .sorted()
                .joinToString("\n  ")
        val configuredSection =
            if (configured.isEmpty()) {
                "No answers are configured on the mock at all"
            } else {
                "Answers configured on the mock match only:\n  $configured"
            }
        val suggestedMatchers = description.paramTypes.joinToString(", ") { "any<${it.simpleName}>()" }
        val called = "${description.declaringClass.simpleName}.$description"
        val suggestedCall = "${description.declaringClass.simpleName}.${description.name}($suggestedMatchers)"

        return "no answer matched $called, so the call ran the original implementation, " +
            "which is an Android mockable-jar stub and threw:\n" +
            "  $cause\n" +
            "$configuredSection.\n" +
            "An every { ... } block answers only the exact overload signature it records, so " +
            "stub the overload that is actually called, e.g. " +
            "every { $suggestedCall } returns ..."
    }

    /**
     * A suspend function that has suspended is resumed by its own continuation calling the function
     * again (the compiler-generated continuation class declared in it, with the sign bit of `label`
     * set). That call continues the original invocation rather than making a new one, so it goes
     * straight to the original code without being recorded or answered (#554).
     */
    private fun Method.isResumedBy(args: Array<Any?>): Boolean {
        val continuation = args.lastOrNull() as? Continuation<*> ?: return false
        val continuationClass = continuation.javaClass
        if (continuationClass.enclosingMethod != this) return false

        val label =
            runCatching {
                val field = continuationClass.getDeclaredField("label")
                InternalPlatformDsl.makeAccessible(field)
                field.getInt(continuation)
            }.getOrNull() ?: return false
        return label and Int.MIN_VALUE != 0
    }

    /**
     * Whether this method is a Kotlin `inline` function. Every mocked call goes through this
     * check, and an uncached call re-runs the kotlin-reflect lookup on the declaring class each
     * time, so the result is memoized per [Method] in [inlineCache] (#1627).
     *
     * The outcome only depends on the method's Kotlin metadata, so it is the same for every
     * reflected instance of the same logical method, and the failure branch is deterministic
     * too: kotlin-reflect fails on a class it cannot analyze no matter how often it is asked.
     * Memoizing `false` therefore cannot turn a later success into a different behavior.
     */
    internal fun Method.isKotlinInline(): Boolean = inlineCache[this] ?: computeIsKotlinInline().also { inlineCache[this] = it }

    private fun Method.computeIsKotlinInline(): Boolean =
        try {
            kotlinFunction?.isInline == true
        } catch (_: Throwable) {
            // Reading kotlinFunction makes kotlin-reflect resolve the whole declaring class
            // hierarchy, which fails in unforeseeable ways on classes it cannot analyze (#1432,
            // #1439, #1512), so the same broad catch as toDescription() below is needed.
            // Detection is best-effort: an unanalyzable method counts as not inline and mocking
            // proceeds.
            false
        }

    /**
     * The class [mockedType] gives to the type parameter [method] returns: `Book` for `save()` of
     * `BaseRepository<T>` in `BookRepository : BaseRepository<Book>`. `null` when the method
     * returns no type parameter, when it cannot be told apart from an overload, or when its
     * signature or a supertype cannot be read.
     *
     * The erased return type of such a method is `Any`, and a relaxed mock that answers with it
     * hands the caller a value it cannot cast (#321). A mock of the generic type itself,
     * `mockk<BaseRepository<Book>>()`, binds nothing and keeps the erased type: MockK sees only
     * the class there, not its type argument.
     */
    internal fun returnTypeBoundBy(
        mockedType: KClass<*>,
        method: MethodDescription,
    ): KClass<*>? =
        runCatching {
            // The return type tells overloads apart that differ only in it, and `Int` from `Int?`
            // parameters, which are the same `KClass`.
            val javaMethod =
                method.declaringClass.java.declaredMethods.singleOrNull {
                    it.name == method.name &&
                        !it.isSynthetic &&
                        it.returnType.kotlin == method.returnType &&
                        it.parameterTypes.map { type -> type.kotlin } == method.paramTypes
                } ?: return null
            // The JVM signature tells whether a type parameter is returned, without kotlin-reflect;
            // a suspend function returns through its continuation, so it is always looked at.
            if (javaMethod.genericReturnType !is TypeVariable<*> && !method.isSuspend) return null

            val returnType =
                javaMethod.kotlinFunction?.returnType
                    ?: findBackingField(javaMethod.declaringClass.kotlin, javaMethod)?.returnType
            (returnType?.classifier as? KTypeParameter)?.boundBy(mockedType)
        }.getOrNull()

    /**
     * The argument a supertype of [mockedType] passes for this type parameter. A type parameter of
     * a function stands for its upper bound, which a supertype may bind: `<S : T> save(entity: S): S`.
     */
    private fun KTypeParameter.boundBy(mockedType: KClass<*>): KClass<*>? {
        for (supertype in mockedType.allSupertypes) {
            val index = (supertype.classifier as? KClass<*>)?.typeParameters?.indexOf(this) ?: -1
            if (index >= 0) return supertype.arguments[index].type?.jvmErasure
        }
        return (upperBounds.firstOrNull()?.classifier as? KTypeParameter)?.boundBy(mockedType)
    }

    internal fun Method.toDescription(): MethodDescription {
        val cached = descriptionCache[this]
        if (cached != null) return cached

        val kotlinFunc =
            try {
                // workaround for
                //  https://github.com/mockk/mockk/issues/18
                //  https://github.com/mockk/mockk/issues/22
                kotlinFunction
            } catch (ex: Throwable) {
                null
            }

        val vararg =
            when {
                kotlinFunc != null ->
                    kotlinFunc.parameters
                        .filter { it.kind != KParameter.Kind.INSTANCE }
                        .indexOfFirst { it.isVararg }

                isVarArgs ->
                    parameterTypes.size - 1

                else -> -1
            }

        val returnTypeIsUnit =
            when {
                kotlinFunc != null ->
                    kotlinFunc.returnType.toString() == "kotlin.Unit"

                else ->
                    returnType == Void.TYPE
            }

        val returnTypeIsNothing =
            kotlinFunc?.returnType?.toString() == "kotlin.Nothing"

        val lastParamIsContinuation =
            parameterTypes.lastOrNull()?.let {
                Continuation::class.java.isAssignableFrom(it)
            } ?: false

        // `kotlinFunc?.isSuspend` is normally authoritative, but it is not trusted on its own:
        // some kotlin-reflect versions misreport `isSuspend = false` for a suspend member of a
        // functional (SAM) interface, even though the compiled method still carries the trailing
        // `Continuation` parameter (see #1555). Falling back to the Java-level signature check
        // whenever it disagrees keeps suspend detection correct regardless of that skew.
        val isSuspend = kotlinFunc?.isSuspend == true || lastParamIsContinuation

        val isFnCall = Function::class.java.isAssignableFrom(declaringClass)

        val kotlinReturnType =
            kotlinFunc?.returnType
                ?: findBackingField(declaringClass.kotlin, this)?.returnType
        val returnTypeNullable = kotlinReturnType?.isMarkedNullable ?: false
        val returnTypeClass: KClass<*> =
            when (kotlinReturnType) {
                is KType -> kotlinReturnType.classifier as? KClass<*> ?: returnType.kotlin
                is KClass<*> -> kotlinReturnType
                else -> returnType.kotlin
            }
        // Use innermostBoxedClass for value classes to handle nested value classes
        // while preventing infinite recursion (issues #1103, #1308, #1475).
        // A nullable value class over a primitive or a nullable type (e.g. Amount?, Result<T>?) is returned
        // boxed, so keep the class itself (issue #1696)
        val returnType: KClass<*> =
            if (returnTypeNullable && returnTypeClass.isBoxedWhenNullable) {
                returnTypeClass
            } else {
                returnTypeClass.innermostBoxedClass()
            }

        val androidCompatibleReturnType =
            if (returnType.qualifiedName in androidUnsupportedTypes) {
                this@toDescription.returnType.kotlin
            } else {
                returnType
            }

        val result =
            MethodDescription(
                name,
                androidCompatibleReturnType,
                returnTypeNullable,
                returnTypeIsUnit,
                returnTypeIsNothing,
                isSuspend,
                isFnCall,
                declaringClass.kotlin,
                parameterTypes.map { it.kotlin },
                vararg,
                Modifier.isPrivate(modifiers) ||
                    Modifier.isProtected(modifiers),
            )

        descriptionCache[this] = result

        return result
    }

    /**
     * These types have to be resolved to kotlin.Array on Android to work properly.
     */
    private val androidUnsupportedTypes =
        setOf(
            "kotlin.BooleanArray",
            "kotlin.ByteArray",
            "kotlin.ShortArray",
            "kotlin.CharArray",
            "kotlin.IntArray",
            "kotlin.LongArray",
            "kotlin.FloatArray",
            "kotlin.DoubleArray",
        )

    fun Method.isHashCode() = name == "hashCode" && parameterTypes.isEmpty()

    fun Method.isEquals() = name == "equals" && parameterTypes.size == 1 && parameterTypes[0] === Object::class.java

    /**
     * Description of each logical method, keyed by its reflected [Method].
     *
     * A cache keyed by method *instance* misses most of the time: the subclass proxy classes
     * backing the mocks live in a weak cache themselves, and once they are collected the next
     * mock of the same class regenerates them, capturing fresh `Method` objects for the very
     * same logical methods - every reflection lookup hands out a fresh copy on modern JDKs, so
     * regenerated proxies can never be recognized by identity. In a MockK-heavy test suite 975k
     * of 1.22M `toDescription()` calls missed for that reason, each miss re-running the
     * kotlin-reflect lookup on the declaring class (issue #1627).
     *
     * `Method.equals`/`hashCode` compare the declaring class, name and parameter types (modern
     * JDKs also the return type) instead of identity, so a map keyed by the `Method` itself hits
     * across regenerations. The maps below are weakly keyed: an entry lives exactly as long as
     * its `Method` instance is reachable - a proxy class keeps its methods in generated static
     * fields, and the JVM reflects them (softly) from the declaring class - so nothing is pinned
     * beyond the lifetime of the methods' own classes and mocks stay collectable as before.
     *
     * `java.util.WeakHashMap` needs external synchronization, which `Collections.synchronizedMap`
     * provides; the alternative lock-free structure per declaring class (`java.lang.ClassValue`)
     * is only available from Android API 26 on, while MockK runs from API 21. The lock replaces
     * a kotlin-reflect lookup, which is orders of magnitude more expensive, and mocking is not
     * normally done from several threads at once.
     *
     * Bridges cannot merge with the methods they stand for under these keys: a bridge never
     * reaches these caches in the first place, because the subclass proxy ignores synthetic
     * methods and the inline instrumentation advice resolves a bridge to the method it bridges
     * before dispatching. On JDKs where `Method.equals` also compares the return type, a stray
     * bridge would get its own entry anyway.
     */
    internal val descriptionCache: MutableMap<Method, MethodDescription> =
        Collections.synchronizedMap(WeakHashMap())

    /**
     * Memoized [isKotlinInline] results, weakly keyed like [descriptionCache]. The value is a
     * plain [Boolean] and keeps nothing alive beyond the method itself.
     */
    internal val inlineCache: MutableMap<Method, Boolean> =
        Collections.synchronizedMap(WeakHashMap())

    /**
     * Identity-keyed method cache, kept for compatibility: toDescription() keys on method
     * equality since #1627 and no longer consults this map.
     */
    val cache = InternalPlatform.weakMap<Method, MethodDescription>()
}
