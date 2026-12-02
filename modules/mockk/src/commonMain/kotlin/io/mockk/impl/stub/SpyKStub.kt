package io.mockk.impl.stub

import io.mockk.Invocation
import kotlin.reflect.KClass

open class SpyKStub<T : Any>(
    cls: KClass<out T>,
    name: String,
    gatewayAccess: StubGatewayAccess,
    recordPrivateCalls: Boolean,
    mockType: MockType,
) : MockKStub(cls, name, false, false, gatewayAccess, recordPrivateCalls, mockType) {
    override fun defaultAnswer(invocation: Invocation): Any? = invocation.originalCall()
}
