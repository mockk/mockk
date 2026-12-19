package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Standalone entry point executed in a fresh JVM by [StaticMockSystemTest] (issue #1277).
 */
object StaticMockSystemRepro {
    @JvmStatic
    fun main(args: Array<String>) {
        val separator = System.lineSeparator()

        mockkStatic(System::class)
        check(System.lineSeparator() == separator) { "Expected the real line separator while not stubbed" }
        unmockkStatic(System::class)

        // Record a call on an ordinary mock first: the first recording in a JVM initializes
        // parts of mockk's own machinery, which read system properties themselves.
        val runnable = mockk<Runnable>()
        every { runnable.run() } returns Unit
        runnable.run()
        verify { runnable.run() }

        mockkStatic(System::class)
        every { System.lineSeparator() } returns "?"
        val stubbed = System.lineSeparator()
        unmockkStatic(System::class)

        check(stubbed == "?") { "Expected the stubbed line separator, got $stubbed" }
        check(System.lineSeparator() == separator) { "Expected the real line separator after unmocking" }
        println("STATIC SYSTEM MOCK OK")
    }
}

/**
 * GitHub issue #1277
 *
 * `mockkStatic(System::class)` instruments every static method of `java.lang.System`. The advice
 * inlined into each of them looks up its own `Method` through `Class.getDeclaredMethod`, which
 * calls `System.getSecurityManager()`. That method is left alone for this reason, but from JDK 17
 * until JDK 24 it calls the private `System.allowSecurityManager()`, which was instrumented: its
 * advice looked up its `Method` again, and the calls recursed until the stack overflowed.
 *
 * The repro runs in a fresh JVM: once `System` recurses, the JVM running it is unusable.
 */
class StaticMockSystemTest {
    @Test
    fun mockkStaticSystem() {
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
            ProcessBuilder(javaExecutable, "-cp", classpath, "io.mockk.it.StaticMockSystemRepro")
                .redirectErrorStream(true)
                .start()

        try {
            // Read on a thread of its own, so a child that never exits cannot block the test.
            val output = StringBuilder()
            val reader =
                thread(isDaemon = true, name = "StaticMockSystemRepro output") {
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { output.appendLine(it) }
                    }
                }

            val finished = process.waitFor(2, TimeUnit.MINUTES)
            reader.join(TimeUnit.SECONDS.toMillis(10))

            assertTrue(finished, "Child JVM did not finish in time. Output:\n$output")
            assertEquals(0, process.exitValue(), "Child JVM failed. Output:\n$output")
            assertTrue("STATIC SYSTEM MOCK OK" in output, "Repro did not report success. Output:\n$output")
        } finally {
            process.destroyForcibly()
        }
    }
}
