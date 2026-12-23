package io.mockk.it

import io.mockk.MockKException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkConstructor
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Regression tests for issue #1215: consuming the result of `callOriginal()` inside a
 * `coAnswers` block blew up the caller's coroutine, because the original suspend method is
 * invoked with the caller's continuation and its suspension marker leaks into the answer
 * block as if it were the result.
 *
 * The suspend counterpart `coCallOriginal()` invokes the original with the answer block's
 * own continuation instead, so the result comes back into the block; the misuse of the
 * non-suspend `callOriginal()` inside `coAnswers` now fails with a `MockKException`
 * pointing to `coCallOriginal()` instead of the fatal coroutine error.
 */
class CoCallOriginalTest {
    class SuspendCls {
        @Suppress("RedundantSuspendModifier")
        suspend fun plainAsync(x: Int): Int = x * 2

        suspend fun delaying(x: Int): Int {
            delay(10)
            return x * 2
        }

        fun sync(x: Int): Int = x * 2
    }

    /** https://github.com/mockk/mockk/issues/1215 */
    @Test
    fun `coCallOriginal returns the real result of a suspending original and the block continues`() =
        runTest {
            val mock = mockk<SuspendCls>()
            coEvery { mock.delaying(any()) } coAnswers { coCallOriginal() + 10 }

            assertEquals(14, mock.delaying(2))
        }

    @Test
    fun `coCallOriginal returns the real result of a plain suspend original`() =
        runTest {
            val mock = mockk<SuspendCls>()
            coEvery { mock.plainAsync(any()) } coAnswers { coCallOriginal() + 10 }

            assertEquals(14, mock.plainAsync(2))
        }

    @Test
    fun `coCallOriginal works on a non-suspend original`() =
        runTest {
            val mock = mockk<SuspendCls>()
            coEvery { mock.sync(any()) } coAnswers { coCallOriginal() + 1 }

            assertEquals(5, mock.sync(2))
        }

    @Test
    fun `coCallOriginal passes the recorded arguments to the original`() =
        runTest {
            val mock = mockk<SuspendCls>()
            coEvery { mock.delaying(any()) } coAnswers { coCallOriginal() * 100 }

            assertEquals(600, mock.delaying(3))
            coVerify { mock.delaying(3) }
        }

    @Test
    fun `coCallOriginal returns the real result on a constructed object`() =
        runTest {
            mockkConstructor(SuspendCls::class) {
                coEvery { anyConstructed<SuspendCls>().delaying(any()) } coAnswers { coCallOriginal() + 10 }

                assertEquals(14, SuspendCls().delaying(2))
            }
        }

    @Test
    fun `discarding the callOriginal result on a constructed object does not corrupt the caller`() =
        runTest {
            mockkConstructor(SuspendCls::class) {
                coEvery { anyConstructed<SuspendCls>().delaying(any()) } coAnswers {
                    callOriginal()
                    42
                }

                assertEquals(42, SuspendCls().delaying(2))
            }
        }

    /**
     * The supported delegation shape before #1215 keeps working: the block returns the
     * original's suspension marker untouched, so the original's completion reaches the
     * caller.
     */
    @Test
    fun `callOriginal inside coAnswers still delegates when the block returns the result untouched`() =
        runTest {
            val mock = mockk<SuspendCls>()
            coEvery { mock.delaying(any()) } coAnswers { callOriginal() }

            assertEquals(4, mock.delaying(2))
        }

    @Test
    fun `callOriginal inside coAnswers works when the original completes synchronously`() =
        runTest {
            val mock = mockk<SuspendCls>()
            coEvery { mock.plainAsync(any()) } coAnswers { callOriginal() + 1 }

            assertEquals(5, mock.plainAsync(2))
        }

    /** https://github.com/mockk/mockk/issues/1215 */
    @Test
    fun `consuming the callOriginal result in coAnswers fails clearly instead of corrupting the caller`() =
        runTest {
            val mock = mockk<SuspendCls>()
            coEvery { mock.delaying(any()) } coAnswers { callOriginal() + 1 }

            val error =
                assertFailsWith<MockKException> {
                    mock.delaying(1)
                }
            assertTrue(
                "coCallOriginal" in error.message!!,
                "the error should point to coCallOriginal(), was: ${error.message}",
            )
            assertTrue(
                error.cause is ClassCastException,
                "the original block failure should stay attached as the cause, was: ${error.cause}",
            )
        }

    @Test
    fun `discarding the callOriginal result in coAnswers does not corrupt the caller`() =
        runTest {
            val mock = mockk<SuspendCls>()
            coEvery { mock.delaying(any()) } coAnswers {
                callOriginal()
                42
            }

            assertEquals(42, mock.delaying(2))
        }

    @Test
    fun `a failing block while the original is suspended reports the misuse with the original cause`() =
        runTest {
            val mock = mockk<SuspendCls>()
            coEvery { mock.delaying(any()) } coAnswers {
                callOriginal()
                throw IllegalArgumentException("boom")
            }

            val error =
                assertFailsWith<MockKException> {
                    mock.delaying(2)
                }
            assertTrue(
                "coCallOriginal" in error.message!!,
                "the error should point to coCallOriginal(), was: ${error.message}",
            )
            assertTrue(
                error.cause is IllegalArgumentException,
                "the block failure should stay attached as the cause, was: ${error.cause}",
            )
        }
}
