package io.mockk.it

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private val realError = IllegalStateException("real")
private val stubError = IllegalArgumentException("stub")

class NullableResultReturnTest {
    @JvmInline
    value class Name(
        val value: String,
    )

    @JvmInline
    value class Amount(
        val value: Int,
    )

    @JvmInline
    value class OptionalName(
        val value: String?,
    )

    open class ResultSource {
        open fun blockingNullableResult(): Result<String>? = Result.success("real")

        open fun blockingNullableFailure(): Result<String>? = Result.failure(realError)

        open fun blockingNullResult(): Result<String>? = null

        open fun blockingNullableResultOfNullable(): Result<String?>? = Result.success(null)

        open fun blockingNonNullResult(): Result<String> = Result.success("real")

        open fun blockingNonNullFailure(): Result<String> = Result.failure(realError)

        open suspend fun nullableResult(): Result<String>? = Result.success("real")

        open suspend fun nullableFailure(): Result<String>? = Result.failure(realError)

        open suspend fun nullResult(): Result<String>? = null

        open suspend fun nullableResultOfNullable(): Result<String?>? = Result.success(null)

        open suspend fun suspendingNullableResult(): Result<String>? {
            yield()
            return Result.success("real")
        }

        open suspend fun suspendingNullableFailure(): Result<String>? {
            yield()
            return Result.failure(realError)
        }

        open suspend fun suspendingNullResult(): Result<String>? {
            yield()
            return null
        }

        open suspend fun nonNullResult(): Result<String> = Result.success("real")

        open suspend fun nonNullFailure(): Result<String> = Result.failure(realError)

        open fun nullableName(): Name? = Name("real")

        open fun nullableAmount(): Amount? = Amount(1)

        open fun nullableOptionalName(): OptionalName? = OptionalName("real")

        open suspend fun suspendNullableName(): Name? = Name("real")

        open suspend fun suspendNullableAmount(): Amount? = Amount(1)

        open suspend fun suspendNullableOptionalName(): OptionalName? = OptionalName("real")
    }

    private fun Result<String>?.assertSuccess(expected: String) = assertEquals(expected, assertNotNull(this).getOrThrow())

    private fun Result<String>?.assertFailure(expected: Throwable) {
        val result = assertNotNull(this)
        assertTrue(result.isFailure)
        assertSame(expected, result.exceptionOrNull())
    }

    @Test
    fun spyBlockingNullableResultSuccess() {
        spyk(ResultSource()).blockingNullableResult().assertSuccess("real")
    }

    @Test
    fun spyBlockingNullableResultFailure() {
        spyk(ResultSource()).blockingNullableFailure().assertFailure(realError)
    }

    @Test
    fun spyBlockingNullableResultNull() {
        assertNull(spyk(ResultSource()).blockingNullResult())
    }

    @Test
    fun spyBlockingNullableResultOfNullValue() {
        val result = spyk(ResultSource()).blockingNullableResultOfNullable()
        assertNull(assertNotNull(result).getOrThrow())
    }

    @Test
    fun spySuspendNullableResultSuccess() {
        val spy = spyk(ResultSource())
        runBlocking { spy.nullableResult() }.assertSuccess("real")
    }

    @Test
    fun spySuspendNullableResultFailure() {
        val spy = spyk(ResultSource())
        runBlocking { spy.nullableFailure() }.assertFailure(realError)
    }

    @Test
    fun spySuspendNullableResultNull() {
        val spy = spyk(ResultSource())
        assertNull(runBlocking { spy.nullResult() })
    }

    @Test
    fun spySuspendNullableResultOfNullValue() {
        val spy = spyk(ResultSource())
        val result = runBlocking { spy.nullableResultOfNullable() }
        assertNull(assertNotNull(result).getOrThrow())
    }

    @Test
    fun spySuspendingNullableResultSuccess() {
        val spy = spyk(ResultSource())
        runBlocking { spy.suspendingNullableResult() }.assertSuccess("real")
    }

    @Test
    fun spySuspendingNullableResultFailure() {
        val spy = spyk(ResultSource())
        runBlocking { spy.suspendingNullableFailure() }.assertFailure(realError)
    }

