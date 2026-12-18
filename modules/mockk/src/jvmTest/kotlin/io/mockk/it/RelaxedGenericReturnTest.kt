package io.mockk.it

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * A relaxed mock answers a function that returns a type parameter with a value of the type the mocked class
 * gives to that parameter (#321). Stubbing and verifying the same functions is not affected.
 */
class RelaxedGenericReturnTest {
    class Book(
        val title: String = "original",
    )

    @JvmInline
    value class Isbn(
        val value: String,
    )

    interface BaseRepository<T> {
        val first: T

        fun save(entity: T): T

        fun <S : T> saveSub(entity: S): S

        fun findAll(): List<T>

        suspend fun load(): T
    }

    interface BookRepository : BaseRepository<Book>

    interface MiddleRepository<E> : BaseRepository<E>

    interface DeepBookRepository : MiddleRepository<Book>

    interface IntRepository : BaseRepository<Int>

    interface StringRepository : BaseRepository<String>

    interface IsbnRepository : BaseRepository<Isbn>

    interface ShelfRepository : BaseRepository<List<Book>>

    interface UnitRepository : BaseRepository<Unit>

    interface BoundedRepository<E : Book> : BaseRepository<E>

    abstract class AbstractBookRepository : BaseRepository<Book>

    interface JavaBookRepository : JavaGenericRepository<Book>

    open class BaseStore<T> {
        fun first(): T = throw IllegalStateException("not mocked")
    }

    class BookStore : BaseStore<Book>()

    interface Library {
        fun repository(): BaseRepository<Book>
    }

    class Key<T>

    interface Flags<T> {
        fun read(key: Key<Boolean>): Boolean

        fun read(key: Key<T>): T
    }

    interface BookFlags : Flags<Book>

    @Test
    fun returnsTheClassBoundByTheParent() {
        val repository = mockk<BookRepository>(relaxed = true)

        val saved: Book = repository.save(Book())

        assertEquals("", saved.title)
    }

    @Test
    fun returnsTheClassBoundTwoLevelsUp() {
        val repository = mockk<DeepBookRepository>(relaxed = true)

        val saved: Book = repository.save(Book())

        assertEquals("", saved.title)
    }

    @Test
    fun returnsTheClassBoundByAnAbstractClass() {
        val repository = mockk<AbstractBookRepository>(relaxed = true)

        val saved: Book = repository.save(Book())

        assertEquals("", saved.title)
    }

    @Test
    fun returnsTheBoundOfAFunctionTypeParameter() {
        val repository = mockk<BookRepository>(relaxed = true)

        val saved: Book = repository.saveSub(Book())

        assertEquals("", saved.title)
    }

    @Test
    fun returnsTheClassBoundForAJavaInterface() {
        val repository = mockk<JavaBookRepository>(relaxed = true)

        assertEquals("", repository.save(Book()).title)
        assertEquals("", repository.first().title)
    }

    @Test
    fun returnsTheClassFromAProperty() {
        val repository = mockk<BookRepository>(relaxed = true)

        val first: Book = repository.first

        assertEquals("", first.title)
    }

    @Test
    fun returnsTheClassFromASuspendFunction() {
        val repository = mockk<BookRepository>(relaxed = true)

        val loaded: Book = runBlocking { repository.load() }

        assertEquals("", loaded.title)
    }

    @Test
    fun returnsTheClassBoundByAFinalClass() {
        val first: Book = mockk<BookStore>(relaxed = true).first()

        assertEquals("", first.title)
    }

    @Test
    fun returnsTheUpperBoundOfAParameterTheMockedTypePassesOn() {
        val repository = mockk<BoundedRepository<Book>>(relaxed = true)

        val saved: Book = repository.save(Book())

        assertEquals("", saved.title)
    }

    @Test
    fun returnsUnitItself() {
        val repository = mockk<UnitRepository>(relaxed = true)
        val erased: BaseRepository<*> = repository

        assertSame<Any?>(Unit, erased.first)
    }

    @Test
    fun returnsZeroForIntAndAnEmptyStringForString() {
        val ints = mockk<IntRepository>(relaxed = true)
        val strings = mockk<StringRepository>(relaxed = true)

        assertEquals(0, ints.save(1))
        assertEquals("", strings.save("text"))
    }

    @Test
    fun overloadThatDiffersOnlyInItsReturnTypeKeepsItsOwn() {
        val flags = mockk<BookFlags>(relaxed = true)

        assertEquals(false, flags.read(Key<Boolean>()))
        assertEquals("", flags.read(Key<Book>()).title)
    }

    @Test
    fun returnsAValueClassBoxed() {
        val repository = mockk<IsbnRepository>(relaxed = true)

        val saved: Isbn = repository.save(Isbn("1"))

        assertEquals(Isbn::class, saved::class)
    }

    @Test
    fun returnsAnEmptyListForAListArgument() {
        val repository = mockk<ShelfRepository>(relaxed = true)

        assertEquals(emptyList(), repository.save(listOf(Book())))
    }

    @Test
    fun listOfTheParameterStaysAnEmptyList() {
        val repository = mockk<BookRepository>(relaxed = true)

        assertEquals(emptyList(), repository.findAll())
    }

    @Test
    fun returnsTheSameChildForTheSameCall() {
        val repository = mockk<BookRepository>(relaxed = true)
        val book = Book()

        assertSame(repository.save(book), repository.save(book))
    }

    @Test
    fun stubbedAndVerifiedAsBefore() {
        val repository = mockk<BookRepository>(relaxed = true)
        val book = Book("stubbed")
        every { repository.save(any()) } returns book

        assertSame(book, repository.save(Book()))
        verify(exactly = 1) { repository.save(any()) }
    }

    @Test
    fun chainStubbedWithAHintIsVerifiedWithoutOne() {
        val library = mockk<Library>()
        val book = Book("stubbed")
        every { library.hint(BookRepository::class).repository().save(any()) } returns book

        assertSame(book, library.repository().save(Book()))
        verify { library.repository().save(any()) }
    }
}
