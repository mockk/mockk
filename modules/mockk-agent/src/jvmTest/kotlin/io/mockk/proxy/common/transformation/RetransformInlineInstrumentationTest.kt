package io.mockk.proxy.common.transformation

import io.mockk.proxy.MockKAgentLogger
import io.mockk.proxy.common.transformation.TransformationType.SIMPLE
import io.mockk.proxy.common.transformation.TransformationType.STATIC
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.ArrayDeque
import java.util.ArrayList
import java.util.HashMap
import java.util.HashSet
import java.util.LinkedList
import java.util.Stack
import java.util.TreeMap
import java.util.Vector
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class RetransformInlineInstrumentationTest {
    @Test
    fun `class stays known to the transformer until it has been retransformed back`() {
        val instrumentation = RecordingInstrumentation(ClassTransformationSpecMap(maxRetired = 0))
        val cancellation = instrumentation.execute(request())

        assertTrue(instrumentation.specMap.shouldTransform(ArrayList::class.java))

        cancellation()

        // The transformers of the JVM and of the Android agent look the class up while the runtime
        // asks for its new bytecode. The Android agent only reverts a class the transformer knows
        // about, so the record has to survive the retransformation (#1630).
        assertEquals(listOf(ArrayList::class.java), instrumentation.retransformedBack)
        val specDuringRevert = instrumentation.specsSeenWhileRetransformingBack[ArrayList::class.java]
        assertNotNull(specDuringRevert, "the class was no longer known to its transformer")
        assertFalse(specDuringRevert!!.shouldDoSomething)

        // Once the class is reverted nothing may linger in the registry (#1289).
        assertNull(instrumentation.specMap[ArrayList::class.java])
        assertFalse(instrumentation.specMap.shouldTransform(ArrayList::class.java))
    }

    @Test
    fun `record outlives a class that is still intercepted`() {
        val instrumentation = RecordingInstrumentation(ClassTransformationSpecMap(maxRetired = 0))
        val cancellation = instrumentation.execute(request())
        instrumentation.execute(request())

        cancellation()

        assertTrue(instrumentation.retransformedBack.isEmpty())
        assertNotNull(instrumentation.specMap[ArrayList::class.java])
        assertTrue(instrumentation.specMap.shouldTransform(ArrayList::class.java))
    }

    @Test
    fun `record is dropped even if reverting the class fails`() {
        val instrumentation = RecordingInstrumentation(ClassTransformationSpecMap(maxRetired = 0))
        val cancellation = instrumentation.execute(request())
        instrumentation.failureWhileRetransformingBack = IllegalStateException("boom")

        assertThrows(IllegalStateException::class.java) { cancellation() }

        assertNull(instrumentation.specMap[ArrayList::class.java])
        assertFalse(instrumentation.specMap.shouldTransform(ArrayList::class.java))
    }

    @Test
    fun `rollback does not link a class that only exists on a desktop JVM`() {
        // Android has no java.lang.instrument.UnmodifiableClassException. Checking an exception
        // against that type makes its runtime resolve the class and fail with
        // NoClassDefFoundError, which replaces the error that actually happened (#1630).
        val linkedClasses = linkedClassesOf(RetransformInlineInstrumentation::class.java)

        assertFalse(linkedClasses.contains("java/lang/instrument/UnmodifiableClassException"))
    }

    @Test
    fun `a class that is no longer intercepted stays woven and is not retransformed when requested again`() {
        val instrumentation = CountingInstrumentation(ClassTransformationSpecMap(retiredIdleNanos = LONG_IDLE))

        instrumentation.execute(request(ArrayList::class.java))()
        instrumentation.execute(request(ArrayList::class.java))()

        assertEquals(listOf(listOf<Class<*>>(ArrayList::class.java)), instrumentation.retransformed)
    }

    @Test
    fun `a retransformation of a retired class that mockk did not ask for weaves it again`() {
        val instrumentation = CountingInstrumentation(ClassTransformationSpecMap(retiredIdleNanos = LONG_IDLE))
        instrumentation.execute(request(ArrayList::class.java))()

        // The lookup the transformers do when the runtime retransforms the class for another reason.
        val spec = instrumentation.specMap[ArrayList::class.java]

        assertNotNull(spec, "the class is still woven, so its transformer has to know it")
        assertTrue(spec!!.shouldDoSimpleIntercept)
        assertTrue(instrumentation.specMap.shouldTransform(ArrayList::class.java))
    }

    @Test
    fun `a class is unknown to its transformer once it was retransformed back`() {
        val time = ManualTime()
        val instrumentation = CountingInstrumentation(time.specMap())
        instrumentation.execute(request(ArrayList::class.java))()

        time.advance(IDLE)
        time.runPending()

        assertNull(instrumentation.specMap[ArrayList::class.java])
        assertFalse(instrumentation.specMap.shouldTransform(ArrayList::class.java))
    }

    @Test
    fun `a retired class is retransformed when another kind of interception is requested`() {
        val instrumentation = CountingInstrumentation(ClassTransformationSpecMap(retiredIdleNanos = LONG_IDLE))

        instrumentation.execute(request(ArrayList::class.java))()
        instrumentation.execute(TransformationRequest(setOf(ArrayList::class.java), STATIC))

        assertEquals(2, instrumentation.retransformed.size)
    }

    @Test
    fun `a retired class that stays idle is retransformed back and forgotten`() {
        val time = ManualTime()
        val instrumentation = CountingInstrumentation(time.specMap())

        instrumentation.execute(request(ArrayList::class.java))()
        assertEquals(1, instrumentation.retransformed.size)
        assertEquals(listOf(IDLE), time.pendingDelays())

        time.advance(IDLE)
        time.runPending()

        assertEquals(listOf<Class<*>>(ArrayList::class.java), instrumentation.retransformed[1])
        val specDuringRevert = instrumentation.specsSeen[1][ArrayList::class.java]
        assertNotNull(specDuringRevert, "the class was no longer known to its transformer")
        assertFalse(specDuringRevert!!.shouldDoSomething)
        assertFalse(instrumentation.specMap.shouldTransform(ArrayList::class.java))
        assertTrue(time.pendingDelays().isEmpty(), "nothing is left to sweep")

        // A request after the revert weaves the class again.
        instrumentation.execute(request(ArrayList::class.java))
        assertEquals(3, instrumentation.retransformed.size)
    }

    @Test
    fun `a class requested again within the idle time is not retransformed back`() {
        val time = ManualTime()
        val instrumentation = CountingInstrumentation(time.specMap())

        instrumentation.execute(request(ArrayList::class.java))()
        time.advance(IDLE / 2)
        instrumentation.execute(request(ArrayList::class.java))
        time.advance(IDLE)
        time.runPending()

        assertEquals(1, instrumentation.retransformed.size)
        assertTrue(instrumentation.specMap.shouldTransform(ArrayList::class.java))
    }

    @Test
    fun `the sweep leaves a class that is not idle long enough and comes back for it`() {
        val time = ManualTime()
        val instrumentation = CountingInstrumentation(time.specMap())

        instrumentation.execute(request(ArrayList::class.java))()
        time.advance(IDLE / 2)
        instrumentation.execute(request(HashMap::class.java))()
        time.advance(IDLE / 2)
        time.runPending()

        assertEquals(listOf<Class<*>>(ArrayList::class.java), instrumentation.retransformed.last())
        assertEquals(3, instrumentation.retransformed.size)
        assertEquals(listOf(IDLE / 2), time.pendingDelays())

        time.advance(IDLE / 2)
        time.runPending()

        assertEquals(listOf<Class<*>>(HashMap::class.java), instrumentation.retransformed.last())
        assertTrue(time.pendingDelays().isEmpty())
    }

    @Test
    fun `a failing sweep is retried a limited number of times`() {
        val time = ManualTime()
        val instrumentation = CountingInstrumentation(time.specMap())
        instrumentation.execute(request(ArrayList::class.java))()
        instrumentation.failure = IllegalStateException("boom")

        repeat(5) {
            time.advance(IDLE)
            time.runPending()
        }

        // The first attempt plus two retries, then the class is given up.
        assertEquals(3, instrumentation.retransformed.size - 1)
        assertTrue(time.pendingDelays().isEmpty())

        instrumentation.failure = null
        instrumentation.execute(request(HashMap::class.java))()
        time.advance(IDLE)
        time.runPending()
        assertEquals(listOf<Class<*>>(HashMap::class.java), instrumentation.retransformed.last())
    }

    @Test
    fun `an idle class that cannot be retransformed back does not fail the request that evicts it`() {
        val time = ManualTime()
        val instrumentation = CountingInstrumentation(time.specMap())
        instrumentation.execute(request(ArrayList::class.java))()
        time.advance(IDLE)

        // The JVM never retransforms a class whose static initializer failed.
        instrumentation.failureFor = ArrayList::class.java
        instrumentation.execute(request(HashMap::class.java))

        assertEquals(listOf<Class<*>>(ArrayList::class.java), instrumentation.retransformed[1])
        assertEquals(listOf<Class<*>>(HashMap::class.java), instrumentation.retransformed.last())
        assertTrue(instrumentation.specMap.shouldTransform(HashMap::class.java))
    }

    @Test
    fun `a failing sweep that succeeds on retry reverts the class`() {
        val time = ManualTime()
        val instrumentation = CountingInstrumentation(time.specMap())
        instrumentation.execute(request(ArrayList::class.java))()
        instrumentation.failure = IllegalStateException("boom")
        time.advance(IDLE)
        time.runPending()
        assertTrue(instrumentation.specMap.shouldTransform(ArrayList::class.java), "still woven after the failure")

        instrumentation.failure = null
        time.advance(IDLE)
        time.runPending()

        assertFalse(instrumentation.specMap.shouldTransform(ArrayList::class.java))
    }

    @Test
    fun `a retired class has no record a retransformation could turn into a revert`() {
        val instrumentation = CountingInstrumentation(ClassTransformationSpecMap(retiredIdleNanos = LONG_IDLE))
        instrumentation.execute(request(ArrayList::class.java))()

        // Two lookups, as two outside retransformations would do: the class stays woven for both.
        assertTrue(instrumentation.specMap[ArrayList::class.java]!!.shouldDoSimpleIntercept)
        assertTrue(instrumentation.specMap[ArrayList::class.java]!!.shouldDoSimpleIntercept)
    }

    @Test
    fun `the oldest retired class is retransformed back when too many are retired`() {
        val instrumentation = CountingInstrumentation(ClassTransformationSpecMap(maxRetired = 1, retiredIdleNanos = LONG_IDLE))

        instrumentation.execute(request(ArrayList::class.java))()
        assertEquals(1, instrumentation.retransformed.size)

        // The second retired class exceeds the limit, so the older one goes back.
        instrumentation.execute(request(HashMap::class.java))()
        assertEquals(
            listOf(listOf<Class<*>>(ArrayList::class.java), listOf(HashMap::class.java), listOf(ArrayList::class.java)),
            instrumentation.retransformed,
        )

        instrumentation.execute(request(LinkedList::class.java))()
        assertEquals(listOf<Class<*>>(HashMap::class.java), instrumentation.retransformed.last())
    }

    @Test
    fun `requests racing with the sweeper keep every held class known and forget the rest`() {
        val specMap = ClassTransformationSpecMap(maxRetired = 3, retiredIdleNanos = 1_000_000L)
        val instrumentation = ThreadSafeInstrumentation(specMap)
        val classes =
            listOf<Class<*>>(
                ArrayList::class.java,
                HashMap::class.java,
                LinkedList::class.java,
                TreeMap::class.java,
                HashSet::class.java,
                ArrayDeque::class.java,
                Vector::class.java,
                Stack::class.java,
            )
        val shared = ArrayList::class.java
        val failures = CopyOnWriteArrayList<Throwable>()
        val threads =
            classes.map { own ->
                thread {
                    try {
                        repeat(1_500) { i ->
                            val cancelOwn = instrumentation.execute(request(own))
                            val cancelShared = instrumentation.execute(request(shared))
                            check(specMap.shouldTransform(own)) { "$own lost while held" }
                            check(specMap.shouldTransform(shared)) { "$shared lost while held" }
                            if (i % 7 == 0) Thread.sleep(0, 200_000)
                            cancelShared()
                            cancelOwn()
                        }
                    } catch (t: Throwable) {
                        failures.add(t)
                    }
                }
            }
        threads.forEach { it.join(60_000) }

        assertTrue(failures.isEmpty(), "failures: $failures")
        val deadline = System.nanoTime() + 10_000_000_000L
        while (classes.any { specMap.shouldTransform(it) }) {
            check(
                System.nanoTime() < deadline,
            ) { "classes still known after the idle time: ${classes.filter { specMap.shouldTransform(it) }}" }
            Thread.sleep(10)
        }
        assertEquals(0, instrumentation.woven.size, "classes still woven: ${instrumentation.woven}")
    }

    private fun request(cls: Class<*> = ArrayList::class.java) = TransformationRequest(setOf(cls), SIMPLE)

    private fun linkedClassesOf(type: Class<*>): Set<String> {
        val resourceName = type.name.replace('.', '/') + ".class"
        val bytes = type.classLoader.getResourceAsStream(resourceName).use { it!!.readBytes() }

        var offset = 8 // magic, minor_version, major_version

        fun u2(): Int {
            val value = ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)
            offset += 2
            return value
        }
        val count = u2()
        val utf8 = arrayOfNulls<String>(count)
        val classNameIndexes = mutableListOf<Int>()

        var index = 1
        while (index < count) {
            when (val tag = bytes[offset].toInt() and 0xff) {
                1 -> { // Utf8
                    offset++
                    val length = u2()
                    utf8[index] = String(bytes, offset, length, Charsets.UTF_8)
                    offset += length
                }
                7 -> { // Class
                    offset++
                    classNameIndexes.add(u2())
                }
                3, 4 -> offset += 5 // Integer, Float
                5, 6 -> { // Long, Double: occupy two slots
                    offset += 9
                    index++
                }
                8 -> offset += 3 // String
                9, 10, 11, 12 -> offset += 5 // Field, Method, InterfaceMethod, NameAndType
                15 -> offset += 4 // MethodHandle
                16, 19, 20 -> offset += 3 // MethodType, Module, Package
                17, 18 -> offset += 7 // Dynamic, InvokeDynamic
                else -> error("Unknown constant pool tag $tag in $resourceName at index $index")
            }
            index++
        }
        return classNameIndexes.mapTo(mutableSetOf()) { utf8[it]!! }
    }

    /** Tracks what a real agent would have woven, to check that every weave is eventually undone. */
    private class ThreadSafeInstrumentation(
        private val specMap: ClassTransformationSpecMap,
    ) : RetransformInlineInstrumentation(NoopLogger, specMap) {
        val woven: MutableSet<Class<*>> = java.util.Collections.synchronizedSet(mutableSetOf())

        override fun retransform(classesToTransform: Collection<Class<*>>) {
            for (cls in classesToTransform) {
                // The lookup the transformers do: a class without a record is given back unchanged.
                if (specMap[cls]?.shouldDoSomething == true) woven.add(cls) else woven.remove(cls)
            }
        }
    }

    private class CountingInstrumentation(
        val specMap: ClassTransformationSpecMap,
    ) : RetransformInlineInstrumentation(NoopLogger, specMap) {
        val retransformed = CopyOnWriteArrayList<List<Class<*>>>()
        val specsSeen = CopyOnWriteArrayList<Map<Class<*>, ClassTransformationSpec?>>()
        var failure: Throwable? = null

        /** Like [failure], but only for a retransformation that includes this class. */
        var failureFor: Class<*>? = null

        override fun retransform(classesToTransform: Collection<Class<*>>) {
            // A request that changes nothing still calls back with no classes: it registers the cancellation.
            if (classesToTransform.isEmpty()) return
            specsSeen.add(classesToTransform.associateWith { specMap[it] })
            retransformed.add(classesToTransform.toList())
            failure?.let { throw it }
            if (failureFor in classesToTransform) throw InternalError("class redefinition failed: invalid class")
        }
    }

    private class RecordingInstrumentation(
        val specMap: ClassTransformationSpecMap = ClassTransformationSpecMap(),
    ) : RetransformInlineInstrumentation(NoopLogger, specMap) {
        var failureWhileRetransformingBack: Throwable? = null
        val retransformedBack = mutableListOf<Class<*>>()
        val specsSeenWhileRetransformingBack = mutableMapOf<Class<*>, ClassTransformationSpec?>()

        private var reverting = false

        override fun execute(request: TransformationRequest): () -> Unit {
            val cancellation = super.execute(request)
            reverting = true
            return cancellation
        }

        override fun retransform(classesToTransform: Collection<Class<*>>) {
            if (!reverting) {
                return
            }
            for (cls in classesToTransform) {
                retransformedBack.add(cls)
                // The same lookup both real transformers do while the class is being retransformed.
                specsSeenWhileRetransformingBack[cls] = specMap[cls]
            }
            failureWhileRetransformingBack?.let { throw it }
        }
    }

    /** A clock and a scheduler that only move when the test says so. */
    private class ManualTime {
        private var now = 0L
        private val pending = mutableListOf<Pair<Long, Runnable>>()

        fun specMap() =
            ClassTransformationSpecMap(
                retiredIdleNanos = IDLE,
                nanoTime = { now },
                scheduler = { delay, task -> pending.add(now + delay to task) },
            )

        fun advance(nanos: Long) {
            now += nanos
        }

        fun pendingDelays() = pending.map { it.first - now }

        fun runPending() {
            val due = pending.filter { it.first <= now }
            pending.removeAll(due)
            due.forEach { it.second.run() }
        }
    }

    private companion object {
        const val LONG_IDLE = 3_600_000_000_000L
        const val IDLE = 1_000_000_000L
    }

    private object NoopLogger : MockKAgentLogger {
        override fun debug(msg: String) = Unit

        override fun trace(msg: String) = Unit

        override fun trace(
            ex: Throwable,
            msg: String,
        ): Unit = Unit

        override fun warn(msg: String) = Unit

        override fun warn(
            ex: Throwable,
            msg: String,
        ): Unit = Unit
    }
}
