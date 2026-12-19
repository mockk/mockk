package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Stubbing a call whose generic return type is a value class.
 *
 * The recorded call returns a temporary mock of the value class, and the block unboxes it with
 * the synthetic `unbox-impl` method. That unboxing was recorded as a call chained on the
 * temporary mock, so the answer went to `unbox-impl` instead of the stubbed call.
 */
class ValueClassGenericReturnTest {
    @JvmInline
    value class Amount(
        val value: Int,
    )

    @JvmInline
    value class Tag(
        val value: String,
    )

    @JvmInline
    value class OptionalTag(
        val value: String?,
    )

    @JvmInline
    value class NestedTag(
        val tag: OptionalTag,
    )

    @JvmInline
    value class Box<T>(
        val value: T,
    )

    interface Repository<T> {
        fun get(): T

        fun find(id: Int): T
    }

    interface Transaction {
        fun <T> execute(block: () -> T): T

        fun <T> echo(value: T): T
    }

    @Test
    fun classTypeParameterReturnsTheStubbedValue() {
        val repository = mockk<Repository<Amount>>()
        every { repository.get() } returns Amount(1)

        val result: Any? = repository.get()

        assertTrue(result == Amount(1), "result: $result")
    }

    @Test
    fun classTypeParameterAnswersFromTheArguments() {
        val repository = mockk<Repository<Amount>>()
        every { repository.find(any()) } answers { Amount(firstArg<Int>() * 10) }

        assertEquals(Amount(30), repository.find(3))
    }

    @Test
    fun referenceBackedClassTypeParameterReturnsTheStubbedValue() {
        val repository = mockk<Repository<Tag>>()
        every { repository.get() } returns Tag("one")

        val result: Any? = repository.get()

        assertTrue(result == Tag("one"), "result: $result")
    }

    @Test
    fun functionTypeParameterPreservesNullPayload() {
        val transaction = mockk<Transaction>()
        every { transaction.execute<OptionalTag>(any()) } returns OptionalTag(null)

        val result: OptionalTag = transaction.execute { OptionalTag(null) }

        assertEquals(OptionalTag(null), result)
    }

    @Test
    fun classTypeParameterDistinguishesNullPayloadFromNullReference() {
        val repository = mockk<Repository<OptionalTag?>>()
        every { repository.find(1) } returns OptionalTag(null)
        every { repository.find(2) } returns null

        assertEquals(OptionalTag(null), repository.find(1))
        assertNull(repository.find(2))
    }

    @Test
    fun nestedValueClassPreservesNullPayload() {
        val repository = mockk<Repository<NestedTag>>()
        every { repository.get() } returns NestedTag(OptionalTag(null))

        assertEquals(NestedTag(OptionalTag(null)), repository.get())
    }

    @Test
    fun genericValueClassPreservesNullPayload() {
        val repository = mockk<Repository<Box<String?>>>()
        every { repository.get() } returns Box<String?>(null)

        assertEquals(Box<String?>(null), repository.get())
    }

    @Test
    fun functionTypeParameterAnswersFromTheArguments() {
        val transaction = mockk<Transaction>()
        every { transaction.execute<Amount>(any()) } answers { firstArg<() -> Amount>()() }

        assertEquals(Amount(2), transaction.execute { Amount(2) })
    }

    @Test
    fun functionTypeParameterReturnsTheArgument() {
        val transaction = mockk<Transaction>()
        every { transaction.echo<Amount>(any()) } returnsArgument 0

        assertEquals(Amount(5), transaction.echo(Amount(5)))
    }

    @Test
    fun verificationCountsTheCallOnce() {
        val repository = mockk<Repository<Amount>>()
        every { repository.get() } returns Amount(1)

        repository.get()

        verify(exactly = 1) { repository.get() }
    }
}
