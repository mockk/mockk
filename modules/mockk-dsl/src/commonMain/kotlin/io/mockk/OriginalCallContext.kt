package io.mockk

import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED

/**
 * Message of the error raised when the non-suspend [MockKAnswerScope.callOriginal] is used
 * inside a `coAnswers` block and the original method suspends
 * (https://github.com/mockk/mockk/issues/1215).
 */
internal const val CALL_ORIGINAL_MISUSE_MESSAGE =
    "callOriginal() was used in a coAnswers block and the original method suspended, so the " +
        "answer block received the COROUTINE_SUSPENDED marker instead of the result. Use the " +
        "suspend coCallOriginal() instead: it suspends the answer block until the original " +
        "method completes and returns its real result. " +
        "See https://github.com/mockk/mockk/issues/1215"

/**
 * Per-answer-invocation bookkeeping for answer-scope original calls in a `coAnswers` block
 * (https://github.com/mockk/mockk/issues/1215).
 *
 * The non-suspend `callOriginal()` invokes the original method with the *caller's*
 * continuation (it is the last recorded argument). When the original actually suspends, the
 * block receives the [COROUTINE_SUSPENDED] marker instead of a result, and the original later
 * resumes the caller directly, bypassing the block. That is fine while the block returns the
 * marker untouched (the supported delegation shape), but the moment the block consumes the
 * marker as a value, or ends with any other outcome, the caller is completed twice - once by
 * the block's failure or result, once by the original's late resume - which kills the whole
 * test coroutine with a fatal coroutine error.
 *
 * [CoFunctionAnswer] installs a fresh context for every answer invocation, and
 * [MockKAnswerScope.callOriginal] hands the original a [GuardedCompletion] instead of the raw
 * caller continuation. The original's late resume is therefore only forwarded while the block
 * delegated cleanly; otherwise it is dropped, and the block's failure surfaces as a
 * [MockKException] pointing to `coCallOriginal()` instead of the fatal error.
 */
internal class OriginalCallContext {
    @Volatile
    private var pending = false

    @Volatile
    private var dropLateResume = false

    /**
     * Marks that the original method went through the guarded invocation and suspended, so
     * it still holds the guarded completion of the caller.
     */
    fun markOriginalPending() {
        pending = true
    }

    fun isOriginalPending(): Boolean = pending

    /**
     * Stops forwarding the original's late resume: the caller has already been completed by
     * the answer block's own outcome, so a second completion would corrupt it.
     */
    fun cancelLateResume() {
        dropLateResume = true
    }

    /**
     * Wraps the caller's continuation for the original method invocation.
     */
    fun wrapCompletion(callerContinuation: Continuation<*>): Continuation<Any?> = GuardedCompletion(this, callerContinuation)

    private class GuardedCompletion(
        private val originalCallContext: OriginalCallContext,
        private val delegate: Continuation<*>,
    ) : Continuation<Any?> {
        override val context: CoroutineContext
            get() = delegate.context

        override fun resumeWith(result: Result<Any?>) {
            if (originalCallContext.dropLateResume) {
                return
            }
            @Suppress("UNCHECKED_CAST")
            (delegate as Continuation<Any?>).resumeWith(result)
        }
    }

    companion object {
        /**
         * One answer invocation at a time runs on the thread that executes the answer block
         * (until its first suspension, which ends the block's synchronous part), so a plain
         * thread local hand-off is enough for the block to reach the context from
         * `callOriginal()`.
         */
        private val current: InternalRef<Array<Any?>> =
            InternalPlatformDsl.threadLocal { arrayOfNulls<Any?>(1) }

        /**
         * Installs a fresh context for the duration of [block], restoring any outer one.
         */
        internal inline fun <T> install(block: () -> T): T {
            val holder = current.value
            val previous = holder[0]
            holder[0] = OriginalCallContext()
            try {
                return block()
            } finally {
                holder[0] = previous
            }
        }

        internal val currentOrNull: OriginalCallContext?
            get() = current.value[0] as? OriginalCallContext
    }
}
