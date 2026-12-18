package io.mockk.it

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class InheritedDefaultInterfaceMethodTest {
    class Context<T>(
        val target: T,
    )

    interface Command<T> {
        suspend fun execute(context: Context<T>): String = "original"
    }

    class GenericCommand<T> : Command<T>

    interface Formatter {
        fun format(value: Int): String = "original"
    }

    class DefaultFormatter : Formatter

    interface PrefixFormatter : Formatter

    class InheritedFormatter : PrefixFormatter

    @Test
    fun spyCallToInheritedSuspendDefaultMethodIsVerified() {
        val spy = spyk(GenericCommand<String>())

        runBlocking {
            assertEquals("original", spy.execute(Context("first")))
            assertEquals("original", spy.execute(Context("second")))
        }

        coVerify(exactly = 2) { spy.execute(any()) }
    }

    @Test
    fun stubbedInheritedSuspendDefaultMethodIsReturned() {
        val mock = mockk<GenericCommand<String>>()
        coEvery { mock.execute(any()) } returns "stubbed"

        runBlocking {
            assertEquals("stubbed", mock.execute(Context("target")))
            assertEquals("stubbed", (mock as Command<String>).execute(Context("target")))
        }

        coVerify(exactly = 2) { mock.execute(any()) }
    }

    @Test
    fun spyCallToInheritedDefaultMethodIsVerified() {
        val spy = spyk(DefaultFormatter())

        assertEquals("original", spy.format(1))

        verify(exactly = 1) { spy.format(1) }
    }

    @Test
    fun stubbedInheritedDefaultMethodIsReturned() {
        val mock = mockk<DefaultFormatter>()
        every { mock.format(any()) } returns "stubbed"

        assertEquals("stubbed", mock.format(1))
        assertEquals("stubbed", (mock as Formatter).format(1))
    }

    @Test
    fun stubbedDefaultMethodInheritedThroughSubinterfaceIsReturned() {
        val mock = mockk<InheritedFormatter>()
        every { mock.format(any()) } returns "stubbed"

        assertEquals("stubbed", mock.format(1))
        assertEquals("stubbed", (mock as Formatter).format(1))
    }
}
