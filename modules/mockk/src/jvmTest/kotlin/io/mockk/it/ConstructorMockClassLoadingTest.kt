package io.mockk.it

import io.mockk.every
import io.mockk.mockkConstructor
import io.mockk.unmockkConstructor
import io.mockk.verify
import org.junit.jupiter.api.Test
import java.io.File
import java.net.URI
import java.net.URL
import java.nio.file.Path
import java.util.ServiceLoader
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Standalone entry point executed in a fresh JVM by [ConstructorMockClassLoadingTest].
 *
 * A failed class load is remembered for the rest of the JVM, and a class that is already loaded
 * hides the failure, so each scenario needs a JVM of its own.
 */
object ConstructorMockClassLoadingRepro {
    class LoadedWhileMocked

    interface Service {
        fun name(): String
    }

    class Provider : Service {
        override fun name() = "original"
    }

    @JvmStatic
    fun main(args: Array<String>) {
        when (args.single()) {
            "file" -> mockFile()
            "url" -> mockUrl()
            "provider" -> mockServiceProvider()
        }
        println("CONSTRUCTOR MOCK OK")
    }

    private fun mockFile() {
        mockkConstructor(File::class)
        every { anyConstructed<File>().exists() } returns true

        check(File("no-such-file").exists()) { "File created by the test is not mocked" }
        // the class loader looks classes up through File.exists()
        LoadedWhileMocked()
        check(runCatching { Class.forName("io.mockk.NoSuchClass") }.exceptionOrNull() is ClassNotFoundException)
        verify(exactly = 1) { anyConstructed<File>().exists() }

        unmockkConstructor(File::class)
        check(!File("no-such-file").exists()) { "File is still mocked" }
    }

    private fun mockUrl() {
        mockkConstructor(URL::class)
        every { anyConstructed<URL>().host } returns "mocked"

        // created by JDK code, but not to load a class
        check(URI("http://localhost").toURL().host == "mocked") { "URL created by URI.toURL() is not mocked" }
        LoadedWhileMocked()

        unmockkConstructor(URL::class)
    }

    private fun mockServiceProvider() {
        mockkConstructor(Provider::class)
        every { anyConstructed<Provider>().name() } returns "mocked"

        check(ServiceLoader.load(Service::class.java).single().name() == "mocked") { "Service provider is not mocked" }

        unmockkConstructor(Provider::class)
    }
}

class ConstructorMockClassLoadingTest {
    @Test
    fun `mocking the File constructor leaves class loading alone`() = runInFreshJvm("file")

    @Test
    fun `an object created by JDK code outside of class loading is mocked`() = runInFreshJvm("url")

    @Test
    fun `a service provider created by ServiceLoader is mocked`() = runInFreshJvm("provider")

    private fun runInFreshJvm(scenario: String) {
        val classpath =
            System.getProperty("io.mockk.test.classpath")
                ?: error("io.mockk.test.classpath system property is not set, it is needed to fork a JVM")
        val executable = if (System.getProperty("os.name").startsWith("Windows")) "java.exe" else "java"

        val process =
            ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", executable).toString(),
                "-cp",
                classpath,
                ConstructorMockClassLoadingRepro::class.java.name,
                scenario,
            ).redirectErrorStream(true)
                .start()
        val output = process.inputStream.readAllBytes().decodeToString()

        assertTrue(process.waitFor(1, TimeUnit.MINUTES), "Child JVM did not finish in time. Output:\n$output")
        assertEquals(0, process.exitValue(), "Child JVM failed. Output:\n$output")
        assertTrue("CONSTRUCTOR MOCK OK" in output, "Scenario did not finish. Output:\n$output")
    }
}
