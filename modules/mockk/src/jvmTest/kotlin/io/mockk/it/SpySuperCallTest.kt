package io.mockk.it

import io.mockk.coVerify
import io.mockk.every
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SpySuperCallTest {
    @Test
    fun `super call of an override taking a primitive for a type parameter runs once`() {
        val spy = spyk(IntChild())

        assertEquals("child(base(1))", spy.describe(1))

        verify(exactly = 1) { spy.describe(1) }
    }

    @Test
    fun `super call runs once when the spy is called through its generic supertype`() {
        val spy = spyk(IntChild())
        val base: Base<Int> = spy

        assertEquals("child(base(1))", base.describe(1))

        verify(exactly = 1) { spy.describe(1) }
    }

    @Test
    fun `super calls through several generic superclasses run once`() {
        val spy = spyk(Bottom())

        assertEquals("bottom(middle(top(1, 2)))", spy.describe(1, 2))

        verify(exactly = 1) { spy.describe(1, 2) }
    }

    @Test
    fun `super calls run once when the spy is called through a bridge of a superclass`() {
        val spy = spyk(Bottom())
        val middle: Middle<Int> = spy

        assertEquals("bottom(middle(top(1, 2)))", middle.describe(1, 2))

        verify(exactly = 1) { spy.describe(1, 2) }
    }

    @Test
    fun `super call runs once when the overriding class has an overload that fits the same bridge`() {
        val spy = spyk(ChildWithOverload())

        assertEquals("child(base(1))", spy.describe(1))
        assertEquals("overload(1)", spy.describe("1"))

        verify(exactly = 1) { spy.describe(1) }
        verify(exactly = 1) { spy.describe("1") }
    }

    @Test
    fun `super call of a suspend override taking a primitive runs once`() {
        val spy = spyk(SuspendChild())

        assertEquals("child(base(1))", runBlocking { spy.describe(1) })

        coVerify(exactly = 1) { spy.describe(1) }
    }

    @Test
    fun `super call runs when an answer calls the original`() {
        val spy = spyk(IntChild())
        every { spy.describe(1) } answers { "answer(${callOriginal()})" }

        assertEquals("answer(child(base(1)))", spy.describe(1))
    }

    @Test
    fun `super call of an override taking a value class`() {
        val spy = spyk(ValueChild())

        assertEquals("child(base(Id(value=1)))", spy.describe(Id(1)))

        verify(exactly = 1) { spy.describe(Id(1)) }
    }

    @Test
    fun `super call of an override taking arrays and generic types`() {
        val spy = spyk(ArrayChild())

        assertEquals("child(base(1, [2]))", spy.describe(arrayOf("1"), listOf("2")))

        verify(exactly = 1) { spy.describe(any(), any()) }
    }

    @Test
    fun `super call of an interface method taking a primitive runs once`() {
        val spy = spyk(DescriberImpl())

        assertEquals("impl(default(1))", spy.describe(1))

        verify(exactly = 1) { spy.describe(1) }
    }

    @Test
    fun `super calls run once when only an intermediate class has a bridge`() {
        val spy = spyk(IntGrandchild())

        assertEquals("grandchild(child(base(1)))", spy.describe(1))

        verify(exactly = 1) { spy.describe(1) }
    }

    @Test
    fun `super call of an override taking Nothing runs once`() {
        val spy = spyk(NothingChild())

        assertEquals("child(base(null))", spy.describe(null))
    }

    @Test
    fun `super call runs once when the type parameter belongs to an outer class`() {
        val spy = spyk(StringOuter().StringInner())

        assertEquals("child(inner(a))", spy.describe("a"))

        verify(exactly = 1) { spy.describe("a") }
    }

    @Test
    fun `an overload called through super by a class nested in its own superclass is a separate call`() {
        val spy = spyk(Node<Any>().Inner())

        assertEquals("inner(node(a))", spy.describe("a"))

        verify(exactly = 1) { spy.describe("a") }
    }

    @Test
    fun `super call runs once when both methods take a value class`() {
        val spy = spyk(MixedChild())

        assertEquals("child(base(Id(value=1), Id(value=2)))", spy.describe(Id(1), Id(2)))

        verify(exactly = 1) { spy.describe(Id(1), Id(2)) }
    }

    @Test
    fun `default methods of a generic interface hierarchy run once`() {
        val spy = spyk(TextDescriberImpl())

        assertEquals("text(default(a))", spy.describe("a"))

        verify(exactly = 1) { spy.describe("a") }
    }

    @Test
    fun `an overload taking the value of a value class can be stubbed`() {
        val spy = spyk(Finder())
        every { spy.find(1) } returns "stub"

        assertEquals("id(stub)", spy.find(Id(1)))

        verify(exactly = 1) { spy.find(1) }
    }

    @Test
    fun `an overload of a superclass taking the value of a value class can be stubbed`() {
        val spy = spyk(IdFinder())
        every { spy.find(1) } returns "stub"

        assertEquals("id(stub)", spy.find(Id(1)))
    }

    @Test
    fun `an overload taking a primitive instead of a nullable can be stubbed`() {
        val spy = spyk(Finder())
        every { spy.count(0) } returns "stub"

        assertEquals("nullable(stub)", spy.count(null))

        verify(exactly = 1) { spy.count(0) }
    }

    @Test
    fun `inherited default methods that are overloads can be stubbed`() {
        val spy = spyk(DefaultOverloadsImpl())
        every { spy.any(1) } returns "stub"
        every { spy.nullable(1) } returns "stub"
        every { spy.id(1) } returns "stub"
        every { spy.generic(1) } returns "stub"

        assertEquals("any(stub)", spy.any("a" as Any))
        assertEquals("nullable(stub)", spy.nullable(null))
        assertEquals("id(stub)", spy.id(Id(1)))
        assertEquals("generic(stub)", spy.generic("a"))
    }

    @Test
    fun `an overridden default method that is an overload can be stubbed`() {
        val spy = spyk(OverriddenDefaultOverload())

        assertEquals("any(child(int(1)))", spy.any("a" as Any))
        verify(exactly = 1) { spy.any(1) }

        every { spy.any(1) } returns "stub"
        assertEquals("any(stub)", spy.any("a" as Any))
    }

    @Test
    fun `super call of an override taking a value class with an erased value`() {
        val spy = spyk(BoxChild())

        assertEquals("child(base(Box(value=1)))", spy.describe(Box(1)))

        verify(exactly = 1) { spy.describe(Box(1)) }
    }

    @Test
    fun `super call of an override returning a value class runs once`() {
        val spy = spyk(IdProducer())

        assertEquals(Id(2), spy.produce())

        verify(exactly = 1) { spy.produce() }
    }

    @Test
    fun `an overload called by the original can be stubbed and verified`() {
        val spy = spyk(Overloads())
        every { spy.describe("1") } returns "stub"

        assertEquals("any(stub)", spy.describe(1 as Any))

        verify(exactly = 1) { spy.describe("1") }
    }

    @Test
    fun `an overload called by the original of the narrower one can be stubbed`() {
        val spy = spyk(Overloads())
        every { spy.narrow(any<CharSequence>()) } returns "stub"

        assertEquals("string(stub)", spy.narrow("1"))
    }

    open class Base<T> {
        open fun describe(value: T): String = "base($value)"
    }

    open class IntChild : Base<Int>() {
        override fun describe(value: Int): String = "child(${super.describe(value)})"
    }

    class IntGrandchild : IntChild() {
        override fun describe(value: Int): String = "grandchild(${super.describe(value)})"
    }

    class NothingChild : Base<Nothing?>() {
        override fun describe(value: Nothing?): String = "child(${super.describe(value)})"
    }

    open class Outer<T> {
        open inner class Inner {
            open fun describe(value: T): String = "inner($value)"
        }
    }

    class StringOuter : Outer<String>() {
        inner class StringInner : Inner() {
            override fun describe(value: String): String = "child(${super.describe(value)})"
        }
    }

    open class Node<T> {
        open fun describe(value: T): String = "node($value)"

        inner class Inner : Node<T>() {
            @Suppress("UNCHECKED_CAST")
            fun describe(value: String): String = "inner(${super.describe(value as T)})"
        }
    }

    open class MixedBase<T> {
        open fun describe(
            id: Id,
            value: T,
        ): String = "base($id, $value)"
    }

    class MixedChild : MixedBase<Id>() {
        override fun describe(
            id: Id,
            value: Id,
        ): String = "child(${super.describe(id, value)})"
    }

    interface TextDescriber<T : CharSequence> : Describer<T> {
        override fun describe(value: T): String = "text(${super.describe(value)})"
    }

    class TextDescriberImpl : TextDescriber<String>

    interface DefaultOverloads<T> {
        fun any(value: Any): String = "any(${any(1)})"

        fun any(value: Int): String = "int($value)"

        fun nullable(value: Int?): String = "nullable(${nullable(value ?: 1)})"

        fun nullable(value: Int): String = "int($value)"

        fun id(value: Id): String = "id(${id(value.value)})"

        fun id(value: Int): String = "int($value)"

        fun generic(value: T): String = "generic(${generic(1)})"

        fun generic(value: Int): String = "int($value)"
    }

    class DefaultOverloadsImpl : DefaultOverloads<String>

    class OverriddenDefaultOverload : DefaultOverloads<String> {
        override fun any(value: Int): String = "child(${super.any(value)})"
    }

    open class Producer<T>(
        private val value: T,
    ) {
        open fun produce(): T = value
    }

    class IdProducer : Producer<Id>(Id(1)) {
        override fun produce(): Id = Id(super.produce().value + 1)
    }

    class Finder {
        fun find(id: Id): String = "id(${find(id.value)})"

        fun find(id: Int): String = "int($id)"

        fun count(value: Int?): String = "nullable(${count(value ?: 0)})"

        fun count(value: Int): String = "int($value)"
    }

    open class IntFinder {
        open fun find(id: Int): String = "int($id)"
    }

    class IdFinder : IntFinder() {
        fun find(id: Id): String = "id(${find(id.value)})"
    }

    class ChildWithOverload : Base<Int>() {
        override fun describe(value: Int): String = "child(${super.describe(value)})"

        fun describe(value: String): String = "overload($value)"
    }

    open class Top<T> {
        open fun describe(
            value: T,
            count: Int,
        ): Any = "top($value, $count)"
    }

    open class Middle<T : Number> : Top<T>() {
        override fun describe(
            value: T,
            count: Int,
        ): Any = "middle(${super.describe(value, count)})"
    }

    class Bottom : Middle<Int>() {
        override fun describe(
            value: Int,
            count: Int,
        ): String = "bottom(${super.describe(value, count)})"
    }

    open class SuspendBase<T> {
        open suspend fun describe(value: T): String = "base($value)"
    }

    class SuspendChild : SuspendBase<Int>() {
        override suspend fun describe(value: Int): String = "child(${super.describe(value)})"
    }

    @JvmInline
    value class Id(
        val value: Int,
    )

    @JvmInline
    value class Box<T>(
        val value: T,
    )

    class BoxChild : Base<Box<Int>>() {
        override fun describe(value: Box<Int>): String = "child(${super.describe(value)})"
    }

    class ValueChild : Base<Id>() {
        override fun describe(value: Id): String = "child(${super.describe(value)})"
    }

    open class ArrayBase<T> {
        open fun describe(
            array: Array<T>,
            list: List<T>,
        ): String = "base(${array.joinToString()}, $list)"
    }

    class ArrayChild : ArrayBase<String>() {
        override fun describe(
            array: Array<String>,
            list: List<String>,
        ): String = "child(${super.describe(array, list)})"
    }

    interface Describer<T> {
        fun describe(value: T): String = "default($value)"
    }

    class DescriberImpl : Describer<Int> {
        override fun describe(value: Int): String = "impl(${super.describe(value)})"
    }

    class Overloads {
        fun describe(value: Any): String = "any(${describe(value.toString())})"

        fun describe(value: String): String = "string($value)"

        fun narrow(value: String): String = "string(${narrow(value as CharSequence)})"

        fun narrow(value: CharSequence): String = "chars($value)"
    }
}
