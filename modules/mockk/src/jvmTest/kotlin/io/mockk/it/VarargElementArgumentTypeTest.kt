package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A typed matcher given for one element of a vararg must not match an element of another type,
 * the same as a top-level typed matcher, instead of throwing a ClassCastException.
 */
class VarargElementArgumentTypeTest {
    interface Sink {
        fun accept(vararg values: Any): Int
    }

    private val sink =
        mockk<Sink> {
            every { accept(*anyVararg()) } returns 0
        }

    @Test
    fun typedLambdaDoesNotGetAnElementOfAnotherType() {
        every { sink.accept(match<String> { it.startsWith("a") }) } returns 1

        assertEquals(1, sink.accept("abc"))
        assertEquals(0, sink.accept(5))
    }

    @Test
    fun comparisonDoesNotGetAnElementOfAnotherType() {
        every { sink.accept(more(5), any()) } returns 1

        assertEquals(1, sink.accept(7, "x"))
        assertEquals(0, sink.accept(3, "x"))
        assertEquals(0, sink.accept("text", "x"))
    }

    @Test
    fun elementMatcherBeforeTheVarargPartDoesNotGetAnElementOfAnotherType() {
        every { sink.accept(match<String> { it.startsWith("a") }, *anyVararg()) } returns 1

        assertEquals(1, sink.accept("abc", 1))
        assertEquals(0, sink.accept(1, "abc"))
    }

    @Test
    fun elementMatcherAfterTheVarargPartDoesNotGetAnElementOfAnotherType() {
        every { sink.accept(*anyVararg(), match<String> { it.startsWith("a") }) } returns 1

        assertEquals(1, sink.accept(1, "abc"))
        assertEquals(0, sink.accept("abc", 1))
    }

    @Test
    fun slotDoesNotCaptureAnElementOfAnotherType() {
        val text = slot<String>()
        every { sink.accept(capture(text)) } returns 1

        assertEquals(1, sink.accept("abc"))
        assertEquals(0, sink.accept(5))
        assertEquals("abc", text.captured)
    }
}
