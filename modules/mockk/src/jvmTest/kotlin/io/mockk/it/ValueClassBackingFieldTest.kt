package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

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

    // The functions read the backing fields without calling the getters
    @Suppress("unused")
    class Request(
        val name: Name,
        val count: Count,
        val optionalName: Name?,
        val optionalCount: Count?,
        val timeout: Duration,
        val result: Result<Int>,
        val isRetry: Count,
        val any: Any,
        internal val host: String,
        internal val internalName: Name,
    ) {
        fun values() = listOf(name, count, optionalName, optionalCount, timeout, result, isRetry, any, host, internalName)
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

    @Test
    fun `a stubbed value class or internal property is seen when the backing field is read directly`() {
        val request = mockk<Request>()
        every { request.values() } answers { callOriginal() }
        every { request.name } returns Name("a")
        every { request.count } returns Count(1)
        every { request.optionalName } returns Name("b")
        every { request.optionalCount } returns Count(2)
        every { request.timeout } returns 4.seconds
        every { request.result } returns Result.success(5)
        every { request.isRetry } returns Count(6)
        every { request.any } returns Count(7)
        every { request.host } returns "localhost"
        every { request.internalName } returns Name("c")

        assertEquals(
            listOf(
                Name("a"),
                Count(1),
                Name("b"),
                Count(2),
                4.seconds,
                Result.success(5),
                Count(6),
                Count(7),
                "localhost",
                Name("c"),
            ),
            request.values(),
        )

        every { request.optionalName } returns null
        every { request.optionalCount } returns null

        assertEquals(listOf(null, null), request.values().slice(2..3))
    }
}
