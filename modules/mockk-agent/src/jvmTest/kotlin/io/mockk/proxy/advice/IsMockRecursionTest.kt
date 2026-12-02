package io.mockk.proxy.advice

import io.mockk.proxy.MockKAgentLogFactory
import io.mockk.proxy.MockKInvocationHandler
import io.mockk.proxy.MockKProxyMaker
import io.mockk.proxy.jvm.JvmMockKAgentFactory
import io.mockk.proxy.jvm.advice.ConstructingInstance
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledForJreRange
import org.junit.jupiter.api.condition.JRE
import java.lang.reflect.Method
import java.util.ArrayList
import java.util.concurrent.Callable

/**
 * Every call of an instrumented class asks the advice whether its receiver is a mock. Mocking
 * `ThreadLocal` instruments it, so from then on every thread local read of the JVM asks as well,
 * and on JDK 25 `Thread` joins in: `ThreadLocal.get()` calls `Thread.threadLocals()` there.
 * Answering must not read a thread local itself, or the question recurses until the stack
 * overflows on every thread of the JVM (#1666). For the same reason the advice may not build
 * its own state on JDK classes that can be instrumented while a construction window is open.
 */
class IsMockRecursionTest {
    private val handler = RecordingHandler()

    private fun proxyMaker(): MockKProxyMaker =
        JvmMockKAgentFactory()
            .apply { init(MockKAgentLogFactory.simpleConsoleLogFactory) }
            .proxyMaker

    /** Instruments [cls] and brings it back to its original bytecode once [block] is over. */
    private fun withInstrumented(
        cls: Class<*>,
        block: (MockKProxyMaker) -> Unit,
    ) {
        val proxyMaker = proxyMaker()
        val proxy = proxyMaker.proxy(cls, emptyArray(), handler, false, null)
        try {
            block(proxyMaker)
        } finally {
            proxy.cancel()
        }
    }

    private fun assertThreadLocalReadWorks() {
        assertEquals("value", ThreadLocal.withInitial { "value" }.get())
    }

    private fun assertConstructorTimeCallsAreRouted(proxyMaker: MockKProxyMaker) {
        val proxy =
            proxyMaker
                .proxy(BuiltThroughDefaultConstructor::class.java, emptyArray(), handler, true, null)
                .get()

        assertSame(proxy, handler.selves.single())
        assertEquals(listOf("touch"), handler.methods.map { it.name })
    }

    @Test
    fun `thread local reads keep working once ThreadLocal is instrumented`() {
        withInstrumented(ThreadLocal::class.java) {
            assertThreadLocalReadWorks()
        }
    }

    @Test
    @EnabledForJreRange(
        min = JRE.JAVA_25,
        disabledReason = "ThreadLocal.getMap reads the threadLocals field directly before JDK 25",
    )
    fun `thread local reads keep working once Thread is instrumented`() {
        withInstrumented(Thread::class.java) {
            assertThreadLocalReadWorks()
        }
    }

    @Test
    fun `constructor-time calls are still routed while ThreadLocal is instrumented`() {
        withInstrumented(ThreadLocal::class.java, ::assertConstructorTimeCallsAreRouted)
    }

    @Test
    @EnabledForJreRange(
        min = JRE.JAVA_25,
        disabledReason = "ThreadLocal.getMap reads the threadLocals field directly before JDK 25",
    )
    fun `constructor-time calls are still routed while Thread is instrumented`() {
        withInstrumented(Thread::class.java, ::assertConstructorTimeCallsAreRouted)
    }

    @Test
    fun `closing a construction window makes no calls on an instrumented list class`() {
        var routed = 0
        val spyHandler =
            object : MockKInvocationHandler {
                override fun invocation(
                    self: Any,
                    method: Method?,
                    originalCall: Callable<*>?,
                    args: Array<Any?>,
                ): Any? {
                    routed++
                    return null
                }
            }

        // The window of the proxy is still open while it is being closed: a JDK collection used
        // for that would be an instance of the window's own class, and its calls would be routed.
        proxyMaker().proxy(ArrayList::class.java, emptyArray(), spyHandler, true, null).get()

        assertEquals(0, routed, "calls routed to the handler while the window was closed")
        assertFalse(ConstructingInstance.matches(ArrayList<Any>()))
    }

    class BuiltThroughDefaultConstructor {
        init {
            touch()
        }

        fun touch() {}
    }

    private class RecordingHandler : MockKInvocationHandler {
        val selves = mutableListOf<Any>()
        val methods = mutableListOf<Method>()

        override fun invocation(
            self: Any,
            method: Method?,
            originalCall: Callable<*>?,
            args: Array<Any?>,
        ): Any? {
            selves.add(self)
            methods.add(method!!)
            return null
        }
    }
}
