@file:Suppress("DEPRECATION", "NOTHING_TO_INLINE")

package io.mockk

import io.mockk.InternalPlatformDsl.toStr
import io.mockk.MockKGateway.AnswerOpportunity
import io.mockk.MockKGateway.CallRecorder
import io.mockk.MockKGateway.ClearOptions
import io.mockk.MockKGateway.ExclusionParameters
import io.mockk.MockKGateway.VerificationParameters
import kotlinx.coroutines.awaitCancellation
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.KProperty
import kotlin.reflect.jvm.javaMethod

/**
 * Exception thrown by library
 */
class MockKException(
    message: String,
    ex: Throwable? = null,
) : RuntimeException(message, ex)

/**
 * DSL entry points.
 */
@Suppress("NOTHING_TO_INLINE")
object MockKDsl {
    /**
     * Builds a new mock for specified class
     */
    inline fun <reified T : Any> internalMockk(
        name: String? = null,
        relaxed: Boolean = false,
        moreInterfaces: Array<out KClass<*>>,
        relaxUnitFun: Boolean = false,
        block: T.() -> Unit = {},
    ): T {
        val mock =
            MockKGateway.implementation().mockFactory.mockk(
                T::class,
                name,
                relaxed,
                moreInterfaces,
                relaxUnitFun,
            )
        block(mock)
        return mock
    }

    /**
     * Builds a new spy for specified class. Initializes object via default constructor.
     */
    inline fun <T : Any> internalSpyk(
        objToCopy: T,
        name: String? = null,
        moreInterfaces: Array<out KClass<*>>,
        recordPrivateCalls: Boolean = false,
        block: T.() -> Unit = {},
    ): T {
        val spy =
            MockKGateway.implementation().mockFactory.spyk(
                null,
                objToCopy,
                name,
                moreInterfaces,
                recordPrivateCalls,
            )
        block(spy)
        return spy
    }

    /**
     * Builds a new spy for specified class. Copies fields from provided object
     */
    inline fun <reified T : Any> internalSpyk(
        name: String? = null,
        moreInterfaces: Array<out KClass<*>>,
        recordPrivateCalls: Boolean = false,
        block: T.() -> Unit = {},
    ): T {
        val spy =
            MockKGateway.implementation().mockFactory.spyk(
                T::class,
                null,
                name,
                moreInterfaces,
                recordPrivateCalls,
            )
        block(spy)
        return spy
    }

    /**
     * Creates new capturing slot
     */
    inline fun <reified T : Any?> internalSlot() = CapturingSlot<T>()

    /**
     * Starts a block of stubbing. Part of DSL.
     */
    fun <T> internalEvery(stubBlock: MockKMatcherScope.() -> T): MockKStubScope<T, T> = internalEvery(stubBlock, lenient = false)

    /**
     * Starts a block of stubbing. Part of DSL.
     *
     * @param lenient when `true` the stubs created by this block are exempt from
     * [MockKDsl.internalCheckUnnecessaryStub]
     */
    fun <T> internalEvery(
        stubBlock: MockKMatcherScope.() -> T,
        lenient: Boolean,
    ): MockKStubScope<T, T> = MockKGateway.implementation().stubber.every(stubBlock, null, lenient)

    /**
     * Starts a block of stubbing for coroutines. Part of DSL.
     */
    fun <T> internalCoEvery(stubBlock: suspend MockKMatcherScope.() -> T): MockKStubScope<T, T> =
        internalCoEvery(stubBlock, lenient = false)

    /**
     * Starts a block of stubbing for coroutines. Part of DSL.
     *
     * @param lenient when `true` the stubs created by this block are exempt from
     * [MockKDsl.internalCheckUnnecessaryStub]
     */
    fun <T> internalCoEvery(
        stubBlock: suspend MockKMatcherScope.() -> T,
        lenient: Boolean,
    ): MockKStubScope<T, T> = MockKGateway.implementation().stubber.every(null, stubBlock, lenient)

    /**
     * Verifies calls happened in the past. Part of DSL
     */
    fun internalVerify(
        ordering: Ordering = Ordering.UNORDERED,
        inverse: Boolean = false,
        atLeast: Int = 1,
        atMost: Int = Int.MAX_VALUE,
        exactly: Int = -1,
        timeout: Long = 0,
        verifyBlock: MockKVerificationScope.() -> Unit,
    ) {
        internalCheckExactlyAtMostAtLeast(exactly, atLeast, atMost, ordering)

        val min = if (exactly != -1) exactly else atLeast
        val max = if (exactly != -1) exactly else atMost

        MockKGateway.implementation().verifier.verify(
            VerificationParameters(ordering, min, max, inverse, timeout),
            verifyBlock,
            null,
        )
    }

    /**
     * Verify for coroutines
     */
    fun internalCoVerify(
        ordering: Ordering = Ordering.UNORDERED,
        inverse: Boolean = false,
        atLeast: Int = 1,
        atMost: Int = Int.MAX_VALUE,
        exactly: Int = -1,
        timeout: Long = 0,
        verifyBlock: suspend MockKVerificationScope.() -> Unit,
    ) {
        internalCheckExactlyAtMostAtLeast(exactly, atLeast, atMost, ordering)

        val min = if (exactly != -1) exactly else atLeast
        val max = if (exactly != -1) exactly else atMost

        MockKGateway.implementation().verifier.verify(
            VerificationParameters(ordering, min, max, inverse, timeout),
            null,
            verifyBlock,
        )
    }

    @PublishedApi
    internal fun internalCheckExactlyAtMostAtLeast(
        exactly: Int,
        atLeast: Int,
        atMost: Int,
        ordering: Ordering,
    ) {
        if (exactly != -1 && (atLeast != 1 || atMost != Int.MAX_VALUE)) {
            throw MockKException("specify either atLeast/atMost or exactly")
        }
        if (exactly < -1) {
            throw MockKException("exactly should be positive")
        }
        if (atLeast < 0) {
            throw MockKException("atLeast should be positive")
        }
        if (atMost < 0) {
            throw MockKException("atMost should be positive")
        }
        if (atLeast > atMost) {
            throw MockKException("atLeast should less or equal atMost")
        }

        if (ordering != Ordering.UNORDERED && ordering != Ordering.ANY) {
            if (atLeast != 1 || atMost != Int.MAX_VALUE || exactly != -1) {
                throw MockKException("atLeast, atMost, exactly is only allowed in unordered verify block")
            }
        }
    }

    /**
     * Shortcut for ordered calls verification
     */
    fun internalVerifyOrder(
        inverse: Boolean = false,
        verifyBlock: MockKVerificationScope.() -> Unit,
    ) {
        internalVerify(Ordering.ORDERED, inverse, verifyBlock = verifyBlock)
    }

    /**
     * Shortcut for all calls verification
     */
    fun internalVerifyAll(
        inverse: Boolean = false,
        verifyBlock: MockKVerificationScope.() -> Unit,
    ) {
        internalVerify(Ordering.ALL, inverse, verifyBlock = verifyBlock)
    }

    /**
     * Shortcut for sequence calls verification
     */
    fun internalVerifySequence(
        inverse: Boolean = false,
        verifyBlock: MockKVerificationScope.() -> Unit,
    ) {
        internalVerify(Ordering.SEQUENCE, inverse, verifyBlock = verifyBlock)
    }

    /**
     * Shortcut for verifying the total number of unique calls matching any of the declared patterns
     */
    fun internalVerifyAny(
        inverse: Boolean = false,
        atLeast: Int = 1,
        atMost: Int = Int.MAX_VALUE,
        exactly: Int = -1,
        timeout: Long = 0,
        verifyBlock: MockKVerificationScope.() -> Unit,
    ) {
        internalVerify(Ordering.ANY, inverse, atLeast, atMost, exactly, timeout, verifyBlock)
    }

    /**
     * Shortcut for ordered calls verification
     */
    fun internalCoVerifyOrder(
        inverse: Boolean = false,
        verifyBlock: suspend MockKVerificationScope.() -> Unit,
    ) {
        internalCoVerify(Ordering.ORDERED, inverse, verifyBlock = verifyBlock)
    }

    /**
     * Shortcut for all calls verification
     */
    fun internalCoVerifyAll(
        inverse: Boolean = false,
        verifyBlock: suspend MockKVerificationScope.() -> Unit,
    ) {
        internalCoVerify(Ordering.ALL, inverse, verifyBlock = verifyBlock)
    }

    /**
     * Shortcut for sequence calls verification
     */
    fun internalCoVerifySequence(
        inverse: Boolean = false,
        verifyBlock: suspend MockKVerificationScope.() -> Unit,
    ) {
        internalCoVerify(Ordering.SEQUENCE, inverse, verifyBlock = verifyBlock)
    }

    /**
     * Shortcut for verifying the total number of unique calls matching any of the declared patterns
     */
    fun internalCoVerifyAny(
        inverse: Boolean = false,
        atLeast: Int = 1,
        atMost: Int = Int.MAX_VALUE,
        exactly: Int = -1,
        timeout: Long = 0,
        verifyBlock: suspend MockKVerificationScope.() -> Unit,
    ) {
        internalCoVerify(Ordering.ANY, inverse, atLeast, atMost, exactly, timeout, verifyBlock)
    }

    /**
     * Exclude calls from recording
     *
     * @param current if current recorded calls should be filtered out
     */
    fun internalExcludeRecords(
        current: Boolean = true,
        excludeBlock: MockKMatcherScope.() -> Unit,
    ) {
        MockKGateway.implementation().excluder.exclude(
            ExclusionParameters(current),
            excludeBlock,
            null,
        )
    }

    /**
     * Exclude calls from recording for a suspend block
     *
     * @param current if current recorded calls should be filtered out
     */
    fun internalCoExcludeRecords(
        current: Boolean = true,
        excludeBlock: suspend MockKMatcherScope.() -> Unit,
    ) {
        MockKGateway.implementation().excluder.exclude(
            ExclusionParameters(current),
            null,
            excludeBlock,
        )
    }

    /**
     * Checks if all recorded calls were verified.
     *
     * @param clear if `true` verification state is cleared for the given mocks
     */
    fun internalConfirmVerified(
        mocks: Array<out Any>,
        clear: Boolean = false,
    ) {
        val verifier = MockKGateway.implementation().verificationAcknowledger

        // Statically mocked top-level functions and properties are keyed by their declaring
        // Kotlin file class, the same way `mockkStatic(KFunction)` and `mockkStatic(KProperty)`
        // resolve callable references, so resolve them before looking the stub up.
        val targets = mocks.map(::resolveConfirmTarget)

        if (targets.isEmpty()) {
            verifier.acknowledgeVerified()
        } else {
            targets.forEach { verifier.acknowledgeVerified(it) }
        }

        if (clear) {
            resetVerificationState(targets.toTypedArray())
        }
    }

    private fun resolveConfirmTarget(mock: Any): Any =
        when (mock) {
            is KClass<*> -> mock.java
            is KProperty<*> -> mock.getter.javaMethod?.declaringClass ?: mock
            is KFunction<*> -> mock.javaMethod?.declaringClass ?: mock
            else -> mock
        }

    private fun resetVerificationState(mocks: Array<out Any>) {
        val options =
            ClearOptions(
                answers = false,
                recordedCalls = true,
                childMocks = false,
                verificationMarks = true,
                exclusionRules = false,
            )

        MockKGateway.implementation().clearer.clear(mocks, options)
    }

    /**
     * Checks if all recorded calls are necessary.
     */
    fun internalCheckUnnecessaryStub(mocks: Array<out Any>) {
        if (mocks.isEmpty()) {
            MockKGateway.implementation().verificationAcknowledger.checkUnnecessaryStub()
        }

        for (mock in mocks) {
            MockKGateway.implementation().verificationAcknowledger.checkUnnecessaryStub(mock)
        }
    }

    /**
     * Resets information associated with mock
     */
    inline fun internalClearMocks(
        firstMock: Any,
        mocks: Array<out Any>,
        answers: Boolean = true,
        recordedCalls: Boolean = true,
        childMocks: Boolean = true,
        verificationMarks: Boolean = true,
        exclusionRules: Boolean = true,
    ) {
        MockKGateway.implementation().clearer.clear(
            arrayOf(firstMock, *mocks),
            MockKGateway.ClearOptions(
                answers,
                recordedCalls,
                childMocks,
                verificationMarks,
                exclusionRules,
            ),
        )
    }

