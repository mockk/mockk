package io.mockk.it

import io.mockk.mockk
import net.bytebuddy.agent.ByteBuddyAgent
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.lang.instrument.ClassFileTransformer
import java.lang.management.ManagementFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

interface ParallelDeadlockSubIface

interface ParallelDeadlockInlineTarget

/**
 * Reproduces the deadlock from issue #1237: while MockK generates a subclass proxy it holds the
 * application class loader monitor, because the mocked type's class loader is passed to Byte
 * Buddy's `TypeCache.findOrInsert` as the monitor and the whole generation - including the
 * definition of the generated proxy class - runs inside it.
 *
 * Any transformer participating in that in-region definition and blocking on its own internal
 * lock then holds the class loader monitor while it waits. The emulation follows the AspectJ
 * load-time weaver from the issue's thread dump: a transformer that synchronizes on a
 * weaver-internal lock while the JVM defines the generated proxy class (that is
 * `Aj.preProcess` acquiring the weaving adaptor state), and a second "weaving" thread that
 * holds the weaver-internal lock while waiting for the application class loader monitor:
 *
 * - the proxy-generation thread holds the app class loader monitor (via `findOrInsert`) and ends
 *   up waiting for the weaver-internal lock,
 * - the weaving thread holds the weaver-internal lock and waits for the app class loader monitor.
 *
 * With the class loader as the `findOrInsert` monitor this interleaving is a stable deadlock
 * (confirmed by `ThreadMXBean.findDeadlockedThreads`); it cannot form once proxy generation
 * holds a MockK-owned monitor instead, which is what the test pins down. The interleaving is
 * orchestrated with latches, not timing.
 */
