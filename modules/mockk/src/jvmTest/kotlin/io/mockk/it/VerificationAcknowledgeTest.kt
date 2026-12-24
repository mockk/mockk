package io.mockk.it

import io.mockk.Called
import io.mockk.checkUnnecessaryStub
import io.mockk.clearAllMocks
import io.mockk.clearMocks
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.excludeRecords
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.verify
import io.mockk.verifyCount
import io.mockk.verifyOrder
import io.mockk.verifySequence
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class VerificationAcknowledgeTest {
    class MockCls {
        fun op(a: Int) = a + 1
    }

    val mock = mockk<MockCls>()

    @Test
    fun `matching mock arguments leaves no unverified equals calls`() {
        val first = mockk<MockCls>()
        val second = mockk<MockCls>()
        val lookup = mockk<(MockCls) -> Int>()
        every { lookup(first) } returns 1
        every { lookup(second) } returns 2

        assertEquals(1, lookup(first))
        verify { lookup(first) }
        confirmVerified(lookup, first, second)
    }

    @Test
    fun `argument matching honors stubbed equals and records explicit calls`() {
        val actual = mockk<MockCls>()
        val expected = mockk<MockCls>()
        val lookup = mockk<(MockCls) -> Int>()
        every { actual.equals(any()) } returns true
        every { lookup(expected) } returns 1

        assertEquals(1, lookup(actual))
        confirmVerified(actual)
        actual.equals(expected)
        verify(exactly = 1) { actual.equals(expected) }
        confirmVerified(actual)
    }

    @Test
    fun `equals calls are recorded after an argument comparison throws`() {
        val actual = mockk<MockCls>()
        val expected = mockk<MockCls>()
        val lookup = mockk<(MockCls) -> Int>()
        every { actual.equals(any()) } throws IllegalStateException("comparison failed")
        every { lookup(expected) } returns 1

        assertFailsWith<IllegalStateException> { lookup(actual) }
        assertFailsWith<IllegalStateException> { actual.equals(expected) }
        verify(exactly = 1) { actual.equals(expected) }
    }

    private fun doCalls1() {
        every { mock.op(5) } returns 1
        every { mock.op(6) } returns 2
        every { mock.op(7) } returns 3

        assertEquals(1, mock.op(5))
        assertEquals(2, mock.op(6))
        assertEquals(3, mock.op(7))
    }

    private fun doCalls2() {
        every { mock.op(0) } throws RuntimeException("test")
        every { mock.op(1) } returnsMany listOf(1, 2, 3)

        assertFailsWith(RuntimeException::class) {
            mock.op(0)
        }

        assertEquals(1, mock.op(1))
        assertEquals(2, mock.op(1))
        assertEquals(3, mock.op(1))
        assertEquals(3, mock.op(1))
    }

    @Test
    fun `checkUnnecessaryStub with single call to each stub`() {
        doCalls1()
        checkUnnecessaryStub(mock)
    }

    @Test
    fun `checkUnnecessaryStub with multiple calls to some stub`() {
        doCalls2()
        checkUnnecessaryStub(mock)
    }

    @Test
    fun `checkUnnecessaryStub with some used and some unused stubs`() {
        every { mock.op(98) } returns 1
        every { mock.op(99) } returns 2
        doCalls1()
        assertFailsWith<AssertionError> {
            checkUnnecessaryStub(mock)
        }.also {
            assertThat(
                it.message,
                equalTo(
                    "Unnecessary stubbings detected.\n" +
                        "Following stubbings are not used, either because there are unnecessary or " +
                        "because tested code doesn't call them :\n" +
                        "\n" +
                        "1) $mock.op(eq(98)))\n" +
                        "2) $mock.op(eq(99)))",
                ),
            )
        }
    }

    @Test
    fun `checkUnnecessaryStubAll with single call to each stub`() {
        clearAllMocks() // ensure that previous tests haven't created unnecessary stubs
        doCalls1()
        val mock2 = mockk<MockCls>()
        every { mock2.op(98) } returns 1
        mock2.op(98)
        checkUnnecessaryStub()
    }

    @Test
    fun `checkUnnecessaryStubAll with some used and some unused stubs`() {
        clearAllMocks() // ensure that previous tests haven't created unnecessary stubs
        doCalls1()
        val mock2 = mockk<MockCls> { every { op(42) } returns 1 }
        assertFailsWith<AssertionError> {
            checkUnnecessaryStub()
        }.also {
            assertThat(
                it.message,
                equalTo(
                    "Unnecessary stubbings detected.\n" +
                        "Following stubbings are not used, either because there are unnecessary or because " +
                        "tested code doesn't call them :\n" +
                        "\n" +
                        "1) $mock2.op(eq(42)))",
                ),
            )
        }
    }

    @Test
    fun checkVerify() {
        doCalls1()

        verify {
            mock.op(6)
            mock.op(5)
        }

        excludeRecords {
            mock.op(7)
        }

        confirmVerified(mock)
    }

    @Test
    fun checkVerifyPreset() {
        excludeRecords(current = false) {
            mock.op(7)
        }

        doCalls1()

        verify {
            mock.op(6)
            mock.op(5)
        }

        confirmVerified(mock)
    }

    @Test
    fun checkVerifyNoCurrentExclusion() {
        doCalls1()

        verify {
            mock.op(6)
            mock.op(5)
        }

        excludeRecords(current = false) {
            mock.op(7)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun checkVerifyInverse1() {
        doCalls1()

        verify(inverse = true) {
            mock.op(6)
            mock.op(8)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun checkVerifyInverse2() {
        doCalls1()

        verify(inverse = true) {
            mock.op(4)
            mock.op(8)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun checkVerifyOrder1() {
        doCalls1()

        verifyOrder {
            mock.op(5)
            mock.op(7)
        }

        excludeRecords { mock.op(6) }
        confirmVerified(mock)
    }

    @Test
    fun checkVerifyOrder2() {
        doCalls1()

        verifyOrder {
            mock.op(5)
            mock.op(6)
        }

        excludeRecords { mock.op(7) }
        confirmVerified(mock)
    }

    @Test
    fun checkVerifyOrder3() {
        doCalls1()

        verifyOrder {
            mock.op(6)
            mock.op(7)
        }

        excludeRecords { mock.op(5) }
        confirmVerified(mock)
    }

    @Test
    fun checkVerifyOrderInverse1() {
        doCalls1()

        verifyOrder(inverse = true) {
            mock.op(7)
            mock.op(5)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun checkVerifyOrderInverse2() {
        doCalls1()

        verifyOrder(inverse = true) {
            mock.op(5)
            mock.op(4)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun checkVerifyOrderInverse3() {
        doCalls1()

        verifyOrder(inverse = true) {
            mock.op(4)
            mock.op(8)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun verifySequence() {
        doCalls1()

        verifySequence {
            mock.op(5)
            mock.op(6)
            mock.op(7)
        }

        confirmVerified(mock)
    }

    @Test
    fun verifySequenceInverse1() {
        doCalls1()

        verifySequence(inverse = true) {
            mock.op(6)
            mock.op(7)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun verifySequenceInverse2() {
        doCalls1()

        verifySequence(inverse = true) {
            mock.op(7)
            mock.op(6)
            mock.op(5)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun verifySequenceInverse3() {
        doCalls1()

        verifySequence(inverse = true) {
            mock.op(6)
            mock.op(5)
            mock.op(7)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun verifyCount() {
        doCalls1()

        verifyCount {
            1 * { mock.op(6) }
            1 * { mock.op(5) }
            1 * { mock.op(7) }
        }

        confirmVerified(mock)
    }

    @Test
    fun verifyCount2() {
        doCalls1()

        verifyCount {
            1 * { mock.op(6) }
            1 * { mock.op(5) }
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun atLeast() {
        doCalls2()

        verify(atLeast = 4) {
            mock.op(1)
        }

        excludeRecords { mock.op(0) }
        confirmVerified(mock)
    }

    @Test
    fun atLeastInverse() {
        doCalls2()

        verify(atLeast = 5, inverse = true) {
            mock.op(1)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun exactly() {
        doCalls2()

        verify(exactly = 4) {
            mock.op(1)
        }

        excludeRecords { mock.op(0) }
        confirmVerified(mock)
    }

    @Test
    fun exactlyInverse() {
        doCalls2()

        verify(exactly = 3, inverse = true) {
            mock.op(1)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun atMost() {
        doCalls2()

        verify(atMost = 4) {
            mock.op(1)
        }

        excludeRecords { mock.op(0) }
        confirmVerified(mock)
    }

    @Test
    fun atMostInverse() {
        doCalls2()

        verify(atMost = 3, inverse = true) {
            mock.op(1)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun exactlyZero() {
        doCalls2()

        verify(exactly = 0) {
            mock.op(3)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun exactlyOnce() {
        doCalls2()

        verify(exactly = 1) {
            mock.op(0)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun exactlyTwiceInverse() {
        doCalls2()

        verify(exactly = 2, inverse = true) {
            mock.op(0)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun exactlyZeroInverse() {
        doCalls2()

        verify(exactly = 0, inverse = true) {
            mock.op(0)
        }

        assertFails {
            confirmVerified(mock)
        }
    }

    @Test
    fun wasNotCalled() {
        val secondMock = mockk<MockCls>()
        val thirdMock = mockk<MockCls>()

        verify {
            listOf(secondMock, thirdMock) wasNot Called
        }

        confirmVerified(secondMock, thirdMock)
    }

    @Test
    fun simple() {
        doCalls2()

        verify { mock.op(0) }

        excludeRecords { mock.op(1) }
        confirmVerified(mock)
    }

    @Test
    fun order() {
        doCalls2()

        verifyOrder {
            mock.op(1)
            mock.op(1)
            mock.op(1)
            mock.op(1)
        }

        excludeRecords { mock.op(0) }
        confirmVerified(mock)
    }

    @Test
    fun sequence() {
        doCalls2()

        verifySequence {
            mock.op(0)
            mock.op(1)
            mock.op(1)
            mock.op(1)
            mock.op(1)
        }

        confirmVerified(mock)
    }

    @Test
    fun clearExclusions() {
        every { mock.op(1) } returns 1
        every { mock.op(2) } returns 2
        every { mock.op(3) } returns 3
        every { mock.op(4) } returns 4

        assertEquals(1, mock.op(1))
        assertEquals(2, mock.op(2))
        assertEquals(3, mock.op(3))
        assertEquals(4, mock.op(4))

        excludeRecords { mock.op(more(3, andEquals = true)) }

        verifySequence {
            mock.op(1)
            mock.op(2)
        }

        assertEquals(3, mock.op(3))
        assertEquals(4, mock.op(4))

        verifySequence {
            mock.op(1)
            mock.op(2)
        }

        clearMocks(
            mock,
            answers = false,
            recordedCalls = false,
            childMocks = false,
            verificationMarks = false,
            exclusionRules = true,
        )

        assertEquals(3, mock.op(3))
        assertEquals(4, mock.op(4))

        verifySequence {
            mock.op(1)
            mock.op(2)
            mock.op(3)
            mock.op(4)
        }

        confirmVerified(mock)
    }

    @Test
    @Disabled("Test fails when run with entire class (passes in isolation)")
    fun confirmVerifiedAll() {
        doCalls1()

        verify {
            mock.op(5)
            mock.op(6)
            mock.op(7)
        }

        confirmVerified()
    }

    @Test
    fun confirmVerifiedAllInverse() {
        doCalls1()

        verify {
            mock.op(5)
            mock.op(6)
        }

        assertFails {
            confirmVerified()
        }
    }

    @Test
    @Disabled("Test fails when run with entire class (passes in isolation)")
    fun confirmVerifiedAllExclude() {
        excludeRecords(current = false) {
            mock.op(7)
        }

        doCalls1()

        verify {
            mock.op(6)
            mock.op(5)
        }

        confirmVerified()
    }

    @Test
    fun confirmVerifiedToWorkWithStaticMock() {
        val epochSeconds = 123L
        mockkStatic(Instant::class)
        every { Instant.now().epochSecond } returns epochSeconds

        assertEquals(123L, Instant.now().epochSecond)

        verify(exactly = 1) { Instant.now().epochSecond }

        confirmVerified(Instant::class)
    }

    @Test
    fun confirmVerifiedSpecificMock() {
        val mockA = mockk<MockCls>()
        val mockB = mockk<MockCls>()

        every { mockA.op(1) } returns 1
        every { mockB.op(2) } returns 2

        mockA.op(1)
        mockB.op(2)

        verify { mockA.op(1) }
        confirmVerified(mockA)

        verify { mockB.op(2) }
        confirmVerified(mockB)
    }

    @Test
    fun `confirmVerified passes after recorded calls are cleared`() {
        doCalls1()

        verify {
            mock.op(5)
            mock.op(6)
            mock.op(7)
        }

        clearMocks(
            mock,
            answers = false,
            recordedCalls = true,
            childMocks = false,
            verificationMarks = false,
            exclusionRules = false,
        )

        confirmVerified(mock)
    }

    @Test
    fun `confirmVerified passes for a verified call recorded after a partial clear`() {
        doCalls1()
        verify { mock.op(5) }

        clearMocks(
            mock,
            answers = false,
            recordedCalls = true,
            childMocks = false,
            verificationMarks = false,
            exclusionRules = false,
        )

        assertEquals(1, mock.op(5))
        verify { mock.op(5) }
        confirmVerified(mock)
    }

    @Test
    fun `confirmVerified still fails for a call recorded but not verified after a partial clear`() {
        doCalls1()
        verify {
            mock.op(5)
            mock.op(6)
        }

        clearMocks(
            mock,
            answers = false,
            recordedCalls = true,
            childMocks = false,
            verificationMarks = false,
            exclusionRules = false,
        )

        assertEquals(2, mock.op(6))

        val message = assertFailsWith<AssertionError> { confirmVerified(mock) }.message!!
        assertTrue("Verified call count: 0" in message, message)
        assertTrue("Recorded call count: 1" in message, message)
        assertEquals("1) $mock.op(6)", message.reportSection("Not verified calls:"))
    }

    @Test
    fun `confirmVerified counts only current verified calls after a partial clear`() {
        val consumer = mockk<Consumer>(relaxed = true)
        consumer.accept(5)
        verify { consumer.accept(5) }
        clearMocks(consumer, recordedCalls = true, verificationMarks = false)

        consumer.accept(5)
        verify { consumer.accept(5) }
        consumer.accept(5)

        val message = assertFailsWith<AssertionError> { confirmVerified(consumer) }.message!!
        assertTrue("Verified call count: 1" in message, message)
        assertTrue("Recorded call count: 2" in message, message)
        assertEquals("1) $consumer.accept(5)", message.reportSection("Not verified calls:"))
    }

    @Test
    fun `confirmVerified reports a repeated call that was not verified`() {
        every { mock.op(5) } returns 1

        mock.op(5)
        verify { mock.op(5) }
        mock.op(5)

        val message = assertFailsWith<AssertionError> { confirmVerified(mock) }.message!!

        assertEquals("1) $mock.op(5)", message.reportSection("Not verified calls:"))
    }

    @Test
    fun `verifyOrder failure marks only the matched one of repeated calls`() {
        val consumer = mockk<Consumer>(relaxed = true)

        consumer.accept(5)
        consumer.accept(5)

        val message =
            assertFailsWith<AssertionError> {
                verifyOrder {
                    consumer.accept(5)
                    consumer.accept(6)
                }
            }.message!!

        assertEquals(1, message.reportSection("Calls:").lines().count { ") +" in it })
    }

    @Test
    fun `verifyOrder failure marks only the matched one of repeated matchers`() {
        val consumer = mockk<Consumer>(relaxed = true)

        consumer.accept(5)
        consumer.accept(6)

        val message =
            assertFailsWith<AssertionError> {
                verifyOrder {
                    consumer.accept(5)
                    consumer.accept(5)
                }
            }.message!!

        assertEquals(1, message.reportSection("Matchers: ").lines().count { it.startsWith("+") })
    }

    interface Consumer {
        fun accept(a: Int)
    }

    private fun String.reportSection(title: String) = substringAfter("$title\n").substringBefore("\n\n")
}
