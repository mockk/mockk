package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * A subtype may override a property with a narrower type. A stub recorded through either
 * signature has to answer a read through the other: both are the same member, and the only
 * difference is the return descriptor the JVM uses for the covariant override.
 *
 * Subclass proxies key their method graph by return type so that real return-type-only
 * overloads stay distinct (#1093). That also splits a covariant override from the supertype
 * member it overrides. These tests pin the two back together.
 */
class CovariantPropertyOverrideTest {
    interface BaseSeries {
        val title: String
    }

    interface Base {
        val series: BaseSeries
        val name: String
    }

    interface SubSeries : BaseSeries {
        override val title: String
    }

    interface Sub : Base {
        override val series: SubSeries
        override val name: String
    }

    open class Named {
        open val label: CharSequence = ""
    }

    abstract class Titled : Named() {
        abstract override val label: String
    }

    private fun viaBase(base: Base): String = base.series.title

    @Test
    fun `chain stub on the subtype is read through the supertype`() {
        val m =
            mockk<Sub>(relaxed = true) {
                every { series.title } returns "x"
            }
        assertEquals("x", viaBase(m))
    }

    @Test
    fun `chain stub on the subtype is read through the subtype`() {
        val m =
            mockk<Sub>(relaxed = true) {
                every { series.title } returns "x"
            }
        assertEquals("x", m.series.title)
    }

    @Test
    fun `direct stub of a covariant property is read through the supertype`() {
        val s = mockk<SubSeries>(relaxed = true)
        val m =
            mockk<Sub>(relaxed = true) {
                every { series } returns s
            }
        assertSame(s, (m as Base).series)
    }

    @Test
    fun `same-type property is read through the supertype`() {
        val m =
            mockk<Sub>(relaxed = true) {
                every { name } returns "n"
            }
        assertEquals("n", (m as Base).name)
    }

    @Test
    fun `stub recorded through the supertype is read through the subtype`() {
        val s = mockk<SubSeries>(relaxed = true)
        val m = mockk<Sub>(relaxed = true)
        every { (m as Base).series } returns s
        assertSame(s, m.series)
    }

    @Test
    fun `call through the supertype is verified against the overriding property`() {
        val s = mockk<SubSeries>(relaxed = true)
        val m = mockk<Sub>(relaxed = true)
        every { m.series } returns s

        (m as Base).series

        verify(exactly = 1) { m.series }
    }

    @Test
    fun `stub on a covariant class override answers a call through the superclass`() {
        val mock = mockk<Titled>()
        every { mock.label } returns "t"

        assertEquals("t", (mock as Named).label)
    }

    @Test
    fun `stub recorded through the superclass answers the covariant class override`() {
        val mock = mockk<Titled>()
        every { (mock as Named).label } returns "t"

        assertEquals("t", mock.label)
    }
}
