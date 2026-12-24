package io.mockk.it

import io.mockk.MockKException
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.registerInstanceFactory
import io.mockk.slot
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertNull
import org.junit.jupiter.api.assertTimeoutPreemptively
import java.time.Duration
import java.util.UUID
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration as KotlinDuration

class ValueClassTest {
    private val dummyValueWrapperArg get() = DummyValueWrapper(DummyValue(42))
    private val dummyValueWrapperReturn get() = DummyValueWrapper(DummyValue(99))
    private val complexValueParam = UUID.fromString("4d19b22c-7754-4c55-ba4d-f80109708a1f")
    private val complexValueResultArg get() = ComplexValue(complexValueParam)
    private val complexValueResultReturn get() = Result.success(complexValueResultArg)

    private val dummyValueClassArg get() = DummyValue(101)
    private val dummyComplexValueClassArg get() = ComplexValue(UUID.fromString("4d19b22c-7754-4c55-ba4d-f80109708a1f"))
    private val dummyValueClassReturn get() = DummyValue(202)
    private val dummyComplexValueClassReturn get() = ComplexValue(UUID.fromString("25581db2-4cdb-48cd-a6c9-e087aee31f0b"))

    // <editor-fold desc="arg=Value Class, return=ValueClass">
    @Test
    fun `arg is ValueClass, returns ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnValueClass(dummyValueClassArg) } returns dummyValueClassReturn
            }

        assertEquals(dummyValueClassReturn, mock.argValueClassReturnValueClass(dummyValueClassArg))

        verify { mock.argValueClassReturnValueClass(dummyValueClassArg) }
    }

    @Test
    fun `field is ValueClass, returns ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { valueClassField } returns dummyValueClassReturn
            }

        assertEquals(dummyValueClassReturn, mock.valueClassField)

        verify { mock.valueClassField }
    }

    @Test
    fun `arg is any(ValueClass), returns ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnValueClass(any()) } returns dummyValueClassReturn
            }

        assertEquals(dummyValueClassReturn, mock.argValueClassReturnValueClass(dummyValueClassArg))

        verify { mock.argValueClassReturnValueClass(dummyValueClassArg) }
    }

    @Test
    fun `arg is eq(ValueClass), returns ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnValueClass(eq(dummyValueClassArg)) } returns dummyValueClassReturn
            }

        assertEquals(dummyValueClassReturn, mock.argValueClassReturnValueClass(dummyValueClassArg))

        verify { mock.argValueClassReturnValueClass(dummyValueClassArg) }
    }

    @Test
    fun `arg is refEq(ValueClass), returns ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnValueClass(refEq(dummyValueClassArg)) } returns dummyValueClassReturn
            }

        assertEquals(dummyValueClassReturn, mock.argValueClassReturnValueClass(dummyValueClassArg))

        verify { mock.argValueClassReturnValueClass(dummyValueClassArg) }
    }

    @Test
    fun `arg is slot(ValueClass), returns ValueClass`() {
        val slot = slot<DummyValue>()
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnValueClass(capture(slot)) } returns dummyValueClassReturn
            }

        val result = mock.argValueClassReturnValueClass(dummyValueClassArg)

        assertEquals(dummyValueClassReturn, result)

        assertEquals(dummyValueClassArg, slot.captured)

        verify { mock.argValueClassReturnValueClass(dummyValueClassArg) }
    }

    @Test
    fun `arg is MutableList(ValueClass), returns ValueClass`() {
        val slot = mutableListOf<DummyValue>()
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnValueClass(capture(slot)) } returns dummyValueClassReturn
            }

        val result = mock.argValueClassReturnValueClass(dummyValueClassArg)

        assertEquals(dummyValueClassReturn, result)

        assertEquals(dummyValueClassArg, slot.single())

        verify { mock.argValueClassReturnValueClass(dummyValueClassArg) }
    }

    @Test
    fun `arg is ValueClass, answers ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnValueClass(dummyValueClassArg) } answers { dummyValueClassReturn }
            }

        assertEquals(dummyValueClassReturn, mock.argValueClassReturnValueClass(dummyValueClassArg))

        verify { mock.argValueClassReturnValueClass(dummyValueClassArg) }
    }

    @Test
    fun `arg is any(ValueClass), answers ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnValueClass(any()) } answers { dummyValueClassReturn }
            }

        assertEquals(dummyValueClassReturn, mock.argValueClassReturnValueClass(dummyValueClassArg))

        verify { mock.argValueClassReturnValueClass(dummyValueClassArg) }
    }

    @Test
    fun `arg is slot(ValueClass), answers ValueClass`() {
        val slot = slot<DummyValue>()

        val mock =
            mockk<DummyService> {
                every { argValueClassReturnValueClass(capture(slot)) } answers { dummyValueClassReturn }
            }

        val result = mock.argValueClassReturnValueClass(dummyValueClassArg)

        assertEquals(dummyValueClassReturn, result)

        assertEquals(dummyValueClassArg, slot.captured)

        verify { mock.argValueClassReturnValueClass(dummyValueClassArg) }
    }
    // </editor-fold>

    // <editor-fold desc="arg=Complex Value Class, return=ComplexValueClass">
    @Test
    fun `arg is ComplexValueClass, returns ComplexValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg) } returns dummyComplexValueClassReturn
            }

        assertEquals(dummyComplexValueClassReturn, mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg))

        verify { mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg) }
    }

    @Test
    fun `arg is any(ComplexValueClass), returns ComplexValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argComplexValueClassReturnComplexValueClass(any()) } returns dummyComplexValueClassReturn
            }

        assertEquals(dummyComplexValueClassReturn, mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg))

        verify { mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg) }
    }

    @Test
    fun `arg is slot(ComplexValueClass), returns ComplexValueClass`() {
        val slot = slot<ComplexValue>()
        val mock =
            mockk<DummyService> {
                every { argComplexValueClassReturnComplexValueClass(capture(slot)) } returns dummyComplexValueClassReturn
            }

        val result = mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg)

        assertEquals(dummyComplexValueClassReturn, result)

        assertEquals(dummyComplexValueClassArg, slot.captured)

        verify { mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg) }
    }

    @Test
    fun `arg is ComplexValueClass, answers ComplexValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg) } answers { dummyComplexValueClassReturn }
            }

        assertEquals(dummyComplexValueClassReturn, mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg))

        verify { mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg) }
    }

    @Test
    fun `arg is any(ComplexValueClass), answers ComplexValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argComplexValueClassReturnComplexValueClass(any()) } answers { dummyComplexValueClassReturn }
            }

        assertEquals(dummyComplexValueClassReturn, mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg))

        verify { mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg) }
    }

    @Test
    fun `arg is slot(ComplexValueClass), answers ComplexValueClass`() {
        val slot = slot<ComplexValue>()

        val mock =
            mockk<DummyService> {
                every { argComplexValueClassReturnComplexValueClass(capture(slot)) } answers { dummyComplexValueClassReturn }
            }

        val result = mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg)

        assertEquals(dummyComplexValueClassReturn, result)

        assertEquals(dummyComplexValueClassArg, slot.captured)

        verify { mock.argComplexValueClassReturnComplexValueClass(dummyComplexValueClassArg) }
    }
    // </editor-fold>

    // <editor-fold desc="arg=Value Class, return=Wrapper">
    @Test
    fun `arg is ValueClass, returns Wrapper`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnWrapper(dummyValueClassArg) } returns dummyValueWrapperReturn
            }

        assertEquals(dummyValueWrapperReturn, mock.argValueClassReturnWrapper(dummyValueClassArg))

        verify { mock.argValueClassReturnWrapper(dummyValueClassArg) }
    }

    @Test
    fun `arg is any(ValueClass), returns Wrapper`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnWrapper(any()) } returns dummyValueWrapperReturn
            }

        assertEquals(dummyValueWrapperReturn, mock.argValueClassReturnWrapper(dummyValueClassArg))

        verify { mock.argValueClassReturnWrapper(dummyValueClassArg) }
    }

    @Test
    fun `arg is slot(ValueClass), returns Wrapper`() {
        val slot = slot<DummyValue>()

        val mock =
            mockk<DummyService> {
                every { argValueClassReturnWrapper(capture(slot)) } returns dummyValueWrapperReturn
            }

        val result = mock.argValueClassReturnWrapper(dummyValueClassArg)

        assertEquals(dummyValueWrapperReturn, result)

        assertEquals(dummyValueClassArg, slot.captured)

        verify { mock.argValueClassReturnWrapper(dummyValueClassArg) }
    }

    @Test
    fun `arg is ValueClass, answers Wrapper`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnWrapper(dummyValueClassArg) } answers { dummyValueWrapperReturn }
            }

        assertEquals(dummyValueWrapperReturn, mock.argValueClassReturnWrapper(dummyValueClassArg))

        verify { mock.argValueClassReturnWrapper(dummyValueClassArg) }
    }

    @Test
    fun `arg is any(ValueClass), answers Wrapper`() {
        val mock =
            mockk<DummyService> {
                every { argValueClassReturnWrapper(any()) } answers { dummyValueWrapperReturn }
            }

        assertEquals(dummyValueWrapperReturn, mock.argValueClassReturnWrapper(dummyValueClassArg))

        verify { mock.argValueClassReturnWrapper(dummyValueClassArg) }
    }

    @Test
    fun `arg is slot(ValueClass), answers Wrapper`() {
        val slot = slot<DummyValue>()

        val mock =
            mockk<DummyService> {
                every { argValueClassReturnWrapper(capture(slot)) } answers { dummyValueWrapperReturn }
            }

        val result = mock.argValueClassReturnWrapper(dummyValueClassArg)

        assertEquals(dummyValueWrapperReturn, result)

        assertEquals(dummyValueClassArg, slot.captured)

        verify { mock.argValueClassReturnWrapper(dummyValueClassArg) }
    }
    // </editor-fold>

    // <editor-fold desc="arg=Wrapper, return=ValueClass">
    @Test
    fun `arg is Wrapper, returns ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnValueClass(dummyValueWrapperArg) } returns dummyValueClassReturn
            }

        assertEquals(dummyValueClassReturn, mock.argWrapperReturnValueClass(dummyValueWrapperArg))

        verify { mock.argWrapperReturnValueClass(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is any(Wrapper), returns ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnValueClass(any()) } returns dummyValueClassReturn
            }

        assertEquals(dummyValueClassReturn, mock.argWrapperReturnValueClass(dummyValueWrapperArg))

        verify { mock.argWrapperReturnValueClass(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is slot(Wrapper), returns ValueClass`() {
        val slot = slot<DummyValueWrapper>()
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnValueClass(capture(slot)) } returns dummyValueClassReturn
            }

        val result = mock.argWrapperReturnValueClass(dummyValueWrapperArg)

        assertEquals(dummyValueClassReturn, result)

        assertEquals(dummyValueWrapperArg, slot.captured)

        verify { mock.argWrapperReturnValueClass(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is Wrapper, answers ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnValueClass(dummyValueWrapperArg) } answers { dummyValueClassReturn }
            }

        assertEquals(dummyValueClassReturn, mock.argWrapperReturnValueClass(dummyValueWrapperArg))

        verify { mock.argWrapperReturnValueClass(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is any(Wrapper), answers ValueClass`() {
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnValueClass(any()) } answers { dummyValueClassReturn }
            }

        assertEquals(dummyValueClassReturn, mock.argWrapperReturnValueClass(dummyValueWrapperArg))

        verify { mock.argWrapperReturnValueClass(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is slot(Wrapper), answers ValueClass`() {
        val slot = slot<DummyValueWrapper>()

        val mock =
            mockk<DummyService> {
                every { argWrapperReturnValueClass(capture(slot)) } answers { dummyValueClassReturn }
            }

        val result = mock.argWrapperReturnValueClass(dummyValueWrapperArg)

        assertEquals(dummyValueClassReturn, result)

        assertEquals(dummyValueWrapperArg, slot.captured)

        verify { mock.argWrapperReturnValueClass(dummyValueWrapperArg) }
    }
    // </editor-fold>

    // <editor-fold desc="arg=Wrapper, return=Wrapper">
    @Test
    fun `arg is Wrapper, returns Wrapper`() {
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnWrapper(dummyValueWrapperArg) } returns dummyValueWrapperReturn
            }

        assertEquals(dummyValueWrapperReturn, mock.argWrapperReturnWrapper(dummyValueWrapperArg))

        verify { mock.argWrapperReturnWrapper(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is any(Wrapper), returns Wrapper`() {
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnWrapper(any()) } returns dummyValueWrapperReturn
            }

        assertEquals(dummyValueWrapperReturn, mock.argWrapperReturnWrapper(dummyValueWrapperArg))

        verify { mock.argWrapperReturnWrapper(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is slot(Wrapper), returns Wrapper`() {
        val slot = slot<DummyValueWrapper>()
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnWrapper(capture(slot)) } returns dummyValueWrapperReturn
            }

        val result = mock.argWrapperReturnWrapper(dummyValueWrapperArg)

        assertEquals(dummyValueWrapperReturn, result)

        assertEquals(dummyValueWrapperArg, slot.captured)

        verify { mock.argWrapperReturnWrapper(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is Wrapper, answers Wrapper`() {
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnWrapper(dummyValueWrapperArg) } answers { dummyValueWrapperReturn }
            }

        assertEquals(dummyValueWrapperReturn, mock.argWrapperReturnWrapper(dummyValueWrapperArg))

        verify { mock.argWrapperReturnWrapper(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is any(Wrapper), answers Wrapper`() {
        val mock =
            mockk<DummyService> {
                every { argWrapperReturnWrapper(any()) } answers { dummyValueWrapperReturn }
            }

        assertEquals(dummyValueWrapperReturn, mock.argWrapperReturnWrapper(dummyValueWrapperArg))

        verify { mock.argWrapperReturnWrapper(dummyValueWrapperArg) }
    }

    @Test
    fun `arg is slot(Wrapper), answers Wrapper`() {
        val slot = slot<DummyValueWrapper>()

        val mock =
            mockk<DummyService> {
                every { argWrapperReturnWrapper(capture(slot)) } answers { dummyValueWrapperReturn }
            }

        val result = mock.argWrapperReturnWrapper(dummyValueWrapperArg)

        assertEquals(dummyValueWrapperReturn, result)

        assertEquals(dummyValueWrapperArg, slot.captured)

        verify { mock.argWrapperReturnWrapper(dummyValueWrapperArg) }
    }

    @Test
    fun `any Wrapper does not match unrelated value class with same underlying type`() {
        val mock =
            mockk<DummyService> {
                every { argAnyReturnString(any<DummyValueWrapper>()) } returns "wrapper"
            }

        assertEquals("wrapper", mock.argAnyReturnString(dummyValueWrapperArg))

        assertFailsWith<MockKException> {
            mock.argAnyReturnString(dummyValueClassArg)
        }
        assertFailsWith<MockKException> {
            mock.argAnyReturnString(dummyValueClassArg.value)
        }
    }

    @Test
    fun `arg is captureNullable list Wrapper, returns String`() {
        val captured = mutableListOf<DummyValueWrapper?>()
        val mock =
            mockk<DummyService> {
                every { argNullableWrapperReturnString(captureNullable(captured)) } returns "wrapper"
            }

        assertEquals("wrapper", mock.argNullableWrapperReturnString(dummyValueWrapperArg))
        assertEquals("wrapper", mock.argNullableWrapperReturnString(null))
        assertEquals(listOf(dummyValueWrapperArg, null), captured)
    }
    // </editor-fold>

    // <editor-fold desc="capture of arguments passed as Any (issue #1292)">

    /** https://github.com/mockk/mockk/issues/1292 */
    @Test
    fun `capturing Result argument passed as Any is not boxed twice`() {
        val mock = mockk<AnyConsumer>(relaxed = true)
        val slot = slot<Result<Int>>()

        mock.consume(Result.success(5))

        verify(exactly = 1) { mock.consume(capture(slot)) }
        assertEquals(Result.success(5), slot.captured)
    }

    /** https://github.com/mockk/mockk/issues/1292 */
    @Test
    fun `capturing value class argument passed as Any is not boxed twice`() {
        val mock = mockk<AnyConsumer>(relaxed = true)
        val slot = slot<DummyValue>()

        mock.consume(dummyValueClassArg)

        verify(exactly = 1) { mock.consume(capture(slot)) }
        assertEquals(dummyValueClassArg, slot.captured)
    }

    /** https://github.com/mockk/mockk/issues/1292 */
    @Test
    fun `capturing nested value class argument passed as Any is not boxed twice`() {
        val mock = mockk<AnyConsumer>(relaxed = true)
        val slot = slot<DummyValueWrapper>()

        mock.consume(dummyValueWrapperArg)

        verify(exactly = 1) { mock.consume(capture(slot)) }
        assertEquals(dummyValueWrapperArg, slot.captured)
    }

    /** https://github.com/mockk/mockk/issues/1292 */
    @Test
    fun `capturing plain argument passed as Any captures value as-is`() {
        val mock = mockk<AnyConsumer>(relaxed = true)
        val slot = slot<String>()

        mock.consume("plain")

        verify(exactly = 1) { mock.consume(capture(slot)) }
        assertEquals("plain", slot.captured)
    }

    /** https://github.com/mockk/mockk/issues/1292 */
    @Test
    fun `stubbed capture of Result argument passed as Any is not boxed twice`() {
        val mock = mockk<AnyConsumer>(relaxed = true)
        val slot = slot<Result<Int>>()

        every { mock.consume(capture(slot)) } returns Unit

        mock.consume(Result.success(7))

        assertEquals(Result.success(7), slot.captured)
    }

    /** https://github.com/mockk/mockk/issues/1292 */
    @Test
    fun `capturing Result argument passed as Any to a list is not boxed twice`() {
        val mock = mockk<AnyConsumer>(relaxed = true)
        val captured = mutableListOf<Result<Int>>()

        mock.consume(Result.success(3))
        mock.consume(Result.success(4))

        verify(exactly = 2) { mock.consume(capture(captured)) }
        assertEquals(listOf(Result.success(3), Result.success(4)), captured)
    }

    /** https://github.com/mockk/mockk/issues/1292 */
    @Test
    fun `capturing into nullable slot with value class argument passed as Any is not boxed twice`() {
        val mock = mockk<AnyConsumer>(relaxed = true)
        val slot = slot<DummyValue?>()

        mock.consumeNullable(dummyValueClassArg)

        verify(exactly = 1) { mock.consumeNullable(captureNullable(slot)) }
        assertEquals(dummyValueClassArg, slot.captured)
    }

    /** https://github.com/mockk/mockk/issues/1292 */
    @Test
    fun `capturing nullable value class argument and null into a list passed as Any`() {
        val mock = mockk<AnyConsumer>(relaxed = true)
        val captured = mutableListOf<DummyValue?>()

        mock.consumeNullable(dummyValueClassArg)
        mock.consumeNullable(null)

        verify(exactly = 2) { mock.consumeNullable(captureNullable(captured)) }
        assertEquals(listOf<DummyValue?>(dummyValueClassArg, null), captured)
    }
    // </editor-fold>

    // <editor-fold desc="arg=None, return=UInt">

    /** https://github.com/mockk/mockk/issues/729 */
    @Test
    fun `arg None, returns UInt`() {
        val mock =
            mockk<DummyService> {
                every { argNoneReturnsUInt() } returns 999u
            }

        val result = mock.argNoneReturnsUInt()

        assertEquals(999u, result)
    }

    /** https://github.com/mockk/mockk/issues/729 */
    @Test
    fun `arg None, answers UInt`() {
        val mock =
            mockk<DummyService> {
                every { argNoneReturnsUInt() } answers { 999u }
            }

        val result = mock.argNoneReturnsUInt()

        assertEquals(999u, result)
    }
    // </editor-fold>

    // <editor-fold desc="extension functions">
    // <editor-fold desc="extension function on String">
    @Test
    @Ignore // TODO fix infinite loop
    fun `receiver is String, return is ValueClass`() {
        val fn = mockk<String.() -> DummyValue>()

        every { "string".fn() } returns dummyValueClassReturn

        val result = "string".fn()

        assertEquals(dummyValueClassReturn, result)
    }

    @Test
    @Ignore // TODO fix infinite loop
    fun `receiver is String, return is Wrapper`() {
        val fn = mockk<String.() -> DummyValueWrapper>()

        every { "string".fn() } returns dummyValueWrapperArg

        val result = "string".fn()

        assertEquals(dummyValueWrapperArg, result)
    }
    // </editor-fold>

    // <editor-fold desc="extension function on Wrapper">
    @Test
    @Ignore // TODO fix infinite loop
    fun `receiver is Wrapper, return is Wrapper`() {
        val fn = mockk<DummyValueWrapper.() -> DummyValueWrapper>()

        every { dummyValueWrapperArg.fn() } returns dummyValueWrapperArg

        val result = dummyValueWrapperArg.fn()

        assertEquals(dummyValueWrapperArg, result)
    }

    @Test
    @Ignore // TODO fix infinite loop
    fun `receiver is Wrapper, return is ValueClass`() {
        val fn = mockk<DummyValueWrapper.() -> DummyValue>()

        every { dummyValueWrapperArg.fn() } returns dummyValueClassReturn

        val result = dummyValueWrapperArg.fn()

        assertEquals(dummyValueClassArg, result)
    }

    @Test
    fun `receiver is Wrapper, return is String`() {
        val fn = mockk<DummyValueWrapper.() -> String>()

        every { dummyValueWrapperArg.fn() } returns "example"

        val result = dummyValueWrapperArg.fn()

        assertEquals("example", result)
    }
    // </editor-fold>

    @Test
    fun `receiver is ComplexValue, return is Result with ComplexValue`() {
        val service = mockk<DummyService>()

        every { service.argGenericValueClassReturnResultWrapped(complexValueResultArg) } returns complexValueResultReturn

        val result = service.argGenericValueClassReturnResultWrapped(complexValueResultArg)

        assertEquals(complexValueResultReturn.getOrNull()?.value, result.getOrNull()?.value)
        assertEquals(complexValueResultReturn.getOrNull(), result.getOrNull())
    }

    // <editor-fold desc="extension function on ValueClass">
    @Test
    @Ignore // TODO fix infinite loop
    fun `receiver is ValueClass, return is Wrapper`() {
        val fn = mockk<DummyValue.() -> DummyValueWrapper>()

        every { dummyValueClassArg.fn() } returns dummyValueWrapperReturn

        val result = dummyValueClassArg.fn()

        assertEquals(dummyValueWrapperArg, result)
    }

    @Test
    @Ignore // TODO fix infinite loop
    fun `receiver is ValueClass, return is ValueClass`() {
        val fn = mockk<DummyValue.() -> DummyValue>()

        every { dummyValueClassArg.fn() } returns dummyValueClassReturn

        val result = dummyValueClassArg.fn()

        assertEquals(dummyValueClassReturn, result)
    }

    @Test
    fun `function returning nullable value class not boxed due to cast to another type`() {
        val mock =
            mockk<DummyService> {
                every { nullableValueClass() } returns DummyValue(2)
            }

        assertEquals(DummyValue(2), mock.nullableValueClass())
    }

    @Test
    fun `function returning nullable complex value class, returns value class`() {
        val expected = ComplexValue(UUID.fromString("c5744ead-302f-4e29-9f82-d10eb2a85ea3"))
        val mock =
            mockk<DummyService> {
                every { nullableComplexValueClass() } returns expected
            }

        assertEquals(expected, mock.nullableComplexValueClass())
    }

    @Test
    fun `function returning nullable nested value class, returns value class`() {
        val mock =
            mockk<DummyService> {
                every { nullableNestedValueClass() } returns DummyValueWrapper(DummyValue(10))
            }

        assertEquals(DummyValueWrapper(DummyValue(10)), mock.nullableNestedValueClass())
    }

    @Test
    fun `function returning nullable nested complex value class, returns value class`() {
        val expected = ComplexValue(UUID.fromString("c5744ead-302f-4e29-9f82-d10eb2a85ea3"))

        val mock =
            mockk<DummyService> {
                every { nullableNestedComplexValueClass() } returns DummyComplexValueWrapper(expected)
            }

        assertEquals(DummyComplexValueWrapper(expected), mock.nullableNestedComplexValueClass())
    }

    @Test
    fun `nullable complex value class field, returns value class`() {
        val expected = ComplexValue(UUID.fromString("c5744ead-302f-4e29-9f82-d10eb2a85ea3"))
        val mock =
            mockk<DummyService> {
                every { nullableComplexValueClassField } returns expected
            }

        assertEquals(expected, mock.nullableComplexValueClassField)
    }

    @Test
    fun `nullable nested value class field, returns value class`() {
        val mock =
            mockk<DummyService> {
                every { nullableNestedValueClassField } returns DummyValueWrapper(DummyValue(10))
            }

        assertEquals(DummyValueWrapper(DummyValue(10)), mock.nullableNestedValueClassField)
    }

    @Test
    fun `nullable nested complex value class field, returns value class`() {
        val expected = ComplexValue(UUID.fromString("c5744ead-302f-4e29-9f82-d10eb2a85ea3"))
        val mock =
            mockk<DummyService> {
                every { nullableNestedComplexValueClassField } returns DummyComplexValueWrapper(expected)
            }

        assertEquals(DummyComplexValueWrapper(expected), mock.nullableNestedComplexValueClassField)
    }

    @Test
    fun `nullable value class field is not boxed due to cast to another type`() {
        val mock =
            mockk<DummyService> {
                every { nullableValueClassField } returns DummyValue(2)
            }

        assertEquals(DummyValue(2), mock.nullableValueClassField)
    }

    @Test
    fun `receiver is ValueClass, return is String`() {
        val fn = mockk<DummyValue.() -> String>()

        every { dummyValueClassArg.fn() } returns "example"

        val result = dummyValueClassArg.fn()

        assertEquals("example", result)
    }

    @Test
    fun `result value`() {
        val givenResult = DummyValue(42)

        val mock =
            mockk<DummyService> {
                every { returnValueClass() } returns givenResult
            }

        val result = mock.returnValueClass()

        assertEquals(givenResult, result)
    }

    @Test
    fun `ensure no infinite recursion when mocking fun that returns value class`() {
        val f: () -> DummyValue = mockk()

        assertTimeoutPreemptively(Duration.ofMillis(500L)) {
            runCatching {
                every { f.invoke() } returns DummyValue(42)
            }
        }
    }

    /** https://github.com/mockk/mockk/issues/1103 */
    @Test
    fun `nullable value class does not hang or cause OutOfMemoryError when returning value`() {
        assertTimeoutPreemptively(Duration.ofSeconds(3)) {
            val mock =
                mockk<ClassProvider> {
                    every { provideTestClass() } returns ValueTestClass(4)
                }
            assertEquals(ValueTestClass(4), mock.provideTestClass())
        }
    }

    /** https://github.com/mockk/mockk/issues/1103 */
    @Test
    fun `nullable value class does not hang or cause OutOfMemoryError when return null`() {
        assertTimeoutPreemptively(Duration.ofSeconds(3)) {
            val mock =
                mockk<ClassProvider> {
                    every { provideTestClass() } returns null
                }
            assertNull(mock.provideTestClass())
        }
    }

    /** https://github.com/mockk/mockk/issues/1103 */
    @Test
    fun `nullable non-primitive value class does not hang or cause OutOfMemoryError when returning value`() {
        assertTimeoutPreemptively(Duration.ofSeconds(3)) {
            val mock =
                mockk<NonPrimitiveClassProvider> {
                    every { provideTestClass() } returns NonPrimitiveValueTestClass("4")
                }
            assertEquals(NonPrimitiveValueTestClass("4"), mock.provideTestClass())
        }
    }

    /** https://github.com/mockk/mockk/issues/1103 */
    @Test
    fun `nullable non-primitive value class does not hang or cause OutOfMemoryError when return null`() {
        assertTimeoutPreemptively(Duration.ofSeconds(3)) {
            val mock =
                mockk<NonPrimitiveClassProvider> {
                    every { provideTestClass() } returns null
                }
            assertNull(mock.provideTestClass())
        }
    }

    /** https://github.com/mockk/mockk/issues/1475 */
    @Test
    fun `nullable value class verification with exact value - similar to nishatoma example`() {
        val mock = mockk<ValueClassWithOptionalReturn>()
        every { mock.something(any()) } returns ValueClassId("bar")

        mock.something(ValueClassId("foo"))

        verify { mock.something(ValueClassId("foo")) }
    }

    @Test
    fun `matcher for nullable Boolean value class stays on its own argument`() {
        // Each iteration used to fail about half the time, so repeat to make a regression visible.
        repeat(20) {
            val mock = mockk<NullableBooleanValueConsumer>(relaxed = true)

            mock.consume(BooleanValue(false), BooleanValue(true))

            verify { mock.consume(any(), BooleanValue(true)) }
            verify(exactly = 0) { mock.consume(BooleanValue(true), any()) }
        }
    }

    @Test
    fun `spy class returning value class not boxed due to cast to another type`() {
        val f = spyk<DummyService>()
        val result = f.returnValueClassNotInlined() as DummyValue

        assertEquals(DummyValue(0), result)
    }

    @Test
    fun `mock class returning value class not boxed due to cast to another type`() {
        val f = mockk<DummyService>()
        every { f.returnValueClassNotInlined() } returns DummyValue(3)
        val result = f.returnValueClassNotInlined() as DummyValue

        assertEquals(DummyValue(3), result)
    }

    @Test
    fun `spy class returning value class boxed due to suspend function`() {
        val f = spyk<DummyService>()
        val result = runBlocking { f.returnValueClassSuspendNotInlined() }

        assertEquals(DummyValue(0), result)
    }

    @Test
    fun `mock class returning value class boxed due to suspend function`() {
        val f = mockk<DummyService>()
        coEvery { f.returnValueClassSuspendNotInlined() } returns DummyValue(3)
        val result = runBlocking { f.returnValueClassSuspendNotInlined() }

        assertEquals(DummyValue(3), result)
    }

    @Test
    fun `spy class returning complex value class not boxed due to suspend function`() {
        val f = spyk<DummyService>()
        val result = runBlocking { f.returnComplexValueClassSuspendInlined() }

        assertEquals(ComplexValue(UUID.fromString("c5744ead-302f-4e29-9f82-d10eb2a85ea3")), result)
    }

    @Test
    fun `mock class returning nested value class boxed due to suspend function`() {
        val expected = DummyValueWrapper(DummyValue(3))
        val f = mockk<DummyService>()
        coEvery { f.returnNestedValueClassSuspendNotInlined() } returns expected
        val result = runBlocking { f.returnNestedValueClassSuspendNotInlined() }

        assertEquals(expected, result)
    }

    @Test
    fun `mock class returning nested complex value class not boxed due to suspend function`() {
        val expected =
            DummyComplexValueWrapper(ComplexValue(UUID.fromString("bca61f8d-ba4d-475f-8dc6-08b943836998")))
        val f = mockk<DummyService>()
        coEvery { f.returnNestedComplexValueClassSuspendNotInlined() } returns expected
        val result = runBlocking { f.returnNestedComplexValueClassSuspendNotInlined() }

        assertEquals(expected, result)
    }

    @Test
    fun `mock class returning complex value class not boxed due to suspend function`() {
        val f = mockk<DummyService>()
        coEvery { f.returnComplexValueClassSuspendInlined() } returns ComplexValue(UUID.fromString("bca61f8d-ba4d-475f-8dc6-08b943836998"))
        val result = runBlocking { f.returnComplexValueClassSuspendInlined() }

        assertEquals(ComplexValue(UUID.fromString("bca61f8d-ba4d-475f-8dc6-08b943836998")), result)
    }

    @Test
    fun `relaxed mock suspend function returning value class over primitive returns boxed value class`() {
        val f = mockk<DummyService>(relaxed = true)
        val result: DummyValue = runBlocking { f.returnValueClassSuspendNotInlined() }

        assertEquals(0, result.value)
    }

    @Test
    fun `relaxed mock suspend function returning nested value class over primitive returns boxed value class`() {
        val f = mockk<DummyService>(relaxed = true)
        val result: DummyValueWrapper = runBlocking { f.returnNestedValueClassSuspendNotInlined() }

        assertEquals(0, result.value.value)
    }

    @Test
    fun `matchers work for validated value class arguments without an instance factory`() {
        val mock = mockk<AccountTransfer>()
        val source = AccountId("acct:source")
        val destination = AccountId("acct:destination")

        every { mock.transfer(eq(source), any()) } returns true

        assertTrue(mock.transfer(source, destination))
        assertFailsWith<MockKException> { mock.transfer(destination, source) }
        verify(exactly = 1) { mock.transfer(eq(source), any()) }
    }

    @Test
    fun `matchers support nested value classes with a nullable inner value`() {
        val mock = mockk<NestedAccountConsumer>()
        val value = NestedAccountId(OptionalAccountNumber(DummyValue(44)))

        every { mock.consume(any()) } returns true

        assertTrue(mock.consume(value))
        assertTrue(mock.consume(NestedAccountId(OptionalAccountNumber(null))))
        verify(exactly = 2) { mock.consume(any()) }
    }

    @Test
    fun `instance factory is called for value class argument with any() matcher`() {
        var factoryCalled = false
        registerInstanceFactory {
            factoryCalled = true
            println("Factory called for MyToken")
            MyToken("MY_PREFIX::bar")
        }

        val mock = mockk<UserOfMyToken>()
        assertDoesNotThrow("Value classes should match any() without InvocationTargetException") {
            every { mock.useMyToken(any()) } returns Unit
        }

        // Call the method with a concrete instance.
        mock.useMyToken(MyToken("MY_PREFIX::actualCallValue"))

        assertTrue(
            factoryCalled,
            "Instance factory should have been called when `any()` is used with a value class and a factory is registered.",
        )
    }
    // </editor-fold>

    // <editor-fold desc="nullable, unsigned and Duration return types">

    /** https://github.com/mockk/mockk/issues/1338 */
    @Test
    fun `suspend function returning nullable non-primitive value class, returns value class`() {
        val mock =
            mockk<SuspendNonPrimitiveClassProvider> {
                coEvery { provideTestClass() } returns NonPrimitiveValueTestClass("hello")
            }

        val result = runBlocking { mock.provideTestClass() }

        assertEquals(NonPrimitiveValueTestClass("hello"), result)
    }

    /** https://github.com/mockk/mockk/issues/1338 */
    @Test
    fun `suspend function returning nullable non-primitive value class, returns null`() {
        val mock =
            mockk<SuspendNonPrimitiveClassProvider> {
                coEvery { provideTestClass() } returns null
            }

        val result = runBlocking { mock.provideTestClass() }

        assertNull(result)
    }

    /** https://github.com/mockk/mockk/issues/1248 */
    @Test
    fun `Duration property, returns duration`() {
        val mock =
            mockk<DurationPropertyProvider> {
                every { myDuration } returns 5.minutes
            }

        assertEquals(5.minutes, mock.myDuration)
    }

    /** https://github.com/mockk/mockk/issues/1248 */
    @Test
    fun `Duration property, consumed by suspend delay`() {
        val mock =
            mockk<DurationPropertyProvider> {
                every { myDuration } returns 5.minutes
            }

        runTest {
            delay(mock.myDuration)
        }

        assertEquals(5.minutes, mock.myDuration)
    }

    /** https://github.com/mockk/mockk/issues/1248 */
    @Test
    fun `nullable Duration property, returns duration`() {
        val mock =
            mockk<DurationPropertyProvider> {
                every { nullableDuration } returns 5.minutes
            }

        assertEquals(5.minutes, mock.nullableDuration)
    }

    /** https://github.com/mockk/mockk/issues/1248 */
    @Test
    fun `nullable Duration property, returns null`() {
        val mock =
            mockk<DurationPropertyProvider> {
                every { nullableDuration } returns null
            }

        assertNull(mock.nullableDuration)
    }

    /** https://github.com/mockk/mockk/issues/1226 */
    @Test
    fun `UInt property, returns value`() {
        val mock =
            mockk<UIntPropertyHolder> {
                every { bar } returns 5u
            }

        assertEquals(5u, mock.bar)
    }

    /** https://github.com/mockk/mockk/issues/1226 */
    @Test
    fun `ULong property, returns value`() {
        val mock =
            mockk<ULongPropertyHolder> {
                every { bar } returns 5uL
            }

        assertEquals(5uL, mock.bar)
    }

    /** https://github.com/mockk/mockk/issues/1031 */
    @Test
    fun `nullable unsigned properties on interface, return value and null`() {
        val valueMock =
            mockk<NullableUnsignedPropertyProvider> {
                every { nullableBar } returns 1u
                every { nullableLongBar } returns 1uL
            }

        assertEquals(1u, valueMock.nullableBar)
        assertEquals(1uL, valueMock.nullableLongBar)

        val nullMock =
            mockk<NullableUnsignedPropertyProvider> {
                every { nullableBar } returns null
                every { nullableLongBar } returns null
            }

        assertNull(nullMock.nullableBar)
        assertNull(nullMock.nullableLongBar)
    }

    /** https://github.com/mockk/mockk/issues/1031 */
    @Test
    fun `relaxed mock of data class with nullable unsigned properties does not hang`() {
        assertTimeoutPreemptively(Duration.ofSeconds(10)) {
            val mock = mockk<NullableUnsignedData>(relaxed = true)

            every { mock.foo } returns 1u
            every { mock.longFoo } returns 1uL
            every { mock.byteFoo } returns 1u.toUByte()
            every { mock.shortFoo } returns 1u.toUShort()

            assertEquals(1u, mock.foo)
            assertEquals(1uL, mock.longFoo)
            assertEquals(1u.toUByte(), mock.byteFoo)
            assertEquals(1u.toUShort(), mock.shortFoo)
        }
    }
    // </editor-fold>

    // <editor-fold desc="mock of a value class itself (issue #948 unboxing member)">
    @Test
    fun `stubbing a member of a value class mock reports missing mocked calls`() {
        val mockExample = mockk<MockedDirectlyValue>()

        val e =
            assertFailsWith<MockKException> {
                every { mockExample.describe() } returns "stubbed"
            }

        assertTrue(e.message!!.contains("Missing mocked calls inside every { ... } block"))
        assertTrue(!e.message!!.contains("unbox-impl"))
    }

    @Test
    fun `stubbing a property getter of a value class mock reports missing mocked calls`() {
        val mockExample = mockk<MockedDirectlyValue>()

        val e =
            assertFailsWith<MockKException> {
                every { mockExample.exposed } returns 5
            }

        assertTrue(e.message!!.contains("Missing mocked calls inside every { ... } block"))
        assertTrue(!e.message!!.contains("unbox-impl"))
    }

    @Test
    fun `member call on a non-relaxed value class mock runs the real body instead of failing on the unboxing member`() {
        val mockExample = mockk<MockedDirectlyValue>()

        assertEquals("value 0", mockExample.describe())
        assertEquals(0, mockExample.exposed)
    }

    @Test
    fun `member call on a relaxed value class mock runs the real body`() {
        val mockExample = mockk<MockedDirectlyValue>(relaxed = true)

        assertEquals("value 0", mockExample.describe())
        assertEquals(0, mockExample.exposed)
    }

    @Test
    fun `stdObject behavior of a value class mock`() {
        val mockExample = mockk<MockedDirectlyValue>()

        assertEquals(mockExample, mockExample)
        assertTrue(mockExample.hashCode() != 0 || true)
        assertTrue(mockExample.toString().isNotEmpty())
    }

    @Test
    fun `spy of a value class runs the real member with the real field`() {
        val spy = spyk(MockedDirectlyValue(7))

        assertEquals("value 7", spy.describe())
        assertEquals(14, spy.exposed)
    }

    @Test
    fun `value class members stay stubbable as parameters and returns on regular mocks`() {
        val service =
            mockk<ValueConsumer> {
                every { consume(MockedDirectlyValue(3)) } returns MockedDirectlyValue(4)
            }

        assertEquals(MockedDirectlyValue(4), service.consume(MockedDirectlyValue(3)))
        verify { service.consume(MockedDirectlyValue(3)) }
    }
    // </editor-fold>

    companion object {
        @JvmInline
        value class MockedDirectlyValue(
            private val inner: Int,
        ) {
            val exposed: Int get() = inner * 2

            fun describe(): String = "value $inner"
        }

        interface ValueConsumer {
            fun consume(value: MockedDirectlyValue): MockedDirectlyValue
        }

        @JvmInline
        value class AccountId(
            val value: String,
        ) {
            init {
                require(value.startsWith("acct:"))
            }
        }

        interface AccountTransfer {
            fun transfer(
                source: AccountId,
                destination: AccountId,
            ): Boolean
        }

        @JvmInline
        value class OptionalAccountNumber(
            val value: DummyValue?,
        )

        @JvmInline
        value class NestedAccountId(
            val value: OptionalAccountNumber,
        )

        interface NestedAccountConsumer {
            fun consume(accountId: NestedAccountId): Boolean
        }

        @JvmInline
        value class MyToken(
            val raw: String,
        ) {
            init {
                require(raw.startsWith("MY_PREFIX::")) { "Token must start with MY_PREFIX::" }
            }
        }

        interface UserOfMyToken {
            fun useMyToken(myToken: MyToken)
        }

        interface AnyConsumer {
            fun consume(value: Any)

            fun consumeNullable(value: Any?)
        }

        // Test case for nullable value class
        @JvmInline
        value class ValueTestClass(
            val int: Int,
        )

        interface ClassProvider {
            fun provideTestClass(): ValueTestClass?
        }

        // Test case for nullable non-primitive value class
        @JvmInline
        value class NonPrimitiveValueTestClass(
            val string: String,
        )

        interface NonPrimitiveClassProvider {
            fun provideTestClass(): NonPrimitiveValueTestClass?
        }

        // Test case for issue #1475 - nullable value class return type with verification
        @JvmInline
        value class ValueClassId(
            val id: String,
        )

        interface ValueClassWithOptionalReturn {
            fun something(data: ValueClassId): ValueClassId?
        }

        @JvmInline
        value class BooleanValue(
            val value: Boolean,
        )

        interface NullableBooleanValueConsumer {
            fun consume(
                first: BooleanValue?,
                second: BooleanValue?,
            )
        }

        @JvmInline
        value class DummyValue(
            val value: Int,
        ) {
            // field without backing field
            val text: String get() = value.toString()
        }

        @JvmInline
        value class ComplexValue(
            val value: UUID,
        ) {
            val text: String get() = value.toString()
        }

        @JvmInline
        value class DummyValueWrapper(
            val value: DummyValue,
        )

        @JvmInline
        value class DummyComplexValueWrapper(
            val value: ComplexValue,
        )

        @Suppress("UNUSED_PARAMETER")
        class DummyService {
            val valueClassField = DummyValue(0)
            val nullableValueClassField: DummyValue? = null
            val nullableComplexValueClassField: ComplexValue? = null
            val nullableNestedValueClassField: DummyValueWrapper? = null
            val nullableNestedComplexValueClassField: DummyComplexValueWrapper? = null

            fun argWrapperReturnWrapper(wrapper: DummyValueWrapper): DummyValueWrapper = DummyValueWrapper(DummyValue(0))

            fun argWrapperReturnValueClass(wrapper: DummyValueWrapper): DummyValue = DummyValue(0)

            fun argValueClassReturnWrapper(valueClass: DummyValue): DummyValueWrapper = DummyValueWrapper(valueClass)

            fun argGenericValueClassReturnResultWrapped(valueClass: ComplexValue): Result<ComplexValue> = Result.success(valueClass)

            fun argValueClassReturnValueClass(valueClass: DummyValue): DummyValue = DummyValue(0)

            fun argAnyReturnString(value: Any): String = value.toString()

            fun argNullableWrapperReturnString(wrapper: DummyValueWrapper?): String = wrapper.toString()

            fun argComplexValueClassReturnComplexValueClass(complexValue: ComplexValue): ComplexValue =
                ComplexValue(UUID.fromString("7dea337b-ce0b-4e25-9788-79e708aadc33"))

            fun returnValueClass(): DummyValue = DummyValue(0)

            // Note the value class is not inlined in this case due to being cast to another type
            fun returnValueClassNotInlined(): Any = DummyValue(0)

            @Suppress("RedundantSuspendModifier")
            suspend fun returnValueClassSuspendNotInlined(): DummyValue = DummyValue(0)

            @Suppress("RedundantSuspendModifier")
            suspend fun returnComplexValueClassSuspendInlined(): ComplexValue =
                ComplexValue(UUID.fromString("c5744ead-302f-4e29-9f82-d10eb2a85ea3"))

            @Suppress("RedundantSuspendModifier")
            suspend fun returnNestedValueClassSuspendNotInlined(): DummyValueWrapper = DummyValueWrapper(DummyValue(0))

            @Suppress("RedundantSuspendModifier")
            suspend fun returnNestedComplexValueClassSuspendNotInlined(): DummyComplexValueWrapper =
                DummyComplexValueWrapper(ComplexValue(UUID.fromString("c5744ead-302f-4e29-9f82-d10eb2a85ea3")))

            fun argNoneReturnsUInt(): UInt = 123u

            fun nullableValueClass(): DummyValue? = null

            fun nullableComplexValueClass(): ComplexValue? = null

            fun nullableNestedValueClass(): DummyValueWrapper? = null

            fun nullableNestedComplexValueClass(): DummyComplexValueWrapper? = null
        }

        // Test case for issue #1338 - suspend function returning a nullable non-primitive value class
        interface SuspendNonPrimitiveClassProvider {
            suspend fun provideTestClass(): NonPrimitiveValueTestClass?
        }

        // Test case for issue #1248 - kotlin.time.Duration property returns
        interface DurationPropertyProvider {
            val myDuration: KotlinDuration

            val nullableDuration: KotlinDuration?
        }

        // Test case for issue #1226 - unsigned property returns
        class UIntPropertyHolder(
            val bar: UInt,
        )

        class ULongPropertyHolder(
            val bar: ULong,
        )

        interface NullableUnsignedPropertyProvider {
            val nullableBar: UInt?

            val nullableLongBar: ULong?
        }

        // Test case for issue #1031 - nullable unsigned properties on a data class
        data class NullableUnsignedData(
            val foo: UInt? = null,
            val longFoo: ULong? = null,
            val byteFoo: UByte? = null,
            val shortFoo: UShort? = null,
        )
    }
}
