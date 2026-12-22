package io.mockk.it

import io.mockk.coEvery
import io.mockk.every
import io.mockk.it.StaticInitializerCalls.Dependency
import io.mockk.it.StaticInitializerCalls.Factory
import io.mockk.it.StaticInitializerCalls.Returned
import io.mockk.it.StaticInitializerCalls.StubbedInCoroutine
import io.mockk.it.StaticInitializerCalls.StubbedWithMatcher
import io.mockk.it.StaticInitializerCalls.StubbedWithValue
import io.mockk.it.StaticInitializerCalls.Verified
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * The first use of a class inside an `every` or `verify` block runs its static initializer.
 * The calls the initializer makes to mocks are not part of the block: they have to be answered
 * and not recorded.
 */
class StaticInitializerInRecordedBlockTest {
    @BeforeEach
    fun setUp() {
        mockkStatic(Dependency::class)
        every { Dependency.name() } returns "stubbed"
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(
            Dependency::class,
            StubbedWithMatcher::class,
            StubbedWithValue::class,
            StubbedInCoroutine::class,
            Verified::class,
        )
    }

    @Test
    fun `every with a matcher ignores the calls of the static initializer`() {
        mockkStatic(StubbedWithMatcher::class)

        every { StubbedWithMatcher.greet(any()) } returns "hello"

        assertEquals("hello", StubbedWithMatcher.greet(3))
        assertEquals("stubbed", StubbedWithMatcher.initializedWith())
        assertEquals("stubbed", Dependency.name())
    }

    @Test
    fun `every without matchers ignores the calls of the static initializer`() {
        mockkStatic(StubbedWithValue::class)

        every { StubbedWithValue.greet(3) } returns "hello"

        assertEquals("hello", StubbedWithValue.greet(3))
        assertEquals("stubbed4", StubbedWithValue.greet(4))
        assertEquals("stubbed", StubbedWithValue.initializedWith())
        assertEquals("stubbed", Dependency.name())
    }

    @Test
    fun `coEvery ignores the calls of the static initializer`() {
        mockkStatic(StubbedInCoroutine::class)

        coEvery { StubbedInCoroutine.greet(any()) } returns "hello"

        assertEquals("hello", StubbedInCoroutine.greet(3))
        assertEquals("stubbed", StubbedInCoroutine.initializedWith())
    }

    @Test
    fun `verify ignores the calls of the static initializer`() {
        mockkStatic(Verified::class)

        verify(exactly = 0) { Verified.greet(any()) }

        assertEquals("stubbed", Verified.initializedWith())
        verify(exactly = 1) { Dependency.name() }
    }

    @Test
    fun `the static initializer of the type a recorded call returns is ignored`() {
        val factory = mockk<Factory>()

        every { factory.create(any()).greet(any()) } returns "hello"

        assertEquals("hello", factory.create(1).greet(3))
        assertEquals("stubbed", Returned.initializedWith())
    }

    @Test
    fun `mocks can be stubbed by a static initializer that runs in a recorded block`() {
        val factory = mockk<(String) -> String>()

        every { factory(StubsItsOwnMock.name) } returns "hello"

        assertEquals("hello", factory("own"))
        assertEquals("own", StubsItsOwnMock.mock(7))
    }

    private object StubsItsOwnMock {
        val mock = mockk<(Int) -> String> { every { this@mockk(any()) } returns "own" }
        val name = mock(1)
    }
}
