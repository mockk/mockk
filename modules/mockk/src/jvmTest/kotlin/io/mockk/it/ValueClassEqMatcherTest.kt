package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Equality of value classes passed to a parameter of a supertype.
 *
 * Such a parameter receives the value class itself, not its underlying value, so two value classes
 * that wrap the same value are different arguments.
 */
class ValueClassEqMatcherTest {
    interface EntityId

    @JvmInline
    value class UserId(
        val value: Long,
    ) : EntityId

    @JvmInline
    value class OrderId(
        val value: Long,
    ) : EntityId

    @JvmInline
    value class AdminId(
        val id: UserId?,
    )

    interface Repository {
        fun delete(id: EntityId): String

        fun update(
            sql: String,
            vararg args: Any?,
        ): Int

        fun find(id: UserId): String

        fun findAdmin(id: AdminId): String
    }

    @Test
    fun verifyRejectsAnotherValueClassWithTheSameValue() {
        val repository = mockk<Repository>(relaxed = true)

        repository.delete(OrderId(1))

        assertFailsWith<AssertionError> { verify { repository.delete(UserId(1)) } }
        verify(exactly = 0) { repository.delete(UserId(1)) }
        verify { repository.delete(neq(UserId(1))) }
        verify { repository.delete(OrderId(1)) }
    }

    @Test
    fun verifyRejectsAValueClassInsteadOfItsValue() {
        val repository = mockk<Repository>(relaxed = true)

        repository.update("DELETE FROM users WHERE id = ?", UserId(1))

        assertFailsWith<AssertionError> { verify { repository.update(any(), 1L) } }
        verify { repository.update(any(), UserId(1)) }
    }

    @Test
    fun stubsAreChosenByTheValueClass() {
        val repository = mockk<Repository>()
        every { repository.delete(UserId(1)) } returns "user"
        every { repository.delete(OrderId(1)) } returns "order"

        assertEquals("user", repository.delete(UserId(1)))
        assertEquals("order", repository.delete(OrderId(1)))
    }

    @Test
    fun eqMatchesValueClassParameters() {
        val repository = mockk<Repository>()
        every { repository.find(eq(UserId(1))) } returns "user"
        every { repository.findAdmin(eq(AdminId(UserId(1)))) } returns "admin"

        assertEquals("user", repository.find(UserId(1)))
        assertEquals("admin", repository.findAdmin(AdminId(UserId(1))))
    }
}
