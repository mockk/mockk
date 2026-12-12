package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `ofType` on a parameter whose type is a value class.
 *
 * The compiler erases a non-nullable value-class parameter to its underlying type, so the
 * mock receives the unboxed value. `ofType` has to accept that value when the parameter has the
 * value-class type, and still reject a value of the underlying type that a parameter of another
 * type receives.
 */
class ValueClassOfTypeMatcherTest {
    @JvmInline
    value class Amount(
        val value: Int,
    )

    @JvmInline
    value class Name(
        val value: String,
    )

    @JvmInline
    value class Price(
        val amount: Amount,
    )

    interface Payment {
        fun charge(amount: Amount): Int

        fun greet(name: Name): Int

        fun price(price: Price): Int

        fun chargeNullable(amount: Amount?): Int

        fun accept(value: Any): Int
    }

    @Test
    fun ofTypeMatchesAValueClassArgument() {
        val payment = mockk<Payment>()
        every { payment.charge(ofType<Amount>()) } returns 1
        every { payment.greet(ofType<Name>()) } returns 2
        every { payment.price(ofType<Price>()) } returns 3

        assertEquals(1, payment.charge(Amount(42)))
        assertEquals(2, payment.greet(Name("abc")))
        assertEquals(3, payment.price(Price(Amount(42))))
    }

    @Test
    fun ofTypeMatchesANullableValueClassArgument() {
        val payment = mockk<Payment>()
        every { payment.chargeNullable(ofType<Amount>()) } returns 1

        assertEquals(1, payment.chargeNullable(Amount(42)))
    }

    @Test
    fun verifyMatchesAValueClassArgumentWithOfType() {
        val payment = mockk<Payment>(relaxed = true)

        payment.charge(Amount(42))

        verify { payment.charge(ofType<Amount>()) }
    }

    @Test
    fun ofTypeOfAValueClassDoesNotMatchTheUnderlyingValueOfAnotherParameterType() {
        val payment = mockk<Payment>()
        every { payment.accept(ofType<Int>()) } returns 1
        every { payment.accept(ofType<Amount>()) } returns 2

        assertEquals(1, payment.accept(42))
        assertEquals(2, payment.accept(Amount(42)))
    }

    @Test
    fun ofTypeOfAValueClassMatchesInsideOr() {
        val payment = mockk<Payment>()
        every { payment.charge(or(ofType<Amount>(), Amount(1))) } returns 1

        assertEquals(1, payment.charge(Amount(42)))
    }
}
