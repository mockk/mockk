package io.mockk.impl.stub

import io.mockk.Invocation
import io.mockk.InvocationMatcher
import io.mockk.MethodDescription
import io.mockk.MockKGateway
import io.mockk.impl.InternalPlatform
import kotlin.reflect.KClass

internal class ConstructorPrototypeStub(
    type: KClass<*>,
    name: String,
    gatewayAccess: StubGatewayAccess,
    recordPrivateCalls: Boolean,
) : SpyKStub<Any>(type, name, gatewayAccess, recordPrivateCalls, MockType.CONSTRUCTOR),
    MockKGateway.ConstructorMockFactory.Prototype {
    lateinit var receiver: Any

    val constructorCalls = InternalPlatform.synchronizedMutableList<ConstructorCall>()

    override fun clear(options: MockKGateway.ClearOptions) {
        super.clear(options)
        if (options.recordedCalls) constructorCalls.clear()
    }

    // A concrete receiver must see only the records owned by its constructor group.
    val instanceRecords: Stub =
        object : Stub by this {
            override fun allRecordedCalls() = super@ConstructorPrototypeStub.allRecordedCalls()

            override fun allRecordedCalls(method: MethodDescription) = super@ConstructorPrototypeStub.allRecordedCalls(method)

            override fun verifiedCalls() = super@ConstructorPrototypeStub.verifiedCalls()

            override fun excludeRecordedCalls(
                params: MockKGateway.ExclusionParameters,
                matcher: InvocationMatcher,
            ) = super@ConstructorPrototypeStub.excludeRecordedCalls(params, matcher)
        }

    @Volatile
    var fallback: ConstructorPrototypeStub? = null
        private set

    @Volatile
    private var earlierPrototypes = emptyList<ConstructorPrototypeStub>()

    // Instances created before anyConstructed was requested already have exact-argument
    // prototypes. Keep their recorded invocations and verification marks on the owning stub.
    fun includeEarlierPrototypes(prototypes: List<ConstructorPrototypeStub>) {
        earlierPrototypes = prototypes
        for (prototype in prototypes) prototype.fallback = this
    }

    override fun alsoRepresents(
        recordedReceiver: Any,
        expectedReceiver: Any,
    ): Boolean = recordedReceiver === receiver && fallback?.receiver === expectedReceiver

    override fun answerWhenMissing(
        invocation: Invocation,
        recordCallStep: () -> Unit,
    ): Any? {
        val default = fallback ?: return super.answerWhenMissing(invocation, recordCallStep)
        return default.answerWithRecordStep(invocation, recordCallStep)
    }

    override fun recordCall(invocation: Invocation) {
        super.recordCall(invocation)
        fallback?.let(gatewayAccess.stubRepository::notifyCallRecorded)
    }

    override fun allRecordedCalls(): List<Invocation> = history(super.allRecordedCalls()) { it.allRecordedCalls() }

    override fun allRecordedCalls(method: MethodDescription): List<Invocation> =
        history(super.allRecordedCalls(method)) { it.allRecordedCalls(method) }

    override fun callsExceptThoseReturningFunction(
        method: MethodDescription,
        function: Any,
    ): List<Invocation> =
        history(super.callsExceptThoseReturningFunction(method, function)) { it.callsExceptThoseReturningFunction(method, function) }

    override fun verifiedCalls(): List<Invocation> = history(super.verifiedCalls()) { it.verifiedCalls() }

    private inline fun history(
        own: List<Invocation>,
        calls: (ConstructorPrototypeStub) -> List<Invocation>,
    ): List<Invocation> = if (earlierPrototypes.isEmpty()) own else (own + earlierPrototypes.flatMap(calls)).sortedBy { it.timestamp }

    override fun excludeRecordedCalls(
        params: MockKGateway.ExclusionParameters,
        matcher: InvocationMatcher,
    ) {
        super.excludeRecordedCalls(params, matcher)
        earlierPrototypes.forEach { it.excludeRecordedCalls(params, matcher.copy(self = it.receiver)) }
    }
}
