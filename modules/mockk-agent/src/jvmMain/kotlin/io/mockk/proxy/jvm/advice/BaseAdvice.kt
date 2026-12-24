package io.mockk.proxy.jvm.advice

import io.mockk.proxy.MockKInvocationHandler
import io.mockk.proxy.jvm.advice.jvm.MockHandlerMap
import io.mockk.proxy.jvm.dispatcher.JvmMockKDispatcher
import java.lang.reflect.Method
import java.util.Random
import java.util.concurrent.Callable
import kotlin.coroutines.Continuation

internal open class BaseAdvice(
    private val handlers: MockHandlerMap,
) : JvmMockKDispatcher() {
    val id = randomGen.nextLong()

    override fun handler(
        self: Any,
        method: Method,
        arguments: Array<Any?>,
    ): Callable<*>? {
        val handler =
            handlers[self]
                ?: constructingHandlerFor(self, method)?.takeIf {
                    // Calls the JDK makes to itself while a construction window is open run
                    // the original implementation, like for active static mocks (#1402): the
                    // receivers of those calls are arbitrary instances, not the proxy under
                    // construction (#1288).
                    !JdkInternalCallGuard.isJdkInternalCall(self.javaClass, method)
                }
                ?: return null

        if (SelfCallEliminator.isSelf(self, method)) {
            return null
        }

        if (!method.isBridge || BridgeMethodResolver.callsDefaultImpls(method)) {
            return Interceptor(handler, self, method, arguments)
        }

        // Suspend bridges forward the continuation and adapt the result for their caller.
        if (method.parameterTypes.lastOrNull() == Continuation::class.java) {
            return null
        }

        val bridgedMethod =
            BridgeMethodResolver.findBridgedMethod(method, arguments)
                ?: return null

        return Interceptor(handler, self, bridgedMethod, arguments, originalMethod = method)
    }

    override fun constructorDone(
        self: Any,
        arguments: Array<Any?>,
    ) {
        val handler =
            handlers[self::class.java]
                ?: return

        if (ClassLoadingGuard.isCreatedByClassLoading(self.javaClass)) {
            return
        }

        handler.invocation(self, null, null, arguments)
    }

    override fun handle(
        self: Any,
        method: Method,
        arguments: Array<Any?>,
        originalMethod: Callable<Any>?,
    ): Any? {
        val handler =
            handler(self, method, arguments)
                ?: originalMethod

        return handler?.call()
    }

    override fun isMock(instance: Any): Boolean {
        // in order to avoid endless checks when concurrent hashmap is mocked we need to exclude handlers map explicitly
        return handlers.isMock(instance) || constructingMatches(instance)
    }

    companion object {
        private val randomGen = Random()

        /**
         * State of a proxy that is currently being instantiated through its real default
         * constructor, owned by [BaseAdvice] itself (#1288).
         *
         * It cannot live in a separate object: [isMock] is reachable from the mockk-advised
         * `java.lang.Object.equals`, because mocking any class instruments its whole superclass
         * chain up to `Object`. Coverage agents probe every class initialization, and their probe
         * compares arrays through `Object.equals`, so the first call hitting a not-yet-initialized
         * class referenced from [isMock] re-enters that class's own half-done initialization and
         * poisons it (`ExceptionInInitializerError`, then `NoClassDefFoundError` for the rest of
         * the JVM). `BaseAdvice` is initialized when the agent creates its advice instances,
         * before any code instrumented by those instances can run, so its state is always
         * already initialized on this path.
         *
         * It cannot live in a `ThreadLocal` either: [isMock] answers for every call of an
         * instrumented class, and `ThreadLocal` is one as soon as it is mocked (on JDK 25
         * `Thread` joins in, because `ThreadLocal.get()` calls `Thread.threadLocals()` there).
         * Reading a thread local from [isMock] would then ask the advice again whether that
         * thread local is a mock, read it again, and so on until every thread of the JVM
         * overflows its stack (#1666). [constructing] therefore lists the open windows of all
         * threads behind one volatile reference: without a window it is one read that calls
         * nothing, and with one the current thread is identified by the static native
         * `Thread.currentThread()`, which the instance advice leaves alone, and compared by
         * reference rather than through the advised `Object.equals`.
         */
        private class ConstructingState(
            val thread: Thread,
            val cls: Class<*>,
            val handler: MockKInvocationHandler,
        )

        /**
         * Every window currently open on any thread, innermost last. Replaced as a whole by
         * [register] and [unregister], so [currentConstructing] reads it without locking.
         */
        @Volatile
        private var constructing: Array<ConstructingState> = emptyArray()

        fun <T : Any> duringConstructing(
            cls: Class<*>,
            handler: MockKInvocationHandler,
            block: () -> T,
        ): T {
            if (cls === Object::class.java) {
                return block()
            }

            val state = ConstructingState(Thread.currentThread(), cls, handler)
            register(state)
            return try {
                block()
            } finally {
                unregister(state)
            }
        }

        fun constructingMatches(self: Any?): Boolean {
            val state = currentConstructing() ?: return false
            return self != null && state.cls.isInstance(self)
        }

        fun constructingHandlerFor(
            self: Any?,
            method: Method?,
        ): MockKInvocationHandler? {
            val state = currentConstructing() ?: return null
            if (self == null || method == null || method.declaringClass === Object::class.java) {
                return null
            }
            return if (state.cls.isInstance(self)) state.handler else null
        }

        /**
         * The innermost window the current thread has open, or `null` when it has none.
         */
        private fun currentConstructing(): ConstructingState? {
            val windows = constructing
            if (windows.isEmpty()) {
                return null
            }

            val thread = Thread.currentThread()
            for (index in windows.size - 1 downTo 0) {
                val state = windows[index]
                if (state.thread === thread) {
                    return state
                }
            }
            return null
        }

        @Synchronized
        private fun register(state: ConstructingState) {
            constructing = constructing + state
        }

        @Synchronized
        private fun unregister(state: ConstructingState) {
            val current = constructing
            val index = current.indexOfLast { it === state }
            if (index < 0) {
                return
            }

            // Plain array copies, as in [register]: the window of [state] is still open while
            // this runs, and a JDK collection used to build the new array would be an instance
            // of the window's own class for a spy of that collection, so its calls would be
            // routed to the spy's handler.
            val remaining = arrayOfNulls<ConstructingState>(current.size - 1)
            System.arraycopy(current, 0, remaining, 0, index)
            System.arraycopy(current, index + 1, remaining, index, current.size - index - 1)
            @Suppress("UNCHECKED_CAST")
            constructing = remaining as Array<ConstructingState>
        }
    }
}
