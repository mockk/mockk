package io.mockk.it

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.util.NoSuchElementException
import java.util.Optional
import java.util.OptionalDouble
import java.util.OptionalInt
import java.util.OptionalLong
import java.util.function.Function
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

// Regression tests for GitHub issue #1667 (and preservation of #973).
class OptionalChainStubbingTest {
    private data class Entity(
        val id: String,
    )

    private interface Repo {
        fun findById(id: String): Optional<Entity>

        fun findCount(id: String): OptionalInt

        fun findTimestamp(id: String): OptionalLong

        fun findScore(id: String): OptionalDouble
    }

    private interface AsyncRepo {
        suspend fun findById(id: String): Optional<Entity>
    }

    private fun Repo.findByIdOrNull(id: String): Entity? = findById(id).orElse(null)

    private suspend fun AsyncRepo.findByIdOrNull(id: String): Entity? = findById(id).orElse(null)

    @Test
    fun stubExtensionGoingThroughOptional() {
        val repo = mockk<Repo>()
        val entity = Entity("1")

        every { repo.findByIdOrNull("1") } returns entity

        assertEquals(entity, repo.findByIdOrNull("1"))
    }

    @Test
    fun stubExtensionGoingThroughOptionalWithMatchers() {
        val repo = mockk<Repo>()
        val entityOne = Entity("1")
        val fallback = Entity("other")

        every { repo.findByIdOrNull(any()) } returns fallback
        every { repo.findByIdOrNull(eq("1")) } returns entityOne

        assertEquals(entityOne, repo.findByIdOrNull("1"))
        assertEquals(fallback, repo.findByIdOrNull("2"))
    }

    @Test
    fun stubExplicitOptionalChain() {
        val repo = mockk<Repo>()
        val entity = Entity("1")

        every { repo.findById("1").orElse(null) } returns entity

        assertEquals(entity, repo.findById("1").orElse(null))
    }

    @Test
    fun stubExplicitOptionalChainReturningNull() {
        val repo = mockk<Repo>()

        every { repo.findById("1").orElse(null) } returns null

        assertNull(repo.findById("1").orElse(null))
    }

    @Test
    fun stubMultiStepOptionalChain() {
        val repo = mockk<Repo>()
        val extractId = Function<Entity, String> { it.id }

        every { repo.findById("1").map(extractId).orElse("") } returns "mapped"

        assertEquals("mapped", repo.findById("1").map(extractId).orElse(""))
    }

    @Test
    fun stubPrimitiveOptionalChains() {
        val repo = mockk<Repo>()

        every { repo.findCount("1").orElse(0) } returns 42
        every { repo.findTimestamp("1").orElse(0L) } returns 123456789L
        every { repo.findScore("1").orElse(0.0) } returns 9.5

        assertEquals(42, repo.findCount("1").orElse(0))
        assertEquals(123456789L, repo.findTimestamp("1").orElse(0L))
        assertEquals(9.5, repo.findScore("1").orElse(0.0))
    }

    @Test
    fun verifyCallChainThroughOptional() {
        val repo = mockk<Repo>()
        val entity = Entity("1")

        every { repo.findByIdOrNull("1") } returns entity

        assertEquals(entity, repo.findByIdOrNull("1"))
        verify(exactly = 1) { repo.findByIdOrNull("1") }
        verify(exactly = 1) { repo.findById("1").orElse(null) }
    }

    @Test
    fun stubSuspendExtensionGoingThroughOptional() =
        runBlocking {
            val repo = mockk<AsyncRepo>()
            val entity = Entity("1")

            coEvery { repo.findByIdOrNull("1") } returns entity

            assertEquals(entity, repo.findByIdOrNull("1"))
            coVerify(exactly = 1) { repo.findByIdOrNull("1") }
        }

    @Test
    fun stubOptionalChainOnRelaxedMockPreservesEmptyOptionalForUnstubbedCalls() {
        val repo = mockk<Repo>(relaxed = true)
        val entity = Entity("1")

        every { repo.findByIdOrNull("1") } returns entity

        assertEquals(entity, repo.findByIdOrNull("1"))

        val unstubbed = repo.findById("2")
        assertFalse(unstubbed.isPresent)
        assertEquals(Optional.empty<Entity>(), unstubbed)
        assertFailsWith<NoSuchElementException> { unstubbed.get() }
        assertNull(repo.findByIdOrNull("2"))
        assertEquals(OptionalInt.empty(), repo.findCount("2"))
        assertEquals(OptionalLong.empty(), repo.findTimestamp("2"))
        assertEquals(OptionalDouble.empty(), repo.findScore("2"))
    }

    @Test
    fun directOptionalStubbingAndRealOptionalsRemainUnaffected() {
        val repo = mockk<Repo>()
        val entityOne = Entity("1")
        val entityTwo = Entity("2")

        every { repo.findByIdOrNull("1") } returns entityOne
        every { repo.findById("2") } returns Optional.of(entityTwo)

        assertEquals(entityOne, repo.findByIdOrNull("1"))
        assertEquals(Optional.of(entityTwo), repo.findById("2"))
        assertEquals(entityTwo, repo.findByIdOrNull("2"))
        verify(exactly = 2) { repo.findById("2") }

        assertEquals(entityTwo, Optional.of(entityTwo).orElse(null))
        assertFailsWith<NoSuchElementException> { Optional.empty<Entity>().get() }
    }
}
