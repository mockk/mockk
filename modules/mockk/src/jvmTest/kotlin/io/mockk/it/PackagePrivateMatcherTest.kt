package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Matchers of a package-private Java type, whose signature value has to be created by a subclass
 * in the same runtime package.
 */
class PackagePrivateMatcherTest {
    class Consumer {
        fun <T : PackagePrivateTypes.Parent> consume(value: T?): Int = if (value == null) 0 else 1
    }

    private val consumer = mockk<Consumer>()

    @Test
    fun `any() of a package-private interface`() {
        every { consumer.consume<PackagePrivateInterface>(any()) } returns 5

        assertEquals(5, consumer.consume(mockk<PackagePrivateInterface>()))
        verify { consumer.consume<PackagePrivateInterface>(any()) }
    }

    @Test
    fun `any() of a package-private abstract class`() {
        every { consumer.consume<PackagePrivateAbstractClass>(any()) } returns 5

        assertEquals(5, consumer.consume(mockk<PackagePrivateAbstractClass>()))
        verify { consumer.consume<PackagePrivateAbstractClass>(any()) }
    }
}
