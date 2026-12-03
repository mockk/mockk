package io.mockk.it

import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledForJreRange
import org.junit.jupiter.api.condition.JRE
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Standalone entry point executed in a fresh JVM by [ThreadMockTest] (issue #1666).
 *
 * The single argument names the way `Thread` or `ThreadLocal` gets instrumented; what follows
 * is the plain thread local read any thread of the JVM may make at any time.
 */
object ThreadMockRepro {
    @JvmStatic
    fun main(args: Array<String>) {
        val scenario = args.single()
        when (scenario) {
            "thread-local" -> mockk<ThreadLocal<String>>()
            "thread" -> mockk<Thread>(relaxed = true)
            "verify" -> {
                mockkObject(Hooks)
                try {
                    verify(exactly = 0) { Hooks.hook() }
                } finally {
                    unmockkObject(Hooks)
                }
            }
            else -> error("Unknown scenario $scenario")
        }

        val value = ThreadLocal.withInitial { "value" }.get()
        check(value == "value") { "Expected the thread local value, got $value" }
        println("THREAD MOCK OK ($scenario)")
    }

    object Hooks {
        fun hook(): Thread = Thread {}
    }
}

/**
 * GitHub issue #1666
 *
 * Mocking `Thread`, or recording a call that returns one, instruments `java.lang.Thread`; a
 * relaxed mock answering a getter with a mocked `ThreadLocal` instruments `java.lang.ThreadLocal`
 * instead. From then on every `ThreadLocal.get()` of the JVM runs through the advice, which
 * asked whether its receiver is a mock by reading a thread local of its own (#1636). That read
 * was intercepted as well, so the question recursed until every thread of the JVM overflowed
 * its stack. On JDK 25 `ThreadLocal.get()` calls `Thread.threadLocals()`, so an instrumented
 * `Thread` is enough there; before JDK 25 it reads the field, and only an instrumented
 * `ThreadLocal` triggers it.
 *
 * Each scenario runs in a fresh JVM: a broken advice takes the whole process down with it, and
 * the shared test worker must survive that.
 */
class ThreadMockTest {
    @Test
    fun `thread local is read after ThreadLocal is mocked`() {
        runRepro("thread-local")
    }

    @Test
    @EnabledForJreRange(
        min = JRE.JAVA_25,
        disabledReason = "ThreadLocal.getMap reads the threadLocals field directly before JDK 25",
    )
    fun `thread local is read after Thread is mocked`() {
        runRepro("thread")
    }

    @Test
    @EnabledForJreRange(
        min = JRE.JAVA_25,
        disabledReason = "ThreadLocal.getMap reads the threadLocals field directly before JDK 25",
    )
    fun `thread local is read after verifying a function returning Thread`() {
        runRepro("verify")
    }

    private fun runRepro(scenario: String) {
        val classpath =
            System.getProperty("io.mockk.test.classpath")
                ?: error(
                    "io.mockk.test.classpath system property is not set. " +
                        "It must point to the test runtime classpath so this test can fork a JVM.",
                )

        val javaHome = System.getProperty("java.home")
        val javaExecutable =
            Path
                .of(javaHome, "bin", if (System.getProperty("os.name").startsWith("Windows")) "java.exe" else "java")
                .toString()

        val process =
            ProcessBuilder(javaExecutable, "-cp", classpath, "io.mockk.it.ThreadMockRepro", scenario)
                .redirectErrorStream(true)
                .start()

        try {
            // Read on a thread of its own: a recursing advice never exits, and the pipe must
            // not fill up while the process is waited for.
            val output = StringBuilder()
            val reader =
                thread(isDaemon = true, name = "ThreadMockRepro output") {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { output.appendLine(it) }
                    }
                }

            val finished = process.waitFor(2, TimeUnit.MINUTES)
            reader.join(TimeUnit.SECONDS.toMillis(10))

            assertTrue(finished, "Child JVM did not finish in time. Output:\n$output")
            assertEquals(0, process.exitValue(), "Child JVM failed. Output:\n$output")
            assertTrue("THREAD MOCK OK ($scenario)" in output, "Repro did not report success. Output:\n$output")
        } finally {
            process.destroyForcibly()
        }
    }
}
