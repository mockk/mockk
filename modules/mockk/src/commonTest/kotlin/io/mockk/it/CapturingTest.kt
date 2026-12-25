package io.mockk.it

import io.mockk.CapturingSlot
import io.mockk.InternalPlatformDsl
import io.mockk.MockKException
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyAny
import io.mockk.verifyOrder
import kotlinx.coroutines.coroutineScope
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CapturingTest {
    private val mock = mockk<MockedSubject>()

    @BeforeTest
    fun setup() {
        every { mock.doSomething("1", "data1") } returns "result1"
        every { mock.doSomething("2", "data2") } returns "result2"
    }

    @Test
    fun failedInverseVerificationDoesNotOverwriteSlot() {
        mock.doSomething("1", "data1")
        val dataSlot = slot<String>()
        dataSlot.captured = "previous"

        assertFailsWith<AssertionError> {
            verify(inverse = true) { mock.doSomething("1", capture(dataSlot)) }
        }

        assertEquals("previous", dataSlot.captured)
    }

    @Test
    fun captureRegularSlot() {
        val mock = mockk<MockCls>()

        val slot = CapturingSlot<Cls>()
        every { mock.op(1, 2, capture(slot)) } returns 22

        assertEquals(22, mock.op(1, 2, Cls().apply { value = 55 }))
        assertEquals(55, slot.captured.value)

        verify { mock.op(1, 2, any()) }
    }

    @Test
    fun `CapturingSlot can capture nullable value`() {
        val mock = mockk<MockCls>()

        val slot = CapturingSlot<Cls?>()
        every { mock.nullableOp(1, 2, captureNullable(slot)) } returns 22

        assertEquals(22, mock.nullableOp(1, 2, null))
        assertNull(slot.captured?.value)

        verify { mock.nullableOp(1, 2, null) }
    }

    @Test
    fun `slot can capture nullable value`() {
        val mock = mockk<MockCls>()

        val slot = slot<Cls?>()
        every { mock.nullableOp(1, 2, captureNullable(slot)) } returns 22

        assertEquals(22, mock.nullableOp(1, 2, null))
        assertNull(slot.captured?.value)

        verify { mock.nullableOp(1, 2, null) }
    }

    /**
     * Regression for #1429: a single `slot` factory must resolve for both non-null and
     * nullable type arguments without overload ambiguity.
     */
    @Test
    fun `slot factory resolves for non-null and nullable type arguments`() {
        val nonNullSlot = slot<String>()
        nonNullSlot.captured = "value"
        assertEquals("value", nonNullSlot.captured)

        val nullableSlot = slot<String?>()
        nullableSlot.captured = null
        assertNull(nullableSlot.captured)
        assertTrue(nullableSlot.isNull)

        nullableSlot.captured = "also"
        assertEquals("also", nullableSlot.captured)
    }

    @Test
    fun `captureNullable can capture non null value`() {
        val mock = mockk<MockCls>()

        val slot = slot<Cls?>()
        every { mock.nullableOp(1, 2, captureNullable(slot)) } returns 22
        val toBeCaptured = Cls()
        assertEquals(22, mock.nullableOp(1, 2, toBeCaptured))
        assertEquals(slot.captured?.value, toBeCaptured.value)

        verify { mock.nullableOp(1, 2, toBeCaptured) }
    }

    @Test
    fun captureListSlot() {
        val mock = mockk<MockCls>()

        val items = mutableListOf<Cls>()
        every { mock.op(1, 2, capture(items)) } returns 22

        assertEquals(22, mock.op(1, 2, Cls().apply { value = 55 }))
        assertEquals(55, items[0].value)

        verify { mock.op(1, 2, any()) }
    }

    @Test
    fun coCaptureRegularSlot() {
        val mock = mockk<CoMockCls>()

        val slot = CapturingSlot<Cls>()
        coEvery { mock.op(1, 2, capture(slot)) } returns 22

        InternalPlatformDsl.runCoroutine {
            assertEquals(22, mock.op(1, 2, Cls().apply { value = 55 }))
        }
        assertEquals(55, slot.captured.value)

        coVerify { mock.op(1, 2, any()) }
    }

    @Test
    fun coCaptureListSlot() {
        val mock = mockk<CoMockCls>()

        val items = mutableListOf<Cls>()
        coEvery { mock.op(1, 2, capture(items)) } returns 22

        InternalPlatformDsl.runCoroutine {
            assertEquals(22, mock.op(1, 2, Cls().apply { value = 55 }))
        }
        assertEquals(55, items[0].value)

        coVerify { mock.op(1, 2, any()) }
    }

    /**
     * See issue #352.
     */
    @Test
    fun itThrowsAMockkExceptionWhenVerifyingTheSameFunctionTwiceWithSlots() {
        mock.doSomething("1", "data1")
        mock.doSomething("2", "data2")

        val dataSlotId1 = slot<String>()
        val dataSlotId2 = slot<String>()

        assertFailsWith<MockKException> {
            verify {
                mock.doSomething(any(), capture(dataSlotId1))
                mock.doSomething(any(), capture(dataSlotId2))
            }
        }
    }

    /**
     * See issue #352.
     */
    @Test
    fun itDoesNotThrowAMockkExceptionWhenThereAreMultipleTestsVerifyingWithSlots() {
        mock.doSomething("1", "data1")

        val slot = slot<String>()
        verify {
            mock.doSomething("1", capture(slot))
        }

        assertEquals("data1", slot.captured)
    }

    /**
     * See issue #352.
     */
    @Test
    fun anotherTestToTestTheCoexistenceOfTestsWithSlots() {
        mock.doSomething("1", "data1")

        val slot = slot<String>()
        verify {
            mock.doSomething("1", capture(slot))
        }

        assertEquals("data1", slot.captured)
    }

    /**
     * See issue #352.
     */
    @Test
    fun itAllowsMultipleCapturingsOfTheSameFunctionUsingAMutableList() {
        mock.doSomething("1", "data1")
        mock.doSomething("2", "data2")

        val slotList = mutableListOf<String>()

        verify {
            mock.doSomething("1", capture(slotList))
            mock.doSomething("2", capture(slotList))
        }

        // Each capture should have happened once because of different matchers for `id` argument
        assertEquals(slotList.size, 2)
        assertEquals("data1", slotList[0])
        assertEquals("data2", slotList[1])
    }

    @Test
    fun `verifyOrder captures into a list in the order of the calls`() {
        mock.doSomething("1", "data1")
        mock.doSomething("2", "data2")
        mock.doSomething("2", "data2")

        val ids = mutableListOf<String>()
        verifyOrder {
            mock.doSomething(capture(ids), any())
            mock.doSomething(capture(ids), any())
            mock.doSomething(capture(ids), any())
        }

        assertEquals(listOf("1", "2", "2"), ids)
    }

    @Test
    fun `verifyOrder leaves the last captured argument in a slot`() {
        mock.doSomething("1", "data1")
        mock.doSomething("2", "data2")

        val data = slot<String>()
        verifyOrder {
            mock.doSomething("1", capture(data))
            mock.doSomething("2", capture(data))
        }

        assertEquals("data2", data.captured)
    }

    /**
     * See issue #353.
     */
    @Test
    fun testNullableCapture() {
        val list = mutableListOf<String?>()
        val test: MockNullableCls =
            mockk {
                every { call(captureNullable(list)) } just Runs
            }

        val args = listOf("One", "Two", "Three", null)
        for (arg in args) {
            test.call(arg)
        }

        assertEquals(args, list)
    }

    @Test
    fun `verify requires a list to capture multiple nullable arguments`() {
        val target = mockk<MockNullableCls>(relaxed = true)
        target.call("one")
        target.call(null)

        val argument = slot<String?>()
        val error =
            assertFailsWith<MockKException> {
                verify(exactly = 2) { target.call(captureNullable(argument)) }
            }
        assertContains(error.message!!, "mutableList")
        assertFalse(argument.isCaptured)

        val arguments = mutableListOf<String?>()
        verify(exactly = 2) { target.call(captureNullable(arguments)) }
        assertEquals(listOf("one", null), arguments)
    }

    @Test
    fun `verifyAny rejects multiple matches for a nullable slot even when neither argument is null`() {
        val target = mockk<MockNullableCls>(relaxed = true)
        target.call("one")
        target.call("two")

        val argument = slot<String?>()
        assertFailsWith<MockKException> {
            verifyAny(exactly = 2) { target.call(captureNullable(argument)) }
        }
        assertFalse(argument.isCaptured)
    }

    @Test
    fun `verifyAny allows one match per pattern with nullable slots`() {
        val target = mockk<MockedSubject>(relaxed = true)
        target.doSomething("1", null)
        target.doSomething("2", "two")

        val first = slot<String?>()
        val second = slot<String?>()
        verifyAny(exactly = 2) {
            target.doSomething("1", captureNullable(first))
            target.doSomething("2", captureNullable(second))
        }
        assertNull(first.captured)
        assertEquals("two", second.captured)
    }

    @Test
    fun itDoesNotThrowAMockkExceptionWhenVerifyingTheSameFunctionTwiceWithSlotsWithDifferentMatchers() {
        mock.doSomething("1", "data1")
        mock.doSomething("2", "data2")

        val dataSlotId1 = slot<String>()
        val dataSlotId2 = slot<String>()

        verify {
            mock.doSomething("1", capture(dataSlotId1))
            mock.doSomething("2", capture(dataSlotId2))
        }

        assertEquals("data1", dataSlotId1.captured)
        assertEquals("data2", dataSlotId2.captured)
    }

    class MockNullableCls {
        fun call(unused: String?) {
            println(unused)
        }
    }

    class Cls {
        var value = 0
    }

    class MockCls {
        fun op(
            a: Int,
            b: Int,
            c: Cls,
        ) = a + b + c.value

        fun nullableOp(
            a: Int,
            b: Int,
            c: Cls?,
        ): Int = a + b + (c?.value ?: 9)
    }

    class CoMockCls {
        suspend fun op(
            a: Int,
            b: Int,
            c: Cls,
        ): Int = coroutineScope { a + b + c.value }
    }

    open class MockedSubject {
        open fun doSomething(
            id: String?,
            data: Any?,
        ): String = throw IllegalStateException("Not mocked :(")
    }
}
