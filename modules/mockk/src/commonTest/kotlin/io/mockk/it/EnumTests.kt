package io.mockk.it

import io.mockk.MockKAnnotations
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.mockk
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class EnumTests {
    class ClsWithEnum {
        var type: EnumType? = null

        enum class EnumType {
            ONE,
            TWO,
            THREE,
        }

        var typeString = "test"

        // Constants with bodies make the enum class itself abstract
        enum class EnumWithBodies {
            ONE {
                override fun label() = "one"
            },
            TWO {
                override fun label() = "two"
            },
            ;

            abstract fun label(): String
        }

        var typeWithBodies = EnumWithBodies.ONE

        fun describe(type: EnumWithBodies) = type.label()
    }

    @MockK
    lateinit var testObj: ClsWithEnum

    @BeforeTest
    fun setUp() = MockKAnnotations.init(this)

    @Test
    fun testMockingEnumMemberInClass() {
        val mockedClass = mockk<ClsWithEnum>()
        every { mockedClass.type } returns ClsWithEnum.EnumType.ONE
        assertEquals(ClsWithEnum.EnumType.ONE, mockedClass.type, "Enum returned does not match mocked response")
    }

    @Test
    fun testMockingEnumMemberInLateinitClass() {
        every { testObj.type } returns ClsWithEnum.EnumType.ONE
        assertEquals(ClsWithEnum.EnumType.ONE, testObj.type, "Enum returned does not match mocked response")
    }

    @Test
    fun testMockingStringMemberInLateinitClass() {
        every { testObj.typeString } returns "teststring"
        assertEquals("teststring", testObj.typeString, "Enum returned does not match mocked response")
    }

    @Test
    fun testMockingMemberOfEnumWithConstantBodies() {
        every { testObj.typeWithBodies } returns ClsWithEnum.EnumWithBodies.TWO
        assertEquals(ClsWithEnum.EnumWithBodies.TWO, testObj.typeWithBodies)
    }

    @Test
    fun testMatchingAnyEnumWithConstantBodies() {
        every { testObj.describe(any()) } returns "stubbed"
        assertEquals("stubbed", testObj.describe(ClsWithEnum.EnumWithBodies.TWO))
    }
}
