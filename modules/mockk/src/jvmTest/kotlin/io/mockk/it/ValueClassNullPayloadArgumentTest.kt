package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Value-class arguments that wrap `null`, such as `Name(null)` for `value class Name(val value: String?)`.
 *
 * The compiler erases a non-nullable value-class parameter to its underlying type, so such an
 * argument reaches the mock as a plain `null`. Typed matchers of the value class have to see
 * `Name(null)` again, while a `null` passed for a nullable value-class parameter stays `null`.
 */
class ValueClassNullPayloadArgumentTest {
    @JvmInline
    value class Name(
        val value: String?,
    )

    @JvmInline
    value class Wrapper(
        val name: Name,
    )

    interface Greeter {
        fun greet(name: Name): Int

        fun greetWrapped(wrapper: Wrapper): Int

        fun greetOptional(name: Name?): Int
    }

    @Test
    fun slotCapturesTheValueClassWrappingNull() {
        val greeter = mockk<Greeter>()
        val name = slot<Name>()
        every { greeter.greet(capture(name)) } returns 1

        greeter.greet(Name(null))

        assertEquals(Name(null), name.captured)
    }

    @Test
    fun listCapturesTheValueClassWrappingNull() {
        val greeter = mockk<Greeter>()
        val names = mutableListOf<Name>()
        every { greeter.greet(capture(names)) } returns 1

        greeter.greet(Name(null))
        greeter.greet(Name("Ann"))

        assertEquals(listOf(Name(null), Name("Ann")), names)
    }

    @Test
    fun matchGetsTheValueClassWrappingNull() {
        val greeter = mockk<Greeter>()
        every { greeter.greet(match { it.value == null }) } returns 1
        every { greeter.greet(match { it.value != null }) } returns 2

        assertEquals(1, greeter.greet(Name(null)))
        assertEquals(2, greeter.greet(Name("Ann")))
    }

    @Test
    fun withArgGetsTheValueClassWrappingNull() {
        val greeter = mockk<Greeter>(relaxed = true)

        greeter.greet(Name(null))

        verify { greeter.greet(withArg { assertEquals(Name(null), it) }) }
    }

    @Test
    fun ofTypeMatchesTheValueClassWrappingNull() {
        val greeter = mockk<Greeter>()
        every { greeter.greet(ofType<Name>()) } returns 1

        assertEquals(1, greeter.greet(Name(null)))
    }

    @Test
    fun slotCapturesANestedValueClassWrappingNull() {
        val greeter = mockk<Greeter>()
        val wrapper = slot<Wrapper>()
        every { greeter.greetWrapped(capture(wrapper)) } returns 1

        greeter.greetWrapped(Wrapper(Name(null)))

        assertEquals(Wrapper(Name(null)), wrapper.captured)
    }

    @Test
    fun nullForANullableValueClassParameterStaysNull() {
        val greeter = mockk<Greeter>()
        val name = slot<Name>()
        every { greeter.greetOptional(capture(name)) } returns 1
        every { greeter.greetOptional(null) } returns 2

        assertEquals(2, greeter.greetOptional(null))
        assertFalse(name.isCaptured)

        assertEquals(1, greeter.greetOptional(Name(null)))
        assertEquals(Name(null), name.captured)
    }

    @Test
    fun eqMatchesTheValueClassWrappingNull() {
        val greeter = mockk<Greeter>()
        every { greeter.greet(eq(Name(null))) } returns 1
        every { greeter.greet(eq(Name("Ann"))) } returns 2

        assertEquals(1, greeter.greet(Name(null)))
        assertEquals(2, greeter.greet(Name("Ann")))
    }

    @Test
    fun neqDoesNotMatchTheValueClassWrappingNull() {
        val greeter = mockk<Greeter>(relaxed = true)
        every { greeter.greet(neq(Name(null))) } returns 1

        assertEquals(0, greeter.greet(Name(null)))
        assertEquals(1, greeter.greet(Name("Ann")))
    }

    @Test
    fun eqOfTheValueClassWrappingNullDoesNotMatchNullForANullableParameter() {
        val greeter = mockk<Greeter>(relaxed = true)
        every { greeter.greetOptional(eq(Name(null))) } returns 1

        assertEquals(0, greeter.greetOptional(null))
        assertEquals(1, greeter.greetOptional(Name(null)))
    }
}