    @Test
    fun spySuspendingNullableResultNull() {
        val spy = spyk(ResultSource())
        assertNull(runBlocking { spy.suspendingNullResult() })
    }

    @Test
    fun spyBlockingNonNullResultSuccess() {
        assertEquals("real", spyk(ResultSource()).blockingNonNullResult().getOrThrow())
    }

    @Test
    fun spyBlockingNonNullResultFailure() {
        assertSame(realError, spyk(ResultSource()).blockingNonNullFailure().exceptionOrNull())
    }

    @Test
    fun spySuspendNonNullResultSuccess() {
        val spy = spyk(ResultSource())
        assertEquals("real", runBlocking { spy.nonNullResult() }.getOrThrow())
    }

    @Test
    fun spySuspendNonNullResultFailure() {
        val spy = spyk(ResultSource())
        assertSame(realError, runBlocking { spy.nonNullFailure() }.exceptionOrNull())
    }

    @Test
    fun spyCallOriginalBlockingNullableResultSuccess() {
        val spy = spyk(ResultSource())
        every { spy.blockingNullableResult() } answers { callOriginal() }
        spy.blockingNullableResult().assertSuccess("real")
    }

    @Test
    fun spyCallOriginalBlockingNullableResultFailure() {
        val spy = spyk(ResultSource())
        every { spy.blockingNullableFailure() } answers { callOriginal() }
        spy.blockingNullableFailure().assertFailure(realError)
    }

    @Test
    fun spyCallOriginalBlockingNullableResultNull() {
        val spy = spyk(ResultSource())
        every { spy.blockingNullResult() } answers { callOriginal() }
        assertNull(spy.blockingNullResult())
    }

    @Test
    fun spyCoCallOriginalSuspendNullableResultSuccess() {
        val spy = spyk(ResultSource())
        coEvery { spy.suspendingNullableResult() } coAnswers { coCallOriginal() }
        runBlocking { spy.suspendingNullableResult() }.assertSuccess("real")
    }

    @Test
    fun spyCoCallOriginalSuspendNullableResultFailure() {
        val spy = spyk(ResultSource())
        coEvery { spy.suspendingNullableFailure() } coAnswers { coCallOriginal() }
        runBlocking { spy.suspendingNullableFailure() }.assertFailure(realError)
    }

    @Test
    fun spyCoCallOriginalSuspendNullableResultNull() {
        val spy = spyk(ResultSource())
        coEvery { spy.suspendingNullResult() } coAnswers { coCallOriginal() }
        assertNull(runBlocking { spy.suspendingNullResult() })
    }

    @Test
    fun spyStubbedNullableResultLeavesOtherFunctionsReal() {
        val spy = spyk(ResultSource())
        every { spy.blockingNullableResult() } returns Result.failure(stubError)
        spy.blockingNullableResult().assertFailure(stubError)
        spy.blockingNullableFailure().assertFailure(realError)
        runBlocking { spy.nullableResult() }.assertSuccess("real")
    }

    @Test
    fun mockBlockingNullableResultSuccess() {
        val mock = mockk<ResultSource>()
        every { mock.blockingNullableResult() } returns Result.success("stub")
        mock.blockingNullableResult().assertSuccess("stub")
    }

    @Test
    fun mockBlockingNullableResultFailure() {
        val mock = mockk<ResultSource>()
        every { mock.blockingNullableResult() } returns Result.failure(stubError)
        mock.blockingNullableResult().assertFailure(stubError)
    }

    @Test
    fun mockBlockingNullableResultNull() {
        val mock = mockk<ResultSource>()
        every { mock.blockingNullableResult() } returns null
        assertNull(mock.blockingNullableResult())
    }

    @Test
    fun mockBlockingNullableResultOfNullValue() {
        val mock = mockk<ResultSource>()
        every { mock.blockingNullableResultOfNullable() } returns Result.success(null)
        assertNull(assertNotNull(mock.blockingNullableResultOfNullable()).getOrThrow())
    }

    @Test
    fun mockBlockingNullableResultAnswers() {
        val mock = mockk<ResultSource>()
        every { mock.blockingNullableResult() } answers { Result.failure(stubError) }
        mock.blockingNullableResult().assertFailure(stubError)
    }