    /**
     * Registers instance factory and returns object able to do deregistration.
     */
    inline fun <reified T : Any> internalRegisterInstanceFactory(noinline instanceFactory: () -> T): Deregisterable {
        val factoryObj =
            object : MockKGateway.InstanceFactory {
                override fun instantiate(cls: KClass<*>): Any? {
                    if (T::class == cls) {
                        return instanceFactory()
                    }
                    return null
                }
            }

        MockKGateway.implementation().instanceFactoryRegistry.registerFactory(factoryObj)
        return object : Deregisterable {
            override fun deregister() {
                MockKGateway.implementation().instanceFactoryRegistry.deregisterFactory(factoryObj)
            }
        }
    }

    /**
     * Executes block of code with registering and unregistering instance factory.
     */
    inline fun <reified T : Any, R> internalWithInstanceFactory(
        noinline instanceFactory: () -> T,
        block: () -> R,
    ): R =
        internalRegisterInstanceFactory(instanceFactory).use {
            block()
        }

    /**
     * Declares static mockk. Deprecated
     */
    inline fun <reified T : Any> internalStaticMockk() = MockKStaticScope(T::class)

    /**
     * Declares static mockk. Deprecated
     */
    inline fun internalStaticMockk(kClass: Array<KClass<*>>) = MockKStaticScope(*kClass)

    /**
     * Declares object mockk. Deprecated
     */
    inline fun internalObjectMockk(
        objs: Array<out Any>,
        recordPrivateCalls: Boolean = false,
    ) = MockKObjectScope(*objs, recordPrivateCalls = recordPrivateCalls)

    /**
     * Declares constructor mockk. Deprecated
     */
    inline fun <reified T : Any> internalConstructorMockk(
        recordPrivateCalls: Boolean = false,
        localToThread: Boolean = false,
    ) = MockKConstructorScope(T::class, recordPrivateCalls, localToThread)

    /**
     * Builds a mock for a class. Deprecated
     */
    inline fun <T : Any> internalMockkClass(
        type: KClass<T>,
        name: String?,
        relaxed: Boolean,
        moreInterfaces: Array<out KClass<*>>,
        relaxUnitFun: Boolean = false,
        block: T.() -> Unit,
    ): T {
        val mock = MockKGateway.implementation().mockFactory.mockk(type, name, relaxed, moreInterfaces, relaxUnitFun)
        block(mock)
        return mock
    }

    /**
     * Initializes
     */
    inline fun internalInitAnnotatedMocks(
        targets: List<Any>,
        overrideRecordPrivateCalls: Boolean = false,
        relaxUnitFun: Boolean = false,
        relaxed: Boolean = false,
        useDependencyOrder: Boolean = false,
    ) = MockKGateway.implementation().mockInitializer.initAnnotatedMocks(
        targets,
        overrideRecordPrivateCalls,
        relaxUnitFun,
        relaxed,
        useDependencyOrder,
    )

    /**
     * Object mockk
     */
    inline fun internalMockkObject(
        objects: Array<out Any>,
        recordPrivateCalls: Boolean = false,
    ) {
        val factory = MockKGateway.implementation().objectMockFactory

        objects.forEach {
            val cancellation = factory.objectMockk(it, recordPrivateCalls)

            internalClearMocks(it, emptyArray())

            MockKCancellationRegistry
                .subRegistry(MockKCancellationRegistry.Type.OBJECT)
                .cancelPut(it, cancellation)
        }
    }

    /**
     * Cancel object mocks.
     */
    inline fun internalUnmockkObject(objects: Array<out Any>) {
        objects.forEach {
            MockKCancellationRegistry
                .subRegistry(MockKCancellationRegistry.Type.OBJECT)
                .cancel(it)
        }
    }

    /**
     * Clear object mocks.
     */
    inline fun internalClearObjectMockk(
        objects: Array<out Any>,
        answers: Boolean = true,
        recordedCalls: Boolean = true,
        childMocks: Boolean = true,
        verificationMarks: Boolean = true,
        exclusionRules: Boolean = true,
    ) {
        for (obj in objects) {
            MockKGateway.implementation().objectMockFactory.clear(
                obj,
                MockKGateway.ClearOptions(
                    answers,
                    recordedCalls,
                    childMocks,
                    verificationMarks,
                    exclusionRules,
                ),
            )
        }
    }

    /**
     * Static mockk
     */
    inline fun internalMockkStatic(classes: Array<out KClass<*>>) {
        val factory = MockKGateway.implementation().staticMockFactory

        classes.forEach {
            val cancellation = factory.staticMockk(it)

            internalClearStaticMockk(arrayOf(it))

            MockKCancellationRegistry
                .subRegistry(MockKCancellationRegistry.Type.STATIC)
                .cancelPut(it, cancellation)
        }
    }

    /**
     * Cancel static mocks.
     */
    inline fun internalUnmockkStatic(classes: Array<out KClass<*>>) {
        classes.forEach {
            MockKCancellationRegistry
                .subRegistry(MockKCancellationRegistry.Type.STATIC)
                .cancel(it)
        }
    }

    /**
     * Clear static mocks.
     */
    inline fun internalClearStaticMockk(
        classes: Array<out KClass<*>>,
        answers: Boolean = true,
        recordedCalls: Boolean = true,
        childMocks: Boolean = true,
        verificationMarks: Boolean = true,
        exclusionRules: Boolean = true,
    ) {
        for (type in classes) {
            MockKGateway.implementation().staticMockFactory.clear(
                type,
                MockKGateway.ClearOptions(
                    answers,
                    recordedCalls,
                    childMocks,
                    verificationMarks,
                    exclusionRules,
                ),
            )
        }
    }

    /**
     * Constructor mockk
     */
    inline fun internalMockkConstructor(
        classes: Array<out KClass<*>>,
        recordPrivateCalls: Boolean = false,
        localToThread: Boolean = true,
    ) {
        val factory = MockKGateway.implementation().constructorMockFactory

        classes.forEach {
            val cancellation = factory.constructorMockk(it, recordPrivateCalls, localToThread)

            internalClearConstructorMockk(arrayOf(it))

            MockKCancellationRegistry
                .subRegistry(MockKCancellationRegistry.Type.CONSTRUCTOR)
                .cancelPut(it, cancellation)
        }
    }

    /**
     * Cancel constructor mocks.
     */
    inline fun internalUnmockkConstructor(classes: Array<out KClass<*>>) {
        classes.forEach {
            MockKGateway.implementation().constructorMockFactory.clear(
                it,
                MockKGateway.ClearOptions(
                    answers = true,
                    recordedCalls = true,
                    childMocks = true,
                    verificationMarks = true,
                    exclusionRules = true,
                ),
            )
            MockKCancellationRegistry
                .subRegistry(MockKCancellationRegistry.Type.CONSTRUCTOR)
                .cancel(it)
        }
    }

    /**
     * Clear constructor mocks.
     */
    inline fun internalClearConstructorMockk(
        classes: Array<out KClass<*>>,
        answers: Boolean = true,
        recordedCalls: Boolean = true,
        childMocks: Boolean = true,
        verificationMarks: Boolean = true,
        exclusionRules: Boolean = true,
    ) {
        for (type in classes) {
            MockKGateway.implementation().constructorMockFactory.clear(
                type,
                MockKGateway.ClearOptions(
                    answers,
                    recordedCalls,
                    childMocks,
                    verificationMarks,
                    exclusionRules,
                ),
            )
        }
    }

    /**
     * Unmockk everything
     */
    inline fun internalUnmockkAll() {
        MockKCancellationRegistry.cancelAll()
    }

    inline fun internalClearAllMocks(
        answers: Boolean = true,
        recordedCalls: Boolean = true,
        childMocks: Boolean = true,
        regularMocks: Boolean = true,
        objectMocks: Boolean = true,
        staticMocks: Boolean = true,
        constructorMocks: Boolean = true,
        verificationMarks: Boolean = true,
        exclusionRules: Boolean = true,
        currentThreadOnly: Boolean = false,
    ) {
        val options =
            MockKGateway.ClearOptions(
                answers,
                recordedCalls,
                childMocks,
                verificationMarks,
                exclusionRules,
            )
        val implementation = MockKGateway.implementation()

        implementation.clearer.clearAll(
            options,
            currentThreadOnly,
            regularMocks,
            objectMocks,
            staticMocks,
            constructorMocks,
        )
    }

    inline fun internalClearMemory(
        currentThreadOnly: Boolean = false,
        excludeMocks: List<Any> = emptyList(),
    ) {
        val implementation = MockKGateway.implementation()
        implementation.clearer.clearAllStubsFromMemory(currentThreadOnly, excludeMocks)
    }

    /*
     * Checks if provided mock is mock of certain type
     */
    fun internalIsMockKMock(
        mock: Any,
        regular: Boolean = true,
        spy: Boolean = false,
        objectMock: Boolean = false,
        staticMock: Boolean = false,
        constructorMock: Boolean = false,
    ): Boolean {
        val typeChecker = MockKGateway.implementation().mockTypeChecker

        return when {
            regular && typeChecker.isRegularMock(mock) -> true
            spy && typeChecker.isSpy(mock) -> true
            objectMock && typeChecker.isObjectMock(mock) -> true
            staticMock && typeChecker.isStaticMock(mock) -> true
            constructorMock && typeChecker.isConstructorMock(mock) -> true
            else -> false
        }
    }
}

/**
 * Verification ordering
 */
enum class Ordering {
    /**
     * Order is not important. Some calls just should happen
     */
    UNORDERED,

    /**
     * Order is not important. All calls should happen
     */
    ALL,

    /**
     * Order is important, but not all calls are checked
     */
    ORDERED,

    /**
     * Order is important and all calls should be specified
     */
    SEQUENCE,

    /**
     * Order is not important. The number of unique calls matching any of the declared patterns is checked.
     * Used by [io.mockk.verifyAny] and [io.mockk.coVerifyAny].
     */
    ANY,
}

/**
 * Basic stub/verification scope. Part of DSL.
 *
 * Inside of the scope you can interact with mocks.
 * You can chain calls to the mock, put argument matchers instead of arguments,
 * capture arguments, combine matchers in and/or/not expressions.
 *
 * It's not required to specify all arguments as matchers,
 * if the argument value is constant it's automatically replaced with eq() matcher.
 * .
 * Handling arguments that have defaults fetched from function (alike System.currentTimeMillis())
 * can be an issue, because it's not a constant. Such arguments can always be replaced
 * with some matcher.
 *
 * Provided information is gathered and associated with mock
 */
