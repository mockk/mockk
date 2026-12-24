package io.mockk.it

import io.mockk.Called
import io.mockk.MockKException
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyAll
import io.mockk.coVerifyAny
import io.mockk.coVerifyOrder
import io.mockk.coVerifySequence
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyAll
import io.mockk.verifyAny
import io.mockk.verifyOrder
import io.mockk.verifySequence
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WasNotCalledTest {
    val mock = mockk<MockCls>()

    @Test
    fun wasNotCalledOnMockedObject() {
        verify { mock wasNot Called }
    }

    @Test
    fun wasNotCalledShouldThrowAssertionErrorIfMockHasBeenCalled() {
        assertFailsWith<AssertionError>("was not can should throw AssertionError if mock has been called") {
            every { mock.flowOp(1, 2) } returns flowOf(1, 2)

            mock.flowOp(1, 2)
            verify { mock wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnPlainValueStillThrows() {
        assertFailsWith<MockKException>("was not can should throw MockKException on non mock object") {
            verify { "a plain value" wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnMethodCallResult() {
        verify { mock.flowOp(1, 2) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.flowOp(1, 2) } returns flowOf(1, 2)

        mock.flowOp(1, 2)

        assertFailsWith<AssertionError> {
            verify { mock.flowOp(1, 2) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithAnyMatcher() {
        verify { mock.flowOp(any(), any()) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithAnyMatcherShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.flowOp(any(), any()) } returns flowOf(1, 2)

        mock.flowOp(1, 2)

        assertFailsWith<AssertionError> {
            verify { mock.flowOp(any(), any()) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnStringReturningMethodCallResult() {
        verify { mock.stringOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnStringReturningMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.stringOp(1) } returns "stubbed"

        mock.stringOp(1)

        assertFailsWith<AssertionError> {
            verify { mock.stringOp(1) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnUnitReturningMethodCallResult() {
        verify { mock.unitOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnUnitReturningMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.unitOp(1) } just Runs

        mock.unitOp(1)

        assertFailsWith<AssertionError> {
            verify { mock.unitOp(1) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResult() {
        coVerify { mock.suspendOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        runBlocking {
            coEvery { mock.suspendOp(1) } returns "stubbed"

            mock.suspendOp(1)

            assertFailsWith<AssertionError> {
                coVerify { mock.suspendOp(1) wasNot Called }
            }
        }
    }

    @Test
    fun wasNotCalledOnPrimitiveMethodCallResult() {
        verify { mock.booleanOp(1) wasNot Called }
        verify { mock.byteOp(1) wasNot Called }
        verify { mock.shortOp(1) wasNot Called }
        verify { mock.charOp(1) wasNot Called }
        verify { mock.intOp(1) wasNot Called }
        verify { mock.longOp(1) wasNot Called }
        verify { mock.floatOp(1) wasNot Called }
        verify { mock.doubleOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnPrimitiveMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.floatOp(1) } returns 2.5f
        every { mock.intOp(1) } returns 2

        mock.floatOp(1)
        mock.intOp(1)

        assertFailsWith<AssertionError> {
            verify { mock.floatOp(1) wasNot Called }
        }
        assertFailsWith<AssertionError> {
            verify { mock.intOp(1) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnNonSuspendPrimitiveMethodCallResultInCoroutineBlock() {
        coVerify { mock.booleanOp(1) wasNot Called }
        coVerify { mock.byteOp(1) wasNot Called }
        coVerify { mock.shortOp(1) wasNot Called }
        coVerify { mock.charOp(1) wasNot Called }
        coVerify { mock.intOp(1) wasNot Called }
        coVerify { mock.longOp(1) wasNot Called }
        coVerify { mock.floatOp(1) wasNot Called }
        coVerify { mock.doubleOp(1) wasNot Called }
        coVerifyAll { mock.intOp(1) wasNot Called }
        coVerifySequence { mock.intOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnNonSuspendPrimitiveMethodCallResultInCoroutineBlockShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.intOp(1) } returns 2

        mock.intOp(1)

        assertFailsWith<AssertionError> {
            coVerify { mock.intOp(1) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnNonSuspendPrimitiveMethodCallResultInCoroutineBlockKeepsOtherVerifications() {
        every { mock.stringOp(1) } returns "stubbed"

        mock.stringOp(1)

        coVerify {
            mock.stringOp(1)
            mock.intOp(1) wasNot Called
        }

        confirmVerified(mock)
    }

    @Test
    fun wasNotCalledOnValueClassMethodCallResult() {
        verify { mock.valueClassOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnValueClassMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.valueClassOp(1) } returns VcInt(5)

        mock.valueClassOp(1)

        assertFailsWith<AssertionError> {
            verify { mock.valueClassOp(1) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnNullableValueClassMethodCallResult() {
        verify { mock.nullableValueClassOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnNullableValueClassMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.nullableValueClassOp(1) } returns VcNullable(null)

        mock.nullableValueClassOp(1)

        assertFailsWith<AssertionError> {
            verify { mock.nullableValueClassOp(1) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnStringValueClassMethodCallResult() {
        verify { mock.stringValueClassOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnStringValueClassMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.stringValueClassOp(1) } returns VcNullable("stubbed")

        mock.stringValueClassOp(1)

        assertFailsWith<AssertionError> {
            verify { mock.stringValueClassOp(1) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnValueClassMethodCallResultInOrderVerification() {
        verifyOrder { mock.valueClassOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnValueClassMethodCallResultInAnyVerification() {
        verifyAny { mock.valueClassOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnValueClassMethodCallResultInSequenceVerification() {
        verifySequence { mock.valueClassOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnNonSuspendValueClassMethodCallResultInCoroutineBlock() {
        coVerify { mock.valueClassOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnNonSuspendValueClassMethodCallResultInCoroutineBlockShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.valueClassOp(1) } returns VcInt(5)

        mock.valueClassOp(1)

        assertFailsWith<AssertionError> {
            coVerify { mock.valueClassOp(1) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnSuspendValueClassMethodCallResult() {
        coVerify { mock.suspendValueClassOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuspendValueClassMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() =
        runBlocking {
            coEvery { mock.suspendValueClassOp(1) } returns VcInt(5)

            mock.suspendValueClassOp(1)

            assertFailsWith<AssertionError> {
                coVerify { mock.suspendValueClassOp(1) wasNot Called }
            }
        }

    @Test
    fun wasNotCalledOnValueClassMethodCallResultKeepsOtherVerifications() {
        every { mock.stringValueClassOp(1) } returns VcNullable("stubbed")
        every { mock.valueClassOp(1) } returns VcInt(2)

        mock.stringValueClassOp(1)

        verify {
            mock.valueClassOp(1) wasNot Called
        }

        verify(exactly = 1) { mock.stringValueClassOp(any()) }
        confirmVerified(mock)
    }

    @Test
    fun wasNotCalledOnPlainValueClassValueStillThrows() {
        every { mock.valueClassOp(1) } returns VcInt(2)

        mock.valueClassOp(1)

        assertFailsWith<MockKException>("was not can should throw MockKException on non mock object") {
            verify {
                mock.valueClassOp(1)
                VcInt(7) wasNot Called
            }
        }
    }

    @Test
    fun wasNotCalledOnPlainPrimitiveValueStillThrows() {
        every { mock.intOp(1) } returns 2

        mock.intOp(1)

        assertFailsWith<MockKException>("was not can should throw MockKException on non mock object") {
            verify {
                mock.intOp(1)
                7 wasNot Called
            }
        }
    }

    @Test
    fun wasNotCalledOnMethodCallResultDoesNotDisableOtherVerifications() {
        every { mock.stringOp(1) } returns "stubbed"
        every { mock.flowOp(1, 2) } returns flowOf(1, 2)

        mock.stringOp(1)
        mock.flowOp(1, 2)

        assertFailsWith<AssertionError> {
            verify {
                mock.stringOp(1)
                mock.flowOp(1, 2) wasNot Called
            }
        }

        verify(exactly = 1) { mock.stringOp(1) }
        verify(exactly = 1) { mock.flowOp(any(), any()) }
    }

    @Test
    fun failedWasNotCalledDoesNotCaptureArguments() {
        every { mock.stringOp(1) } returns "stubbed"
        mock.stringOp(1)
        val captured = mutableListOf<Int>()

        assertFailsWith<AssertionError> {
            verify {
                mock.stringOp(capture(captured))
                mock.stringOp(1) wasNot Called
            }
        }
        assertTrue(captured.isEmpty())

        verify {
            mock.stringOp(capture(captured))
            mock.stringOp(2) wasNot Called
        }
        assertEquals(listOf(1), captured)
        confirmVerified(mock)
    }

    @Test
    fun failedWasNotCalledDoesNotMarkOtherCallsVerified() {
        val other = mockk<MockCls>(relaxed = true)
        every { mock.stringOp(1) } returns "stubbed"
        mock.stringOp(1)
        other.unitOp(2)

        assertFailsWith<AssertionError> {
            verify {
                mock.stringOp(1)
                other wasNot Called
            }
        }

        assertFailsWith<AssertionError> { confirmVerified(mock) }
    }

    @Test
    fun wasNotCalledOnMockedObjectTogetherWithMethodCallResult() {
        verify {
            mock.flowOp(1, 2) wasNot Called
            mock wasNot Called
        }
    }

    @Test
    fun wasNotCalledOnMethodCallResultInSequenceVerification() {
        verifySequence {
            mock.flowOp(1, 2) wasNot Called
        }
    }

    @Test
    fun wasNotCalledOnMethodCallResultInOrderVerification() {
        verifyOrder { mock.stringOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithArgumentCallResult() {
        verify { mock.stringOp(mock.intOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithArgumentCallResultInAllVerification() {
        verifyAll { mock.stringOp(mock.intOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithArgumentCallResultInSequenceVerification() {
        verifySequence { mock.stringOp(mock.intOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithArgumentCallResultInOrderVerification() {
        verifyOrder { mock.stringOp(mock.intOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithArgumentCallResultInAnyVerification() {
        verifyAny { mock.stringOp(mock.intOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithNestedArgumentCallResults() {
        verify { mock.stringOp(mock.intOp(mock.intOp(1))) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResultWithIntArgumentCallResult() {
        coVerify { mock.suspendOp(mock.intSuspendOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResultWithDoubleArgumentCallResult() {
        coVerify { mock.stringSuspendOp(mock.doubleSuspendOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResultWithFloatArgumentCallResult() {
        coVerify { mock.stringSuspendOpF(mock.floatSuspendOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResultWithDoubleArgumentCallResultInAllVerificationModes() {
        coVerifyAll { mock.stringSuspendOp(mock.doubleSuspendOp(1)) wasNot Called }
        coVerifyAny { mock.stringSuspendOp(mock.doubleSuspendOp(1)) wasNot Called }
        coVerifyOrder { mock.stringSuspendOp(mock.doubleSuspendOp(1)) wasNot Called }
        coVerifySequence { mock.stringSuspendOp(mock.doubleSuspendOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResultWithNestedDoubleArgumentCallResults() {
        coVerify { mock.stringSuspendOp(mock.doubleSuspendOp(mock.intSuspendOp(1))) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResultWithDoubleArgumentCallResultStillThrowsAssertionErrorIfMatchingCallHasBeenCalled() {
        coEvery { mock.stringSuspendOp(0.0) } returns "stubbed"

        runBlocking {
            mock.stringSuspendOp(0.0)

            val error =
                assertFailsWith<AssertionError> {
                    coVerify { mock.stringSuspendOp(mock.doubleSuspendOp(1)) wasNot Called }
                }
            assertTrue(error.message!!.contains("should not be called"), error.message)
        }
    }

    @Test
    fun verifyWithoutWasNotStillRequiresSuspendDoubleArgumentCalls() {
        assertFailsWith<AssertionError> {
            coVerify { mock.stringSuspendOp(mock.doubleSuspendOp(1)) }
        }
    }

    @Test
    fun wasNotCalledOnMethodCallResultConsumingStatementResult() {
        verify {
            val x = mock.intOp(1)
            mock.stringOp(x) wasNot Called
        }
    }

    @Test
    fun wasNotCalledOnChildMockCallResultWithArgumentCallResult() {
        verify { mock.flowOp(mock.intOp(1)) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithArgumentCallResultStillThrowsAssertionErrorIfMatchingCallHasBeenCalled() {
        every { mock.stringOp(0) } returns "stubbed"

        mock.stringOp(0)

        assertFailsWith<AssertionError> {
            verify { mock.stringOp(mock.intOp(1)) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnMethodCallResultWithArgumentCalledStandalonePasses() {
        every { mock.intOp(1) } returns 2

        mock.intOp(1)

        verify { mock.stringOp(mock.intOp(1)) wasNot Called }
    }

    @Test
    fun verifyWithoutWasNotStillRequiresArgumentCalls() {
        assertFailsWith<AssertionError> {
            verify { mock.stringOp(mock.intOp(1)) }
        }
    }

    @Test
    fun verifyWithoutWasNotStillRequiresLaterStandaloneCallsOfTheSameResultType() {
        assertFailsWith<AssertionError> {
            verify {
                mock.stringOp(mock.intOp(1)) wasNot Called
                mock.intOp(5)
            }
        }
    }

    @Test
    fun plainLiteralArgumentOfTheSameTypeDoesNotRemovePrecedingRegularCall() {
        assertFailsWith<AssertionError> {
            verify {
                mock.doubleOp(5)
                mock.stringOpDouble(0.0) wasNot Called
            }
        }
    }

    @Test
    fun wasNotCalledOnMockedObjectInOrderVerification() {
        verifyOrder { mock wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResultInOrderVerification() {
        coVerifyOrder { mock.suspendOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultInOrderVerificationShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.stringOp(1) } returns "stubbed"

        mock.stringOp(1)

        val error =
            assertFailsWith<AssertionError> {
                verifyOrder { mock.stringOp(1) wasNot Called }
            }
        assertTrue(error.message!!.contains("should not be called"), error.message)
    }

    @Test
    fun wasNotCalledOnMockedObjectInOrderVerificationShouldThrowAssertionErrorIfMockHasBeenCalled() {
        every { mock.stringOp(1) } returns "stubbed"

        mock.stringOp(1)

        val error =
            assertFailsWith<AssertionError> {
                verifyOrder { mock wasNot Called }
            }
        assertTrue(error.message!!.contains("should not be called"), error.message)
    }

    @Test
    fun wasNotCalledOnMethodCallResultInOrderVerificationKeepsOrderOfOtherCalls() {
        every { mock.stringOp(1) } returns "stubbed"
        every { mock.stringOp(2) } returns "stubbed"

        mock.stringOp(2)
        mock.stringOp(1)

        val error =
            assertFailsWith<AssertionError> {
                verifyOrder {
                    mock.stringOp(1)
                    mock.stringOp(3) wasNot Called
                    mock.stringOp(2)
                }
            }
        assertTrue(error.message!!.contains("calls are not in verification order"), error.message)
    }

    @Test
    fun wasNotCalledOnMethodCallResultInAnyVerification() {
        verifyAny { mock.stringOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMockedObjectInAnyVerification() {
        verifyAny { mock wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultInAnyVerificationWithTwoChecks() {
        verifyAny {
            mock.stringOp(1) wasNot Called
            mock.stringOp(2) wasNot Called
        }
    }

    @Test
    fun wasNotCalledOnSuspendMethodCallResultInAnyVerification() =
        runBlocking {
            coVerifyAny { mock.suspendOp(1) wasNot Called }
        }

    @Test
    fun wasNotCalledOnMethodCallResultInAnyVerificationShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.stringOp(1) } returns "stubbed"

        mock.stringOp(1)

        val error =
            assertFailsWith<AssertionError> {
                verifyAny { mock.stringOp(1) wasNot Called }
            }
        assertTrue(error.message!!.contains("should not be called"), error.message)
    }

    @Test
    fun wasNotCalledOnMethodCallResultInAllVerification() {
        verifyAll { mock.stringOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultInAnyVerificationKeepsInverseSemantics() {
        verifyAny(inverse = true) { mock.stringOp(1) wasNot Called }
    }

    @Test
    fun wasNotCalledOnMethodCallResultInInverseAnyVerificationShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        every { mock.stringOp(1) } returns "stubbed"

        mock.stringOp(1)

        val error =
            assertFailsWith<AssertionError> {
                verifyAny(inverse = true) { mock.stringOp(1) wasNot Called }
            }
        assertTrue(error.message!!.contains("should not be called"), error.message)
    }

    @Test
    fun wasNotCalledOnSuperclassMethodCallResult() {
        val child = mockk<DerivedCls>()

        every { child.superOp(5) } returns "stubbed"

        verify { child.superOp(5) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuperclassMethodCallResultWithoutStub() {
        val child = mockk<DerivedCls>()

        verify { child.superOp(5) wasNot Called }
    }

    @Test
    fun wasNotCalledOnSuperclassMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        val child = mockk<DerivedCls>()

        every { child.superOp(5) } returns "stubbed"
        child.superOp(5)

        assertFailsWith<AssertionError> {
            verify { child.superOp(5) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnOwnMethodCallResultOfSubclass() {
        val child = mockk<DerivedCls>()

        every { child.ownOp(5) } returns "stubbed"

        verify { child.ownOp(5) wasNot Called }
    }

    @Test
    fun wasNotCalledOnOwnMethodCallResultOfSubclassShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        val child = mockk<DerivedCls>()

        every { child.ownOp(5) } returns "stubbed"
        child.ownOp(5)

        assertFailsWith<AssertionError> {
            verify { child.ownOp(5) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnInterfaceMethodCallResult() {
        val repo = mockk<Repository>()

        every { repo.countBy(any()) } returns emptyMap()

        verify { repo.countBy(any()) wasNot Called }
    }

    @Test
    fun wasNotCalledOnInterfaceMethodCallResultShouldThrowAssertionErrorIfMethodHasBeenCalled() {
        val repo = mockk<Repository>()

        every { repo.countBy(any()) } returns emptyMap()
        repo.countBy(setOf(1L))

        assertFailsWith<AssertionError> {
            verify { repo.countBy(any()) wasNot Called }
        }
    }

    @Test
    fun wasNotCalledOnChainedMethodCallResult() {
        val relaxed = mockk<DerivedCls>(relaxed = true)

        verify { relaxed.derivedOp().nestedOp() wasNot Called }
    }

    @Test
    fun wasNotCalledOnChainedMethodCallResultShouldThrowAssertionErrorIfCalled() {
        val relaxed = mockk<DerivedCls>(relaxed = true)

        relaxed.derivedOp().nestedOp()

        assertFailsWith<AssertionError> {
            verify { relaxed.derivedOp().nestedOp() wasNot Called }
        }
    }

    class MockCls {
        fun flowOp(
            a: Int = 1,
            b: Int = 2,
        ) = flowOf(a, b)

        fun stringOp(a: Int): String = "value:$a"

        fun stringOpDouble(a: Double): String = "value:$a"

        fun unitOp(a: Int) {
            // no-op
        }

        fun booleanOp(a: Int) = true

        fun byteOp(a: Int): Byte = 1

        fun shortOp(a: Int): Short = 1

        fun charOp(a: Int): Char = 'c'

        fun intOp(a: Int) = a + 1

        fun longOp(a: Int): Long = a + 1L

        fun floatOp(a: Int): Float = 1.5f

        fun doubleOp(a: Int): Double = 1.5

        suspend fun suspendOp(a: Int): String = "value:$a"

        suspend fun intSuspendOp(a: Int): Int = a + 1

        suspend fun doubleSuspendOp(a: Int): Double = 1.5

        suspend fun floatSuspendOp(a: Int): Float = 1.5f

        suspend fun stringSuspendOp(a: Double): String = "value:$a"

        suspend fun stringSuspendOpF(a: Float): String = "value:$a"

        suspend fun suspendValueClassOp(a: Int): VcInt = VcInt(a)

        fun valueClassOp(a: Int): VcInt = VcInt(a)

        fun nullableValueClassOp(a: Int): VcNullable = VcNullable(null)

        fun stringValueClassOp(a: Int): VcNullable = VcNullable("value:$a")
    }

    @JvmInline
    value class VcInt(
        val v: Int,
    )

    @JvmInline
    value class VcNullable(
        val s: String?,
    )

    open class BaseCls {
        open fun superOp(x: Int): String = "super:$x"
    }

    class DerivedCls : BaseCls() {
        fun ownOp(x: Int): String = "own:$x"

        fun derivedOp(): NestedCls = NestedCls()

        class NestedCls {
            fun nestedOp(): String = "nested"
        }
    }

    interface Repository {
        fun countBy(ids: Set<Long>): Map<Long, Long>
    }
}
