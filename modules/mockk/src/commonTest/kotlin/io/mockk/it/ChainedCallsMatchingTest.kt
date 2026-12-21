package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyAll
import io.mockk.verifyOrder
import io.mockk.verifySequence
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@Suppress("UNUSED_PARAMETER")
class ChainedCallsMatchingTest {
    class ChainedOpClass {
        fun chainOp(
            a: Int,
            b: Int,
        ) = this

        fun otherOp(
            a: Int,
            b: Int,
        ) = a + b
    }

    val mock = mockk<ChainedOpClass>()

    @BeforeTest
    fun setUp() {
        every { mock.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4) } returns 1
        every { mock.chainOp(1, 2).chainOp(3, 7).otherOp(2, 5) } returns 2
        every { mock.chainOp(5, 6).chainOp(7, 8).otherOp(7, 8) } returns 3
        every { mock.chainOp(5, 6).chainOp(7, 8).otherOp(9, 6) } returns 4
        every { mock.chainOp(9, 10).chainOp(9, 10).otherOp(11, 12) } returns 5
    }

    @Test
    fun verifyRelaxedChainWithAnyMiddleArgument() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)

        verify { relaxed.chainOp(1, 2).chainOp(any(), 6).otherOp(3, 4) }
    }

    @Test
    fun verifyRelaxedChainWithExactMiddleArgument() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)

        verify { relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4) }
    }

    @Test
    fun rejectRelaxedChainWithWrongMiddleArgument() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)

        assertFailsWith<AssertionError> {
            verify { relaxed.chainOp(1, 2).chainOp(7, 6).otherOp(3, 4) }
        }
    }

    @Test
    fun rejectRelaxedChainWithoutFinalCall() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(5, 6)

        assertFailsWith<AssertionError> {
            verify { relaxed.chainOp(1, 2).chainOp(any(), 6).otherOp(3, 4) }
        }
    }

    @Test
    fun stubWithAnyArgumentAfterRelaxedCall() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        val original = relaxed.chainOp(1, 2)

        every { relaxed.chainOp(any(), 2).otherOp(3, 4) } returns 42

        assertEquals(42, relaxed.chainOp(1, 2).otherOp(3, 4))
        assertEquals(42, relaxed.chainOp(5, 2).otherOp(3, 4))
        assertEquals(0, original.otherOp(3, 4))
    }

    fun doCalls() {
        assertEquals(1, mock.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4))
        assertEquals(2, mock.chainOp(1, 2).chainOp(3, 7).otherOp(2, 5))
        assertEquals(3, mock.chainOp(5, 6).chainOp(7, 8).otherOp(7, 8))
        assertEquals(4, mock.chainOp(5, 6).chainOp(7, 8).otherOp(9, 6))
        assertEquals(5, mock.chainOp(9, 10).chainOp(9, 10).otherOp(11, 12))
    }

    @Test
    fun checkUnordered() {
        doCalls()

        verify {
            mock.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)
            mock.chainOp(9, 10).chainOp(9, 10).otherOp(11, 12)
            mock.chainOp(5, 6).chainOp(7, 8).otherOp(7, 8)
        }
    }

    @Test
    fun checkOrdered1() {
        doCalls()

        verifyOrder {
            mock.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)
            mock.chainOp(5, 6).chainOp(7, 8).otherOp(7, 8)
        }
    }

    @Test
    fun checkOrdered2() {
        doCalls()

        verifyOrder {
            mock.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)
            mock.chainOp(9, 10).chainOp(9, 10).otherOp(11, 12)
        }
    }

    @Test
    fun checkOrdered3() {
        doCalls()

        verifyOrder {
            mock.chainOp(5, 6).chainOp(7, 8).otherOp(7, 8)
            mock.chainOp(9, 10).chainOp(9, 10).otherOp(11, 12)
        }
    }

    @Test
    fun checkSequence() {
        doCalls()

        verifySequence {
            mock.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)
            mock.chainOp(1, 2).chainOp(3, 7).otherOp(2, 5)
            mock.chainOp(5, 6).chainOp(7, 8).otherOp(7, 8)
            mock.chainOp(5, 6).chainOp(7, 8).otherOp(9, 6)
            mock.chainOp(9, 10).chainOp(9, 10).otherOp(11, 12)
        }
    }

    @Test
    fun checkAll() {
        doCalls()

        verifyAll {
            mock.chainOp(9, 10).chainOp(9, 10).otherOp(11, 12)
            mock.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)
            mock.chainOp(5, 6).chainOp(7, 8).otherOp(9, 6)
            mock.chainOp(5, 6).chainOp(7, 8).otherOp(7, 8)
            mock.chainOp(1, 2).chainOp(3, 7).otherOp(2, 5)
        }
    }
}