    @Test
    fun mockBlockingNullableResultSequence() {
        val mock = mockk<ResultSource>()
        every { mock.blockingNullableResult() } returnsMany
            listOf(Result.success("first"), Result.failure(stubError), null)
        mock.blockingNullableResult().assertSuccess("first")
        mock.blockingNullableResult().assertFailure(stubError)
        assertNull(mock.blockingNullableResult())
    }

    @Test
    fun mockSuspendNullableResultSuccess() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nullableResult() } returns Result.success("stub")
        runBlocking { mock.nullableResult() }.assertSuccess("stub")
    }

    @Test
    fun mockSuspendNullableResultFailure() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nullableResult() } returns Result.failure(stubError)
        runBlocking { mock.nullableResult() }.assertFailure(stubError)
    }

    @Test
    fun mockSuspendNullableResultNull() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nullableResult() } returns null
        assertNull(runBlocking { mock.nullableResult() })
    }

    @Test
    fun mockSuspendNullableResultOfNullValue() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nullableResultOfNullable() } returns Result.success(null)
        assertNull(assertNotNull(runBlocking { mock.nullableResultOfNullable() }).getOrThrow())
    }

    @Test
    fun mockSuspendNullableResultSuspendingAnswerSuccess() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nullableResult() } coAnswers {
            yield()
            Result.success("stub")
        }
        runBlocking { mock.nullableResult() }.assertSuccess("stub")
    }

    @Test
    fun mockSuspendNullableResultSuspendingAnswerFailure() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nullableResult() } coAnswers {
            yield()
            Result.failure(stubError)
        }
        runBlocking { mock.nullableResult() }.assertFailure(stubError)
    }

    @Test
    fun mockSuspendNullableResultSuspendingAnswerNull() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nullableResult() } coAnswers {
            yield()
            null
        }
        assertNull(runBlocking { mock.nullableResult() })
    }

    @Test
    fun mockSuspendNullableResultSequence() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nullableResult() } returnsMany
            listOf(Result.success("first"), Result.failure(stubError), null)
        runBlocking { mock.nullableResult() }.assertSuccess("first")
        runBlocking { mock.nullableResult() }.assertFailure(stubError)
        assertNull(runBlocking { mock.nullableResult() })
    }

    @Test
    fun mockBlockingNonNullResultSuccess() {
        val mock = mockk<ResultSource>()
        every { mock.blockingNonNullResult() } returns Result.success("stub")
        assertEquals("stub", mock.blockingNonNullResult().getOrThrow())
    }

    @Test
    fun mockBlockingNonNullResultFailure() {
        val mock = mockk<ResultSource>()
        every { mock.blockingNonNullResult() } returns Result.failure(stubError)
        assertSame(stubError, mock.blockingNonNullResult().exceptionOrNull())
    }

    @Test
    fun mockSuspendNonNullResultSuccess() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nonNullResult() } returns Result.success("stub")
        assertEquals("stub", runBlocking { mock.nonNullResult() }.getOrThrow())
    }

    @Test
    fun mockSuspendNonNullResultFailure() {
        val mock = mockk<ResultSource>()
        coEvery { mock.nonNullResult() } returns Result.failure(stubError)
        assertSame(stubError, runBlocking { mock.nonNullResult() }.exceptionOrNull())
    }

    @Test
    fun relaxedMockBlockingNullableResultReturnsNull() {
        val mock = mockk<ResultSource>(relaxed = true)
        assertNull(mock.blockingNullableResult())
    }

    @Test
    fun relaxedMockSuspendNullableResultReturnsNull() {
        val mock = mockk<ResultSource>(relaxed = true)
        assertNull(runBlocking { mock.nullableResult() })
    }

    @Test
    fun relaxedMockStubbedNullableResultOverridesDefault() {
        val mock = mockk<ResultSource>(relaxed = true)
        every { mock.blockingNullableResult() } returns Result.failure(stubError)
        mock.blockingNullableResult().assertFailure(stubError)
        assertNull(mock.blockingNullableFailure())
    }

    @Test
    fun verifyNullableResultCalls() {
        val mock = mockk<ResultSource>()
        every { mock.blockingNullableResult() } returns Result.success("stub")
        coEvery { mock.nullableResult() } returns Result.failure(stubError)

        mock.blockingNullableResult()
        runBlocking { mock.nullableResult() }

        verify(exactly = 1) { mock.blockingNullableResult() }
        coVerify(exactly = 1) { mock.nullableResult() }
    }

    @Test
    fun mockNullableValueClassOfNonNullType() {
        val mock = mockk<ResultSource>()
        every { mock.nullableName() } returns Name("stub")
        coEvery { mock.suspendNullableName() } returns Name("stub")
        assertEquals(Name("stub"), mock.nullableName())
        assertEquals(Name("stub"), runBlocking { mock.suspendNullableName() })
    }

    @Test
    fun mockNullableValueClassOfNonNullTypeNull() {
        val mock = mockk<ResultSource>()
        every { mock.nullableName() } returns null
        assertNull(mock.nullableName())
    }

    @Test
    fun spyNullableValueClassOfNonNullType() {
        val spy = spyk(ResultSource())
        assertEquals(Name("real"), spy.nullableName())
        assertEquals(Name("real"), runBlocking { spy.suspendNullableName() })
    }

    @Test
    fun mockNullableValueClassOfPrimitive() {
        val mock = mockk<ResultSource>()
        every { mock.nullableAmount() } returns Amount(2)
        assertEquals(Amount(2), mock.nullableAmount())
    }

    @Test
    fun mockSuspendNullableValueClassOfPrimitive() {
        val mock = mockk<ResultSource>()
        coEvery { mock.suspendNullableAmount() } returns Amount(2)
        assertEquals(Amount(2), runBlocking { mock.suspendNullableAmount() })
    }

    @Test
    fun mockNullableValueClassOfPrimitiveNull() {
        val mock = mockk<ResultSource>()
        every { mock.nullableAmount() } returns null
        coEvery { mock.suspendNullableAmount() } returns null
        assertNull(mock.nullableAmount())
        assertNull(runBlocking { mock.suspendNullableAmount() })
    }

    @Test
    fun spyNullableValueClassOfPrimitive() {
        val spy = spyk(ResultSource())
        assertEquals(Amount(1), spy.nullableAmount())
        assertEquals(Amount(1), runBlocking { spy.suspendNullableAmount() })
    }

    @Test
    fun mockNullableValueClassOfNullableType() {
        val mock = mockk<ResultSource>()
        every { mock.nullableOptionalName() } returns OptionalName("stub")
        coEvery { mock.suspendNullableOptionalName() } returns OptionalName("stub")
        assertEquals(OptionalName("stub"), mock.nullableOptionalName())
        assertEquals(OptionalName("stub"), runBlocking { mock.suspendNullableOptionalName() })
    }

    @Test
    fun mockNullableValueClassOfNullableTypeKeepsNullValueApartFromNull() {
        val mock = mockk<ResultSource>()
        every { mock.nullableOptionalName() } returns OptionalName(null)
        assertEquals(OptionalName(null), mock.nullableOptionalName())

        every { mock.nullableOptionalName() } returns null
        assertNull(mock.nullableOptionalName())
    }

    @Test
    fun spyNullableValueClassOfNullableType() {
        val spy = spyk(ResultSource())
        assertEquals(OptionalName("real"), spy.nullableOptionalName())
        assertEquals(OptionalName("real"), runBlocking { spy.suspendNullableOptionalName() })
    }

    @Test
    fun relaxedMockNullableValueClassOfPrimitiveReturnsNull() {
        val mock = mockk<ResultSource>(relaxed = true)
        assertNull(mock.nullableAmount())
        assertNull(runBlocking { mock.suspendNullableAmount() })
    }

    @Test
    fun relaxedMockNullableValueClassOfNullableTypeReturnsNull() {
        val mock = mockk<ResultSource>(relaxed = true)
        assertNull(mock.nullableOptionalName())
        assertNull(runBlocking { mock.suspendNullableOptionalName() })
    }

    @Test
    fun relaxedMockNullableValueClassOfNonNullTypeIsUnchanged() {
        val mock = mockk<ResultSource>(relaxed = true)
        assertEquals(Name(""), mock.nullableName())
        assertEquals(Name(""), runBlocking { mock.suspendNullableName() })
    }
}
