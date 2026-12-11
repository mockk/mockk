package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Value-class arguments handed to the lambda of `match`, `matchNullable`, `withArg` and
 * `withNullableArg`.
 *
 * The compiler erases a non-nullable value-class parameter to its underlying type, so the
 * mock receives the unboxed value. The lambda is typed with the value class, so the matcher
 * has to re-box the argument, as the capture matchers do, instead of passing the raw value.
 */
class ValueClassLambdaMatcherTest {
    @JvmInline
    value class Amount(
        val value: Int,
    )

    @JvmInline
    value class Name(
        val value: String,
    )

    interface Payment {
        fun charge(amount: Amount): Int

        fun greet(name: Name): Int
    }

    @Test
    fun matchGetsTheValueClassArgument() {
        val payment = mockk<Payment>()
        every { payment.charge(match { it.value == 42 }) } returns 1
        every { payment.charge(match { it.value != 42 }) } returns 2

        assertEquals(1, payment.charge(Amount(42)))
        assertEquals(2, payment.charge(Amount(7)))
    }

    @Test
    fun matchGetsAReferenceBackedValueClassArgument() {
        val payment = mockk<Payment>()
        every { payment.greet(match { it.value == "Ann" }) } returns 1

        assertEquals(1, payment.greet(Name("Ann")))
    }

    @Test
    fun matchNullableGetsTheValueClassArgument() {
        val payment = mockk<Payment>()
        every { payment.charge(matchNullable { it?.value == 42 }) } returns 1

        assertEquals(1, payment.charge(Amount(42)))
    }

    @Test
    fun withArgGetsTheValueClassArgument() {
        val payment = mockk<Payment>(relaxed = true)

        payment.charge(Amount(42))

        verify { payment.charge(withArg { assertEquals(Amount(42), it) }) }
    }

    @Test
    fun withNullableArgGetsTheValueClassArgument() {
        val payment = mockk<Payment>(relaxed = true)

        payment.charge(Amount(42))

        verify { payment.charge(withNullableArg { assertEquals(Amount(42), it) }) }
    }
}
