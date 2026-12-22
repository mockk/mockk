package io.mockk.impl.recording

import io.mockk.EqMatcher
import io.mockk.RecordedCall
import io.mockk.core.ValueClassSupport.boxedValue
import io.mockk.impl.InternalPlatform

class VerificationCallSorter {
    /**
     * Markers of the form `mock wasNot Called`, verified by checking the recorded calls of
     * the mock itself.
     */
    lateinit var wasNotCalledCalls: List<RecordedCall>

    /**
     * Call patterns of the form `mock.method(args) wasNot Called`: the receiver of `wasNot`
     * was not a mock, but the result of a call recorded inside the verify block. The
     * producing call pattern must not have been invoked on the mock (issue #1290).
     */
    lateinit var wasNotCalledCallResults: List<RecordedCall>

    lateinit var regularCalls: List<RecordedCall>

    fun sort(calls: List<RecordedCall>) {
        val markers =
            calls.filter {
                it.matcher.method == WasNotCalled.method
            }

        val producingCalls = markers.map { marker -> marker.producingCall(calls) }

        val callSet =
            calls
                .map {
                    InternalPlatform.ref(it)
                }.toMutableList()

        // Recorded call results in call order, keyed by identity of the result value. The
        // recorder fabricates the same "any value" for the same return type (e.g. 0 for
        // every Int), so the results of unrelated calls of one type share one instance and
        // only the closest preceding call can be the producer of a later call's plain
        // argument value: the recorder hands the value to the block right after producing
        // it, so the consumer's argument instance comes from the last call before it that
        // returned that instance.
        val resultsInCallOrder =
            calls
                .mapIndexed { index, call -> Triple(index, call.retValue, call) }
                .filter { it.second != null }

        fun removeChain(call: RecordedCall) {
            callSet.remove(InternalPlatform.ref(call))

            val selfChain = call.selfChain
            if (selfChain != null) {
                removeChain(selfChain)
            }
            // The removed call's own argument calls are removed with it: they are
            // sub-expressions of it, so when the call is negated by a `wasNot Called`
            // marker, demanding them as regular patterns would contradict the assertion —
            // `mock.stringOp(mock.intOp(1)) wasNot Called` asserts the whole expression
            // never happened, and if it never happened its argument call never happened
            // either. This is the same second-class treatment argument calls get among the
            // leading calls of `verifyAny`.
            val callIndex = calls.indexOfFirst { it === call }
            if (callIndex < 0) {
                return
            }
            for (arg in call.matcher.args) {
                val value = (arg as? EqMatcher<*>)?.value ?: continue
                resultsInCallOrder
                    .lastOrNull {
                        it.first < callIndex &&
                            (
                                it.second === value ||
                                    // When the negated call is a suspend function, its primitive
                                    // arguments reach it re-boxed: inside a suspend block the
                                    // compiler hands values to suspend functions through
                                    // `kotlin.coroutines.jvm.internal.Boxing`, which allocates a
                                    // fresh wrapper for every type but Boolean and Byte (#1707).
                                    // The re-boxed argument is therefore never identical to the
                                    // recorded return value of the call that produced it, and for
                                    // `Double` and `Float` no JVM cache hides the difference —
                                    // `mock.stringOp(mock.doubleOp(1)) wasNot Called` could not
                                    // resolve its argument call at all and kept demanding it as
                                    // a regular pattern. Accept the producer by value for
                                    // suspend calls: it is always the closest preceding call of
                                    // the same type, so a later unrelated call stays excluded.
                                    (
                                        call.matcher.method.isSuspend &&
                                            value.isBoxedPrimitive() &&
                                            value == it.second
                                    )
                            )
                    }?.let { removeChain(it.third) }
            }
        }

        for (marker in markers) {
            removeChain(marker)
        }
        // For child-mock receivers the chain is already followed through marker.selfChain,
        // so removing it again is a no-op there; for value receivers it removes the
        // producing call, which must not be verified as a regular call.
        producingCalls.filterNotNull().forEach(::removeChain)

        wasNotCalledCalls =
            markers
                .zip(producingCalls)
                .filter { it.second == null }
                .map { it.first }
        wasNotCalledCallResults = producingCalls.filterNotNull()
        regularCalls = callSet.map { it.value as RecordedCall }.toList()
    }

    /**
     * The call that produced the receiver of a `wasNot Called` marker.
     *
     * When the method returns a mockable type, the receiver is a temporary mock that
     * [PermanentMocker] replaces with a child mock and links via [RecordedCall.selfChain].
     * For non-mockable return types (Unit, String, primitives, ...) the receiver is a plain
     * value with no chain: it is then resolved by identity, because the receiver handed to
     * `wasNot` is exactly the return value the recorder returned to the verify block, so it
     * is the same instance stored as the [RecordedCall.retValue] of the call evaluated
     * right before the marker.
     *
     * Returns null for markers that do not follow a recorded call (e.g. `mock wasNot Called`
     * or a receiver that is not linked to anything recorded in the block).
     */
    private fun RecordedCall.producingCall(calls: List<RecordedCall>): RecordedCall? {
        if (selfChain != null) {
            return selfChain
        }

        val markerIndex = calls.indexOfFirst { it === this }
        if (markerIndex <= 0) {
            return null
        }

        val candidate = calls[markerIndex - 1]
        if (candidate.matcher.method == WasNotCalled.method) {
            return null
        }

        // For void methods the JVM discards the recorded return value, so the block
        // evaluates the expression to the `Unit` singleton instead of the recorded
        // [RecordedCall.retValue].
        //
        // A primitive result reaches the block as a primitive and is boxed again at the call
        // site, so the receiver is another wrapper object whenever that boxing allocates:
        // `Float.valueOf` and `Double.valueOf` always do, and a suspend block boxes through
        // `kotlin.coroutines.jvm.internal.Boxing`, which allocates for every type but
        // Boolean and Byte (#1707). Such a receiver is compared by value.
        //
        // A non-suspend value-class result is unboxed by the proxy bridge, which returns the
        // underlying value the recorder produced, and the compiler boxes that value again at
        // the call site with the class's synthetic `box-impl`. The receiver is therefore
        // always a fresh box that can never be identical to the recorded return value, so it
        // is compared by its unboxed underlying value (#1727).
        return candidate.takeIf {
            it.retValue === matcher.self ||
                (it.matcher.method.returnsUnit && matcher.self === Unit) ||
                (it.retValue.isBoxedPrimitive() && it.retValue == matcher.self) ||
                (matcher.self.isValueClassInstance() && it.retValue == matcher.self.boxedValue)
        }
    }

    private fun Any?.isBoxedPrimitive(): Boolean =
        when (this) {
            is Boolean, is Byte, is Short, is Int, is Long, is Float, is Double, is Char -> true
            else -> false
        }

    /**
     * True when [this] is an instance of a `value class`: unboxing it yields another object,
     * while for a regular class [ValueClassSupport.boxedValue] returns the receiver itself.
     */
    private fun Any?.isValueClassInstance(): Boolean {
        if (this == null) {
            return false
        }
        return boxedValue !== this
    }
}
