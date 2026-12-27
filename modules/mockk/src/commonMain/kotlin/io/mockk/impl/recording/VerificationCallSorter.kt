package io.mockk.impl.recording

import io.mockk.ArrayMatcher
import io.mockk.EqMatcher
import io.mockk.Matcher
import io.mockk.RecordedCall
import io.mockk.VarargMatcher
import io.mockk.core.ValueClassSupport.boxedValue
import io.mockk.impl.InternalPlatform
import io.mockk.impl.Ref

private const val CONTAINER_MAX_DEPTH = 8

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
            // A call can be reached twice (a marker's own chain and a later marker's
            // argument walk pointing at the same call). The first removal already carried
            // out its subtree walk, so the second one has nothing left to do; skipping it
            // also keeps the argument walk below finite on chains that converge.
            if (!callSet.remove(InternalPlatform.ref(call))) {
                return
            }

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
            // leading calls of `verifyAny`. The produced values can also sit inside a
            // container argument — `mock.stringOp(listOf(mock.intOp(1))) wasNot Called`
            // builds its argument around the produced value — so the walk follows the
            // elements of the container the same way the substitution walk
            // (SubstitutionProbe) does when it replaces the temporaries inside arguments.
            val callIndex = calls.indexOfFirst { it === call }
            if (callIndex < 0) {
                return
            }
            // The consumed slots of one negated call, in evaluation order: one entry per
            // argument value and per element inside it. A slot is resolved to the closest
            // preceding call that returned that value. The same recorded value can fill
            // several slots — the recorder fabricates one shared "any value" per type, so
            // `mock.pairOp(mock.intOp(1) to mock.intOp(2))` builds its pair around the same
            // fabricated instance twice — and each slot was handed that instance by the
            // call that produced it for the slot: the producers of consecutive slots of one
            // value follow each other backwards through the call list, so every next slot
            // of a value resolves strictly before the producer its previous slot took.
            val slots = mutableListOf<Any?>()
            for (arg in call.matcher.args) {
                // A vararg argument is matched by a composite matcher of per-element
                // matchers, so a value the block built inside a vararg element — a list
                // passed as one vararg element — sits one level down the matcher tree. The
                // leaves that hold concrete values are equality matchers; composite
                // matchers are followed into, and the plain value walk applies to each
                // leaf value.
                for (value in eqMatcherValues(arg)) {
                    slots.addAll(consumedValues(value))
                }
            }
            // The per-value cursor of the slots resolved by identity. Slots resolved by
            // value instead get their own cursor, keyed by the value itself: the identity
            // of a suspend-passed primitive is meaningless (see below), so two slots of one
            // negated suspend call holding the same value would never see each other's
            // limit — the second slot found the closest producer unbounded and matched it
            // again, leaving the farther producer of the pair demanded as a regular
            // pattern.
            val slotProducerLimit = mutableMapOf<Ref, Int>()
            val suspendSlotProducerLimit = mutableMapOf<Any?, Int>()
            for (consumed in slots) {
                if (consumed == null) {
                    continue
                }
                // When the negated call is a suspend function, its primitive arguments
                // reach it re-boxed: inside a suspend block the compiler hands values to
                // suspend functions through `kotlin.coroutines.jvm.internal.Boxing`, which
                // allocates a fresh wrapper for every type but Boolean and Byte (#1707).
                // The re-boxed argument is therefore never identical to the recorded return
                // value of the call that produced it, and for `Double` and `Float` no JVM
                // cache hides the difference — `mock.stringOp(mock.doubleOp(1)) wasNot
                // Called` could not resolve its argument call at all and kept demanding it
                // as a regular pattern. Such a slot is resolved by value: it is always the
                // closest preceding call of the same type, so a later unrelated call stays
                // excluded.
                val byValue = call.matcher.method.isSuspend && consumed.isBoxedPrimitive()
                val upperBound =
                    if (byValue) {
                        suspendSlotProducerLimit[consumed]
                    } else {
                        slotProducerLimit[InternalPlatform.ref(consumed)]
                    }
                resultsInCallOrder
                    .lastOrNull {
                        it.first < callIndex &&
                            (upperBound == null || it.first < upperBound) &&
                            (it.second === consumed || (byValue && consumed == it.second))
                    }?.let {
                        if (byValue) {
                            suspendSlotProducerLimit[consumed] = it.first
                        } else {
                            slotProducerLimit[InternalPlatform.ref(consumed)] = it.first
                        }
                        removeChain(it.third)
                    }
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
     * The concrete values an argument matcher consumes by equality: its own value, or the
     * values of the per-element equality matchers a composite matcher is built from.
     * Composite matchers are how the recorder matches vararg and array arguments, so a
     * value inside one of their elements is only reachable through this walk.
     */
    private fun eqMatcherValues(
        matcher: Matcher<*>,
        into: MutableList<Any?> = mutableListOf(),
    ): List<Any?> {
        when (matcher) {
            is EqMatcher<*> -> into.add(matcher.value)
            is ArrayMatcher<*> -> matcher.matchers.forEach { eqMatcherValues(it, into) }
            is VarargMatcher<*> -> (matcher.prefix + matcher.postfix).forEach { eqMatcherValues(it, into) }
        }
        return into
    }

    /**
     * The values an argument value consumes: the value itself, plus — when it is a
     * container — every element inside it, so a call producing an element is recognized
     * the same way a call producing a whole argument is. The covered container types and
     * the depth limit are the substitution walk's (SubstitutionProbe /
     * `internalSubstitute`): collections, maps (keys and values), reference arrays and
     * `Pair`/`Triple`, eight levels deep, so a cyclic value cannot loop the walk.
     * Primitive arrays are not followed — their elements are primitives, which are never
     * temporaries or recorded results a container could have swallowed by reference.
     */
    private fun consumedValues(value: Any?): List<Any?> {
        val consumed = mutableListOf<Any?>()

        fun walk(
            element: Any?,
            depth: Int,
        ) {
            if (element == null || depth == 0) {
                return
            }
            consumed.add(element)
            val nextDepth = depth - 1
            when (element) {
                is List<*> -> element.forEach { walk(it, nextDepth) }
                is Set<*> -> element.forEach { walk(it, nextDepth) }
                is Map<*, *> ->
                    element.forEach { (key, entry) ->
                        walk(key, nextDepth)
                        walk(entry, nextDepth)
                    }
                is Collection<*> -> element.forEach { walk(it, nextDepth) }
                is Pair<*, *> -> {
                    walk(element.first, nextDepth)
                    walk(element.second, nextDepth)
                }
                is Triple<*, *, *> -> {
                    walk(element.first, nextDepth)
                    walk(element.second, nextDepth)
                    walk(element.third, nextDepth)
                }
                is Array<*> -> element.forEach { walk(it, nextDepth) }
            }
        }

        walk(value, CONTAINER_MAX_DEPTH)
        return consumed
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
