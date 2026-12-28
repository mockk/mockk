package io.mockk.impl.instantiation

import io.mockk.EqMatcher
import io.mockk.InternalPlatformDsl.toStr
import io.mockk.Matcher
import io.mockk.MockKCancellation
import io.mockk.MockKException
import io.mockk.MockKGateway
import io.mockk.MockKGateway.ConstructorMockFactory
import io.mockk.NullCheckMatcher
import io.mockk.TypedMatcher
import io.mockk.checkTypeWithParameterType
import io.mockk.impl.InternalPlatform
import io.mockk.impl.log.Logger
import io.mockk.impl.recording.CommonCallRecorder
import io.mockk.impl.stub.ClearKind
import io.mockk.impl.stub.CommonClearer
import io.mockk.impl.stub.ConstructorCall
import io.mockk.impl.stub.ConstructorPrototypeStub
import io.mockk.impl.stub.ConstructorStub
import io.mockk.impl.stub.SpyKStub
import io.mockk.impl.stub.StubGatewayAccess
import io.mockk.impl.stub.clearKind
import io.mockk.proxy.Cancelable
import io.mockk.proxy.MockKConstructorProxyMaker
import io.mockk.proxy.MockKInvocationHandler
import io.mockk.proxy.MockKProxyMaker
import java.lang.reflect.Method
import java.util.Stack
import java.util.WeakHashMap
import java.util.concurrent.Callable
import kotlin.concurrent.getOrSet
import kotlin.reflect.KClass
import kotlin.reflect.full.cast
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.jvm.javaConstructor

