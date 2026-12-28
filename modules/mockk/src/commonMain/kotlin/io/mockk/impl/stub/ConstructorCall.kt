package io.mockk.impl.stub

import io.mockk.impl.InternalPlatform

internal class ConstructorCall(
    @Volatile var args: List<Any?>?,
    val delegatedArgs: List<Any?>?,
) {
    val timestamp = InternalPlatform.time()
}
