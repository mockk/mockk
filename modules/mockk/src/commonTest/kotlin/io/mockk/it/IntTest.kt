package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * see issue #36
 */
class IntTest {
    abstract class Cls1<out R> {
        abstract fun op(): R
    }

    class Cls3<R>(
        val c: Cls1<R>,
    ) {
        var res: R? = null

        fun op2() {
            res = c.op()
        }
    }

    @Test
    fun intReturnTypeThrowsErrorFromGeneric() {
        val mock: Cls1<Int> = mockk()
        every { mock.op() } throws RuntimeException("error")

        val wrapper = Cls3(mock)
        assertFailsWith<RuntimeException> { wrapper.op2() }
        assertEquals(null, wrapper.res)
    }

    @Test
    fun intReturnTypeFromGeneric() {
        val mock: Cls1<Int> = mockk()
        every { mock.op() } returns 22

        val wrapper = Cls3(mock)
        wrapper.op2()
        assertEquals(22, wrapper.res)
    }

    @Test
    fun numberUnboxing() {
        val mock: Number = mockk()

        every { mock.toInt() } returns 3

        assertEquals(3, mock.toInt())
    }

    class Invoice {
        val total = BigDecimal.TEN

        fun send() = Unit
    }

    @Test
    fun verifiesConversionsOfANumberMock() {
        val number = mockk<BigDecimal>(relaxed = true)
        val invoice = mockk<Invoice>(relaxed = true)

        invoice.send()
        assertFailsWith<AssertionError> {
            verify {
                invoice.send()
                number.toInt()
            }
        }

        number.toInt()
        verifyOrder {
            invoice.send()
            number.toInt()
        }
        assertFailsWith<AssertionError> {
            verify(exactly = 0) {
                number.toInt()
                number.toLong()
            }
        }
    }

    @Test
    fun stubsAndVerifiesConversionsOfAReturnedNumber() {
        val invoice = mockk<Invoice>()
        every { invoice.total.toInt() } returns 5

        val total = invoice.total
        assertFailsWith<AssertionError> { verify { invoice.total.toInt() } }

        assertEquals(5, total.toInt())
        verify { invoice.total.toInt() }
    }

    @Test
    fun numberReturnTypeFromGeneric() {
        val mock: Cls1<BigDecimal> = mockk()
        every { mock.op().toInt() } returns 5

        assertEquals(5, mock.op().toInt())
    }
}