class JvmConstructorMockFactory(
    val constructorProxyMaker: MockKConstructorProxyMaker,
    val clearer: CommonClearer,
    val mockFactory: AbstractMockFactory,
    val objectProxyMaker: MockKProxyMaker,
    val gatewayAccess: StubGatewayAccess,
) : ConstructorMockFactory {
    val log = gatewayAccess.safeToString(Logger<JvmConstructorMockFactory>())

    inner class ConstructorMock(
        val cls: KClass<*>,
        val recordPrivateCalls: Boolean,
        argsStr: String = "",
    ) {
        val cancellations = mutableListOf<MockKCancellation>()

        val name = "mockkConstructor<${cls.simpleName}>($argsStr)"

        // The constructed objects and placeholders that need this mock
        internal var users = 0

        init {
            log.trace { "Creating constructor representation mock for ${cls.toStr()}" }
        }

        internal val prototype = ConstructorPrototypeStub(cls, name, gatewayAccess, recordPrivateCalls)
        val representativeStub: SpyKStub<Any> = prototype
        val representativeMock = mockFactory.newProxy(cls, arrayOf(), representativeStub)

        init {
            prototype.receiver = representativeMock
            with(representativeStub) {
                hashCodeStr = InternalPlatform.hkd(representativeMock)
                disposeRoutine = this@ConstructorMock::dispose

                gatewayAccess.stubRepository.add(representativeMock, this)
            }
        }

        fun dispose() {
            cancellations.forEach { it() }
            cancellations.clear()
            prototype.constructorCalls.clear()
        }
    }

    inner class ConstructorMockVariant(
        val cls: KClass<*>,
        private val recordPrivateCalls: Boolean,
    ) {
        private val handlers = mutableMapOf<List<Matcher<*>>, ConstructorMock>()

        private val implicitPrototypes = mutableListOf<ConstructorPrototypeStub>()
        private var allHandler: ConstructorMock? = null

        fun getMock(args: Array<Any?>): ConstructorMock? {
            synchronized(handlers) {
                val mock =
                    handlers.entries
                        .firstOrNull {
                            matchArgs(args, it.key)
                        }?.value
                        ?: allHandler
                        ?: getConstructorMock(args.map { eqOrNull(it) }.toTypedArray())?.also {
                            if (args.isNotEmpty()) implicitPrototypes.add(it.prototype)
                        }
                return mock?.also { it.users++ }
            }
        }

        private fun eqOrNull(it: Any?): Matcher<*> =
            if (it == null) {
                NullCheckMatcher<Any>(false)
            } else {
                EqMatcher(it)
            }

        @Suppress("UNCHECKED_CAST")
        private fun matchArgs(
            args: Array<Any?>,
            matchers: List<Matcher<*>>,
        ): Boolean {
            if (matchers.size != args.size) {
                return false
            }

            repeat(matchers.size) {
                val arg = args[it]
                val matcher = matchers[it] as Matcher<Any>
                // The constructor called is not known here, so its parameter types are not either
                if (arg != null && matcher is TypedMatcher &&
                    !matcher.checkTypeWithParameterType(arg, matcher.argumentType)
                ) {
                    return false
                }
                if (!matcher.match(arg)) {
                    return false
                }
            }

            return true
        }

        fun getRepresentative(args: Array<Matcher<*>>?) =
            synchronized(handlers) {
                getConstructorMock(args)?.also { it.users++ }?.representativeMock
            }

        internal fun constructorCalls(matchers: List<Matcher<*>>?): List<List<Any?>> {
            val hasConstructorWithoutParameters by lazy { cls.constructors.any { it.javaConstructor?.parameterCount == 0 } }
            if (matchers?.isEmpty() == true && !hasConstructorWithoutParameters) {
                throw MockKException(noConstructorWithoutParameters())
            }
            return synchronized(handlers) { allHandlers().map { it.prototype } }
                .flatMap { synchronized(it.constructorCalls) { it.constructorCalls.toList() } }
                .sortedBy { it.timestamp }
                .mapNotNull { call ->
                    // Java calls a generated constructor that passes the default values to the real one
                    call.args?.ifEmpty { call.delegatedArgs.takeIf { !hasConstructorWithoutParameters }.orEmpty() }
                }.filter { matchers == null || matchArgs(it.toTypedArray(), matchers) }
        }

        private fun noConstructorWithoutParameters(): String {
            val name = cls.toStr()
            val parameters = (cls.primaryConstructor ?: cls.constructors.first()).parameters
            val matchers =
                parameters
                    .joinToString { "EqMatcher(${it.name ?: if (cls.isInner) "outer" else "..."})" }
                    .ifEmpty { "EqMatcher(...)" }
            return "constructedWith<$name>() verifies calls of a constructor without parameters, but $name has none. " +
                "Pass one matcher for each argument, also for default values: constructedWith<$name>($matchers)"
        }

        internal fun releaseRepresentative(representativeMock: Any) {
            synchronized(handlers) {
                val mock = allHandlers().firstOrNull { it.representativeMock === representativeMock } ?: return
                if (--mock.users > 0) return
                if (mock === allHandler) allHandler = null else handlers.values.remove(mock)
            }
        }

        private fun getConstructorMock(args: Array<Matcher<*>>?): ConstructorMock? =
            synchronized(handlers) {
                if (args.isNullOrEmpty()) {
                    if (allHandler == null) {
                        allHandler =
                            ConstructorMock(cls, recordPrivateCalls).also {
                                it.prototype.includeEarlierPrototypes(implicitPrototypes.toList())
                            }
                    }
                    allHandler
                } else {
                    handlers.getOrPut(args.toList()) {
                        ConstructorMock(cls, recordPrivateCalls, args.joinToString(", ") { it.toStr() })
                    }
                }
            }

        private fun allHandlers() = (handlers.values + listOfNotNull(allHandler))

        fun representativeMocks(): List<Any> =
            synchronized(handlers) {
                allHandlers().map { it.representativeMock }
            }

        fun clear(options: MockKGateway.ClearOptions) {
            val mocks =
                synchronized(handlers) {
                    allHandlers().map { it.representativeMock }
                }.toTypedArray()

            clearer.clear(mocks, options)
        }

        fun dispose() {
            synchronized(handlers) {
                // Also clears the recorded calls and stubs, which confirmVerified() and
                // checkUnnecessaryStub() would otherwise still report
                allHandlers().forEach { it.representativeStub.dispose() }

                allHandler = null
                handlers.clear()
                implicitPrototypes.clear()
            }
        }

        override fun toString() = "ConstructorMockVariant(${cls.toStr()})"
    }

    inner class ConstructorInvocationHandler(
        val cls: KClass<*>,
    ) : MockKInvocationHandler {
        private var global = Stack<ConstructorMockVariant>()
        private var local = ThreadLocal<Stack<ConstructorMockVariant>>()
        private var nLocals = 0

        private var cancelable: Cancelable<Class<*>>? = null

        val constructorMockVariant: ConstructorMockVariant?
            get() = local.get()?.lastOrNull() ?: global.lastOrNull()

        override fun invocation(
            self: Any,
            method: Method?,
            originalCall: Callable<*>?,
            args: Array<Any?>,
        ): Any {
            val mock =
                constructorMockVariant?.getMock(args)
                    ?: throw MockKException("Bad constructor mock handler for ${self::class}")

            log.trace { "Connecting just created object to constructor representation mock for ${cls.toStr()}" }

            val stub =
                ConstructorStub(
                    self,
                    mock.representativeMock,
                    mock.representativeStub,
                    mock.recordPrivateCalls,
                )

            if ((gatewayAccess.callRecorder() as? CommonCallRecorder)?.state?.countsConstructorCalls != false) {
                // A constructor that calls another one with this(...) ends after it, for the same object
                val delegatedCall = (gatewayAccess.stubRepository[self] as? ConstructorStub)?.constructorCall?.value as? ConstructorCall
                val constructorCall = ConstructorCall(args.toList(), delegatedCall?.args.takeIf { args.isEmpty() })
                delegatedCall?.args = null
                mock.prototype.constructorCalls.add(constructorCall)
                stub.constructorCall = InternalPlatform.weakRef(constructorCall)
                gatewayAccess.stubRepository.notifyConstructorCalled(cls)
            }

            val cancellation =
                objectProxyMaker.proxy(
                    cls.java,
                    arrayOf(),
                    JvmMockFactoryHelper.mockHandler(
                        stub,
                    ),
                    false,
                    self,
                )

            gatewayAccess.stubRepository.add(self, stub)

            mock.cancellations.add(cancellation::cancel)

            return Unit
        }

        fun push(
            threadLocal: Boolean,
            recordPrivateCalls: Boolean,
        ): () -> Unit {
            if (cancelable == null) {
                cancelable = constructorProxyMaker.constructorProxy(cls.java, this)
            }

            val repr = ConstructorMockVariant(cls, recordPrivateCalls)

            if (threadLocal) {
                local
                    .getOrSet {
                        nLocals++
                        Stack()
                    }.push(repr)
            } else {
                global.push(repr)
            }

            return {
                doCancel(threadLocal, repr)
            }
        }

        private fun doCancel(
            threadLocal: Boolean,
            repr: ConstructorMockVariant,
        ) {
            if (threadLocal) {
                val stack = local.get()
                if (stack != null) {
                    stack.remove(repr)
                    if (stack.isEmpty()) {
                        local.remove()
                        nLocals--
                    }
                }
            } else {
                global.remove(repr)
            }

            repr.dispose()

            if (nLocals == 0 && global.isEmpty()) {
                cancelable?.cancel()
                cancelable = null
                handlers.remove(cls)
            }
        }
    }

    val handlers = WeakHashMap<KClass<*>, ConstructorInvocationHandler>()

    override fun constructorMockk(
        cls: KClass<*>,
        recordPrivateCalls: Boolean,
        localToThread: Boolean,
    ): () -> Unit =
        synchronized(handlers) {
            val handler =
                handlers.getOrPut(cls) {
                    ConstructorInvocationHandler(cls)
                }

            handler.push(localToThread, recordPrivateCalls)
        }

    override fun <T : Any> mockPlaceholder(
        cls: KClass<T>,
        args: Array<Matcher<*>>?,
    ): T =
        cls.cast(
            getMockVariant(cls)?.getRepresentative(args)
                ?: throw MockKException(
                    "to use anyConstructed<T>() or constructedWith<T>(...) first " +
                        "build mockkConstructor<T>() and 'use' it",
                ),
        )

    override fun representativeMocks(cls: KClass<*>): List<Any> = getMockVariant(cls)?.representativeMocks() ?: emptyList()

    override fun constructorCalls(
        cls: KClass<*>,
        matchers: List<Matcher<*>>?,
    ): List<List<Any?>> = getMockVariant(cls)?.constructorCalls(matchers) ?: emptyList()

    override fun releasePlaceholder(
        cls: KClass<*>,
        placeholder: Any,
    ) {
        getMockVariant(cls)?.releaseRepresentative(placeholder)
    }

    override fun clear(
        type: KClass<*>,
        options: MockKGateway.ClearOptions,
    ) {
        getMockVariant(type)?.clear(options)
    }

    override fun clearAll(
        options: MockKGateway.ClearOptions,
        currentThreadOnly: Boolean,
    ) {
        val currentThreadId = Thread.currentThread().id
        clearer.stubRepository.allStubs.forEach { stub ->
            if (currentThreadOnly && currentThreadId != stub.threadId) {
                return@forEach
            }
            if (stub.clearKind == ClearKind.CONSTRUCTOR) {
                stub.clear(options)
            }
        }
    }

    fun isMock(cls: KClass<*>) =
        synchronized(handlers) {
            handlers[cls]?.constructorMockVariant != null
        }

    private fun <T : Any> getMockVariant(cls: KClass<T>): ConstructorMockVariant? =
        synchronized(handlers) {
            handlers[cls]?.constructorMockVariant
        }
}
