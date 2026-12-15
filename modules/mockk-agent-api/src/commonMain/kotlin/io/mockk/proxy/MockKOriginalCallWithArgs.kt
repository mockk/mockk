package io.mockk.proxy

/**
 * Implemented by the original-call callable when the mock maker can re-invoke the
 * intercepted original method with different arguments.
 *
 * The arguments of a suspend method include the caller's continuation as the last one,
 * so replacing it lets the answer scope run the original with another continuation:
 * `coCallOriginal()` passes the answer block's own continuation so the result comes back
 * into the block, and the guarded `callOriginal()` path hands the original a completion
 * whose late resume can be dropped when the answer block fails
 * (https://github.com/mockk/mockk/issues/1215).
 */
interface MockKOriginalCallWithArgs {
    /**
     * Re-invokes the intercepted original method with [args]. Suspend methods expect
     * their continuation as the last argument; the result is either the method's value
     * or [kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED].
     */
    fun callWithArgs(args: Array<Any?>): Any?
}
