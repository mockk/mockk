package io.mockk.it

import io.mockk.Called
import io.mockk.CaptureMatcher
import io.mockk.CapturingSlotMatcher
import io.mockk.EqMatcher
import io.mockk.FunctionMatcher
import io.mockk.InvokeMatcher
import io.mockk.MockKException
import io.mockk.clearAllMocks
import io.mockk.clearConstructorMockk
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.slot
import io.mockk.spyk
import io.mockk.unmockkAll
import io.mockk.verify
import io.mockk.verifyAll
import io.mockk.verifyAny
import io.mockk.verifyOrder
import io.mockk.verifySequence
import kotlin.concurrent.thread
import kotlin.system.measureTimeMillis
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConstructorCallVerificationTest {
    class File(
        val name: String,
        val size: Int = 7,
    ) {
        constructor(id: Int) : this("file-$id")

        fun read() = "content of $name"
    }

    @JvmInline
    value class UserId(
        val value: Int,
    )

    class User(
        val id: UserId,
    )

    class Copy(
        val archive: Archive,
        val name: String,
    )

    data class Folder(
        val path: String,
    )

    class Backup(
        val source: Any,
    )

    class Key(
        val id: () -> Int,
    ) {
        override fun hashCode() = id()

        override fun equals(other: Any?) = this === other
    }

    class Connection(
        val host: String,
    ) {
        constructor() : this("localhost")
    }

    class Timer(
        val seconds: Int = 0,
    )

    interface Archive {
        fun add(vararg files: File)

        fun addAll(files: List<File>)
    }

    @BeforeTest
    fun setUp() = mockkConstructor(File::class)

    @AfterTest
    fun tearDown() = unmockkAll()

    @Test
    fun verifiesTheArguments() {
        File("a", 1)
        File("a", 1)
        File("b", 2)

        verify { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) }
        verify(exactly = 2) { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) }
        verify(exactly = 0) { constructedWith<File>(EqMatcher("a"), EqMatcher(2)) }
        verify(atLeast = 1, atMost = 2) { constructedWith<File>(EqMatcher("b"), EqMatcher(2)) }
        verify(inverse = true) { constructedWith<File>(EqMatcher("c"), EqMatcher(1)) }
        coVerify(exactly = 1) { constructedWith<File>(EqMatcher("b"), EqMatcher(2)) }
    }

    @Test
    fun reportsTheConstructorCalls() {
        File("a", 1)
        File(5)

        val message =
            assertFailsWith<AssertionError> {
                verify(exactly = 2) { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) }
            }.message!!

        assertTrue("(eq(a), eq(1)). 1 matching constructor calls found, but needs exactly 2 calls" in message, message)
        assertTrue("1) File(a, 1)\n2) File(5)" in message, message)
    }

    @Test
    fun failsWhenNothingWasConstructed() {
        assertFailsWith<AssertionError> { verify { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) } }
        verify(exactly = 0) { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) }
    }

    @Test
    fun hintsWhenNoConstructorCallHasTheMatchedArgumentCount() {
        File("a") // size is defaulted, so the call is recorded as File("a", 7)

        val message =
            assertFailsWith<AssertionError> {
                verify { constructedWith<File>(EqMatcher("a")) }
            }.message!!

        assertTrue("(eq(a)). 0 matching constructor calls found, but needs at least 1 calls" in message, message)
        assertTrue("1) File(a, 7)" in message, message)
        assertTrue("Hint: no recorded constructor call has 1 argument(s)" in message, message)
        assertTrue("Pass one matcher for each constructor parameter" in message, message)
    }

    @Test
    fun noHintWhenARecordedCallHasTheMatchedArgumentCount() {
        File("a", 7) // full arity recorded; only the values differ from the matchers

        val message =
            assertFailsWith<AssertionError> {
                verify { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) }
            }.message!!

        assertTrue("(eq(a), eq(1)). 0 matching constructor calls found" in message, message)
        assertTrue("Hint:" !in message, message)
    }

    @Test
    fun noHintForTheNoMatchersForm() {
        mockkConstructor(Connection::class)
        Connection("example.org") // only the one-argument constructor was used

        val message =
            assertFailsWith<AssertionError> {
                verify { constructedWith<Connection>() }
            }.message!!

        assertTrue("0 matching constructor calls found, but needs at least 1 calls" in message, message)
        assertTrue("Hint:" !in message, message)
    }

    @Test
    fun withoutMatchersOnlyTheConstructorWithoutParametersCounts() {
        mockkConstructor(Connection::class)
        Connection()
        Connection("example.org")
        Connection()

        verify(exactly = 2) { constructedWith<Connection>() }
        verify(exactly = 0) { constructedWith<Connection>(EqMatcher("localhost")) }
    }

    @Test
    fun withoutMatchersAConstructorWithoutParametersIsNecessary() {
        mockkConstructor(Timer::class)

        val timerMessage = assertFailsWith<MockKException> { verify(exactly = 0) { constructedWith<Timer>() } }.message!!
        val fileMessage = assertFailsWith<MockKException> { verify(exactly = 0) { constructedWith<File>() } }.message!!

        assertTrue("constructedWith<Timer>(EqMatcher(seconds))" in timerMessage, timerMessage)
        assertTrue("constructedWith<File>(EqMatcher(name), EqMatcher(size))" in fileMessage, fileMessage)
    }

    @Test
    fun callWithOnlyDefaultArgumentsIsTheSameFromKotlinAndJava() {
        mockkConstructor(Timer::class)
        Timer()
        // Java code sees this generated constructor as `new Timer()`
        Timer::class.java.getDeclaredConstructor().newInstance()

        verify(exactly = 2) { constructedWith<Timer>(EqMatcher(0)) }
    }

    @Test
    fun defaultArgumentsArePartOfTheCall() {
        File("a")

        verify(exactly = 1) { constructedWith<File>(EqMatcher("a"), EqMatcher(7)) }
    }

    @Test
    fun secondaryConstructorCountsOnceWithItsOwnArguments() {
        File(5)

        verify(exactly = 1) { constructedWith<File>(EqMatcher(5)) }
        verify(exactly = 0) { constructedWith<File>(EqMatcher("file-5"), EqMatcher(7)) }
    }

    @Test
    fun matcherIsNotUsedForAnotherParameterType() {
        class Id(
            val value: Any,
        ) {
            constructor(text: String) : this(text as Any)
        }
        mockkConstructor(Id::class)
        val startsWithA = FunctionMatcher<String>({ it.startsWith("a") }, String::class)

        Id(5)
        Id("abc")

        verify(exactly = 1) { constructedWith<Id>(startsWithA) }
    }

    @Test
    fun matcherOfAValueClassGetsTheArgument() {
        mockkConstructor(User::class)
        User(UserId(42))

        verify(exactly = 1) { constructedWith<User>(FunctionMatcher<UserId>({ it.value == 42 }, UserId::class)) }
        verify(exactly = 0) { constructedWith<User>(FunctionMatcher<UserId>({ it.value == 5 }, UserId::class)) }
    }

    @Test
    fun verifiesEveryPlaceholderOfTheBlock() {
        File("a", 1)

        assertFailsWith<AssertionError> {
            verify(exactly = 1) {
                constructedWith<File>(EqMatcher("a"), EqMatcher(1))
                constructedWith<File>(EqMatcher("b"), EqMatcher(1))
            }
        }
    }

    @Test
    fun capturesTheArgumentsOfMatchingCalls() {
        File("a", 1)
        File("b", 2)
        val name = slot<String>()

        verify { constructedWith<File>(CapturingSlotMatcher(name, String::class), EqMatcher(1)) }

        assertEquals("a", name.captured)
    }

    @Test
    fun matchesAMockArgument() {
        mockkConstructor(Copy::class)
        val archive = mockk<Archive>()
        Copy(archive, "a")
        Copy(mockk(), "b")
        val name = slot<String>()

        verify(exactly = 1) { constructedWith<Copy>(EqMatcher(archive), CapturingSlotMatcher(name, String::class)) }
        assertFailsWith<AssertionError> { verify { constructedWith<Copy>(EqMatcher(archive), EqMatcher("b")) } }

        assertEquals("a", name.captured)
    }

    @Test
    fun argumentCanBeASpy() {
        mockkConstructor(Backup::class)
        val folder = spyk(Folder("a"))
        Backup(folder)

        verify(exactly = 1) { constructedWith<Backup>(EqMatcher(folder)) }
    }

    @Test
    fun verifiesOnceWhenTheBlockRunsAgainForAGenericType() {
        mockkConstructor(Backup::class)
        val id = mockk<() -> Int>()
        // While a block is recorded, id() gives 0 too, so MockK finds the keys again in each run
        every { id() } returns 0
        val key = Key(id)
        val otherKey = Key(id)
        Backup(key)
        File("a", 1)
        Backup(otherKey)
        val names = mutableListOf<String>()

        verify(exactly = 1) {
            constructedWith<Backup>(EqMatcher(key))
            constructedWith<File>(CaptureMatcher(names, String::class), EqMatcher(1))
            constructedWith<Backup>(EqMatcher(otherKey))
        }

        assertEquals(listOf("a"), names)
    }

    @Test
    fun callIsVerifiedWhenTheBlockRunsAgainForAGenericType() {
        mockkConstructor(Backup::class)
        val archive = mockk<Archive>(relaxed = true)
        archive.add()

        assertFailsWith<AssertionError> {
            verify(exactly = 0) {
                constructedWith<Backup>(EqMatcher(Key(mockk())))
                archive.add()
            }
        }
    }

    @Test
    fun matchersRunOnceForEachConstructorCall() {
        File("a", 1)
        val names = mutableListOf<String>()

        verify { constructedWith<File>(InvokeMatcher<String> { names.add(it) }, EqMatcher(1)) }

        assertEquals(listOf("a"), names)
    }

    @Test
    fun slotAcceptsOnlyOneConstructorCall() {
        File("a", 1)
        File("b", 1)
        val names = mutableListOf<String>()

        assertFailsWith<MockKException> {
            verify { constructedWith<File>(CapturingSlotMatcher(slot<String>(), String::class), EqMatcher(1)) }
        }
        verify { constructedWith<File>(CaptureMatcher(names, String::class), EqMatcher(1)) }

        assertEquals(listOf("a", "b"), names)
    }

    @Test
    fun objectsConstructedInARecordedBlockDoNotCount() {
        every { File("a", 1).read() } returns "stubbed"
        verify(exactly = 0) { File("a", 1).read() }

        verify(exactly = 0) { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) }
    }

    @Test
    fun objectsConstructedByAMatcherDoNotCount() {
        val archive = mockk<Archive>(relaxed = true)
        archive.add(File("a", 1))

        verify { archive.add(match { it !== File("b", 1) }) }

        verify(exactly = 0) { constructedWith<File>(EqMatcher("b"), EqMatcher(1)) }
    }

    @Test
    fun callOnThePlaceholderIsVerifiedInsteadOfTheConstructorCall() {
        File("a", 1)
        File("a", 1).read()

        verify(exactly = 1) { constructedWith<File>(EqMatcher("a"), EqMatcher(1)).read() }
    }

    @Test
    fun placeholderInAnArgumentDoesNotVerifyConstructorCalls() {
        val archive = mockk<Archive>(relaxed = true)
        File("a", 1)

        verify(exactly = 0) { archive.add(constructedWith<File>(EqMatcher("a"), EqMatcher(1))) }
        verify(exactly = 0) { archive.add(eq(constructedWith<File>(EqMatcher("a"), EqMatcher(1)))) }
        verify(exactly = 0) { archive.addAll(listOf(constructedWith<File>(EqMatcher("a"), EqMatcher(1)))) }
    }

    @Test
    fun anyConstructedIsVerifiedInsteadOfTheConstructorCall() {
        mockkConstructor(Backup::class)
        val folder = spyk(Folder("a"))
        Backup(folder)

        verify(exactly = 0) {
            anyConstructed<File>()
            constructedWith<Backup>(EqMatcher(folder))
        }
        File("a", 1).read()
        assertFailsWith<AssertionError> {
            verify(exactly = 0) {
                anyConstructed<File>()
                constructedWith<Backup>(EqMatcher(folder))
            }
        }
    }

    @Test
    fun verificationDoesNotChangeLaterObjects() {
        every { anyConstructed<File>().read() } returns "stubbed"

        verify(exactly = 0) { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) }

        assertEquals("stubbed", File("a", 1).read())
        verify(exactly = 1) { anyConstructed<File>().read() }
    }

    @Test
    fun verificationKeepsStubsForTheSameMatchers() {
        every { constructedWith<File>(EqMatcher("a"), EqMatcher(1)).read() } returns "stubbed"

        verify(exactly = 0) { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) }

        assertEquals("stubbed", File("a", 1).read())
    }

    @Test
    fun clearForgetsConstructorCalls() {
        File(5)
        clearConstructorMockk(File::class, recordedCalls = false)
        verify(exactly = 1) { constructedWith<File>(EqMatcher(5)) }

        clearConstructorMockk(File::class)
        verify(exactly = 0) { constructedWith<File>(EqMatcher(5)) }

        clearMocks(File(5))
        verify(exactly = 0) { constructedWith<File>(EqMatcher(5)) }

        File(5)
        clearAllMocks()
        verify(exactly = 0) { constructedWith<File>(EqMatcher(5)) }
    }

    @Test
    fun waitsForALaterConstructorCall() {
        val worker =
            thread {
                Thread.sleep(100)
                File("a", 1)
            }

        val waited =
            measureTimeMillis {
                verify(timeout = 20_000) { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) }
            }
        worker.join()
        assertTrue(waited < 15_000, "waited $waited ms")
    }

    @Test
    fun orderedVerificationIsRejected() {
        mockkConstructor(Backup::class)
        val archive = mockk<Archive>()
        Backup(archive)

        for (verification in listOf<() -> Unit>(
            { verifyOrder { constructedWith<Backup>(EqMatcher(archive)) } },
            { verifySequence { constructedWith<Backup>(EqMatcher(archive)) } },
            { verifyAll { constructedWith<Backup>(EqMatcher(archive)) } },
            { verifyAny { constructedWith<Backup>(EqMatcher(archive)) } },
        )) {
            val message = assertFailsWith<MockKException> { verification() }.message!!
            assertTrue("constructedWith<T>(...) placeholder can only be verified with verify" in message, message)
        }
    }

    @Test
    fun mixedBlockVerifiesTheStandaloneConstructorPart() {
        val archive = mockk<Archive>(relaxed = true)

        File("a", 1)
        archive.add()

        assertFailsWith<AssertionError> {
            verify {
                constructedWith<File>(EqMatcher("b"), EqMatcher(2))
                archive.add()
            }
        }
    }

    @Test
    fun mixedBlockStillVerifiesTheRegularCall() {
        val archive = mockk<Archive>(relaxed = true)

        File("a", 1)

        assertFailsWith<AssertionError> {
            verify {
                constructedWith<File>(EqMatcher("a"), EqMatcher(1))
                archive.add()
            }
        }
    }

    @Test
    fun orderedMixedBlockRejectsThePlaceholder() {
        val archive = mockk<Archive>(relaxed = true)

        File("a", 1)
        archive.add()

        val message =
            assertFailsWith<MockKException> {
                verifyOrder {
                    constructedWith<File>(EqMatcher("a"), EqMatcher(1))
                    archive.add()
                }
            }.message!!
        assertTrue("can only be verified with verify" in message, message)
    }

    @Test
    fun wasNotMarkerOfAPlaceholderKeepsItsFlow() {
        assertFailsWith<MockKException> {
            verify { constructedWith<File>(EqMatcher("a"), EqMatcher(1)) wasNot Called }
        }
    }
}
