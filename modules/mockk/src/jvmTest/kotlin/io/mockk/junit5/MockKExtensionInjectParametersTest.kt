package io.mockk.junit5

import io.mockk.impl.annotations.InjectMockKs
import io.mockk.impl.annotations.MockK
import io.mockk.impl.annotations.SpyK
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder
import org.junit.jupiter.api.extension.ExtendWith
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@ExtendWith(MockKExtension::class)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class MockKExtensionInjectParametersTest {
    interface Repository

    class Service(
        val primary: Repository,
        val backup: Repository,
    )

    class ServiceWithSecondaryConstructor(
        val repository: Repository,
    ) {
        constructor() : this(object : Repository {})
    }

    class ServiceWithDefaultValue(
        val repository: Repository,
        val retries: Int = 3,
    )

    @Test
    @Order(1)
    fun `mocks of the same type are injected by name`(
        @MockK backup: Repository,
        @MockK primary: Repository,
        @InjectMockKs service: Service,
    ) {
        assertNotSame(primary, backup)
        assertSame(primary, service.primary)
        assertSame(backup, service.backup)
    }

    @Test
    @Order(2)
    fun `mocks of the same type are injected by name into a spy`(
        @MockK primary: Repository,
        @MockK backup: Repository,
        @SpyK service: Service,
    ) {
        assertSame(primary, service.primary)
        assertSame(backup, service.backup)
    }

    @Test
    @Order(3)
    fun `a mock with another name is injected by type and mocks of earlier tests are not`(
        @MockK repository: Repository,
        @InjectMockKs service: Service,
    ) {
        assertSame(repository, service.primary)
        assertSame(repository, service.backup)
    }

    @Test
    @Order(4)
    fun `the constructor taking the mocks is preferred over a secondary one without them`(
        @MockK repository: Repository,
        @InjectMockKs service: ServiceWithSecondaryConstructor,
        @SpyK spy: ServiceWithSecondaryConstructor,
    ) {
        assertSame(repository, service.repository)
        assertSame(repository, spy.repository)
    }

    @Test
    @Order(5)
    fun `constructor parameters without a mock keep their default value`(
        @MockK repository: Repository,
        @InjectMockKs service: ServiceWithDefaultValue,
    ) {
        assertSame(repository, service.repository)
        assertEquals(3, service.retries)
    }

    @Nested
    inner class ConstructorParameters(
        @MockK private val primary: Repository,
        @MockK private val backup: Repository,
        @InjectMockKs private val service: Service,
    ) {
        @Test
        fun `mocks of the same type are injected by name`() {
            assertSame(primary, service.primary)
            assertSame(backup, service.backup)
        }

        @Test
        fun `test method parameters see the constructor parameters`(
            @InjectMockKs other: Service,
        ) {
            assertSame(primary, other.primary)
            assertSame(backup, other.backup)
        }
    }
}