open class MockKMatcherScope(
    @PublishedApi
    internal val callRecorder: CallRecorder,
    val lambda: CapturingSlot<Function<*>>,
) {
    fun <T : Any> match(
        matcher: Matcher<T>,
        kclass: KClass<T>,
    ): T = callRecorder.matcher(matcher, kclass)

    inline fun <reified T : Any> match(matcher: Matcher<T>): T = callRecorder.matcher(matcher, T::class)

    inline fun <reified T : Any> match(noinline matcher: (T) -> Boolean): T = match(FunctionMatcher(matcher, T::class))

    inline fun <reified T : Any> matchNullable(noinline matcher: (T?) -> Boolean): T =
        match(FunctionWithNullableArgMatcher(matcher, T::class))

    /**
     * Matches if the value is equal to the provided [value] via the `deepEquals` function.
     *
     * If matchers are being used, the eq argument matcher must be used to match literal values.
     * When no matchers are used, literal arguments are automatically matched using eq.
     *
     * Example:
     * ```
     * class Calculator {
     *   fun add(a: Int, b: Int) = a + b
     * }
     *
     * val calculator = mockk<Calculator>()
     * every { calculator.add(any(), eq(5)) } returns 44
     * every { calculator.add(1, 2) returns 55
     * ```
     */
    inline fun <reified T : Any> eq(
        value: T,
        inverse: Boolean = false,
    ): T = match(EqMatcher(value, inverse = inverse))

    /**
     * Matches if the value is not equal to the provided [value] via the `deepEquals` function.
     */
    inline fun <reified T : Any> neq(value: T): T = eq(value, true)

    /**
     * Matches if the value is equal to the provided [value] via reference comparison.
     */
    inline fun <reified T : Any> refEq(
        value: T,
        inverse: Boolean = false,
    ): T = match(EqMatcher(value, ref = true, inverse = inverse))

    /**
     * Matches if the value is not equal to the provided [value] via reference comparison.
     */
    inline fun <reified T : Any> nrefEq(value: T) = refEq(value, true)

    /**
     * Matches any argument given a [KClass]
     */
    fun <T : Any> any(classifier: KClass<T>): T = match(AnyTypedMatcher(classifier), classifier)

    /**
     * Matches any argument.
     */
    inline fun <reified T : Any> any(): T = match(AnyTypedMatcher(T::class), T::class)

    /**
     * Matches any nullable argument.
     */
    inline fun <reified T : Any?> anyNullable(): T = matchNullable { true }

    inline fun <reified T : Any> capture(lst: MutableList<T>): T = match(CaptureMatcher(lst, T::class))

    /**
     * Captures a non-nullable value to a [CapturingSlot].
     *
     * Uses `io.mockk.slot` to create capturing slot.
     * @see [captureNullable] for nullable arguments.
     * Example:
     * ```
     * interface FileNetwork {
     *   fun download(name: String): File
     * }
     *
     * val network = mockk<FileNetwork>()
     * val slot = slot<String>()
     *
     * every { network.download(capture(slot)) } returns mockk()
     *
     * network.download("testfile")
     * // slot.captured is now "testfile"
     * ```
     */
    inline fun <reified T : Any> capture(lst: CapturingSlot<T>): T = match(CapturingSlotMatcher(lst, T::class))

    /**
     * Captures a nullable value to a [CapturingSlot].
     *
     * Uses `io.mockk.slot` to create capturing slot.
     * Example:
     * ```
     * interface FileNetwork {
     *   fun download(name: String): File
     * }
     *
     * val network = mockk<FileNetwork>()
     * val slot = slot<String?>()
     *
     * every { network.download(captureNullable(slot)) } returns mockk()
     *
     * network.download("testfile")
     * // slot.captured is now "testfile"
     * ```
     */
    inline fun <reified T : Any> captureNullable(lst: CapturingSlot<T?>): T? = match(CapturingNullableSlotMatcher(lst, T::class))

    /**
     * Captures a nullable value to a [MutableList].
     *
     * Uses `io.mockk.slot` to create capturing slot.
     * @see [capture] for non-nullable arguments.
     */
    inline fun <reified T : Any> captureNullable(lst: MutableList<T?>): T? = match(CaptureNullableMatcher(lst, T::class))

    /**
     * Matches if the value is equal to the provided [value] via the `compareTo` function.
     */
    inline fun <reified T : Comparable<T>> cmpEq(value: T): T = match(ComparingMatcher(value, 0, T::class))

    /**
     * Matches if the value is more than the provided [value] via the `compareTo` function.
     * @param andEquals matches more than or equal to
     */
    inline fun <reified T : Comparable<T>> more(
        value: T,
        andEquals: Boolean = false,
    ): T = match(ComparingMatcher(value, if (andEquals) 2 else 1, T::class))

    /**
     * Matches if the value is less than the provided [value] via the `compareTo` function.
     * @param andEquals matches less than or equal to
     */
    inline fun <reified T : Comparable<T>> less(
        value: T,
        andEquals: Boolean = false,
    ): T = match(ComparingMatcher(value, if (andEquals) -2 else -1, T::class))

    /**
     * Matches if the value is in range via the `compareTo` function.
     */
    inline fun <reified T : Comparable<T>> range(
        from: T,
        to: T,
        fromInclusive: Boolean = true,
        toInclusive: Boolean = true,
    ): T = and(more(from, fromInclusive), less(to, toInclusive))

    /**
     * Combines two matchers via a logical and.
     */
    inline fun <reified T : Any> and(
        left: T,
        right: T,
    ): T = match(AndOrMatcher<T>(true, left, right))

    /**
     * Combines two matchers via a logical or.
     */
    inline fun <reified T : Any> or(
        left: T,
        right: T,
    ): T = match(AndOrMatcher<T>(false, left, right))

    /**
     * Negates the matcher.
     */
    inline fun <reified T : Any> not(value: T): T = match(NotMatcher<T>(value))

    /**
     * Checks if the value is null.
     *
     * @param inverse checks if the value is not-null instead
     */
    inline fun <reified T : Any> isNull(inverse: Boolean = false): T = match(NullCheckMatcher<T>(inverse))

    inline fun <reified T : Any, R : T> ofType(cls: KClass<R>): T = match(OfTypeMatcher<T>(cls))

    /**
     * Checks if the value belongs to the type.
     */
    inline fun <reified T : Any> ofType(): T = match(OfTypeMatcher<T>(T::class))

    /**
     * Matches the entire vararg with one predicate. Spread the result as the only vararg argument.
     */
    inline fun <reified T> varargArray(crossinline predicate: (Array<out T>) -> Boolean): Array<T> {
        val matcher =
            VarargArrayMatcher { values ->
                values.all { it is T } && predicate(Array(values.size) { values[it] as T })
            }
        val elementType: KClass<*> = T::class
        return arrayOf(callRecorder.matcher(matcher, elementType) as T)
    }

    inline fun <reified T : Any> anyVararg() = varargAllNullable<T>(anyVarargElement)

    inline fun anyBooleanVararg() = anyVararg<Boolean>().toBooleanArray()

    inline fun anyByteVararg() = anyVararg<Byte>().toByteArray()

    inline fun anyCharVararg() = anyVararg<Char>().toCharArray()

    inline fun anyShortVararg() = anyVararg<Short>().toShortArray()

    inline fun anyIntVararg() = anyVararg<Int>().toIntArray()

    inline fun anyLongVararg() = anyVararg<Long>().toLongArray()

    inline fun anyFloatVararg() = anyVararg<Float>().toFloatArray()

    inline fun anyDoubleVararg() = anyVararg<Double>().toDoubleArray()

    inline fun <reified T : Any> varargAll(noinline matcher: MockKVarargScope.(T) -> Boolean) =
        varargAllNullable<T> {
            when (it) {
                null -> false
                else -> matcher(it)
            }
        }

    inline fun <reified T : Any> varargAllNullable(noinline matcher: MockKVarargScope.(T?) -> Boolean) =
        arrayOf(callRecorder.matcher(VarargMatcher(true, matcher), T::class))

    inline fun varargAllBoolean(noinline matcher: MockKVarargScope.(Boolean) -> Boolean) = varargAll(matcher).toBooleanArray()

    inline fun varargAllByte(noinline matcher: MockKVarargScope.(Byte) -> Boolean) = varargAll(matcher).toByteArray()

    inline fun varargAllChar(noinline matcher: MockKVarargScope.(Char) -> Boolean) = varargAll(matcher).toCharArray()

    inline fun varargAllShort(noinline matcher: MockKVarargScope.(Short) -> Boolean) = varargAll(matcher).toShortArray()

    inline fun varargAllInt(noinline matcher: MockKVarargScope.(Int) -> Boolean) = varargAll(matcher).toIntArray()

    inline fun varargAllLong(noinline matcher: MockKVarargScope.(Long) -> Boolean) = varargAll(matcher).toLongArray()

    inline fun varargAllFloat(noinline matcher: MockKVarargScope.(Float) -> Boolean) = varargAll(matcher).toFloatArray()

    inline fun varargAllDouble(noinline matcher: MockKVarargScope.(Double) -> Boolean) = varargAll(matcher).toDoubleArray()

    inline fun <reified T : Any> varargAny(noinline matcher: MockKVarargScope.(T) -> Boolean) =
        varargAnyNullable<T> {
            when (it) {
                null -> false
                else -> matcher(it)
            }
        }

    inline fun <reified T : Any> varargAnyNullable(noinline matcher: MockKVarargScope.(T?) -> Boolean) =
        arrayOf(callRecorder.matcher(VarargMatcher(false, matcher), T::class))

    inline fun varargAnyBoolean(noinline matcher: MockKVarargScope.(Boolean) -> Boolean) = varargAny(matcher).toBooleanArray()

    inline fun varargAnyByte(noinline matcher: MockKVarargScope.(Byte) -> Boolean) = varargAny(matcher).toByteArray()

    inline fun varargAnyChar(noinline matcher: MockKVarargScope.(Char) -> Boolean) = varargAny(matcher).toCharArray()

    inline fun varargAnyShort(noinline matcher: MockKVarargScope.(Short) -> Boolean) = varargAny(matcher).toShortArray()

    inline fun varargAnyInt(noinline matcher: MockKVarargScope.(Int) -> Boolean) = varargAny(matcher).toIntArray()

    inline fun varargAnyLong(noinline matcher: MockKVarargScope.(Long) -> Boolean) = varargAny(matcher).toLongArray()

    inline fun varargAnyFloat(noinline matcher: MockKVarargScope.(Float) -> Boolean) = varargAny(matcher).toFloatArray()

    inline fun varargAnyDouble(noinline matcher: MockKVarargScope.(Double) -> Boolean) = varargAny(matcher).toDoubleArray()

    class MockKVarargScope(
        val position: Int,
        val nArgs: Int,
    )

    inline fun <reified T : () -> R, R> invoke() = match(InvokeMatcher<T> { it() })

    inline fun <reified T : (A1) -> R, R, A1> invoke(arg1: A1) = match(InvokeMatcher<T> { it(arg1) })

    inline fun <reified T : (A1, A2) -> R, R, A1, A2> invoke(
        arg1: A1,
        arg2: A2,
    ) = match(InvokeMatcher<T> { it(arg1, arg2) })

    inline fun <reified T : (A1, A2, A3) -> R, R, A1, A2, A3> invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3) })

    inline fun <reified T : (A1, A2, A3, A4) -> R, R, A1, A2, A3, A4> invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4) })

    inline fun <reified T : (A1, A2, A3, A4, A5) -> R, R, A1, A2, A3, A4, A5> invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4, arg5) })

    inline fun <reified T : (A1, A2, A3, A4, A5, A6) -> R, R, A1, A2, A3, A4, A5, A6> invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4, arg5, arg6) })

    inline fun <reified T : (A1, A2, A3, A4, A5, A6, A7) -> R, R, A1, A2, A3, A4, A5, A6, A7> invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4, arg5, arg6, arg7) })

    inline fun <reified T : (A1, A2, A3, A4, A5, A6, A7, A8) -> R, R, A1, A2, A3, A4, A5, A6, A7, A8> invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8) })

    inline fun <reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9) -> R, R, A1, A2, A3, A4, A5, A6, A7, A8, A9> invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9) })

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10) })

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10, arg11) })

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10, arg11, arg12) })

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
    ) = match(InvokeMatcher<T> { it(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10, arg11, arg12, arg13) })

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
    ) = match(
        InvokeMatcher<T> {
            it(
                arg1,
                arg2,
                arg3,
                arg4,
                arg5,
                arg6,
                arg7,
                arg8,
                arg9,
                arg10,
                arg11,
                arg12,
                arg13,
                arg14,
            )
        },
    )

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
    ) = match(
        InvokeMatcher<T> {
            it(
                arg1,
                arg2,
                arg3,
                arg4,
                arg5,
                arg6,
                arg7,
                arg8,
                arg9,
                arg10,
                arg11,
                arg12,
                arg13,
                arg14,
                arg15,
            )
        },
    )

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
    ) = match(
        InvokeMatcher<T> {
            it(
                arg1,
                arg2,
                arg3,
                arg4,
                arg5,
                arg6,
                arg7,
                arg8,
                arg9,
                arg10,
                arg11,
                arg12,
                arg13,
                arg14,
                arg15,
                arg16,
            )
        },
    )

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
    ) = match(
        InvokeMatcher<T> {
            it(
                arg1,
                arg2,
                arg3,
                arg4,
                arg5,
                arg6,
                arg7,
                arg8,
                arg9,
                arg10,
                arg11,
                arg12,
                arg13,
                arg14,
                arg15,
                arg16,
                arg17,
            )
        },
    )

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
    ) = match(
        InvokeMatcher<T> {
            it(
                arg1,
                arg2,
                arg3,
                arg4,
                arg5,
                arg6,
                arg7,
                arg8,
                arg9,
                arg10,
                arg11,
                arg12,
                arg13,
                arg14,
                arg15,
                arg16,
                arg17,
                arg18,
            )
        },
    )

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
        arg19: A19,
    ) = match(
        InvokeMatcher<T> {
            it(
                arg1,
                arg2,
                arg3,
                arg4,
                arg5,
                arg6,
                arg7,
                arg8,
                arg9,
                arg10,
                arg11,
                arg12,
                arg13,
                arg14,
                arg15,
                arg16,
                arg17,
                arg18,
                arg19,
            )
        },
    )

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19, A20)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
        A20,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
        arg19: A19,
        arg20: A20,
    ) = match(
        InvokeMatcher<T> {
            it(
                arg1,
                arg2,
                arg3,
                arg4,
                arg5,
                arg6,
                arg7,
                arg8,
                arg9,
                arg10,
                arg11,
                arg12,
                arg13,
                arg14,
                arg15,
                arg16,
                arg17,
                arg18,
                arg19,
                arg20,
            )
        },
    )

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19, A20, A21)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
        A20,
        A21,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
        arg19: A19,
        arg20: A20,
        arg21: A21,
    ) = match(
        InvokeMatcher<T> {
            it(
                arg1,
                arg2,
                arg3,
                arg4,
                arg5,
                arg6,
                arg7,
                arg8,
                arg9,
                arg10,
                arg11,
                arg12,
                arg13,
                arg14,
                arg15,
                arg16,
                arg17,
                arg18,
                arg19,
                arg20,
                arg21,
            )
        },
    )

    inline fun <
        reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19, A20, A21, A22)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
        A20,
        A21,
        A22,
    > invoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
        arg19: A19,
        arg20: A20,
        arg21: A21,
        arg22: A22,
    ) = match(
        InvokeMatcher<T> {
            it(
                arg1,
                arg2,
                arg3,
                arg4,
                arg5,
                arg6,
                arg7,
                arg8,
                arg9,
                arg10,
                arg11,
                arg12,
                arg13,
                arg14,
                arg15,
                arg16,
                arg17,
                arg18,
                arg19,
                arg20,
                arg21,
                arg22,
            )
        },
    )

    inline fun <reified T : suspend () -> R, R> coInvoke() = match(InvokeMatcher<T> { InternalPlatformDsl.runCoroutine { it() } })

    inline fun <reified T : suspend (A1) -> R, R, A1> coInvoke(arg1: A1) =
        match(InvokeMatcher<T> { InternalPlatformDsl.runCoroutine { it(arg1) } })

    inline fun <reified T : suspend (A1, A2) -> R, R, A1, A2> coInvoke(
        arg1: A1,
        arg2: A2,
    ) = match(InvokeMatcher<T> { InternalPlatformDsl.runCoroutine { it(arg1, arg2) } })

    inline fun <reified T : suspend (A1, A2, A3) -> R, R, A1, A2, A3> coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
    ) = match(InvokeMatcher<T> { InternalPlatformDsl.runCoroutine { it(arg1, arg2, arg3) } })

    inline fun <reified T : suspend (A1, A2, A3, A4) -> R, R, A1, A2, A3, A4> coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
    ) = match(InvokeMatcher<T> { InternalPlatformDsl.runCoroutine { it(arg1, arg2, arg3, arg4) } })

    inline fun <reified T : suspend (A1, A2, A3, A4, A5) -> R, R, A1, A2, A3, A4, A5> coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
    ) = match(InvokeMatcher<T> { InternalPlatformDsl.runCoroutine { it(arg1, arg2, arg3, arg4, arg5) } })

    inline fun <reified T : suspend (A1, A2, A3, A4, A5, A6) -> R, R, A1, A2, A3, A4, A5, A6> coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
    ) = match(InvokeMatcher<T> { InternalPlatformDsl.runCoroutine { it(arg1, arg2, arg3, arg4, arg5, arg6) } })

    inline fun <reified T : suspend (A1, A2, A3, A4, A5, A6, A7) -> R, R, A1, A2, A3, A4, A5, A6, A7> coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
    ) = match(InvokeMatcher<T> { InternalPlatformDsl.runCoroutine { it(arg1, arg2, arg3, arg4, arg5, arg6, arg7) } })

    inline fun <reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8) -> R, R, A1, A2, A3, A4, A5, A6, A7, A8> coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                    arg14,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                    arg14,
                    arg15,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                    arg14,
                    arg15,
                    arg16,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                    arg14,
                    arg15,
                    arg16,
                    arg17,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                    arg14,
                    arg15,
                    arg16,
                    arg17,
                    arg18,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
        arg19: A19,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                    arg14,
                    arg15,
                    arg16,
                    arg17,
                    arg18,
                    arg19,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19, A20)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
        A20,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
        arg19: A19,
        arg20: A20,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                    arg14,
                    arg15,
                    arg16,
                    arg17,
                    arg18,
                    arg19,
                    arg20,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19, A20, A21)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
        A20,
        A21,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
        arg19: A19,
        arg20: A20,
        arg21: A21,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                    arg14,
                    arg15,
                    arg16,
                    arg17,
                    arg18,
                    arg19,
                    arg20,
                    arg21,
                )
            }
        },
    )

    inline fun <
        reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19, A20, A21, A22)
        -> R,
        R,
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
        A20,
        A21,
        A22,
    > coInvoke(
        arg1: A1,
        arg2: A2,
        arg3: A3,
        arg4: A4,
        arg5: A5,
        arg6: A6,
        arg7: A7,
        arg8: A8,
        arg9: A9,
        arg10: A10,
        arg11: A11,
        arg12: A12,
        arg13: A13,
        arg14: A14,
        arg15: A15,
        arg16: A16,
        arg17: A17,
        arg18: A18,
        arg19: A19,
        arg20: A20,
        arg21: A21,
        arg22: A22,
    ) = match(
        InvokeMatcher<T> {
            InternalPlatformDsl.runCoroutine {
                it(
                    arg1,
                    arg2,
                    arg3,
                    arg4,
                    arg5,
                    arg6,
                    arg7,
                    arg8,
                    arg9,
                    arg10,
                    arg11,
                    arg12,
                    arg13,
                    arg14,
                    arg15,
                    arg16,
                    arg17,
                    arg18,
                    arg19,
                    arg20,
                    arg21,
                    arg22,
                )
            }
        },
    )

    inline fun <reified T : Any> allAny(): T = match(AllAnyMatcher())

    inline fun <reified T : Any> array(vararg matchers: Matcher<Any>): T = match(ArrayMatcher(matchers.toList()))

    @Suppress("NOTHING_TO_INLINE")
    inline fun <R, T : Any> R.hint(
        cls: KClass<T>,
        n: Int = 1,
    ): R {
        callRecorder.hintNextReturnType(cls, n)
        return this
    }

    /**
     * Captures lambda function. Captured lambda<(A1, A2, ...) -> R>().invoke(...) can be used in answer scope.
     */
    @Suppress("UNCHECKED_CAST")
    inline fun <reified T : Function<*>> captureLambda(): T {
        val matcher = CapturingSlotMatcher(lambda as CapturingSlot<T>, T::class)
        return callRecorder.matcher(matcher, T::class)
    }

    /**
     * Captures coroutine. Captured coroutine<suspend (A1, A2, ...) -> R>().coInvoke(...) can be used in answer scope.
     */
    @Suppress("UNCHECKED_CAST")
    inline fun <reified T : Any> captureCoroutine(): T {
        val matcher = CapturingSlotMatcher(lambda as CapturingSlot<T>, T::class)
        return callRecorder.matcher(matcher, T::class)
    }

    inline fun <reified T : Any> coMatch(noinline matcher: suspend (T) -> Boolean): T =
        match {
            InternalPlatformDsl.runCoroutine {
                matcher(it)
            }
        }

    inline fun <reified T : Any> coMatchNullable(noinline matcher: suspend (T?) -> Boolean): T =
        matchNullable {
            InternalPlatformDsl.runCoroutine {
                matcher(it)
            }
        }

    operator fun Any.get(name: String) = DynamicCall(this, name, { any() })

    infix fun Any.invoke(name: String) = DynamicCallLong(this, name, { any() })

    infix fun Any.invokeNoArgs(name: String) = invoke(name).withArguments(listOf())

    infix fun Any.getProperty(name: String) = InternalPlatformDsl.dynamicGet(this, name)

    infix fun Any.setProperty(name: String) = DynamicSetProperty(this, name)

    class DynamicSetProperty(
        val self: Any,
        val name: String,
    ) {
        infix fun value(value: Any?) {
            InternalPlatformDsl.dynamicSet(self, name, value)
        }
    }

    class DynamicCall(
        val self: Any,
        val methodName: String,
        val anyContinuationGen: () -> Continuation<*>,
    ) {
        operator fun invoke(vararg args: Any?) = InternalPlatformDsl.dynamicCall(self, methodName, args, anyContinuationGen)
    }

    class DynamicCallLong(
        val self: Any,
        val methodName: String,
        val anyContinuationGen: () -> Continuation<*>,
    ) {
        infix fun withArguments(args: List<Any?>) =
            InternalPlatformDsl.dynamicCall(self, methodName, args.toTypedArray(), anyContinuationGen)
    }

    inline fun <reified T : Any> anyConstructed(): T {
        val placeholder = MockKGateway.implementation().constructorMockFactory.mockPlaceholder(T::class)
        callRecorder.constructorPlaceholder(placeholder)
        return placeholder
    }

    /**
     * Stands for the objects that were constructed with arguments that [matchers] accept.
     *
     * In a `verify` block without any call, it verifies the constructor calls themselves.
     * Without [matchers], these are the calls of the constructor without parameters.
     */
    @Suppress("UNCHECKED_CAST")
    inline fun <reified T : Any> constructedWith(vararg matchers: Matcher<*>): T =
        callRecorder.constructorCallPlaceholder(T::class, matchers.asList()) {
            MockKGateway.implementation().constructorMockFactory.mockPlaceholder(
                T::class,
                args = matchers as Array<Matcher<*>>,
            )
        }
}

