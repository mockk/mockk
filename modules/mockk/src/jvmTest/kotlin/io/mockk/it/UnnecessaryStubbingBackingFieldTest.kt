package io.mockk.it

import io.mockk.checkUnnecessaryStub
import io.mockk.every
import io.mockk.lenient
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Regression tests for unnecessary stubbing detection when a getter stub works through
 * the backing field, see https://github.com/mockk/mockk/issues/1345
 */
class UnnecessaryStubbingBackingFieldTest {
    data class Multiplier(
        val value: Int,
    )

    class Calculator(
        val multiplier: Multiplier,
    ) {
        fun multiply(a: Int): Int = a * multiplier.value
    }

    class Limits(
        val limit: Int,
    ) {
        fun getLimit(region: String): Int = region.length

        fun defaultLimit(): Int = limit
    }

    interface Settings {
        val size: Int
        val isActive: Boolean
        val child: Settings
    }

    @Test
    fun `stubbing a get method with arguments does not overwrite a property with the same name`() {
        val limits = mockk<Limits>()
        every { limits.limit } returns 9
        every { limits.defaultLimit() } answers { callOriginal() }
        every { limits.getLimit("UK") } returns 7

        assertEquals(9, limits.defaultLimit())
        assertFailsWith<AssertionError> { checkUnnecessaryStub(limits) }

        assertEquals(7, limits.getLimit("UK"))
        checkUnnecessaryStub(limits)
    }

    @Test
    fun `an intermediate getter without a backing field respects the lenient block`() {
        val settings = mockk<Settings>()
        lenient { every { settings.child.size } returns 3 }

        checkUnnecessaryStub(settings)

        every { settings.isActive } returns true
        assertFailsWith<AssertionError> { checkUnnecessaryStub(settings) }
        assertTrue(settings.isActive)
        checkUnnecessaryStub(settings)
    }

    @Test
    fun `constant getter stubs without backing fields are unused until read`() {
        val settings = mockk<Settings>()
        every { settings.size } returns 3

        assertFailsWith<AssertionError> { checkUnnecessaryStub(settings) }
        assertEquals(3, settings.size)
        checkUnnecessaryStub(settings)

        every { settings.isActive } returns true
        assertFailsWith<AssertionError> { checkUnnecessaryStub(settings) }
        assertTrue(settings.isActive)
        checkUnnecessaryStub(settings)
    }

    /** https://github.com/mockk/mockk/issues/1345 */
    @Test
    fun `getter stub consumed through the backing field is not reported as unnecessary`() {
        val calculator = mockk<Calculator>()
        every { calculator.multiply(2) } answers { callOriginal() }

        val multiplier = mockk<Multiplier>()
        every { calculator.multiplier } returns multiplier
        every { multiplier.value } returns 10

        assertEquals(20, calculator.multiply(2))

        checkUnnecessaryStub(calculator)
        checkUnnecessaryStub(multiplier)
    }

    @Test
    fun `non-constant getter stub that is never intercepted is still reported as unnecessary`() {
        val calculator = mockk<Calculator>()
        val multiplier = mockk<Multiplier>()

        // An answers { ... } stub is not written into the backing field, so it must not
        // be marked as used by the backing field assignment.
        every { calculator.multiplier } answers { multiplier }

        assertFailsWith<AssertionError> {
            checkUnnecessaryStub(calculator)
        }
    }

    @Test
    fun `getter stub used through a direct call is not reported as unnecessary`() {
        val calculator = mockk<Calculator>()
        val multiplier = mockk<Multiplier>()
        every { calculator.multiplier } returns multiplier
        every { multiplier.value } returns 10

        assertEquals(10, calculator.multiplier.value)

        checkUnnecessaryStub(calculator)
        checkUnnecessaryStub(multiplier)
    }
}
