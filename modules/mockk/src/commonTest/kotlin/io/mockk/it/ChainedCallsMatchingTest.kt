package io.mockk.it

import io.mockk.InternalPlatformDsl
import io.mockk.coVerify
import io.mockk.confirmVerified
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

    @Test
    fun verifyExactlyOnePassesWithExtraReadsOfTheFirstChainLink() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)
        relaxed.chainOp(1, 2).chainOp(9, 9)

        verify(exactly = 1) { relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4) }
    }

    @Test
    fun verifyAtMostOnePassesWithExtraReadsOfTheFirstChainLink() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)
        relaxed.chainOp(1, 2).chainOp(9, 9)

        verify(atMost = 1) { relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4) }
    }

    @Test
    fun verifyExactlyOneGetterChainPassesWhenChildWasAccessedForOtherCalls() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)
        parent.child.op(2)

        verify(exactly = 1) { parent.child.op(1) }
    }

    @Test
    fun verifyExactlyOnePassesWhenAChainResultArgumentWasProducedExtraTimes() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consume(parent.child)
        parent.child.op(1)

        verify(exactly = 1) { parent.consume(parent.child) }
    }

    @Test
    fun coVerifyExactlyOnePassesWithExtraReadsOfTheFirstChainLink() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)
        relaxed.chainOp(1, 2).chainOp(9, 9)

        InternalPlatformDsl.runCoroutine {
            coVerify(exactly = 1) { relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4) }
        }
    }

    @Test
    fun verifyExactlyOneStillFailsWhenTheWholeChainHappensTwice() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)
        relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)

        assertFailsWith<AssertionError> {
            verify(exactly = 1) { relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4) }
        }
    }

    @Test
    fun verifyExactlyZeroStillFailsWhenOnlyTheLeadingReadHappened() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(9, 9)

        assertFailsWith<AssertionError> {
            verify(exactly = 0) { relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4) }
        }
    }

    @Test
    fun confirmVerifiedTreatsLeadingReadsAsVerified() {
        val relaxed = mockk<ChainedOpClass>(relaxed = true)
        relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4)

        verify(exactly = 1) { relaxed.chainOp(1, 2).chainOp(5, 6).otherOp(3, 4) }
        confirmVerified(relaxed)
    }

    @Test
    fun verifyMatchesChildMockInsideListArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumeList(listOf(parent.child))

        verify(exactly = 1) { parent.consumeList(listOf(parent.child)) }
    }

    @Test
    fun verifyMatchesChildMockInsideSetArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumeSet(setOf(parent.child))

        verify(exactly = 1) { parent.consumeSet(setOf(parent.child)) }
    }

    @Test
    fun verifyMatchesChildMockInsideMapArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumeMap(mapOf(parent.child to 1))

        verify(exactly = 1) { parent.consumeMap(mapOf(parent.child to 1)) }
    }

    @Test
    fun verifyMatchesChildMockInsideArrayArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumeArray(arrayOf(parent.child))

        verify(exactly = 1) { parent.consumeArray(arrayOf(parent.child)) }
    }

    @Test
    fun verifyMatchesChildMockInsideListArgumentWithExtraReads() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)
        parent.consumeList(listOf(parent.child))
        parent.child.op(2)

        verify(exactly = 1) { parent.consumeList(listOf(parent.child)) }
    }

    @Test
    fun verifyMatchesChildMockInsideNestedListArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumeListOfLists(listOf(listOf(parent.child)))

        verify(exactly = 1) { parent.consumeListOfLists(listOf(listOf(parent.child))) }
    }

    @Test
    fun stubMatchesChildMockInsideListArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        every { parent.consumeList(listOf(parent.child)) } returns 5

        assertEquals(5, parent.consumeList(listOf(parent.child)))
    }

    @Test
    fun verifyStillRejectsAnotherChildMockInsideListArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        val other = mockk<ParentOpClass>(relaxed = true)
        parent.consumeList(listOf(parent.child))

        assertFailsWith<AssertionError> {
            verify(exactly = 1) { parent.consumeList(listOf(other.child)) }
        }
    }

    @Test
    fun verifyListArgumentOfPlainValuesStillMatches() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumeInts(listOf(1, 2))

        verify(exactly = 1) { parent.consumeInts(listOf(1, 2)) }
    }

    @Test
    fun verifyEmptyListArgumentStillMatches() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumeList(emptyList())

        verify(exactly = 1) { parent.consumeList(emptyList()) }
    }

    @Test
    fun verifyMatchesChildMockInsidePairArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumePair(parent.child to 1)

        verify(exactly = 1) { parent.consumePair(parent.child to 1) }
    }

    @Test
    fun verifyMatchesChildMockInsideTripleArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumeTriple(Triple(parent.child, 1, "a"))

        verify(exactly = 1) { parent.consumeTriple(Triple(parent.child, 1, "a")) }
    }

    @Test
    fun verifyMatchesChildMockInsidePairArgumentWithExtraReads() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)
        parent.consumePair(parent.child to 1)
        parent.child.op(2)

        verify(exactly = 1) { parent.consumePair(parent.child to 1) }
    }

    @Test
    fun stubMatchesChildMockInsidePairArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        every { parent.consumePair(parent.child to 1) } returns 5

        assertEquals(5, parent.consumePair(parent.child to 1))
    }

    @Test
    fun verifyStillRejectsAnotherChildMockInsidePairArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        val other = mockk<ParentOpClass>(relaxed = true)
        parent.consumePair(parent.child to 1)

        assertFailsWith<AssertionError> {
            verify(exactly = 1) { parent.consumePair(other.child to 1) }
        }
    }

    @Test
    fun verifyPairArgumentOfPlainValuesStillMatches() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        val plain = ChildOpClass()
        parent.consumePair(plain to 1)

        verify(exactly = 1) { parent.consumePair(plain to 1) }
    }

    @Test
    fun verifyMatchesChildMocksInsideListArgumentWithExtraReads() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)
        parent.consumeList(listOf(parent.child, parent.child2))
        parent.child2.op(2)

        verify(exactly = 1) { parent.consumeList(listOf(parent.child, parent.child2)) }
    }

    @Test
    fun verifyMatchesSameChildMockTwiceInsideListArgument() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.consumeList(listOf(parent.child, parent.child))

        verify(exactly = 1) { parent.consumeList(listOf(parent.child, parent.child)) }
    }

    @Test
    fun verifyMatchesChildMocksInsidePairArgumentWithExtraReads() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)
        parent.consumeChildPair(parent.child to parent.child2)
        parent.child2.op(2)

        verify(exactly = 1) { parent.consumeChildPair(parent.child to parent.child2) }
    }

    @Test
    fun verifyMatchesChildMocksInsideMapArgumentWithExtraReads() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)
        parent.consumeMap(mapOf(parent.child to 1, parent.child2 to 2))
        parent.child2.op(2)

        verify(exactly = 1) { parent.consumeMap(mapOf(parent.child to 1, parent.child2 to 2)) }
    }

    @Test
    fun verifyMatchesChildMocksInsideArrayArgumentWithExtraReads() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)
        parent.consumeArray(arrayOf(parent.child, parent.child2))
        parent.child2.op(2)

        verify(exactly = 1) { parent.consumeArray(arrayOf(parent.child, parent.child2)) }
    }

    @Test
    fun verifyMatchesChildMockInsideListElementOfVarargArgumentWithExtraReads() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)
        parent.consumeAllLists(listOf(parent.child))
        parent.child.op(2)

        verify(exactly = 1) { parent.consumeAllLists(listOf(parent.child)) }
    }

    @Test
    fun coVerifyMatchesChildMocksInsideListArgumentWithExtraReads() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)
        parent.consumeList(listOf(parent.child, parent.child2))
        parent.child2.op(2)

        coVerify(exactly = 1) { parent.consumeList(listOf(parent.child, parent.child2)) }
    }

    @Test
    fun verifyExactlyZeroStillFailsWhenOnlyListElementReadsHappened() {
        val parent = mockk<ParentOpClass>(relaxed = true)
        parent.child.op(1)

        assertFailsWith<AssertionError> {
            verify(exactly = 0) { parent.consumeList(listOf(parent.child)) }
        }
    }

    @Test
    fun aPlainValueProducerInsideListArgumentStaysDemandedWithTheBlockBounds() {
        val relaxed = mockk<ParentOpClass>(relaxed = true)
        relaxed.consumeInts(listOf(relaxed.intOp(1)))
        relaxed.intOp(1)

        assertFailsWith<AssertionError> {
            verify(exactly = 1) { relaxed.consumeInts(listOf(relaxed.intOp(1))) }
        }
    }
}

class ChildOpClass {
    fun op(x: Int) = x
}

class ParentOpClass {
    val child = ChildOpClass()

    val child2 = ChildOpClass()

    fun consume(c: ChildOpClass) = 1

    fun consumeList(children: List<ChildOpClass>) = 1

    fun consumeListOfLists(children: List<List<ChildOpClass>>) = 1

    fun consumeSet(children: Set<ChildOpClass>) = 1

    fun consumeMap(children: Map<ChildOpClass, Int>) = 1

    fun consumeArray(children: Array<ChildOpClass>) = 1

    fun consumePair(pair: Pair<ChildOpClass, Int>) = 1

    fun consumeTriple(triple: Triple<ChildOpClass, Int, String>) = 1

    fun consumeChildPair(pair: Pair<ChildOpClass, ChildOpClass>) = 1

    fun consumeAllLists(vararg lists: List<ChildOpClass>) = 1

    fun consumeInts(xs: List<Int>) = 1

    fun intOp(x: Int) = x
}