/**
 * The predicate of `anyVararg()`. All uses share it, so that their matchers are equal and chained
 * calls with `anyVararg()` go on through the same mock.
 */
@PublishedApi
internal val anyVarargElement: MockKMatcherScope.MockKVarargScope.(Any?) -> Boolean = { true }

/**
 * Part of DSL. Additional operations for verification scope.
 */
class MockKVerificationScope(
    callRecorder: CallRecorder,
    lambda: CapturingSlot<Function<*>>,
) : MockKMatcherScope(callRecorder, lambda) {
    /**
     * Captures argument and verifies it with provided block.
     *
     * @param logAllAssertionErrors if true, all assertion errors inside the captureBlock will be logged.
     *                              This can cause multiple errors to be logged if the matcher is evaluated
     *                              multiple times.
     * @param captureBlock block that performs assertions on the captured argument.
     *
     * @return the captured argument
     */
    inline fun <reified T : Any> withArg(
        noinline assertionErrorLogger: (AssertionError) -> Unit = { e -> e.printStackTrace() },
        noinline captureBlock: MockKAssertScope.(T) -> Unit,
    ): T =
        match(
            FunctionMatcher(
                {
                    try {
                        MockKAssertScope(it).captureBlock(it)
                    } catch (e: ClassCastException) {
                        // The block was written for another type argument of the same erased class
                        // (e.g. ParentImpl<Child1> vs ParentImpl<Child2>), so this call is a non-match
                        // and takes the same AssertionError path as a failed assertion in the block.
                        throw AssertionError(
                            "assertion block failed with a class cast while matching an argument" +
                                (it?.let { arg -> " of class ${arg::class.simpleName}" } ?: "") +
                                ": ${e.message}. " +
                                "The call is counted as not matching the argument assertion.",
                        )
                    }
                    true
                },
                T::class,
                assertionErrorLogger = assertionErrorLogger,
            ),
        )

    /**
     * Captures nullable argument and verifies it with provided block.
     *
     * @param logAllAssertionErrors if true, all assertion errors inside the captureBlock will be logged.
     *                              This can cause multiple errors to be logged if the matcher is evaluated
     *                              multiple times.
     * @param captureBlock block that performs assertions on the captured argument.
     *
     * @return the captured argument
     */
    inline fun <reified T : Any> withNullableArg(
        noinline assertionErrorLogger: (AssertionError) -> Unit = { e -> e.printStackTrace() },
        noinline captureBlock: MockKAssertScope.(T?) -> Unit,
    ): T =
        match(
            FunctionWithNullableArgMatcher(
                {
                    try {
                        MockKAssertScope(it).captureBlock(it)
                    } catch (e: ClassCastException) {
                        // The block was written for another type argument of the same erased class
                        // (e.g. ParentImpl<Child1> vs ParentImpl<Child2>), so this call is a non-match
                        // and takes the same AssertionError path as a failed assertion in the block.
                        throw AssertionError(
                            "assertion block failed with a class cast while matching an argument" +
                                (it?.let { arg -> " of class ${arg::class.simpleName}" } ?: "") +
                                ": ${e.message}. " +
                                "The call is counted as not matching the argument assertion.",
                        )
                    }
                    true
                },
                T::class,
                assertionErrorLogger = assertionErrorLogger,
            ),
        )

    inline fun <reified T : Any> coWithArg(
        noinline assertionErrorLogger: (AssertionError) -> Unit = { e -> e.printStackTrace() },
        noinline captureBlock: suspend MockKAssertScope.(T) -> Unit,
    ): T =
        withArg(assertionErrorLogger = assertionErrorLogger) {
            InternalPlatformDsl.runCoroutine {
                captureBlock(it)
            }
        }

    inline fun <reified T : Any> coWithNullableArg(
        noinline assertionErrorLogger: (AssertionError) -> Unit = { e -> e.printStackTrace() },
        noinline captureBlock: suspend MockKAssertScope.(T?) -> Unit,
    ): T =
        withNullableArg(assertionErrorLogger = assertionErrorLogger) {
            InternalPlatformDsl.runCoroutine {
                captureBlock(it)
            }
        }

    infix fun Any.wasNot(called: Called) {
        listOf(this) wasNot called
    }

    /**
     * Verifies that the receiver was not called. The receiver can be either a mock
     * (`verify { mock wasNot Called }`) or the result of a call recorded inside the same
     * verify block (`verify { mock.method(args) wasNot Called }`), in which case the
     * recorded call pattern is checked against the mock's invocations.
     *
     * Receivers that are neither a mock nor a recorded call result are rejected.
     */
    @Suppress("UNUSED_PARAMETER")
    infix fun List<Any>.wasNot(called: Called) {
        callRecorder.wasNotCalled(this)
    }
}

