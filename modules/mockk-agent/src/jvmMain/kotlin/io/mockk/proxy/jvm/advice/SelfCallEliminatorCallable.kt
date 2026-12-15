package io.mockk.proxy.jvm.advice

import io.mockk.proxy.MockKOriginalCallWithArgs
import java.lang.reflect.Method
import java.util.concurrent.Callable

/**
 * Invokes the original method with self-call elimination: while the original runs, calls it
 * makes on itself are routed to the real implementation instead of re-entering the mock.
 *
 * This callable is what reaches [io.mockk.proxy.MockKInvocationHandler] as the way to call
 * the original, so [callWithArgs] re-invokes the method with caller-supplied arguments,
 * keeping the same elimination and value-class result boxing
 * (https://github.com/mockk/mockk/issues/1215).
 */
internal class SelfCallEliminatorCallable(
    private val callable: Callable<Any?>,
    private val self: Any,
    private val method: Method,
    private val recordedMethod: Method,
) : Callable<Any?>,
    MockKOriginalCallWithArgs {
    override fun call() =
        SelfCallEliminator.apply(self, method) {
            callable.call()
        }

    override fun callWithArgs(args: Array<Any?>): Any? =
        SelfCallEliminator.apply(self, method) {
            ErasedResultBoxingCallable(
                MethodCall(self, method, args),
                recordedMethod,
            ).call()
        }
}
