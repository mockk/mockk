package io.mockk.it

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class GenericSuspendResultTest {
    interface UseCase<I, O> {
        suspend operator fun invoke(input: I): Result<O>
    }

    class Implementation : UseCase<Unit, String> {
        override suspend fun invoke(input: Unit): Result<String> = Result.success("original")
    }

    @Test
    fun concreteMockCalledThroughGenericInterface() {
        val implementation = mockk<Implementation>()
        coEvery { implementation(Unit) } returns Result.success("stubbed")
        val useCase: UseCase<Unit, String> = implementation

        val value = runBlocking { useCase(Unit).getOrThrow() }

        assertEquals("stubbed", value)
        coVerify(exactly = 1) { implementation(Unit) }
    }

    @Test
    fun concreteMockCalledDirectly() {
        val implementation = mockk<Implementation>()
        coEvery { implementation(Unit) } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { implementation(Unit).getOrThrow() })
    }

    @Test
    fun stubThroughInterfaceAnswersConcreteCall() {
        val implementation = mockk<Implementation>()
        val useCase: UseCase<Unit, String> = implementation
        coEvery { useCase(Unit) } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { implementation(Unit).getOrThrow() })
        coVerify(exactly = 1) { useCase(Unit) }
    }

    @Test
    fun interfaceMockReturnsResult() {
        val useCase = mockk<UseCase<Unit, String>>()
        coEvery { useCase(Unit) } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { useCase(Unit).getOrThrow() })
    }

    @Test
    fun failedResultThroughGenericInterfacePreservesException() {
        val implementation = mockk<Implementation>()
        val failure = IllegalStateException("failed")
        coEvery { implementation(Unit) } returns Result.failure(failure)
        val useCase: UseCase<Unit, String> = implementation

        assertSame(failure, runBlocking { useCase(Unit).exceptionOrNull() })
    }

    abstract class TypeParameterUseCase<P, R> {
        abstract suspend operator fun invoke(params: P): R
    }

    open class ResultUseCase : TypeParameterUseCase<Unit, Result<String>>() {
        override suspend fun invoke(params: Unit): Result<String> = Result.success("original")
    }

    class ResultUseCaseOverride : ResultUseCase() {
        override suspend fun invoke(params: Unit): Result<String> = Result.success("override")
    }

    class NullableResultUseCase : TypeParameterUseCase<Unit, Result<String>?>() {
        override suspend fun invoke(params: Unit): Result<String>? = Result.success("original")
    }

    interface TypeParameterContract<P, R> {
        suspend fun run(params: P): R

        suspend fun run(name: String): Result<String>
    }

    class ResultContract : TypeParameterContract<Int, Result<String>> {
        override suspend fun run(params: Int): Result<String> = Result.success("original")

        override suspend fun run(name: String): Result<String> = Result.success(name)
    }

    class ResultRepository {
        suspend fun find(): Result<String> = Result.success("original")
    }

    @JvmInline
    value class UserId(
        val value: String,
    )

    @JvmInline
    value class Count(
        val value: Int,
    )

    interface Loader<T> {
        suspend fun load(): T
    }

    class UserIdLoader : Loader<UserId> {
        override suspend fun load(): UserId = UserId("original")
    }

    class CountLoader : Loader<Count> {
        override suspend fun load(): Count = Count(0)
    }

    interface AnyLoader {
        suspend fun load(): Any
    }

    class UserIdAnyLoader : AnyLoader {
        override suspend fun load(): UserId = UserId("original")
    }

    @Test
    fun overrideOfTypeParameterCalledDirectly() {
        val useCase = mockk<ResultUseCase>()
        coEvery { useCase(Unit) } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { useCase(Unit).getOrThrow() })
    }

    @Test
    fun overrideOfTypeParameterCalledThroughAbstractBase() {
        val useCase = mockk<ResultUseCase>()
        coEvery { useCase(Unit) } returns Result.success("stubbed")
        val base: TypeParameterUseCase<Unit, Result<String>> = useCase

        assertEquals("stubbed", runBlocking { base(Unit).getOrThrow() })
    }

    @Test
    fun failedResultFromOverrideOfTypeParameterPreservesException() {
        val useCase = mockk<ResultUseCase>()
        val failure = IllegalStateException("failed")
        coEvery { useCase(Unit) } returns Result.failure(failure)

        assertSame(failure, runBlocking { useCase(Unit).exceptionOrNull() })
    }

    @Test
    fun overrideOfOverrideOfTypeParameter() {
        val useCase = mockk<ResultUseCaseOverride>()
        coEvery { useCase(Unit) } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { useCase(Unit).getOrThrow() })
    }

    @Test
    fun nullableOverrideOfTypeParameter() {
        val useCase = mockk<NullableResultUseCase>()
        coEvery { useCase(Unit) } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { useCase(Unit)?.getOrThrow() })
    }

    @Test
    fun abstractBaseMockWithResultTypeArgument() {
        val useCase = mockk<TypeParameterUseCase<Unit, Result<String>>>()
        coEvery { useCase(Unit) } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { useCase(Unit).getOrThrow() })
    }

    @Test
    fun interfaceOverrideOfTypeParameterCalledDirectly() {
        val contract = mockk<ResultContract>()
        coEvery { contract.run(1) } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { contract.run(1).getOrThrow() })
    }

    @Test
    fun interfaceOverrideOfTypeParameterCalledThroughInterface() {
        val contract = mockk<ResultContract>()
        coEvery { contract.run(1) } returns Result.success("stubbed")
        val base: TypeParameterContract<Int, Result<String>> = contract

        assertEquals("stubbed", runBlocking { base.run(1).getOrThrow() })
    }

    @Test
    fun overloadOfOverrideOfTypeParameterReturningResult() {
        val contract = mockk<ResultContract>()
        coEvery { contract.run("name") } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { contract.run("name").getOrThrow() })
    }

    @Test
    fun nonOverridingFunctionReturningResult() {
        val repository = mockk<ResultRepository>()
        coEvery { repository.find() } returns Result.success("stubbed")

        assertEquals("stubbed", runBlocking { repository.find().getOrThrow() })
    }

    @Test
    fun valueClassFromOverrideOfTypeParameter() {
        val loader = mockk<UserIdLoader>()
        coEvery { loader.load() } returns UserId("stubbed")

        assertEquals(UserId("stubbed"), runBlocking { loader.load() })
    }

    @Test
    fun valueClassFromOverrideOfAnyReturningFunction() {
        val loader = mockk<UserIdAnyLoader>()
        coEvery { loader.load() } returns UserId("stubbed")

        assertEquals(UserId("stubbed"), runBlocking { loader.load() })
    }

    @Test
    fun primitiveValueClassFromOverrideOfTypeParameter() {
        val loader = mockk<CountLoader>()
        coEvery { loader.load() } returns Count(1)

        assertEquals(Count(1), runBlocking { loader.load() })
    }
}
