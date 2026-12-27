package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * `fieldValue` and `value` for properties with a value-class type.
 */
class ValueClassBackingFieldTest {
    @JvmInline
    value class Count(
        val value: Int,
    )

    @JvmInline
    value class Name(
        val value: String,
    )

    class Settings {
        var count = Count(1)
        var name = Name("a")
        var optionalCount: Count? = Count(1)
        var optionalName: Name? = Name("a")
        var result: Result<Int> = Result.success(1)
    }

    interface Counter {
        var count: Count
    }

    private val spy = spyk(Settings())

    @Test
    fun `fieldValue reads a value class`() {
        every { spy.count } answers { Count(fieldValue.value + 10) }
        every { spy.name } answers { Name(fieldValue.value + "b") }
        every { spy.optionalCount } answers { Count(fieldValue!!.value + 10) }
        every { spy.optionalName } answers { Name(fieldValue!!.value + "b") }
        every { spy.result } answers { Result.success(fieldValue.getOrThrow() + 10) }

        assertEquals(Count(11), spy.count)
        assertEquals(Name("ab"), spy.name)
        assertEquals(Count(11), spy.optionalCount)
        assertEquals(Name("ab"), spy.optionalName)
        assertEquals(Result.success(11), spy.result)
    }

    @Test
    fun `fieldValue and value set a value class`() {
        every { spy.count = any() } propertyType Count::class answers { fieldValue = Count(fieldValue.value + value.value) }
        every { spy.name = any() } propertyType Name::class answers { fieldValue = value }
        every { spy.optionalCount = any() } nullablePropertyType Count::class answers { fieldValue = value }
        every { spy.optionalName = any() } nullablePropertyType Name::class answers { fieldValue = value }
        every { spy.result = any() } propertyType Result::class answers { fieldValue = value }

        spy.count = Count(5)
        spy.name = Name("b")
        spy.optionalCount = Count(5)
        spy.optionalName = Name("b")
        spy.result = Result.success(5)

        assertEquals(Count(6), spy.count)
        assertEquals(Name("b"), spy.name)
        assertEquals(Count(5), spy.optionalCount)
        assertEquals(Name("b"), spy.optionalName)
        assertEquals(Result.success(5), spy.result)
    }

    @Test
    fun `fieldValue sets a nullable value class to null`() {
        every { spy.optionalCount = isNull() } nullablePropertyType Count::class answers { fieldValue = value }
        every { spy.optionalName = isNull() } nullablePropertyType Name::class answers { fieldValue = value }

        spy.optionalCount = null
        spy.optionalName = null

        assertNull(spy.optionalCount)
        assertNull(spy.optionalName)
    }

    @Test
    fun `value is a value class without a backing field`() {
        val counter = mockk<Counter>()
        val values = mutableListOf<Count>()
        every { counter.count = any() } propertyType Count::class answers { values += value }

        counter.count = Count(2)

        assertEquals(listOf(Count(2)), values)
    }
}
