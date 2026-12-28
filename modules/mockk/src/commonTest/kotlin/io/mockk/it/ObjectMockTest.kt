package io.mockk.it

import io.mockk.Called
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import io.mockk.verifySequence
import kotlin.test.Test
import kotlin.test.assertEquals

class ObjectMockTest {
    object MockObj {
        fun add(
            a: Int,
            b: Int,
        ) = a + b
    }

    enum class Level { LOW, HIGH }

    data class Counter(
        var value: Int,
    ) {
        fun next() = value + 1
    }

    @Test
    fun objectMockByDefault() {
        mockkObject(MockObj)

        assertEquals(3, MockObj.add(1, 2))
    }

    @Test
    fun objectMockWithDefinedBehaviour() {
        mockkObject(MockObj)

        every { MockObj.add(1, 2) } returns 55

        assertEquals(55, MockObj.add(1, 2))
    }

    @Test
    fun objectMockCleared() {
        mockkObject(MockObj)

        every { MockObj.add(1, 2) } returns 55

        assertEquals(55, MockObj.add(1, 2))

        verify { MockObj.add(1, 2) }

        mockkObject(MockObj)

        verify(exactly = 0) { MockObj.add(1, 2) }

        every { MockObj.add(1, 2) } returns 33

        assertEquals(33, MockObj.add(1, 2))

        verify { MockObj.add(1, 2) }
    }

    @Test
    fun mockingEnumConstantRecordsNoCalls() {
        mockkObject(Level.LOW) {
            verify { Level.LOW wasNot Called }
            confirmVerified(Level.LOW)
        }
    }

    @Test
    fun mockingObjectWithHashCodeRecordsNoCalls() {
        val counter = Counter(2)

        mockkObject(counter) {
            counter.next()

            verifySequence { counter.next() }
        }
    }

    @Test
    fun equalObjectsAreMockedSeparately() {
        val first = Counter(1)
        val second = Counter(1)

        mockkObject(first, second) {
            every { first.next() } returns 10
            every { second.next() } returns 20

            assertEquals(10, first.next())
            assertEquals(20, second.next())
        }

        assertEquals(2, first.next())
        assertEquals(2, second.next())
    }

    @Test
    fun objectIsUnmockedAfterItsHashCodeChanged() {
        val counter = Counter(3)
        mockkObject(counter)
        every { counter.next() } returns 10

        counter.value = 5
        unmockkObject(counter)

        assertEquals(6, counter.next())
    }
}