private fun checkCallCountBounds(
    min: Int,
    max: Int,
) {
    if (min < 0 || max < 0) {
        throw MockKException("call count should be non-negative")
    }
    if (min > max) {
        throw MockKException("call count range should not be empty")
    }
}

/**
 * Part of DSL. Additional operations for call count verification scope.
 */
class MockKCallCountVerificationScope {
    operator fun Int.times(verifyBlock: MockKVerificationScope.() -> Unit) {
        checkCallCountBounds(this, this)
        MockKGateway.implementation().verifier.verify(
            VerificationParameters(Ordering.UNORDERED, min = this, max = this, inverse = false, timeout = 0),
            verifyBlock,
            null,
        )
    }

    operator fun IntRange.times(verifyBlock: MockKVerificationScope.() -> Unit) {
        checkCallCountBounds(first, last)
        MockKGateway.implementation().verifier.verify(
            VerificationParameters(Ordering.UNORDERED, min = this.first, max = this.last, inverse = false, timeout = 0),
            verifyBlock,
            null,
        )
    }
}

/**
 * Part of DSL. Additional operations for coroutine call count verification scope.
 */
class MockKCallCountCoVerificationScope {
    operator fun Int.times(verifyBlock: suspend MockKVerificationScope.() -> Unit) {
        checkCallCountBounds(this, this)
        MockKGateway.implementation().verifier.verify(
            VerificationParameters(Ordering.UNORDERED, min = this, max = this, inverse = false, timeout = 0),
            null,
            verifyBlock,
        )
    }

    operator fun IntRange.times(verifyBlock: suspend MockKVerificationScope.() -> Unit) {
        checkCallCountBounds(first, last)
        MockKGateway.implementation().verifier.verify(
            VerificationParameters(Ordering.UNORDERED, min = this.first, max = this.last, inverse = false, timeout = 0),
            null,
            verifyBlock,
        )
    }
}

/**
 * Part of DSL. Object to represent phrase "wasNot Called"
 */
object Called
typealias called = Called

/**
 * Part of DSL. Scope for assertions on arguments during verifications.
 */
class MockKAssertScope(
    val actual: Any?,
)

fun MockKAssertScope.checkEquals(expected: Any?) {
    if (!InternalPlatformDsl.deepEquals(expected, actual)) {
        throw AssertionError(formatAssertMessage(actual, expected))
    }
}

fun MockKAssertScope.checkEquals(
    msg: String,
    expected: Any?,
) {
    if (!InternalPlatformDsl.deepEquals(expected, actual)) {
        throw AssertionError(formatAssertMessage(actual, expected, msg))
    }
}

private fun formatAssertMessage(
    actual: Any?,
    expected: Any?,
    message: String? = null,
): String {
    val msgFormatted = if (message != null) "$message " else ""

    return "${msgFormatted}expected [$expected] but found [$actual]"
}

/**
 * Part of DSL. Object to represent phrase "just Runs"
 */
object Runs
typealias runs = Runs

/**
 * Part of DSL. Object to represent phrase "just Awaits"
 */
object Awaits
typealias awaits = Awaits

/**
 * Stub scope. Part of DSL
 *
 * Allows to specify function result
 */
class MockKStubScope<T, B>(
    private val answerOpportunity: AnswerOpportunity<T>,
    private val callRecorder: CallRecorder,
    private val lambda: CapturingSlot<Function<*>>,
) {
    infix fun answers(answer: Answer<T>): MockKAdditionalAnswerScope<T, B> {
        answerOpportunity.provideAnswer(answer)
        return MockKAdditionalAnswerScope(answerOpportunity, callRecorder, lambda)
    }

    infix fun repeatedly(times: Int): MockKRepeatedAnswerScope<T, B> =
        MockKRepeatedAnswerScope(answerOpportunity, callRecorder, lambda, times)

    infix fun returns(returnValue: T) = answers(ConstantAnswer(returnValue))

    infix fun returnsMany(values: List<T>) = answers(ManyAnswersAnswer(values.allConst()))

    fun returnsMany(vararg values: T) = returnsMany(values.toList())

    /**
     * Returns the nth argument of what has been called.
     */
    @Suppress("UNCHECKED_CAST")
    infix fun returnsArgument(n: Int): MockKAdditionalAnswerScope<T, B> = this answers { invocation.args[n] as T }

    infix fun throws(ex: Throwable) = answers(ThrowingAnswer(ex))

    infix fun throwsMany(exList: List<Throwable>): MockKAdditionalAnswerScope<T, B> =
        this answers (ManyAnswersAnswer(exList.map { ThrowingAnswer(it) }))

    infix fun answers(answer: MockKAnswerScope<T, B>.(Call) -> T) =
        answers(FunctionAnswer { MockKAnswerScope<T, B>(lambda, it).answer(it) })

    @Suppress("UNUSED_PARAMETER")
    infix fun <K : Any> propertyType(cls: KClass<K>) = MockKStubScope<T, K>(answerOpportunity, callRecorder, lambda)

    @Suppress("UNUSED_PARAMETER")
    infix fun <K : Any> nullablePropertyType(cls: KClass<K>) = MockKStubScope<T, K?>(answerOpportunity, callRecorder, lambda)

    infix fun coAnswers(answer: suspend MockKAnswerScope<T, B>.(Call) -> T) =
        answers(CoFunctionAnswer { MockKAnswerScope<T, B>(lambda, it).answer(it) })
}

/**
 * Part of DSL. Answer placeholder for Unit returning functions.
 */
@Suppress("UNUSED_PARAMETER")
infix fun MockKStubScope<Unit, Unit>.just(runs: Runs) = answers(ConstantAnswer(Unit))

/**
 * Part of DSL. Answer placeholder for never returning suspend functions.
 */
@Suppress("UNUSED_PARAMETER")
infix fun <T, B> MockKStubScope<T, B>.just(awaits: Awaits) = coAnswers { awaitCancellation() }

/**
 * Scope to chain additional answers to reply. Part of DSL
 */
class MockKAdditionalAnswerScope<T, B>(
    private val answerOpportunity: AnswerOpportunity<T>,
    private val callRecorder: CallRecorder,
    private val lambda: CapturingSlot<Function<*>>,
) {
    infix fun andThenAnswer(answer: Answer<T>): MockKAdditionalAnswerScope<T, B> {
        answerOpportunity.provideAnswer(answer)
        return this
    }

    infix fun andThenAnswer(answer: MockKAnswerScope<T, B>.(Call) -> T) =
        andThenAnswer(FunctionAnswer { MockKAnswerScope<T, B>(lambda, it).answer(it) })

    infix fun andThen(returnValue: T) = andThenAnswer(ConstantAnswer(returnValue))

    infix fun andThenMany(values: List<T>) = andThenAnswer(ManyAnswersAnswer(values.allConst()))

    fun andThenMany(vararg values: T) = andThenMany(values.toList())

    infix fun andThenThrows(ex: Throwable) = andThenAnswer(ThrowingAnswer(ex))

    infix fun andThenThrowsMany(exList: List<Throwable>) = andThenAnswer(ManyAnswersAnswer(exList.map { ThrowingAnswer(it) }))

    @Deprecated("Use andThenAnswer instead of andThen.")
    infix fun andThen(answer: MockKAnswerScope<T, B>.(Call) -> T) =
        andThenAnswer(FunctionAnswer { MockKAnswerScope<T, B>(lambda, it).answer(it) })

    infix fun coAndThen(answer: suspend MockKAnswerScope<T, B>.(Call) -> T) =
        andThenAnswer(CoFunctionAnswer { MockKAnswerScope<T, B>(lambda, it).answer(it) })
}

/**
 * Part of DSL. Answer placeholder for Unit returning functions.
 */
@Suppress("UNUSED_PARAMETER")
infix fun MockKAdditionalAnswerScope<Unit, Unit>.andThenJust(runs: Runs) = andThenAnswer(ConstantAnswer(Unit))

/**
 * Part of DSL. Answer placeholder for never returning functions.
 */
@Suppress("UNUSED_PARAMETER")
infix fun <T, B> MockKAdditionalAnswerScope<T, B>.andThenJust(awaits: Awaits) = coAndThen { awaitCancellation() }

/**
 * Scope to repeat an answer to reply. Part of DSL
 */
class MockKRepeatedAnswerScope<T, B>(
    private val answerOpportunity: AnswerOpportunity<T>,
    private val callRecorder: CallRecorder,
    private val lambda: CapturingSlot<Function<*>>,
    private val times: Int,
) {
    infix fun answers(answer: Answer<T>): MockKAdditionalAnswerScope<T, B> {
        repeat(times) {
            answerOpportunity.provideAnswer(answer)
        }
        return MockKAdditionalAnswerScope(answerOpportunity, callRecorder, lambda)
    }

    infix fun answers(answer: MockKAnswerScope<T, B>.(Call) -> T): MockKAdditionalAnswerScope<T, B> =
        answers(FunctionAnswer { MockKAnswerScope<T, B>(lambda, it).answer(it) })

    infix fun returns(returnValue: T) = answers(ConstantAnswer(returnValue))

    infix fun throws(ex: Throwable) = answers(ThrowingAnswer(ex))

    infix fun coAnswers(answer: suspend MockKAnswerScope<T, B>.(Call) -> T) =
        answers(CoFunctionAnswer { MockKAnswerScope<T, B>(lambda, it).answer(it) })
}

/**
 * Part of DSL. Answer placeholder for Unit returning functions.
 */
@Suppress("UNUSED_PARAMETER")
infix fun MockKRepeatedAnswerScope<Unit, Unit>.just(runs: Runs) = answers(ConstantAnswer(Unit))

/**
 * Part of DSL. Answer placeholder for never returning suspend functions.
 */
@Suppress("UNUSED_PARAMETER")
infix fun <T, B> MockKRepeatedAnswerScope<T, B>.just(awaits: Awaits) = coAnswers { awaitCancellation() }

internal fun <T> List<T>.allConst() = this.map { ConstantAnswer(it) }

/**
 * Scope for answering functions. Part of DSL
 */
