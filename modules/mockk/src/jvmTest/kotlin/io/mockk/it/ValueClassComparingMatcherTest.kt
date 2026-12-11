package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `more`, `less`, `cmpEq` and `range` on a parameter whose type is a comparable value class.
 *
 * The compiler erases a non-nullable value-class parameter to its underlying type, so the
 * mock receives the unboxed value, while the matcher compares against a value-class instance.
 * The argument has to be re-boxed before it is compared, as the capture matchers re-box it.
 */
class ValueClassComparingMatcherTest {
    @JvmInline
    value class Amount(
        val value: Int,
    ) : Comparable<Amount> {
        override fun compareTo(other: Amount) = value.compareTo(other.value)
    }

    @JvmInline
    value class Name(
        val value: String,
    ) : Comparable<Name> {
        override fun compareTo(other: Name) = value.compareTo(other.value)
    }

    interface Payment {
        fun charge(amount: Amount): Int

        fun greet(name: Name): Int
    }

    @Test
    fun moreAndLessCompareTheValueClassArgument() {
        val payment = mockk<Payment>()
        every { payment.charge(more(Amount(10))) } returns 1
        every { payment.charge(less(Amount(10))) } returns 2
        every { payment.charge(cmpEq(Amount(10))) } returns 3

        assertEquals(1, payment.charge(Amount(42)))
        assertEquals(2, payment.charge(Amount(7)))
        assertEquals(3, payment.charge(Amount(10)))
    }

    @Test
    fun inclusiveComparisonsCompareTheValueClassArgument() {
        val payment = mockk<Payment>()
        every { payment.charge(more(Amount(10), andEquals = true)) } returns 1
        every { payment.charge(less(Amount(5), andEquals = true)) } returns 2

        assertEquals(1, payment.charge(Amount(10)))
        assertEquals(2, payment.charge(Amount(5)))
    }

    @Test
    fun rangeComparesTheValueClassArgument() {
        val payment = mockk<Payment>()
        every { payment.charge(any()) } returns 0
        every { payment.charge(range(Amount(10), Amount(50))) } returns 1

        assertEquals(1, payment.charge(Amount(42)))
        assertEquals(0, payment.charge(Amount(51)))
    }

    @Test
    fun comparisonOfAReferenceBackedValueClassArgument() {
        val payment = mockk<Payment>()
        every { payment.greet(less(Name("M"))) } returns 1

        assertEquals(1, payment.greet(Name("Ann")))
    }

    @Test
    fun verifyComparesTheValueClassArgument() {
        val payment = mockk<Payment>(relaxed = true)

        payment.charge(Amount(42))

        verify { payment.charge(more(Amount(10))) }
        verify(exactly = 0) { payment.charge(less(Amount(10))) }
    }
}
