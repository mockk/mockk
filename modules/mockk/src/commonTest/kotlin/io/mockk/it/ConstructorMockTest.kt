package io.mockk.it

import io.mockk.AnyTypedMatcher
import io.mockk.ComparingMatcher
import io.mockk.EqMatcher
import io.mockk.FunctionMatcher
import io.mockk.MockKException
import io.mockk.OfTypeMatcher
import io.mockk.SameInstanceMatcher
import io.mockk.checkUnnecessaryStub
import io.mockk.clearAllMocks
import io.mockk.clearConstructorMockk
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.excludeRecords
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.unmockkAll
import io.mockk.unmockkConstructor
import io.mockk.verify
import io.mockk.verifySequence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ConstructorMockTest {
    class ExampleClass {
        val exampleProperty: Int = 1
    }

    interface TokenProvider {
        fun token(): String
    }

    data class MockClsWithRefArg(
        private val action: String,
        private val tokenProvider: TokenProvider,
    ) {
        fun op() = "$action:${tokenProvider.token()}"
    }

    @JvmInline
    value class Amount(
        val value: Int,
    )

    class MockClsWithValueArg(
        private val amount: Amount,
    ) {
        fun op() = amount.value
    }

    data class MockCls(
        private val x: Int = 0,
    ) {
        constructor(x: String) : this(x.toInt())

        fun op(
            a: Int,
            b: Int,
        ) = a + b + x

        fun opList(
            a: Int,
            b: Int,
        ) = listOf(a, b)

        fun chainOp(
            a: Int,
            b: Int,
        ) = MockCls(a + b + x)
    }

    @Test
    fun test1() {
        mockkConstructor(ExampleClass::class)

        every { anyConstructed<ExampleClass>().exampleProperty } returns 0

        assertEquals(0, ExampleClass().exampleProperty)
    }

    @Test
    fun unmockkAllTest() {
        mockkConstructor(ExampleClass::class)
        mockkConstructor(ExampleClass::class)

        every { anyConstructed<ExampleClass>().exampleProperty } returns 0

        assertEquals(0, ExampleClass().exampleProperty)

        unmockkAll()

        // mockkConstructor called multiple times, but unmockkAll should still be able to unmock it
        assertEquals(1, ExampleClass().exampleProperty)

        // Constructor not mocked -> MockkException
        assertFailsWith<MockKException> {
            every { anyConstructed<ExampleClass>().exampleProperty } returns 0
        }
    }

    @Test
    fun simpleTest() {
        mockkConstructor(MockCls::class)

        every { anyConstructed<MockCls>().op(1, 2) } returns 4

        assertEquals(4, MockCls().op(1, 2))

        verify { anyConstructed<MockCls>().op(1, 2) }
    }

    @Test
    fun `anyConstructed verifies calls made before the first stub`() {
        mockkConstructor(MockCls::class) {
            MockCls(10).op(1, 2)
            MockCls(20).op(1, 2)

            verify(exactly = 2) { anyConstructed<MockCls>().op(1, 2) }
            verify(exactly = 1) { constructedWith<MockCls>(EqMatcher(10)).op(1, 2) }
            verifySequence {
                constructedWith<MockCls>(EqMatcher(10)).op(1, 2)
                anyConstructed<MockCls>().op(1, 2)
            }
        }
    }

    @Test
    fun `anyConstructed stubs apply to existing and new instances`() {
        mockkConstructor(MockCls::class) {
            val first = MockCls(10)
            val second = MockCls(20)
            every { anyConstructed<MockCls>().op(1, 2) } returns 7
            every { constructedWith<MockCls>(EqMatcher(10)).op(1, 2) } returns 8

            assertEquals(8, first.op(1, 2))
            assertEquals(7, second.op(1, 2))
            assertEquals(7, MockCls(30).op(1, 2))
            assertEquals(25, second.op(2, 3))
        }
    }

    @Test
    fun `late prototype captures in call order and honors exclusions and clearing`() {
        mockkConstructor(MockCls::class) {
            val first = MockCls(10)
            val second = MockCls(20)
            first.op(1, 0)
            second.op(2, 0)
            first.op(3, 0)

            excludeRecords { anyConstructed<MockCls>().op(2, 0) }
            second.op(2, 0)
            val captured = mutableListOf<Int>()
            verify(exactly = 2) { anyConstructed<MockCls>().op(capture(captured), 0) }
            assertEquals(listOf(1, 3), captured)

            clearConstructorMockk(MockCls::class)
            verify(exactly = 0) { anyConstructed<MockCls>().op(any(), any()) }
        }
    }

    @Test
    fun `verifying and excluding a concrete receiver keeps earlier constructor groups separate`() {
        mockkConstructor(MockCls::class) {
            val early = MockCls(10)
            early.op(1, 2)
            every { anyConstructed<MockCls>().op(1, 2) } returns 7
            val late = MockCls(20)
            late.op(1, 2)

            verifySequence { late.op(1, 2) }
            excludeRecords { late.op(1, 2) }
            verify(exactly = 1) { constructedWith<MockCls>(EqMatcher(10)).op(1, 2) }
            verify(exactly = 1) { anyConstructed<MockCls>().op(1, 2) }
        }
    }

    @Test
    fun cleanAfter() {
        mockkConstructor(MockCls::class)

        every { anyConstructed<MockCls>().op(1, 2) } returns 4

        clearConstructorMockk(MockCls::class)

        assertEquals(3, MockCls().op(1, 2))
    }

    @Test
    fun instanceCleanAfter() {
        mockkConstructor(MockCls::class)

        every { anyConstructed<MockCls>().op(1, 2) } returns 4

        val instance = MockCls()

        unmockkConstructor(MockCls::class)

        assertEquals(3, instance.op(1, 2))
    }

    @Test
    fun clear() {
        mockkConstructor(MockCls::class)

        every { anyConstructed<MockCls>().op(1, 2) } returns 4

        assertEquals(4, MockCls().op(1, 2))

        verify { anyConstructed<MockCls>().op(1, 2) }

        clearConstructorMockk(MockCls::class)

        verify(exactly = 0) { anyConstructed<MockCls>() }

        assertEquals(3, MockCls().op(1, 2))

        verify { anyConstructed<MockCls>().op(1, 2) }
    }

    @Test
    fun fakeConstructor() {
        mockkConstructor(MockCls::class)

        every { MockCls().op(1, 2) } returns 4

        assertEquals(4, MockCls().op(1, 2))

        verify { MockCls().op(1, 2) }
    }

    @Test
    fun fakeConstructor2() {
        mockkConstructor(MockCls::class)

        every { MockCls(5).op(1, 2) } returns 4

        assertEquals(4, MockCls(5).op(1, 2))

        verify { MockCls(5).op(1, 2) }
    }

    @Test
    fun constructedWith() {
        mockkConstructor(MockCls::class)

        every {
            constructedWith<MockCls>(OfTypeMatcher<String>(String::class)).op(any(), any())
        } returns 23
        every {
            constructedWith<MockCls>(EqMatcher(6)).op(any(), any())
        } returns 55
        every {
            constructedWith<MockCls>(OfTypeMatcher<Int>(Int::class)).op(any(), any())
        } returns 35

        assertEquals(23, MockCls("5").op(1, 2))
        assertEquals(35, MockCls(5).op(1, 2))
        assertEquals(55, MockCls(6).op(1, 2))

        verify {
            constructedWith<MockCls>(EqMatcher(6)).op(1, 2)
        }
    }

    @Test
    fun `constructedWith function matcher ignores constructors with another argument type`() {
        mockkConstructor(MockCls::class) {
            every {
                constructedWith<MockCls>(FunctionMatcher<Int>({ it > 5 }, Int::class)).op(1, 2)
            } returns 35

            assertEquals(35, MockCls(6).op(1, 2))
            assertEquals(8, MockCls(5).op(1, 2))
            assertEquals(9, MockCls("6").op(1, 2))
        }
    }

    @Test
    fun `constructedWith comparing matcher ignores constructors with another argument type`() {
        mockkConstructor(MockCls::class) {
            every {
                constructedWith<MockCls>(ComparingMatcher(5, 1, Int::class)).op(1, 2)
            } returns 35

            assertEquals(35, MockCls(6).op(1, 2))
            assertEquals(9, MockCls("6").op(1, 2))
        }
    }

    @Test
    fun `constructedWith typed any matcher selects the constructor by argument type`() {
        mockkConstructor(MockCls::class) {
            every { constructedWith<MockCls>(AnyTypedMatcher(Int::class)).op(1, 2) } returns 35
            every { constructedWith<MockCls>(AnyTypedMatcher(String::class)).op(1, 2) } returns 23

            assertEquals(35, MockCls(5).op(1, 2))
            assertEquals(23, MockCls("5").op(1, 2))
        }
    }

    @Test
    fun `constructedWith typed matchers accept value class arguments`() {
        mockkConstructor(MockClsWithValueArg::class) {
            every {
                constructedWith<MockClsWithValueArg>(FunctionMatcher<Amount>({ it.value > 5 }, Amount::class)).op()
            } returns 35

            assertEquals(35, MockClsWithValueArg(Amount(6)).op())
            assertEquals(5, MockClsWithValueArg(Amount(5)).op())
        }
    }

    @Test
    fun constructedWithSameInstanceMatcher() {
        mockkConstructor(MockClsWithRefArg::class)

        val tokenProvider = mockk<TokenProvider>()
        val tokenMatcher = SameInstanceMatcher(tokenProvider)

        every {
            constructedWith<MockClsWithRefArg>(EqMatcher("ACTION"), tokenMatcher).op()
        } returns "ok"

        assertEquals("ok", MockClsWithRefArg("ACTION", tokenProvider).op())

        verify {
            constructedWith<MockClsWithRefArg>(EqMatcher("ACTION"), tokenMatcher).op()
        }
    }

    @Test
    fun constructedWithSameInstanceMatcherDistinguishesArgs() {
        mockkConstructor(MockClsWithRefArg::class)

        val tokenProviderA = mockk<TokenProvider>()
        val tokenProviderB = mockk<TokenProvider>()

        val matcherA = SameInstanceMatcher(tokenProviderA)
        val matcherB = SameInstanceMatcher(tokenProviderB)

        every {
            constructedWith<MockClsWithRefArg>(EqMatcher("ACTION"), matcherA).op()
        } returns "a"
        every {
            constructedWith<MockClsWithRefArg>(EqMatcher("ACTION"), matcherB).op()
        } returns "b"

        assertEquals("a", MockClsWithRefArg("ACTION", tokenProviderA).op())
        assertEquals("b", MockClsWithRefArg("ACTION", tokenProviderB).op())

        verify { constructedWith<MockClsWithRefArg>(EqMatcher("ACTION"), matcherA).op() }
        verify { constructedWith<MockClsWithRefArg>(EqMatcher("ACTION"), matcherB).op() }
    }

    @Test
    fun `constructedWith() using default constructor params`() {
        mockkConstructor(MockCls::class)

        every { constructedWith<MockCls>().op(1, 3) } returns 33

        assertEquals(33, MockCls().op(1, 3))

        verify {
            constructedWith<MockCls>().op(1, 3)
        }
    }

    @Test
    fun unmockkAllconstructedWith() {
        mockkConstructor(MockCls::class)
        mockkConstructor(MockCls::class)

        val checkConstructedWith = { a: Int, b: Int, c: Int ->
            every {
                constructedWith<MockCls>(OfTypeMatcher<String>(String::class)).op(any(), any())
            } returns a
            every {
                constructedWith<MockCls>(EqMatcher(6)).op(any(), any())
            } returns b
            every {
                constructedWith<MockCls>(OfTypeMatcher<Int>(Int::class)).op(any(), any())
            } returns c

            assertEquals(a, MockCls("5").op(1, 2))
            assertEquals(b, MockCls(6).op(1, 2))
            assertEquals(c, MockCls(5).op(1, 2))
        }

        checkConstructedWith(23, 55, 35)

        // New mockkConstructor -> we can still mock as expected
        mockkConstructor(MockCls::class)
        checkConstructedWith(44, 101, 42)

        // mockkConstructor was called multiple times, but we can still unmock it via unmockkAll
        unmockkAll()

        assertEquals(8, MockCls("5").op(1, 2))
        assertEquals(8, MockCls(5).op(1, 2))
        assertEquals(9, MockCls(6).op(1, 2))

        // Constructor not mocked anymore -> MockkException expected
        assertFailsWith<MockKException> {
            every {
                constructedWith<MockCls>(OfTypeMatcher<String>(String::class)).op(any(), any())
            } returns 23
        }
    }

    @Test
    fun `unmockkAll drops the calls and stubs of constructor mocks`() {
        clearAllMocks()
        mockkConstructor(MockCls::class)
        every { constructedWith<MockCls>(EqMatcher(6)).op(any(), any()) } returns 1
        val instance = MockCls(5)
        instance.op(1, 2)

        unmockkAll()

        confirmVerified()
        checkUnnecessaryStub()
        assertEquals(8, instance.op(1, 2))
    }

    @Test
    fun returnObject() {
        mockkConstructor(MockCls::class)

        every { MockCls().opList(1, 2) } returns listOf(5, 6)

        assertEquals(listOf(5, 6), MockCls().opList(1, 2))

        verify { MockCls().opList(1, 2) }
    }

    @Test
    fun chainedOps() {
        mockkConstructor(MockCls::class)

        every { MockCls().chainOp(1, 2).chainOp(3, 4).op(5, 6) } returns 7

        assertEquals(7, MockCls().chainOp(1, 2).chainOp(3, 4).op(5, 6))

        verify { MockCls().chainOp(1, 2).chainOp(3, 4).op(5, 6) }

        clearConstructorMockk(MockCls::class)

        assertEquals(21, MockCls().chainOp(1, 2).chainOp(3, 4).op(5, 6))
    }
}