class MockKAnswerScope<T, B>(
    @PublishedApi
    internal val lambda: CapturingSlot<Function<*>>,
    val call: Call,
) {
    val invocation = call.invocation
    val matcher = call.matcher

    val self
        get() = invocation.self

    val method
        get() = invocation.method

    val args
        get() = invocation.args

    val nArgs
        get() = invocation.args.size

    inline fun <reified T> firstArg(): T = boxedArgument(T::class, 0)

    inline fun <reified T> secondArg(): T = boxedArgument(T::class, 1)

    inline fun <reified T> thirdArg(): T = boxedArgument(T::class, 2)

    /**
     * The last argument the caller passed. The continuation that the compiler appends to the
     * arguments of a suspend function is not one of them.
     */
    inline fun <reified T> lastArg(): T = boxedArgument(T::class, invocation.args.lastIndex - if (invocation.method.isSuspend) 1 else 0)

    inline fun <reified T> arg(n: Int): T = boxedArgument(T::class, n)

    /**
     * Casts an invocation argument to [T], re-boxing erased value-class values.
     *
     * The compiler erases a value-class parameter to its underlying type and mangles the
     * method name, so the mock receives the unboxed value (e.g. an `Integer` for a value
     * class backed by `Int`) while the caller passed a boxed instance.
     * [InternalPlatformDsl.boxCast] re-boxes such values and passes already-boxed or
     * plain arguments through unchanged, mirroring what the capture matchers do.
     *
     * The accessors now call the overload taking the argument index. This one stays for code
     * compiled against earlier versions, which has the accessors inlined.
     */
    @PublishedApi
    @Suppress("UNCHECKED_CAST")
    internal fun <T> boxedArgument(
        cls: KClass<*>,
        arg: Any?,
    ): T =
        when {
            arg == null -> arg as T
            else -> InternalPlatformDsl.boxCast<Any>(cls, arg) as T
        }

    /**
     * Casts the invocation argument at [index] to [T], as [boxedArgument] does.
     *
     * A value class wrapping `null`, such as `Name(null)` for `value class Name(val value: String?)`,
     * reaches the mock as a plain `null` when the parameter is erased to the underlying type.
     * The parameter type tells it apart from a `null` passed for a nullable value-class
     * parameter, which keeps the value class type.
     */
    @PublishedApi
    @Suppress("UNCHECKED_CAST")
    internal fun <T> boxedArgument(
        cls: KClass<*>,
        index: Int,
    ): T {
        val arg = invocation.args[index] ?: return cls.nullArgument(invocation.method.paramTypes.getOrNull(index)) as T
        return InternalPlatformDsl.boxCast<Any>(cls, arg) as T
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun <T> MutableList<T>.captured() = last()

    @Suppress("UNCHECKED_CAST")
    inline fun <reified T : Function<*>> lambda() = lambda as CapturingSlot<T>

    @Suppress("UNCHECKED_CAST")
    inline fun <reified T : Any> coroutine() = lambda as CapturingSlot<T>

    val nothing = null

    /**
     * Invokes the original method and returns its result.
     *
     * For a suspend original method, the original is invoked with the caller's continuation:
     * its result comes back into the *caller*, not into the answer block. Inside `coAnswers`
     * this only works when the block returns the result of [callOriginal] untouched (the
     * original's suspension marker propagates to the caller). Consuming the result in the
     * block corrupts the caller's coroutine, so that failure is reported as a
     * [MockKException] pointing to [coCallOriginal]
     * (https://github.com/mockk/mockk/issues/1215).
     */
    @Suppress("UNCHECKED_CAST")
    fun callOriginal(): T {
        val invocation = call.invocation
        val withArgs = invocation.originalCallWithArgs
        val context = OriginalCallContext.currentOrNull
        if (withArgs != null && invocation.method.isSuspend && context != null) {
            val callerContinuation = invocation.args.lastOrNull() as? Continuation<*>
            if (callerContinuation != null) {
                // Hand the original a guarded completion of the caller instead of the raw
                // one, so the answer machinery can drop the original's late resume when the
                // block ends with anything other than the untouched suspension marker
                // (https://github.com/mockk/mockk/issues/1215).
                val result = withArgs(invocation.args.dropLast(1) + context.wrapCompletion(callerContinuation))
                if (result === COROUTINE_SUSPENDED) {
                    context.markOriginalPending()
                }
                return result as T
            }
        }
        return invocation.originalCall() as T
    }

    /**
     * Invokes the original method and suspends the answer block until it completes,
     * returning its real result. The suspend counterpart of [callOriginal], for use inside
     * `coAnswers` blocks when the original method itself suspends
     * (https://github.com/mockk/mockk/issues/1215).
     *
     * Unlike [callOriginal], the original is invoked with the answer block's own
     * continuation instead of the caller's, so the result comes back into the block and the
     * block can keep running after it:
     *
     * ```kotlin
     * coEvery { obj.compute(x) } coAnswers { coCallOriginal() + 1 }
     * ```
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun coCallOriginal(): T {
        val invocation = call.invocation
        if (!invocation.method.isSuspend) {
            return invocation.originalCall() as T
        }
        val withArgs =
            invocation.originalCallWithArgs
                ?: throw MockKException(
                    "coCallOriginal() is not supported here: this mock maker cannot re-invoke " +
                        "the original method with a different continuation. It requires the " +
                        "instrumented JVM mock maker " +
                        "(see https://github.com/mockk/mockk/issues/1215)",
                )

        return suspendCoroutineUninterceptedOrReturn<Any?> { blockContinuation ->
            val callerContinuation = invocation.args.lastOrNull() as? Continuation<*>
            val args =
                when (callerContinuation) {
                    null -> invocation.args + blockContinuation
                    else -> invocation.args.dropLast(1) + blockContinuation
                }
            withArgs(args)
        } as T
    }

    @Suppress("UNCHECKED_CAST")
    val value: B
        get() = valueAny as B

    val valueAny: Any?
        get() {
            // A value class arrives as its underlying value; a matcher such as any<UserId>() knows the class
            val type = (matcher.args.firstOrNull() as? TypedMatcher)?.argumentType ?: Any::class
            return boxedArgument(type, 0)
        }

    private val backingFieldValue: BackingFieldValue? by lazy { call.fieldValueProvider() }

    @Suppress("UNCHECKED_CAST")
    var fieldValue: B
        set(value) {
            fieldValueAny = value
        }
        get() = fieldValueAny as B

    var fieldValueAny: Any?
        set(value) {
            val fv =
                backingFieldValue
                    ?: throw MockKException("no backing field found for '${call.invocation.method.name}'")

            fv.setter(value)
        }
        get() {
            val fv =
                backingFieldValue
                    ?: throw MockKException("no backing field found for '${call.invocation.method.name}'")
            return fv.getter()
        }
}

/**
 * Cancelable mocking scope
 */
abstract class MockKUnmockKScope {
    fun mock() {
        val cancellation = doMock()
        MockKCancellationRegistry.pushCancellation(cancellation)
    }

    fun unmock() {
        val cancellation = MockKCancellationRegistry.popCancellation() ?: throw MockKException("Not mocked")
        cancellation.invoke()
    }

    protected abstract fun doMock(): () -> Unit

    abstract fun clear(
        answers: Boolean = true,
        recordedCalls: Boolean = true,
        childMocks: Boolean = true,
        verificationMarks: Boolean = true,
        exclusionRules: Boolean = true,
    )

    operator fun plus(scope: MockKUnmockKScope): MockKUnmockKScope = MockKUnmockKCompositeScope(this, scope)
}

typealias MockKCancellation = () -> Unit

object MockKCancellationRegistry {
    enum class Type { OBJECT, STATIC, CONSTRUCTOR }

    class RegistryPerType {
        private val mapTl = InternalPlatformDsl.threadLocal { mutableMapOf<Any, MockKCancellation>() }

        fun cancelPut(
            key: Any,
            newCancellation: MockKCancellation,
        ) {
            val map = mapTl.value
            val registryKey = registryKey(key)
            map.remove(registryKey)?.invoke()
            map[registryKey] = newCancellation
        }

        fun cancelAll() {
            val map = mapTl.value
            map.values.forEach { it() }
            map.clear()
        }

        fun cancel(key: Any) {
            mapTl.value.remove(registryKey(key))?.invoke()
        }

        // Mocked objects are told apart by identity: equal objects are separate mocks, and calling
        // `hashCode` or `equals` of a mocked object would record a call the test never made.
        private fun registryKey(key: Any): Any = if (key is KClass<*>) key else IdentityKey(key)
    }

    private class IdentityKey(
        private val value: Any,
    ) {
        override fun equals(other: Any?): Boolean = other is IdentityKey && value === other.value

        override fun hashCode(): Int = InternalPlatformDsl.identityHashCode(value)
    }

    private val stack = InternalPlatformDsl.threadLocal { mutableListOf<MockKCancellation>() }
    private val perType =
        mapOf(
            Type.OBJECT to RegistryPerType(),
            Type.STATIC to RegistryPerType(),
            Type.CONSTRUCTOR to RegistryPerType(),
        )

    fun subRegistry(type: Type) = perType[type]!!

    fun pushCancellation(cancellation: MockKCancellation) = stack.value.add(cancellation)

    fun popCancellation(): (MockKCancellation)? {
        val list = stack.value
        return if (list.isEmpty()) {
            null
        } else {
            list.removeAt(list.size - 1)
        }
    }

    fun cancelAll() {
        stack.value.apply { forEach { it() } }.clear()
        perType.values.forEach { it.cancelAll() }
    }
}

/**
 * Composite of two scopes. Part of DSL
 */
class MockKUnmockKCompositeScope(
    val first: MockKUnmockKScope,
    val second: MockKUnmockKScope,
) : MockKUnmockKScope() {
    override fun doMock(): MockKCancellation {
        first.mock()
        second.mock()

        return {
            first.unmock()
            second.unmock()
        }
    }

    override fun clear(
        answers: Boolean,
        recordedCalls: Boolean,
        childMocks: Boolean,
        verificationMarks: Boolean,
        exclusionRules: Boolean,
    ) {
        first.clear(
            answers,
            recordedCalls,
            childMocks,
            verificationMarks,
            exclusionRules,
        )
        second.clear(
            answers,
            recordedCalls,
            childMocks,
            verificationMarks,
            exclusionRules,
        )
    }
}

/**
 * Scope for static mockks. Part of DSL
 */
class MockKStaticScope(
    vararg val staticTypes: KClass<*>,
) : MockKUnmockKScope() {
    override fun doMock(): MockKCancellation {
        val factory = MockKGateway.implementation().staticMockFactory

        val cancellations =
            staticTypes.map {
                factory.staticMockk(it)
            }

        return { cancellations.forEach { it() } }
    }

    override fun clear(
        answers: Boolean,
        recordedCalls: Boolean,
        childMocks: Boolean,
        verificationMarks: Boolean,
        exclusionRules: Boolean,
    ) {
        for (type in staticTypes) {
            MockKGateway.implementation().staticMockFactory.clear(
                type,
                MockKGateway.ClearOptions(
                    answers,
                    recordedCalls,
                    childMocks,
                    verificationMarks,
                    exclusionRules,
                ),
            )
        }
    }

    inline fun <reified T : Any> and() = MockKStaticScope(T::class, *staticTypes)
}

/**
 * Scope for object mockks. Part of DSL
 */
class MockKObjectScope(
    vararg val objects: Any,
    val recordPrivateCalls: Boolean = false,
) : MockKUnmockKScope() {
    override fun doMock(): MockKCancellation {
        val factory = MockKGateway.implementation().objectMockFactory

        val cancellations =
            objects.map {
                factory.objectMockk(it, recordPrivateCalls)
            }

        return { cancellations.forEach { it() } }
    }

    override fun clear(
        answers: Boolean,
        recordedCalls: Boolean,
        childMocks: Boolean,
        verificationMarks: Boolean,
        exclusionRules: Boolean,
    ) {
        for (obj in objects) {
            MockKGateway.implementation().objectMockFactory.clear(
                obj,
                MockKGateway.ClearOptions(
                    answers,
                    recordedCalls,
                    childMocks,
                    verificationMarks,
                    exclusionRules,
                ),
            )
        }
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun and(obj: Any) = MockKObjectScope(obj, *objects)
}

/**
 * Scope for constructor calls. Part of DSL.
 */
class MockKConstructorScope<T : Any>(
    val type: KClass<T>,
    val recordPrivateCalls: Boolean,
    val localToThread: Boolean,
) : MockKUnmockKScope() {
    override fun doMock(): MockKCancellation =
        MockKGateway.implementation().constructorMockFactory.constructorMockk(
            type,
            recordPrivateCalls,
            localToThread,
        )

    override fun clear(
        answers: Boolean,
        recordedCalls: Boolean,
        childMocks: Boolean,
        verificationMarks: Boolean,
        exclusionRules: Boolean,
    ) {
        MockKGateway.implementation().constructorMockFactory.clear(
            type,
            MockKGateway.ClearOptions(
                answers,
                recordedCalls,
                childMocks,
                verificationMarks,
                exclusionRules,
            ),
        )
    }
}

/**
 * Wraps block of code for safe resource allocation and deallocation. Part of DSL
 */
inline fun <T> MockKUnmockKScope.use(block: () -> T): T {
    mock()
    return try {
        block()
    } finally {
        unmock()
    }
}

/**
 * Slot allows to capture one value.
 *
 * If this values is lambda then it's possible to invoke it.
 */
class CapturingSlot<T : Any?> {
    /**
     * Hold captured value - [CapturedValue.NotYetCaptured] after initialization.
     * Once value is captured, then changes into [CapturedValue.Value]
     */
    @Volatile
    private var capturedValue: CapturedValue<T> = CapturedValue.NotYetCaptured.singleton()

    /**
     * @return true after value is captured. Before capture and in init state false is returned
     */
    val isCaptured
        get() = capturedValue is CapturedValue.Value

    /**
     * Return true only in case, that null is captured.
     * For init state (not yet captured) returns false.
     */
    val isNull
        get() =
            when (val value = capturedValue) {
                is CapturedValue.Value -> value.value == null
                is CapturedValue.NotYetCaptured -> false
            }

    /**
     * Provide captured value if possible -> has to be captured.
     *
     * @throws IllegalStateException before value is captured
     * @return captured value
     */
    var captured: T
        get() {
            return when (val value = capturedValue) {
                is CapturedValue.NotYetCaptured -> throw IllegalStateException("Value not yet captured.")
                is CapturedValue.Value<T> -> value.value
            }
        }
        set(value: T) {
            capturedValue = CapturedValue.Value.of(value)
        }

    fun clear() {
        capturedValue = CapturedValue.NotYetCaptured.singleton()
    }

    override fun toString(): String = "slot(${if (isCaptured) "captured=${if (isNull) "null" else captured.toStr()}" else ""})"

    private sealed interface CapturedValue<T : Any?> {
        class NotYetCaptured<T> : CapturedValue<T> {
            companion object {
                private val singleton = NotYetCaptured<Any?>()

                @Suppress("UNCHECKED_CAST")
                fun <T> singleton() = singleton as NotYetCaptured<T>
            }
        }

        /**
         * Hold captured value. Nullable or non null one.
         */
        class Value<T> private constructor(
            val value: T,
        ) : CapturedValue<T> {
            companion object {
                private val nullValue = Value<Any?>(null)

                @Suppress("UNCHECKED_CAST")
                fun <T> nullValue() = nullValue as Value<T>

                fun <T> of(value: T): Value<T> = if (value == null) nullValue<T>() else Value(value)
            }
        }
    }
}

inline fun <reified T : () -> R, R> CapturingSlot<T>.invoke() = captured.invoke()

inline fun <reified T : (A1) -> R, R, A1> CapturingSlot<T>.invoke(arg1: A1) = captured.invoke(arg1)

inline fun <reified T : (A1, A2) -> R, R, A1, A2> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
) = captured.invoke(arg1, arg2)

inline fun <reified T : (A1, A2, A3) -> R, R, A1, A2, A3> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
) = captured.invoke(arg1, arg2, arg3)

inline fun <reified T : (A1, A2, A3, A4) -> R, R, A1, A2, A3, A4> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
) = captured.invoke(arg1, arg2, arg3, arg4)