class ParallelProxyDeadlockTest {
    @Test
    @Timeout(180)
    fun `subclass proxy generation must not hold the app class loader monitor across the transformer chain`() {
        // Warm the machinery up (and let the agent install itself) before orchestrating.
        mockk<ParallelDeadlockInlineTarget>()

        val instrumentation = ByteBuddyAgent.install()
        val appLoader = ClassLoader.getSystemClassLoader()
        val weaverLock = Any()
        val proxyGenerationReached = CountDownLatch(1)
        val releaseProxyGeneration = CountDownLatch(1)
        val releaseWeaver = CountDownLatch(1)
        val threadErrors = java.util.Collections.synchronizedMap(mutableMapOf<String, Throwable>())

        val transformer =
            object : ClassFileTransformer {
                override fun transform(
                    loader: ClassLoader?,
                    className: String?,
                    classBeingRedefined: Class<*>?,
                    protectionDomain: java.security.ProtectionDomain?,
                    classfileBuffer: ByteArray?,
                ): ByteArray? {
                    // The emulated load-time weaver: while the JVM defines the generated proxy
                    // class (inside the subclass generation), the weaver's transformer takes its
                    // internal lock, the way Aj.preProcess acquires the weaving adaptor state in
                    // the issue's thread dump.
                    if (className?.startsWith("io/mockk/it/ParallelDeadlockSubIface\$Subclass") == true) {
                        synchronized(weaverLock) {
                            proxyGenerationReached.countDown()
                            releaseProxyGeneration.await(60, TimeUnit.SECONDS)
                        }
                    }
                    return classfileBuffer
                }
            }
        instrumentation.addTransformer(transformer)

        val subclassDone = CountDownLatch(1)
        val weaverDone = CountDownLatch(1)

        val subclassThread =
            thread(isDaemon = true, start = false, name = "subclass-generation") {
                try {
                    mockk<ParallelDeadlockSubIface>()
                    subclassDone.countDown()
                } catch (t: Throwable) {
                    threadErrors["subclass"] = t
                }
            }
        val weaverThread =
            thread(isDaemon = true, start = false, name = "weaving-thread") {
                try {
                    synchronized(weaverLock) {
                        // The weaver holds its internal lock while waiting for the class loader
                        // monitor, exactly as the dumped Aj.preProcess does.
                        synchronized(appLoader) {
                            releaseWeaver.await(60, TimeUnit.SECONDS)
                        }
                    }
                    weaverDone.countDown()
                } catch (t: Throwable) {
                    threadErrors["weaver"] = t
                }
            }

        val mx = ManagementFactory.getThreadMXBean()
        try {
            subclassThread.start()
            // Deterministic region gate: the transformer latch only fires while the subclass
            // generation is defining its generated proxy class, i.e. inside
            // `TypeCache.findOrInsert`.
            check(proxyGenerationReached.await(60, TimeUnit.SECONDS)) {
                "subclass generation never reached the generated proxy definition\n" +
                    "subclassThread state: ${subclassThread.state}\n" +
                    "errors: ${threadErrors.mapValues { it.value.toString() }}"
            }
            // Whether the parked generation holds the app class loader monitor: true on the
            // unfixed code (the class loader is the findOrInsert monitor), false once proxy
            // generation uses a MockK-owned monitor.
            val generationHoldsAppLoader = subclassThreadHoldsAppLoader(mx, subclassThread, appLoader)

            weaverThread.start()
            // The weaving thread first waits for the weaver lock the parked transformer holds;
            // on the unfixed code, once this release lets the generation continue, it goes on to
            // wait for the app class loader monitor and the two threads deadlock.
            val weaverThreadStartedWaiting =
                blockUntil(30_000) {
                    weaverThread.state == Thread.State.BLOCKED
                }
            releaseProxyGeneration.countDown()

            if (weaverThreadStartedWaiting) {
                val bothBlocked =
                    blockUntil(30_000) {
                        weaverThread.state == Thread.State.BLOCKED &&
                            subclassThread.state == Thread.State.BLOCKED
                    }
                if (bothBlocked) {
                    val deadlockedIds = mx.findDeadlockedThreads()
                    val deadlockedNames =
                        deadlockedIds?.map { mx.getThreadInfo(it).threadName } ?: emptyList()
                    val dump =
                        listOf(
                            "weaving-thread" to weaverThread,
                            "subclass-generation" to subclassThread,
                        ).joinToString("\n\n") { (label, t) ->
                            val info = mx.getThreadInfo(t.id, 30)
                            label + " (" + t.state + "):\n    at " +
                                (info?.stackTrace?.joinToString("\n    at ") { frame -> frame.toString() } ?: "<no info>")
                        }
                    error(
                        "Parallel proxy generation and class definition deadlocked on the app class " +
                            "loader monitor: subclass generation holds it while running the " +
                            "transformer chain. JDK-detected deadlocked threads: $deadlockedNames\n$dump",
                    )
                }
            }

            releaseWeaver.countDown()
            check(weaverDone.await(60, TimeUnit.SECONDS)) {
                "weaving thread did not complete (state=${weaverThread.state})"
            }
            check(subclassDone.await(60, TimeUnit.SECONDS)) {
                "subclass generation did not complete (state=${subclassThread.state})"
            }
            check(!generationHoldsAppLoader) {
                "subclass proxy generation held the app class loader monitor across its transformer chain"
            }
        } finally {
            releaseProxyGeneration.countDown()
            releaseWeaver.countDown()
            instrumentation.removeTransformer(transformer)
        }
    }

    private fun subclassThreadHoldsAppLoader(
        mx: java.lang.management.ThreadMXBean,
        thread: Thread,
        appLoader: ClassLoader,
    ): Boolean {
        val info = mx.getThreadInfo(longArrayOf(thread.id), true, false).firstOrNull()
        if (info == null) return false
        val target = System.identityHashCode(appLoader)
        return info.lockedMonitors.any { it.identityHashCode == target }
    }

    private fun blockUntil(
        timeoutMs: Long,
        condition: () -> Boolean,
    ): Boolean {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (System.nanoTime() < deadline) {
            if (condition()) return true
            Thread.sleep(25)
        }
        return condition()
    }
}
