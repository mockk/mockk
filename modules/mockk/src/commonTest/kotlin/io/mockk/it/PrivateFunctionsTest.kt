package io.mockk.it

import io.mockk.MockKException
import io.mockk.Runs
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.just
import io.mockk.justRun
import io.mockk.mockkObject
import io.mockk.spyk
import io.mockk.verify
import io.mockk.verifySequence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@Suppress("UNUSED_PARAMETER")
class PrivateFunctionsTest {
    /**
     * See issue #70
     */
    @Test
    fun mockPrivateMethodWithGeneric() {
        val mock = spyk<GenericsCls>()

        every {
            mock["updateItemInDb"](any<Long>(), any<String>(), any()) as Unit
        } just Runs

        mock.pubCall()
    }

    @Test
    fun spyPrivateMethod() {
        val mock = spyk<Abc>(recordPrivateCalls = true)
        every { mock["x"]() } returns "def"
        assertEquals("def", mock.y())
        verifySequence {
            mock.y()
            mock["x"]()
        }
    }

    @Test
    fun objectPrivateMethod() {
        mockkObject(Def, recordPrivateCalls = true) {
            every { Def["x"]() } returns "ghi"
            assertEquals("ghi", Def.y())
            verify {
                Def.y()
                Def["x"]()
            }
        }
    }

    @Test
    fun spyNoRecordingPrivateMethod() {
        val mock = spyk<Abc>()
        every { mock["x"]() } returns "def"
        assertEquals("def", mock.y())
        verifySequence {
            mock.y()
        }
    }

    @Test
    fun objectNoRecordingPrivateMethod() {
        mockkObject(Def) {
            every { Def["x"]() } returns "ghi"
            assertEquals("ghi", Def.y())
            verifySequence {
                Def.y()
            }
        }
    }

    @Test
    fun privateCallsWithNullability() {
        val mock = spyk<MockCls>(recordPrivateCalls = true)
        every { mock["x"](any<Int>(), any<Int>(), any<Def>()) } returns "test"

        assertEquals("test", mock.y(1, 2, null))

        verify { mock["x"](any<Int>(), any<Int>(), any<Def>()) }
    }

    /**
     * See issue #103
     */
    @Test
    fun mockPrivateMethodThatReturnsNothing() {
        val myClass = spyk(PrivateNoReturnCls(), recordPrivateCalls = true)
        every { myClass invokeNoArgs "myPrivateMethod" } returns Unit

        myClass.myPublicMethod()

        verify {
            myClass invokeNoArgs "myPrivateMethod"
        }
    }

    /**
     * See issue #346
     */
    @Test
    fun justRunsWithPrivateMethod() {
        val mock = spyk<PrivateNoReturnCls>(recordPrivateCalls = true)

        justRun { mock invokeNoArgs "myPrivateMethod" }

        mock.myPublicMethod()
    }

    @Test
    fun stubsThePrivateOverloadOfTheArgumentType() {
        val mock = spyk<OverloadsCls>(recordPrivateCalls = true)
        every { mock["log"](any<String>()) } returns "stubbed"
        every { mock["save"](any<List<Int>>(), any<String>()) } returns "stubbed"

        assertEquals("stubbed", mock.logString("a"))
        assertEquals("any 1", mock.logAny(1))
        assertEquals("stubbed", mock.saveList(listOf(1), "a"))
    }

    @Test
    fun stubsThePrivateOverloadWithTheWiderType() {
        val mock = spyk<OverloadsCls>(recordPrivateCalls = true)
        every { mock["log"](any<Any>()) } returns "stubbed"

        assertEquals("stubbed", mock.logAny("a"))
        assertEquals("string a", mock.logString("a"))
    }

    @Test
    fun verifiesThePrivateOverloadOfTheArgumentType() {
        val mock = spyk<OverloadsCls>(recordPrivateCalls = true)

        mock.logString("a")

        verify(exactly = 1) { mock["log"]("a") }
        assertFailsWith<AssertionError> {
            verify(exactly = 0) { mock["log"]("a") }
        }
    }

    @Test
    fun verifyFailsForPrivateCallsThatAreNotRecorded() {
        val mock = spyk<OverloadsCls>()

        mock.logString("a")

        assertFailsWith<MockKException> {
            verify(exactly = 0) { mock["log"]("a") }
        }
        assertFailsWith<MockKException> {
            verify { mock["log"]("a") }
        }
        verify { mock.logString("a") }
        confirmVerified(mock)
    }

    class OverloadsCls {
        fun logString(message: String) = log(message)

        fun logAny(message: Any) = log(message)

        fun saveList(
            items: List<Int>,
            name: String,
        ) = save(items, name)

        private fun log(message: Any) = "any $message"

        private fun log(message: String) = "string $message"

        private fun save(
            items: Collection<Int>,
            name: Any,
        ) = "collection"

        private fun save(
            items: List<Int>,
            name: String,
        ) = "list"
    }

    class PrivateNoReturnCls {
        fun myPublicMethod() {
            myPrivateMethod()
        }

        private fun myPrivateMethod() {
        }
    }

    class Abc {
        fun y() = x()

        private fun x() = "abc"
    }

    object Def {
        fun y() = x()

        private fun x() = "abc"
    }

    class MockCls {
        fun y(
            a: Int,
            b: Int?,
            d: Def?,
        ) = x(a, b, d)

        private fun x(
            a: Int,
            b: Int?,
            d: Def?,
        ) = "abc $a $b"
    }

    class GenericsCls {
        private fun <T> updateItemInDb(
            id: Long,
            column: String,
            data: T,
        ) {
        }

        fun pubCall() {
            updateItemInDb(1L, "abc", "data")
        }
    }
}