inline fun <reified T : (A1, A2, A3, A4, A5) -> R, R, A1, A2, A3, A4, A5> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5)

inline fun <reified T : (A1, A2, A3, A4, A5, A6) -> R, R, A1, A2, A3, A4, A5, A6> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6)

inline fun <reified T : (A1, A2, A3, A4, A5, A6, A7) -> R, R, A1, A2, A3, A4, A5, A6, A7> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7)

inline fun <reified T : (A1, A2, A3, A4, A5, A6, A7, A8) -> R, R, A1, A2, A3, A4, A5, A6, A7, A8> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8)

inline fun <reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9) -> R, R, A1, A2, A3, A4, A5, A6, A7, A8, A9> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9)

inline fun <reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10) -> R, R, A1, A2, A3, A4, A5, A6, A7, A8, A9, A10> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10, arg11)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10, arg11, arg12)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10, arg11, arg12, arg13)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10, arg11, arg12, arg13, arg14)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
) = captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10, arg11, arg12, arg13, arg14, arg15)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
) = captured.invoke(
    arg1,
    arg2,
    arg3,
    arg4,
    arg5,
    arg6,
    arg7,
    arg8,
    arg9,
    arg10,
    arg11,
    arg12,
    arg13,
    arg14,
    arg15,
    arg16,
)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
) = captured.invoke(
    arg1,
    arg2,
    arg3,
    arg4,
    arg5,
    arg6,
    arg7,
    arg8,
    arg9,
    arg10,
    arg11,
    arg12,
    arg13,
    arg14,
    arg15,
    arg16,
    arg17,
)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
) = captured.invoke(
    arg1,
    arg2,
    arg3,
    arg4,
    arg5,
    arg6,
    arg7,
    arg8,
    arg9,
    arg10,
    arg11,
    arg12,
    arg13,
    arg14,
    arg15,
    arg16,
    arg17,
    arg18,
)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
    A19,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
    arg19: A19,
) = captured.invoke(
    arg1,
    arg2,
    arg3,
    arg4,
    arg5,
    arg6,
    arg7,
    arg8,
    arg9,
    arg10,
    arg11,
    arg12,
    arg13,
    arg14,
    arg15,
    arg16,
    arg17,
    arg18,
    arg19,
)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19, A20)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
    A19,
    A20,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
    arg19: A19,
    arg20: A20,
) = captured.invoke(
    arg1,
    arg2,
    arg3,
    arg4,
    arg5,
    arg6,
    arg7,
    arg8,
    arg9,
    arg10,
    arg11,
    arg12,
    arg13,
    arg14,
    arg15,
    arg16,
    arg17,
    arg18,
    arg19,
    arg20,
)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19, A20, A21)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
    A19,
    A20,
    A21,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
    arg19: A19,
    arg20: A20,
    arg21: A21,
) = captured.invoke(
    arg1,
    arg2,
    arg3,
    arg4,
    arg5,
    arg6,
    arg7,
    arg8,
    arg9,
    arg10,
    arg11,
    arg12,
    arg13,
    arg14,
    arg15,
    arg16,
    arg17,
    arg18,
    arg19,
    arg20,
    arg21,
)

inline fun <
    reified T : (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17, A18, A19, A20, A21, A22)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
    A19,
    A20,
    A21,
    A22,
> CapturingSlot<T>.invoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
    arg19: A19,
    arg20: A20,
    arg21: A21,
    arg22: A22,
) = captured.invoke(
    arg1,
    arg2,
    arg3,
    arg4,
    arg5,
    arg6,
    arg7,
    arg8,
    arg9,
    arg10,
    arg11,
    arg12,
    arg13,
    arg14,
    arg15,
    arg16,
    arg17,
    arg18,
    arg19,
    arg20,
    arg21,
    arg22,
)

inline fun <reified T : suspend () -> R, R> CapturingSlot<T>.coInvoke() = InternalPlatformDsl.runCoroutine { captured.invoke() }

inline fun <reified T : suspend (A1) -> R, R, A1> CapturingSlot<T>.coInvoke(arg1: A1) =
    InternalPlatformDsl.runCoroutine { captured.invoke(arg1) }

inline fun <reified T : suspend (A1, A2) -> R, R, A1, A2> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
) = InternalPlatformDsl.runCoroutine { captured.invoke(arg1, arg2) }

inline fun <reified T : suspend (A1, A2, A3) -> R, R, A1, A2, A3> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
) = InternalPlatformDsl.runCoroutine { captured.invoke(arg1, arg2, arg3) }

inline fun <reified T : suspend (A1, A2, A3, A4) -> R, R, A1, A2, A3, A4> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
) = InternalPlatformDsl.runCoroutine { captured.invoke(arg1, arg2, arg3, arg4) }

inline fun <reified T : suspend (A1, A2, A3, A4, A5) -> R, R, A1, A2, A3, A4, A5> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
) = InternalPlatformDsl.runCoroutine { captured.invoke(arg1, arg2, arg3, arg4, arg5) }

inline fun <reified T : suspend (A1, A2, A3, A4, A5, A6) -> R, R, A1, A2, A3, A4, A5, A6> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
) = InternalPlatformDsl.runCoroutine { captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6) }

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
) = InternalPlatformDsl.runCoroutine { captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7) }

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
) = InternalPlatformDsl.runCoroutine { captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8) }

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
) = InternalPlatformDsl.runCoroutine { captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9) }

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
) = InternalPlatformDsl.runCoroutine { captured.invoke(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, arg9, arg10) }

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
    )
}

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
    )
}

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
    )
}

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
        arg14,
    )
}

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
        arg14,
        arg15,
    )
}

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
        arg14,
        arg15,
        arg16,
    )
}

inline fun <
    reified T : suspend (A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, A13, A14, A15, A16, A17)
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
        arg14,
        arg15,
        arg16,
        arg17,
    )
}

inline fun <
    reified T : suspend (
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
    )
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
        arg14,
        arg15,
        arg16,
        arg17,
        arg18,
    )
}

inline fun <
    reified T : suspend (
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
    )
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
    A19,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
    arg19: A19,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
        arg14,
        arg15,
        arg16,
        arg17,
        arg18,
        arg19,
    )
}

inline fun <
    reified T : suspend (
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
        A20,
    )
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
    A19,
    A20,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
    arg19: A19,
    arg20: A20,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
        arg14,
        arg15,
        arg16,
        arg17,
        arg18,
        arg19,
        arg20,
    )
}

inline fun <
    reified T : suspend (
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
        A20,
        A21,
    )
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
    A19,
    A20,
    A21,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
    arg19: A19,
    arg20: A20,
    arg21: A21,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
        arg14,
        arg15,
        arg16,
        arg17,
        arg18,
        arg19,
        arg20,
        arg21,
    )
}

inline fun <
    reified T : suspend (
        A1,
        A2,
        A3,
        A4,
        A5,
        A6,
        A7,
        A8,
        A9,
        A10,
        A11,
        A12,
        A13,
        A14,
        A15,
        A16,
        A17,
        A18,
        A19,
        A20,
        A21,
        A22,
    )
    -> R,
    R,
    A1,
    A2,
    A3,
    A4,
    A5,
    A6,
    A7,
    A8,
    A9,
    A10,
    A11,
    A12,
    A13,
    A14,
    A15,
    A16,
    A17,
    A18,
    A19,
    A20,
    A21,
    A22,
> CapturingSlot<T>.coInvoke(
    arg1: A1,
    arg2: A2,
    arg3: A3,
    arg4: A4,
    arg5: A5,
    arg6: A6,
    arg7: A7,
    arg8: A8,
    arg9: A9,
    arg10: A10,
    arg11: A11,
    arg12: A12,
    arg13: A13,
    arg14: A14,
    arg15: A15,
    arg16: A16,
    arg17: A17,
    arg18: A18,
    arg19: A19,
    arg20: A20,
    arg21: A21,
    arg22: A22,
) = InternalPlatformDsl.runCoroutine {
    captured.invoke(
        arg1,
        arg2,
        arg3,
        arg4,
        arg5,
        arg6,
        arg7,
        arg8,
        arg9,
        arg10,
        arg11,
        arg12,
        arg13,
        arg14,
        arg15,
        arg16,
        arg17,
        arg18,
        arg19,
        arg20,
        arg21,
        arg22,
    )
}

/**
 * Checks if argument is matching some criteria
 */
interface Matcher<in T> {
    fun match(arg: T?): Boolean

    fun substitute(map: Map<Any, Any>): Matcher<T> = this
}

/**
 * Checks if argument is of specific type
 */
interface TypedMatcher {
    val argumentType: KClass<*>

    fun checkType(arg: Any?): Boolean =
        when {
            argumentType.simpleName === null -> true
            else -> {
                argumentType.valueClassAwareIsInstance(arg, null)
            }
        }
}

