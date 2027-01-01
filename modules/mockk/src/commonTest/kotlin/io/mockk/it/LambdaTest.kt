package io.mockk.it

import io.mockk.every
import io.mockk.invoke
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlin.test.Test
import kotlin.test.assertEquals

class LambdaTest {
    private val mock = mockk<MockCls>()

    @Test
    fun simpleLambdaTest() {
        every {
            mock.lambdaOp(1, captureLambda())
        } answers { 1 - lambda<() -> Int>().invoke() }

        assertEquals(-4, mock.lambdaOp(1) { 5 })

        verify {
            mock.lambdaOp(1, any())
        }
    }

    @Test
    fun invokeCallsOnlyTheLambdaOfAMatchingCall() {
        val invoked = mutableListOf<String>()
        every { mock.callbackOp(any(), any()) } returns "other"
        every { mock.callbackOp(invoke("a"), 1) } returns "one"

        assertEquals("other", mock.callbackOp({ invoked += "two: $it" }, 2))
        assertEquals("one", mock.callbackOp({ invoked += "one: $it" }, 1))

        assertEquals(listOf("one: a"), invoked)
    }

    @Test
    fun invokeCallsTheLambdaOnceInVerify() {
        val invoked = mutableListOf<String>()
        every { mock.callbackOp(any(), any()) } returns "other"
        mock.callbackOp({ invoked += "one: $it" }, 1)
        mock.callbackOp({ invoked += "two: $it" }, 2)

        verify { mock.callbackOp(invoke("a"), 1) }
        verifyOrder {
            mock.callbackOp(invoke("b"), 1)
            mock.callbackOp(invoke("c"), 2)
        }

        assertEquals(listOf("one: a", "one: b", "two: c"), invoked)
    }

    class MockCls {
        fun callbackOp(
            callback: (String) -> Unit,
            a: Int,
        ) = "$callback $a"

        fun lambdaOp(
            a: Int,
            b: () -> Int,
        ) = a + b()
    }
}
