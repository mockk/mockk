package io.mockk.it

import io.mockk.InternalPlatformDsl
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyAny
import io.mockk.verifyOrder
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFailsWith

class VarargChainedCallsMatchingTest {
    class VarargParentClass {
        val child = ChildOpClass()
        val child2 = ChildOpClass()

        fun consumeChildren(vararg children: ChildOpClass) = 1

        fun consumeChild(c: ChildOpClass) = 1

        fun consumeInts(vararg xs: Int) = 1

        fun intOp(x: Int) = x

        fun stringOp(x: Int) = "$x"
    }

    val parent = mockk<VarargParentClass>()

    @BeforeTest
    fun setUp() {
        every { parent.child.op(1) } returns 1
        every { parent.child.op(2) } returns 2
    }

    /**
     * The vararg element is produced by a read of `parent.child` recorded as a call of its
     * own. That read is part of reaching the asserted call — the same leading call the
     * plain single-argument form already forgives — so extra reads from other flows on the
     * same child must not be demanded with the block's bounds.
     */
    @Test
    fun verifyExactlyOnePassesWithExtraReadsWhenAVarargElementIsAChildMock() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.child.op(1)
        relaxed.child.op(2)
        relaxed.consumeChildren(relaxed.child)

        verify(exactly = 1) { relaxed.consumeChildren(relaxed.child) }
    }

    @Test
    fun verifyAtMostOnePassesWithExtraReadsWhenAVarargElementIsAChildMock() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.child.op(1)
        relaxed.child.op(2)
        relaxed.consumeChildren(relaxed.child)

        verify(atMost = 1) { relaxed.consumeChildren(relaxed.child) }
    }

    @Test
    fun verifyExactlyOnePassesWhenBothVarargElementsAreChildMockReadsWithExtraReads() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.child.op(1)
        relaxed.child2.op(2)
        relaxed.consumeChildren(relaxed.child, relaxed.child2)

        verify(exactly = 1) { relaxed.consumeChildren(relaxed.child, relaxed.child2) }
    }

    @Test
    fun coVerifyExactlyOnePassesWithExtraReadsWhenAVarargElementIsAChildMock() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.child.op(1)
        relaxed.child.op(2)
        relaxed.consumeChildren(relaxed.child)

        InternalPlatformDsl.runCoroutine {
            coVerify(exactly = 1) { relaxed.consumeChildren(relaxed.child) }
        }
    }

    @Test
    fun verifyAnyExactlyOnePassesWithExtraReadsWhenAVarargElementIsAChildMock() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.child.op(1)
        relaxed.child.op(2)
        relaxed.consumeChildren(relaxed.child)

        verifyAny(exactly = 1) { relaxed.consumeChildren(relaxed.child) }
    }

    @Test
    fun verifyExactlyOnePassesWithExtraReadsAfterEveryStubbingOfTheSameChild() {
        every { parent.consumeChildren(*anyVararg<ChildOpClass>()) } answers { 1 }

        parent.child.op(1)
        parent.child.op(2)
        parent.consumeChildren(parent.child)

        verify(exactly = 1) { parent.consumeChildren(parent.child) }
    }

    @Test
    fun verifyExactlyOnePassesForAVarargChildElementWithoutExtraReads() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.consumeChildren(relaxed.child)

        verify(exactly = 1) { relaxed.consumeChildren(relaxed.child) }
    }

    @Test
    fun plainChildArgumentStillForgivesTheExtraReads() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.child.op(1)
        relaxed.child.op(2)
        relaxed.consumeChild(relaxed.child)

        verify(exactly = 1) { relaxed.consumeChild(relaxed.child) }
    }

    @Test
    fun aPlainValueProducerStaysDemandedWithTheBlockBounds() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.stringOp(relaxed.intOp(1))
        relaxed.intOp(1)

        assertFailsWith<AssertionError> {
            verify(exactly = 1) { relaxed.stringOp(relaxed.intOp(1)) }
        }
    }

    @Test
    fun verifyExactlyZeroStillFailsWhenOnlyVarargElementReadsHappened() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.child.op(1)

        assertFailsWith<AssertionError> {
            verify(exactly = 0) { relaxed.consumeChildren(relaxed.child) }
        }
    }

    @Test
    fun verifyExactlyOneStillFailsWhenTheWholeVarargCallHappensTwice() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.consumeChildren(relaxed.child)
        relaxed.consumeChildren(relaxed.child)

        assertFailsWith<AssertionError> {
            verify(exactly = 1) { relaxed.consumeChildren(relaxed.child) }
        }
    }

    @Test
    fun confirmVerifiedTreatsVarargElementReadsAsVerified() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.consumeChildren(relaxed.child)

        verify(exactly = 1) { relaxed.consumeChildren(relaxed.child) }
        confirmVerified(relaxed)
    }

    @Test
    fun verifyOrderPassesWithExtraReadsWhenAVarargElementIsAChildMock() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.child.op(1)
        relaxed.child.op(2)
        relaxed.consumeChildren(relaxed.child)

        verifyOrder {
            relaxed.consumeChildren(relaxed.child)
        }
    }

    @Test
    fun primitiveVarargArgumentsAreStillDemandedWithTheBlockBounds() {
        val relaxed = mockk<VarargParentClass>(relaxed = true)
        relaxed.consumeInts(1, 2)
        relaxed.consumeInts(1, 2)

        verify(exactly = 2) { relaxed.consumeInts(1, 2) }
        assertFailsWith<AssertionError> {
            verify(exactly = 1) { relaxed.consumeInts(1, 2) }
        }
    }
}
