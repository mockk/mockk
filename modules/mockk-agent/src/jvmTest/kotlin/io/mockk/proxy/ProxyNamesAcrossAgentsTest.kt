package io.mockk.proxy

import io.mockk.proxy.jvm.JvmMockKAgentFactory
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import java.lang.reflect.Method
import java.util.concurrent.Callable

/**
 * A JVM can hold more than one MockK agent: a test framework that runs tests in class loaders
 * of its own (Robolectric does, one per sandbox) loads a separate copy of MockK into each. A
 * subclass proxy is defined in the class loader of the proxied type, though, and types such
 * frameworks leave to the application class loader - `kotlin.*`, so every function type - are
 * the same class for every agent. The agents then define their proxies of such a type side by
 * side in one class loader, which only works when no two of them pick the same class name.
 *
 * Two agents created in one class loader stand in for that here: they share the proxied types
 * the same way.
 */
class ProxyNamesAcrossAgentsTest {
    interface Collaborator {
        fun call(): String
    }

    abstract class AbstractCollaborator {
        abstract fun call(): String
    }

    interface Marker

    private fun agent(): JvmMockKAgentFactory = JvmMockKAgentFactory().apply { init(MockKAgentLogFactory.simpleConsoleLogFactory) }

    private fun <T : Any> JvmMockKAgentFactory.proxy(
        cls: Class<T>,
        vararg interfaces: Class<*>,
    ): T = proxyMaker.proxy(cls, arrayOf(*interfaces), NoOpHandler, false, null).get()

    @Test
    fun `two agents proxy the same interface`() {
        val first = agent().proxy(Collaborator::class.java)
        val second = agent().proxy(Collaborator::class.java)

        assertNotEquals(first.javaClass.name, second.javaClass.name)
    }

    @Test
    fun `two agents proxy the same function type`() {
        val first = agent().proxy(Function0::class.java)
        val second = agent().proxy(Function0::class.java)

        assertNotEquals(first.javaClass.name, second.javaClass.name)
    }

    @Test
    fun `two agents proxy the same abstract class`() {
        val first = agent().proxy(AbstractCollaborator::class.java)
        val second = agent().proxy(AbstractCollaborator::class.java)

        assertNotEquals(first.javaClass.name, second.javaClass.name)
    }

    @Test
    fun `two agents instantiate the same interface`() {
        val first = agent().instantiator.instance(Collaborator::class.java)
        val second = agent().instantiator.instance(Collaborator::class.java)

        assertInstanceOf(Collaborator::class.java, first)
        assertInstanceOf(Collaborator::class.java, second)
        assertNotEquals(first.javaClass.name, second.javaClass.name)
    }

    @Test
    fun `one agent keeps proxies of one type with different interfaces apart`() {
        val agent = agent()

        val plain = agent.proxy(Collaborator::class.java)
        val marked = agent.proxy(Collaborator::class.java, Marker::class.java)

        assertInstanceOf(Marker::class.java, marked)
        assertNotEquals(plain.javaClass.name, marked.javaClass.name)
    }

    private object NoOpHandler : MockKInvocationHandler {
        override fun invocation(
            self: Any,
            method: Method?,
            originalCall: Callable<*>?,
            args: Array<Any?>,
        ): Any? = null
    }
}
