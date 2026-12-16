package io.mockk

import kotlin.coroutines.Continuation
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.math.min

/**
 * Returns one constant reply
 */
data class ConstantAnswer<T>(
    val constantValue: T,
) : Answer<T> {
    override fun answer(call: Call) = constantValue

    override fun toString(): String = "const($constantValue)"
}

/**
 * Delegates reply to the lambda function
 */
data class FunctionAnswer<T>(
    val answerFunc: (Call) -> T,
) : Answer<T> {
    override fun answer(call: Call): T = answerFunc(call)

    override fun toString(): String = "answer()"
}

/**
 * Delegates reply to the lambda suspendable function
 */
data class CoFunctionAnswer<T>(
    val answerFunc: suspend (Call) -> T,
) : Answer<T> {
    override fun answer(call: Call): T {
        val lastParam = call.invocation.args.lastOrNull()
        return if (lastParam is Continuation<*>) {
            OriginalCallContext.install {
                answerWithCallerContinuation(call, lastParam)
            }
        } else {
            InternalPlatformDsl.runCoroutine {
                answerFunc(call)
            }
        }
    }

    /**
     * Runs the block with the caller's continuation and settles the [OriginalCallContext]
     * afterwards (https://github.com/mockk/mockk/issues/1215).
     *
     * While the block runs, `callOriginal()` may hand the original method a guarded
     * completion of the caller. If the original suspended, the block's own outcome decides
     * the fate of the original's late resume: returning the suspension marker untouched
     * forwards it (the supported delegation shape), any other outcome drops it - the caller
     * is already completed, and a second completion would be the fatal coroutine error.
     * A failing block additionally surfaces as a [MockKException] pointing to
     * `coCallOriginal()` instead of whatever the leaked marker caused in the block.
     */
    @Suppress("UNCHECKED_CAST")
    private fun answerWithCallerContinuation(
        call: Call,
        callerContinuation: Continuation<*>,
    ): T {
        val context = OriginalCallContext.currentOrNull
        try {
            val result =
                InternalPlatformDsl
                    .coroutineCall {
                        answerFunc(call)
                    }.callWithContinuation(callerContinuation)

            if (context != null && context.isOriginalPending() && result !== COROUTINE_SUSPENDED) {
                context.cancelLateResume()
            }
            return result as T
        } catch (ex: CancellationException) {
            if (context != null && context.isOriginalPending()) {
                context.cancelLateResume()
            }
            throw ex
        } catch (ex: Throwable) {
            if (context != null && context.isOriginalPending()) {
                context.cancelLateResume()
                throw MockKException(CALL_ORIGINAL_MISUSE_MESSAGE, ex)
            }
            throw ex
        }
    }

    override suspend fun coAnswer(call: Call) = answerFunc(call)

    override fun toString(): String = "coAnswer()"

    companion object
}

/**
 * Required to signalize many answers available
 */
interface ManyAnswerable<out T> : Answer<T> {
    val hasMore: Boolean

    val flatAnswers: List<Answer<T>>
}

/**
 * Returns many different replies, each time moving the next list element.
 * Stops at the end.
 */
data class ManyAnswersAnswer<T>(
    val answers: List<Answer<T>>,
) : ManyAnswerable<T> {
    override val flatAnswers =
        answers.flatMap {
            when (it) {
                is ManyAnswerable<T> -> it.flatAnswers
                else -> listOf(it)
            }
        }

    private var pos = InternalPlatformDsl.counter()

    override val hasMore: Boolean
        get() = pos.value < flatAnswers.size

    override fun answer(call: Call): T {
        if (flatAnswers.isEmpty()) {
            throw MockKException("In many answers answer no answer available")
        }
        val pos = min(pos.increment(), (flatAnswers.size - 1).toLong()).toInt()
        return flatAnswers[pos].answer(call)
    }
}

/**
 * Throws exception instead of function reply
 */
data class ThrowingAnswer(
    val ex: Throwable,
) : Answer<Nothing> {
    override fun answer(call: Call): Nothing = throw ex
}
