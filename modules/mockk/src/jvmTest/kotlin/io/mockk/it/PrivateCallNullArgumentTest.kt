package io.mockk.it

import io.mockk.MockKException
import io.mockk.every
import io.mockk.spyk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * A private function stubbed or verified by name takes a literal null for a nullable parameter.
 * See issue #693.
 */
class PrivateCallNullArgumentTest {
    @Test
    fun nullableParameter() {
        val spy = spyk<Greeter>(recordPrivateCalls = true)
        every { spy["greet"](null) } returns "stubbed"

        assertEquals("stubbed", spy.callGreet(null))
        assertEquals("hello Bob", spy.callGreet("Bob"))

        verify(exactly = 1) { spy["greet"](null) }
        verify(exactly = 1) { spy invoke "greet" withArguments listOf(null) }
    }

    @Test
    fun genericParameter() {
        val spy = spyk<Greeter>(recordPrivateCalls = true)
        every { spy["wrap"](null) } returns "stubbed"

        assertEquals("stubbed", spy.callWrap(null))
        assertEquals("<1>", spy.callWrap(1))
    }

    @Test
    fun javaParameter() {
        val spy = spyk<PrivateMethodsCls>(recordPrivateCalls = true)
        every { spy["describe"](null) } returns "stubbed"

        assertEquals("stubbed", spy.call(null))
        assertEquals("string", spy.call("a"))
    }

    @Test
    fun overloadWithNonNullParameterIsSkipped() {
        val spy = spyk<Greeter>(recordPrivateCalls = true)
        every { spy["pick"](null) } returns "stubbed"

        assertEquals("stubbed", spy.callPick(null))
        assertEquals("int 1", spy.callPick(1))
    }

    @Test
    fun nonNullParameterDoesNotTakeNull() {
        val spy = spyk<Greeter>(recordPrivateCalls = true)

        assertFailsWith<MockKException> {
            every { spy["shout"](null) } returns "stubbed"
        }
    }

    class Greeter {
        fun callGreet(name: String?) = greet(name)

        fun callWrap(value: Any?) = wrap(value)

        fun callPick(value: String?) = pick(value)

        fun callPick(value: Int) = pick(value)

        fun callShout(name: String) = shout(name)

        private fun greet(name: String?) = "hello $name"

        private fun <T> wrap(value: T) = "<$value>"

        private fun pick(value: Int) = "int $value"

        private fun pick(value: String?) = "string $value"

        private fun shout(name: String) = "HELLO $name"
    }
}