/**
 * Checks the type of [arg] as [InvocationMatcher] does, for a parameter of type [parameterType].
 *
 * The compiler erases a non-nullable value-class parameter to its underlying type, so the argument
 * of a matcher of a value class can be the underlying value. That value passes when
 * [parameterType] is the value class, or a class that it wraps.
 */
fun TypedMatcher.checkTypeWithParameterType(
    arg: Any?,
    parameterType: KClass<*>?,
): Boolean {
    if (checkType(arg)) {
        return true
    }

    return when {
        argumentType.simpleName === null -> true
        else -> {
            argumentType.valueClassAwareIsInstance(arg, parameterType)
        }
    }
}

/**
 * Allows to substitute matcher to find correct chained call
 */
interface EquivalentMatcher {
    fun equivalent(): Matcher<Any>
}

/**
 * Captures the argument
 */
interface CapturingMatcher {
    fun capture(arg: Any?)
}

/**
 * Matcher composed from several other matchers.
 *
 * Allows to build matching expressions. Alike "and(eq(5), capture(lst))"
 */
interface CompositeMatcher<T> {
    val operandValues: List<T>

    var subMatchers: List<Matcher<T>>?
}

/**
 * Provides return value for mocked function
 */
interface Answer<out T> {
    fun answer(call: Call): T

    suspend fun coAnswer(call: Call): T = answer(call)
}

/**
 * Manipulable field value
 */
class BackingFieldValue(
    val name: String,
    val getter: () -> Any?,
    val setter: (Any?) -> Unit,
)

typealias BackingFieldValueProvider = () -> BackingFieldValue?

/**
 * Call happened for stubbed mock
 */
data class Call(
    val retType: KClass<*>,
    val invocation: Invocation,
    val matcher: InvocationMatcher,
    val fieldValueProvider: BackingFieldValueProvider,
)

/**
 * Provides information about method
 */
data class MethodDescription(
    val name: String,
    val returnType: KClass<*>,
    val returnTypeNullable: Boolean,
    val returnsUnit: Boolean,
    val returnsNothing: Boolean,
    val isSuspend: Boolean,
    val isFnCall: Boolean,
    val declaringClass: KClass<*>,
    val paramTypes: List<KClass<*>>,
    val varArgsArg: Int,
    val privateCall: Boolean,
) {
    override fun toString() = "$name(${argsToStr()})"

    fun argsToStr() = paramTypes.map(this::argToStr).joinToString(", ")

    fun argToStr(argType: KClass<*>) = argType.simpleName

    fun isToString() = name == "toString" && paramTypes.isEmpty()

    fun isHashCode() = name == "hashCode" && paramTypes.isEmpty()

    fun isEquals() = name == "equals" && paramTypes.size == 1 && paramTypes[0] == Any::class

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MethodDescription) return false

        return when {
            name != other.name -> false
            returnType != other.returnType -> false
            declaringClass != other.declaringClass -> false
            paramTypes != other.paramTypes -> false
            else -> true
        }
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + returnType.hashCode()
        result = 31 * result + declaringClass.hashCode()
        result = 31 * result + paramTypes.hashCode()
        return result
    }
}

/**
 * Mock invocation
 */
data class Invocation(
    val self: Any,
    val stub: Any,
    val method: MethodDescription,
    val args: List<Any?>,
    val timestamp: Long,
    val callStack: () -> List<StackElement>,
    val originalCall: () -> Any?,
    val fieldValueProvider: BackingFieldValueProvider,
    val originalCallWithArgs: ((List<Any?>) -> Any?)? = null,
) {
    fun substitute(map: Map<Any, Any>) =
        Invocation(
            self.internalSubstitute(map),
            stub,
            method.internalSubstitute(map),
            args.internalSubstitute(map),
            timestamp,
            callStack,
            originalCall,
            fieldValueProvider,
            originalCallWithArgs,
        )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Invocation) return false

        return when {
            self !== other.self -> false
            method != other.method -> false
            args != other.args -> false
            else -> true
        }
    }

    override fun hashCode(): Int {
        var result = InternalPlatformDsl.identityHashCode(self)
        result = 31 * result + method.hashCode()
        result = 31 * result + args.hashCode()
        return result
    }

    override fun toString(): String = "$self.${method.name}(${args.joinToString(", ", transform = { it.toStr() })})"
}

/**
 * Element of stack trace.
 */
data class StackElement(
    val className: String,
    val fileName: String,
    val methodName: String,
    val line: Int,
    val nativeMethod: Boolean,
)

/**
 * Checks if invocation is matching via number of matchers
 */
data class InvocationMatcher(
    val self: Any,
    val method: MethodDescription,
    val args: List<Matcher<Any>>,
    val allAny: Boolean,
) {
    fun substitute(map: Map<Any, Any>) =
        InvocationMatcher(
            self.internalSubstitute(map),
            method.internalSubstitute(map),
            args.internalSubstitute(map),
            allAny,
        )

    fun match(invocation: Invocation): Boolean {
        if (self !== invocation.self &&
            (invocation.stub as? MockKGateway.ConstructorMockFactory.Prototype)?.alsoRepresents(invocation.self, self) != true
        ) {
            return false
        }
        if (method != invocation.method) {
            return false
        }
        if (allAny) {
            if (args.size < invocation.args.size) {
                return false
            }
        } else {
            if (args.size != invocation.args.size) {
                return false
            }
        }

        for (i in invocation.args.indices) {
            val matcher = args[i]
            val arg = matcher.argumentOf(invocation, i)

            if (arg != null && matcher is TypedMatcher &&
                !matcher.checkTypeWithParameterType(arg, method.paramTypes.getOrNull(i))
            ) {
                return false
            }

            if (!matcher.match(arg)) {
                return false
            }
        }

        return true
    }

    /**
     * The argument at [index] of [invocation] as the matcher at [index] gets it in [match].
     */
    fun matchedArgument(
        invocation: Invocation,
        index: Int,
    ): Any? = args[index].argumentOf(invocation, index)

    fun captureAnswer(invocation: Invocation) {
        for ((idx, argMatcher) in args.withIndex()) {
            if (argMatcher is CapturingMatcher) {
                argMatcher.capture(argMatcher.argumentOf(invocation, idx))
            }
        }
    }

    /**
     * The argument at [index] of [invocation] as this matcher should see it: a typed or equality
     * matcher of a value class gets a value class wrapping `null` back instead of a plain `null`,
     * which it would neither match nor capture.
     */
    private fun Matcher<*>.argumentOf(
        invocation: Invocation,
        index: Int,
    ): Any? {
        val arg = invocation.args[index]
        if (arg != null) return arg
        val type =
            when (this) {
                is TypedMatcher -> argumentType
                is EqMatcher<*> -> valueClass
                else -> return null
            }
        return type.nullArgument(invocation.method.paramTypes.getOrNull(index))
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is InvocationMatcher) return false

        return when {
            self !== other.self -> false
            method != other.method -> false
            args != other.args -> false
            else -> true
        }
    }

    override fun hashCode(): Int {
        var result = InternalPlatformDsl.identityHashCode(self)
        result = 31 * result + method.hashCode()
        result = 31 * result + args.hashCode()
        return result
    }

    override fun toString(): String = "$self.${method.name}(${args.joinToString(", ")}))"
}

/**
 * Matched call
 */
data class RecordedCall(
    val retValue: Any?,
    val isRetValueMock: Boolean,
    val retType: KClass<*>,
    val matcher: InvocationMatcher,
    val selfChain: RecordedCall?,
    val argChains: List<Any>?,
) {
    override fun toString(): String =
        "RecordedCall(retValue=${retValue.toStr()}, retType=${retType.toStr()}, isRetValueMock=$isRetValueMock matcher=$matcher)"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RecordedCall) return false

        return when {
            retValue !== other.retValue -> false
            isRetValueMock != other.isRetValueMock -> false
            retType != other.retType -> false
            matcher != other.matcher -> false
            selfChain != other.selfChain -> false
            argChains != other.argChains -> false
            else -> true
        }
    }

    override fun hashCode(): Int {
        var result = retValue?.let { InternalPlatformDsl.identityHashCode(it) } ?: 0
        result = 31 * result + isRetValueMock.hashCode()
        result = 31 * result + retType.hashCode()
        result = 31 * result + matcher.hashCode()
        result = 31 * result + (selfChain?.hashCode() ?: 0)
        result = 31 * result + (argChains?.hashCode() ?: 0)
        return result
    }
}

/**
 * Allows to deregister something was registered before
 */
interface Deregisterable {
    fun deregister()
}

inline fun <T : Deregisterable, R> T.use(block: (T) -> R): R {
    try {
        return block(this)
    } finally {
        try {
            this.deregister()
        } catch (closeException: Throwable) {
            // skip
        }
    }
}

/**
 * Substitutes temporary child mocks (the keys of [map]) with their permanent counterparts:
 * the value itself when it is one of them, and otherwise — recursively — every temporary
 * child mock held inside a collection, a map, an array or a pair/triple value. A value
 * that contains no temporary mock is returned unchanged, preserving its identity, so
 * matchers and answers that hand out or compare the original instance keep working as
 * before.
 *
 * The walk is depth-limited: a cyclic structure cannot recurse indefinitely, and
 * substitution simply stops below [SUBSTITUTE_MAX_DEPTH] nesting levels.
 */
@Suppress("UNCHECKED_CAST")
fun <T> T.internalSubstitute(map: Map<Any, Any>): T {
    val self = this as Any? ?: return null as T
    val direct = map[self] ?: return substituteInside(self, map, SUBSTITUTE_MAX_DEPTH) as T
    return direct as T
}

private const val SUBSTITUTE_MAX_DEPTH = 8

private fun substituteElement(
    value: Any?,
    map: Map<Any, Any>,
    depth: Int,
): Any? {
    if (value == null) return null
    val direct = map[value] ?: return substituteInside(value, map, depth)
    return direct
}

private fun substituteInside(
    value: Any,
    map: Map<Any, Any>,
    depth: Int,
): Any {
    if (depth == 0) return value
    val nextDepth = depth - 1
    return when (value) {
        is List<*> -> substituted(value, { substituteElement(it, map, nextDepth) }, { it })
        is Set<*> -> substituted(value, { substituteElement(it, map, nextDepth) }, { LinkedHashSet(it) })
        is Map<*, *> -> substitutedMap(value, map, nextDepth)
        is Collection<*> -> substituted(value, { substituteElement(it, map, nextDepth) }, { ArrayList(it) })
        is Pair<*, *> -> substitutedPair(value, map, nextDepth)
        is Triple<*, *, *> -> substitutedTriple(value, map, nextDepth)
        else -> InternalPlatformDsl.substituteArrayElements(value) { substituteElement(it, map, nextDepth) }
    }
}

private fun substitutedPair(
    pair: Pair<*, *>,
    map: Map<Any, Any>,
    depth: Int,
): Any {
    val newFirst = substituteElement(pair.first, map, depth)
    val newSecond = substituteElement(pair.second, map, depth)
    return if (newFirst !== pair.first || newSecond !== pair.second) newFirst to newSecond else pair
}

private fun substitutedTriple(
    triple: Triple<*, *, *>,
    map: Map<Any, Any>,
    depth: Int,
): Any {
    val newFirst = substituteElement(triple.first, map, depth)
    val newSecond = substituteElement(triple.second, map, depth)
    val newThird = substituteElement(triple.third, map, depth)
    return if (newFirst !== triple.first || newSecond !== triple.second || newThird !== triple.third) {
        Triple(newFirst, newSecond, newThird)
    } else {
        triple
    }
}

private fun substituted(
    elements: Collection<Any?>,
    substituteElement: (Any?) -> Any?,
    rebuild: (List<Any?>) -> Any,
): Any {
    var changed = false
    val result =
        elements.map { element ->
            val newElement = substituteElement(element)
            if (newElement !== element) changed = true
            newElement
        }
    return if (changed) rebuild(result) else elements
}

private fun substitutedMap(
    entries: Map<*, *>,
    map: Map<Any, Any>,
    depth: Int,
): Any {
    var changed = false
    val result = linkedMapOf<Any?, Any?>()
    for ((key, element) in entries) {
        val newKey = substituteElement(key, map, depth)
        val newElement = substituteElement(element, map, depth)
        if (newKey !== key || newElement !== element) changed = true
        result[newKey] = newElement
    }
    return if (changed) result else entries
}

fun <T : Any> List<T>.internalSubstitute(map: Map<Any, Any>) = this.map { it.internalSubstitute(map) }
