package io.mockk.proxy.advice

import io.mockk.proxy.MockKInvocationHandler
import io.mockk.proxy.jvm.advice.ConstructingInstance
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Method
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ConstructingInstanceTest {
    private val handler =
        object : MockKInvocationHandler {
            override fun invocation(
                self: Any,
                method: Method?,
                originalCall: Callable<*>?,
                args: Array<Any?>,
            ): Any? = null
        }

    private fun method(
        name: String,
        vararg params: Class<*>,
    ): Method = Object::class.java.getDeclaredMethod(name, *params)

    private fun declaredMethod(name: String): Method = Constructed::class.java.getDeclaredMethod(name)

    @Test
    fun `no constructing instance matches nothing`() {
        assertFalse(ConstructingInstance.matches(ConstructingInstanceTest::class.java))
        assertNull(ConstructingInstance.handlerFor(Constructed(), declaredMethod("userMethod")))
        assertNull(ConstructingInstance.handlerFor(null, declaredMethod("userMethod")))
    }

    @Test
    fun `instances of the tracked class match while construction is in progress`() {
        ConstructingInstance.during(Constructed::class.java, handler) {
            val instance = Constructed()
            assertTrue(ConstructingInstance.matches(instance))
            assertSame(handler, ConstructingInstance.handlerFor(instance, declaredMethod("userMethod")))
        }
    }

    @Test
    fun `state is cleared after construction completes`() {
        ConstructingInstance.during(Constructed::class.java, handler) {
            Constructed()
        }
        assertFalse(ConstructingInstance.matches(Constructed()))
    }

    @Test
    fun `subclasses of the tracked class match`() {
        ConstructingInstance.during(Constructed::class.java, handler) {
            assertTrue(ConstructingInstance.matches(SubConstructed()))
        }
    }

    @Test
    fun `unrelated instances do not match`() {
        ConstructingInstance.during(Constructed::class.java, handler) {
            assertFalse(ConstructingInstance.matches(Unrelated()))
            assertFalse(ConstructingInstance.matches(Constructed::class.java))
        }
    }

    @Test
    fun `methods declared by java lang Object are never routed`() {
        ConstructingInstance.during(Constructed::class.java, handler) {
            val instance = Constructed()
            assertNull(ConstructingInstance.handlerFor(instance, method("equals", Any::class.java)))
            assertNull(ConstructingInstance.handlerFor(instance, method("hashCode")))
            assertNull(ConstructingInstance.handlerFor(instance, method("toString")))
            assertNull(ConstructingInstance.handlerFor(instance, null))
        }
    }

    @Test
    fun `no window is opened for java lang Object`() {
        ConstructingInstance.during(Any::class.java, handler) {
            val instance = Constructed()
            assertFalse(ConstructingInstance.matches(instance))
            assertNull(ConstructingInstance.handlerFor(instance, declaredMethod("userMethod")))
        }
    }

    @Test
    fun `nested tracking restores the previous state`() {
        val outerHandler = handler
        val innerHandler =
            object : MockKInvocationHandler {
                override fun invocation(
                    self: Any,
                    method: Method?,
                    originalCall: Callable<*>?,
                    args: Array<Any?>,
                ): Any? = null
            }

        ConstructingInstance.during(Constructed::class.java, outerHandler) {
            ConstructingInstance.during(Unrelated::class.java, innerHandler) {
                assertSame(innerHandler, ConstructingInstance.handlerFor(Unrelated(), declaredMethod("userMethod")))
                assertNull(ConstructingInstance.handlerFor(Constructed(), declaredMethod("userMethod")))
            }
            assertSame(outerHandler, ConstructingInstance.handlerFor(Constructed(), declaredMethod("userMethod")))
            assertNull(ConstructingInstance.handlerFor(Unrelated(), declaredMethod("userMethod")))
        }
    }

    @Test
    fun `block result is returned and state is cleared on exception`() {
        val returned =
            ConstructingInstance.during(Constructed::class.java, handler) {
                Constructed()
                "result"
            }
        assertEquals("result", returned)

        try {
            ConstructingInstance.during(Constructed::class.java, handler) {
                throw IllegalStateException("boom")
            }
        } catch (ignored: IllegalStateException) {
        }
        assertFalse(ConstructingInstance.matches(Constructed()))
    }

    @Test
    fun `window open on another thread does not match here`() {
        val windowOpened = CountDownLatch(1)
        val release = CountDownLatch(1)
        val other =
            Thread {
                ConstructingInstance.during(Constructed::class.java, handler) {
                    windowOpened.countDown()
                    release.await()
                }
            }

        other.start()
        try {
            assertTrue(windowOpened.await(10, TimeUnit.SECONDS))
            assertFalse(ConstructingInstance.matches(Constructed()))
            assertNull(ConstructingInstance.handlerFor(Constructed(), declaredMethod("userMethod")))
        } finally {
            release.countDown()
            other.join(10_000)
        }
        assertFalse(ConstructingInstance.matches(Constructed()))
    }

    @Test
    fun `windows opened at the same time stay with their own thread`() {
        val threadCount = 8
        val start = CountDownLatch(1)
        val done = CountDownLatch(threadCount)
        val failures = ConcurrentLinkedQueue<Throwable>()

        repeat(threadCount) {
            Thread {
                try {
                    start.await()
                    repeat(200) {
                        val instance = Constructed()
                        ConstructingInstance.during(Constructed::class.java, handler) {
                            check(ConstructingInstance.matches(instance)) { "window of this thread lost" }
                        }
                        check(!ConstructingInstance.matches(instance)) { "window lingered" }
                    }
                } catch (failure: Throwable) {
                    failures.add(failure)
                } finally {
                    done.countDown()
                }
            }.apply { isDaemon = true }.start()
        }

        start.countDown()
        assertTrue(done.await(30, TimeUnit.SECONDS), "threads did not finish")
        assertTrue(failures.isEmpty(), failures.firstOrNull().toString())
    }

    open class Constructed {
        fun userMethod() {}
    }

    class SubConstructed : Constructed()

    class Unrelated
}
