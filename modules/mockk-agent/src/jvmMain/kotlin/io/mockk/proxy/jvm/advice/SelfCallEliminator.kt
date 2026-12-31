package io.mockk.proxy.jvm.advice

import java.lang.reflect.Method

internal object SelfCallEliminator {
    val selfCall = ThreadLocal<Any>()
    val selfCallMethod = ThreadLocal<Method>()

    fun isSelf(
        self: Any,
        method: Method,
    ): Boolean = selfCall.get() === self && selfCallMethod.get().let { checkOverride(it, method) || checkOverride(it.bridged(), method) }

    // A bridge running its own body forwards to the method it bridges, which may in turn call the
    // methods it overrides.
    private fun Method.bridged(): Method = if (isBridge) BridgeMethodResolver.findBridgedMethod(this) ?: this else this

    private fun checkOverride(
        method1: Method,
        method2: Method,
    ): Boolean =
        (method1.name == method2.name && method1.parameterTypes.contentEquals(method2.parameterTypes)) ||
            OverrideChecker.overrides(method1, method2) ||
            OverrideChecker.overrides(method2, method1)

    inline fun <T> apply(
        self: Any,
        method: Method,
        block: () -> T,
    ): T {
        val prevSelf = selfCall.get()
        val prevMethod = selfCallMethod.get()
        selfCall.set(self)
        selfCallMethod.set(method)

        return try {
            block()
        } finally {
            selfCall.set(prevSelf)
            selfCallMethod.set(prevMethod)
        }
    }
}
