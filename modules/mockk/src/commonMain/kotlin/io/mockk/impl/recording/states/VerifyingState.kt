package io.mockk.impl.recording.states

import io.mockk.ArrayMatcher
import io.mockk.EqMatcher
import io.mockk.Matcher
import io.mockk.MockKDsl
import io.mockk.MockKException
import io.mockk.MockKGateway
import io.mockk.MockKGateway.CallVerifier
import io.mockk.MockKGateway.VerificationParameters
import io.mockk.MockKGateway.VerificationResult
import io.mockk.Ordering
import io.mockk.RecordedCall
import io.mockk.VarargMatcher
import io.mockk.impl.InternalPlatform
import io.mockk.impl.log.Logger
import io.mockk.impl.recording.CommonCallRecorder
import io.mockk.impl.recording.ConstructorCallPlaceholder
import io.mockk.impl.recording.PlaceholderArgMatcher
import io.mockk.impl.recording.WasNotCalled
import io.mockk.impl.stub.ConstructorPrototypeStub
import io.mockk.impl.stub.ConstructorStub
import io.mockk.impl.stub.MockKStub
import io.mockk.impl.stub.Stub
import io.mockk.impl.verify.ConstructorAggregateVerifier
import io.mockk.impl.verify.ConstructorCallVerifier
import io.mockk.impl.verify.TimeoutVerifier
import io.mockk.impl.verify.VerificationHelpers
import kotlin.reflect.KClass

class VerifyingState(
    recorder: CommonCallRecorder,
    val params: VerificationParameters,
) : RecordingState(recorder) {
    override val isVerifying: Boolean = true

    private val constructorCallPlaceholders = mutableListOf<ConstructorCallPlaceholder>()
    private var nEarlierPlaceholders = 0

    // Comparing the matchers of a placeholder can call mocks, these are not calls of the block
    private var nPlaceholderCalls = 0
    override var hasOnlyPlaceholderCalls: Boolean = true
        private set

    override fun <T : Any> constructorCallPlaceholder(
        cls: KClass<T>,
        matchers: List<Matcher<*>>,
        createPlaceholder: () -> T,
    ): T {
        val nOtherCalls = nCalls() - nPlaceholderCalls
        val placeholder =
            try {
                createPlaceholder()
            } finally {
                nPlaceholderCalls = nCalls() - nOtherCalls
            }
        constructorCallPlaceholders.add(ConstructorCallPlaceholder(placeholder, cls, matchers))
        return placeholder
    }

    override fun round(
        round: Int,
        total: Int,
    ) {
        if (nCalls() > nPlaceholderCalls) hasOnlyPlaceholderCalls = false
        nPlaceholderCalls = 0
        // The block runs again, so only the placeholders of the last run are verified
        if (round < total) nEarlierPlaceholders = constructorCallPlaceholders.size
        super.round(round, total)
    }

    override fun wasNotCalled(list: List<Any>) = addWasNotCalled(list)

    override fun recordingDone(): CallRecordingState {
        val constructorPlaceholders = recorder.constructorPlaceholders.toList()

        // A bare `anyConstructed<T>()` placeholder records no call of its own. When nothing
        // else was recorded, it is verified as an aggregate target. Any recorded call
        // (including `wasNot Called` markers) keeps the regular verification path.
        val aggregateConstructorVerification =
            recorder.calls.isEmpty() &&
                constructorPlaceholders.isNotEmpty() &&
                params.min == 0 &&
                params.max == 0

        val constructorCallsToVerify = constructorCallPlaceholders.drop(nEarlierPlaceholders)
        val constructorCallVerification =
            recorder.calls.isEmpty() &&
                constructorPlaceholders.isEmpty() &&
                constructorCallsToVerify.isNotEmpty() &&
                params.ordering == Ordering.UNORDERED

        if (!constructorCallVerification) {
            checkMissingCalls(constructorPlaceholders, aggregateConstructorVerification)
        }

        val mixedConstructorVerifiers = mixedConstructorVerifiers(params)

        val timeoutEnd = System.currentTimeMillis() + params.timeout

        val verifier =
            if (constructorCallVerification) {
                val constructorMockFactory = MockKGateway.implementation().constructorMockFactory
                constructorCallPlaceholders.forEach { constructorMockFactory.releasePlaceholder(it.cls, it.mock) }
                timeoutAware(
                    ConstructorCallVerifier(
                        constructorMockFactory,
                        recorder.safeToString,
                        constructorCallsToVerify,
                    ),
                )
            } else if (aggregateConstructorVerification) {
                timeoutAware(
                    ConstructorAggregateVerifier(
                        recorder.stubRepo,
                        MockKGateway.implementation().constructorMockFactory,
                        recorder.safeToString,
                        constructorPlaceholders,
                    ),
                )
            } else {
                recorder.factories.verifier(params)
            }

        val sorter = recorder.factories.verificationCallSorter()

        sorter.sort(recorder.calls)
        checkPrivateCallsRecorded(sorter.regularCalls)

        val outcome =
            recorder.safeExec {
                verifier.verify(
                    sorter.regularCalls,
                    params,
                )
            }

        log.trace { "Done verification. Outcome: $outcome" }
        failIfNotPassed(outcome, params.inverse)

        for (mixedVerifier in mixedConstructorVerifiers) {
            val constructorOutcome =
                recorder.safeExec {
                    mixedVerifier.verify(sorter.regularCalls, params)
                }
            log.trace { "Done mixed constructor verification. Outcome: $constructorOutcome" }
            failIfNotPassed(constructorOutcome, params.inverse)
        }

        val hasWasNotCalls = sorter.wasNotCalledCalls.isNotEmpty() || sorter.wasNotCalledCallResults.isNotEmpty()
        if (params.timeout > 0 && hasWasNotCalls) {
            // A later call still breaks `wasNot Called`, so it is only checked once the timeout has elapsed.
            Thread.sleep((timeoutEnd - System.currentTimeMillis()).coerceAtLeast(0))
        }
        checkWasNotCalled(sorter.wasNotCalledCalls, sorter.wasNotCalledCallResults)

        // Even a matching call can fail an inverse verification or a later wasNot check.
        if (outcome.matches) {
            verifier.captureArguments()
            for (mixedVerifier in mixedConstructorVerifiers) {
                mixedVerifier.captureArguments()
            }
        }
        markVerified(outcome)

        return recorder.factories.answeringState(recorder)
    }

    /**
     * Verifiers of constructor placeholders that stand alone in a block that also makes
     * regular calls.
     *
     * A placeholder records no call of its own, so such a block is not empty and used to
     * fall through to the regular verification, which silently dropped the placeholder's
     * assertion: `verify { constructedWith<File>(EqMatcher("b"), EqMatcher(2)); mock.add() }`
     * passed while `mock.add()` was called, although no matching `File` was ever
     * constructed. The standalone placeholders are verified next to the regular calls with
     * the same bounds, the same way the constructor-only blocks verify them.
     *
     * A placeholder that is not standalone keeps its regular verification: a call on the
     * placeholder verifies the call against the constructed instances' calls, and a
     * placeholder handed to another call as an argument verifies that call — both were
     * already the behavior before, and constructing nothing stays required by the bounds of
     * the block. `wasNot Called` markers are not demands, so a block of a placeholder and
     * markers only keeps its own flow. Ordered verification APIs reject constructor
     * placeholders in every other case (see [checkMissingCalls]), so a mixed ordered block
     * is rejected here instead of silently verifying only the calls.
     */
    private fun mixedConstructorVerifiers(params: VerificationParameters): List<CallVerifier> {
        val barePlaceholders = recorder.constructorPlaceholders.toList()
        if (constructorCallPlaceholders.isEmpty() && barePlaceholders.isEmpty()) {
            return listOf()
        }
        val regularCallsInBlock =
            recorder.calls.count { it.matcher.method != WasNotCalled.method }
        if (regularCallsInBlock == 0) {
            return listOf()
        }
        val attachedPlaceholders =
            recorder.calls
                .filter { it.matcher.method != WasNotCalled.method }
                .flatMap { call -> placeholderMocksAttachedTo(call, barePlaceholders) }
        val standalonePlaceholders =
            constructorCallPlaceholders.filter { placeholder ->
                attachedPlaceholders.none { it === placeholder.mock }
            }
        val standaloneBarePlaceholders =
            barePlaceholders.filter { placeholder ->
                attachedPlaceholders.none { it === placeholder }
            }
        if (standalonePlaceholders.isEmpty() && standaloneBarePlaceholders.isEmpty()) {
            return listOf()
        }
        if (params.ordering != Ordering.UNORDERED) {
            throw MockKException(
                "A constructor placeholder can only be verified with verify { ... } or coVerify { ... }.",
            )
        }

        val constructorMockFactory = MockKGateway.implementation().constructorMockFactory
        val verifiers = mutableListOf<CallVerifier>()
        if (standalonePlaceholders.isNotEmpty()) {
            constructorCallPlaceholders.forEach { constructorMockFactory.releasePlaceholder(it.cls, it.mock) }
            verifiers +=
                timeoutAware(
                    ConstructorCallVerifier(
                        constructorMockFactory,
                        recorder.safeToString,
                        standalonePlaceholders,
                    ),
                )
        }
        for (placeholder in standaloneBarePlaceholders) {
            verifiers +=
                timeoutAware(
                    ConstructorAggregateVerifier(
                        recorder.stubRepo,
                        constructorMockFactory,
                        recorder.safeToString,
                        listOf(placeholder),
                    ),
                )
        }
        return verifiers
    }

    /**
     * The placeholders of [barePlaceholders] (their representative mocks) that the call
     * touches: as its receiver, or anywhere inside its argument values. A touched
     * placeholder takes part in the regular verification of the call, so it is not verified
     * as a constructor target.
     */
    private fun placeholderMocksAttachedTo(
        call: RecordedCall,
        barePlaceholders: List<Any>,
    ): List<Any> {
        val constructedWithPlaceholders = constructorCallPlaceholders.map { it.mock }
        val placeholders = constructedWithPlaceholders + barePlaceholders
        val touched = mutableListOf<Any>()
        if (placeholders.any { it === call.matcher.self }) {
            touched.addAll(placeholders.filter { it === call.matcher.self })
        }
        for (arg in call.matcher.args) {
            touched.addAll(placeholdersAttachedToMatcher(arg, placeholders))
        }
        return touched.distinctBy { InternalPlatform.ref(it) }
    }

    /**
     * The placeholders an argument matcher accepts: a placeholder handed over directly is
     * recorded as a constructor-instance matcher for it, a placeholder wrapped in `eq(...)`
     * or nested in a container argument holds the placeholder instance as its value.
     */
    private fun placeholdersAttachedToMatcher(
        matcher: Matcher<*>,
        placeholders: List<Any>,
    ): List<Any> =
        when (matcher) {
            is PlaceholderArgMatcher -> placeholders.filter { matcher.matchesPlaceholder(it) }
            is EqMatcher<*> -> placeholdersAttachedToValue(matcher.value, placeholders)
            is ArrayMatcher<*> -> matcher.matchers.flatMap { placeholdersAttachedToMatcher(it, placeholders) }
            is VarargMatcher<*> -> (matcher.prefix + matcher.postfix).flatMap { placeholdersAttachedToMatcher(it, placeholders) }
            else -> listOf()
        }

    private fun placeholdersAttachedToValue(
        value: Any?,
        placeholders: List<Any>,
    ): List<Any> {
        if (value == null) {
            return listOf()
        }
        val direct = placeholders.filter { it === value }
        return when (value) {
            is List<*> -> direct + value.flatMap { placeholdersAttachedToValue(it, placeholders) }
            is Set<*> -> direct + value.flatMap { placeholdersAttachedToValue(it, placeholders) }
            is Map<*, *> ->
                direct +
                    value.flatMap { (key, entry) ->
                        placeholdersAttachedToValue(key, placeholders) + placeholdersAttachedToValue(entry, placeholders)
                    }
            is Collection<*> -> direct + value.flatMap { placeholdersAttachedToValue(it, placeholders) }
            is Pair<*, *> ->
                direct + placeholdersAttachedToValue(value.first, placeholders) +
                    placeholdersAttachedToValue(value.second, placeholders)
            is Triple<*, *, *> ->
                direct + placeholdersAttachedToValue(value.first, placeholders) +
                    placeholdersAttachedToValue(value.second, placeholders) +
                    placeholdersAttachedToValue(value.third, placeholders)
            is Array<*> -> direct + value.flatMap { placeholdersAttachedToValue(it, placeholders) }
            else -> direct
        }
    }

    /**
     * A bare `anyConstructed<T>()` placeholder records no call, so an empty block is
     * expected when the placeholder is verified as an aggregate (`exactly = 0`).
     * In every other case an empty block is an error.
     */
    private fun checkMissingCalls(
        constructorPlaceholders: List<Any>,
        aggregateConstructorVerification: Boolean,
    ) {
        if (recorder.calls.isEmpty() && !aggregateConstructorVerification) {
            val placeholderHint =
                if (constructorPlaceholders.isNotEmpty()) {
                    "\n\nA bare anyConstructed<T>() placeholder can only be verified with exactly = 0."
                } else if (constructorCallPlaceholders.isNotEmpty()) {
                    "\n\nA bare constructedWith<T>(...) placeholder can only be verified with verify { ... } or coVerify { ... }."
                } else {
                    ""
                }
            throw MockKException("Missing calls inside verify { ... } block.$placeholderHint")
        }
    }

    /**
     * A mock records its private and protected calls only with `recordPrivateCalls`. Without it such
     * a call can't be verified: `exactly = 0` would pass although the function was called.
     */
    private fun checkPrivateCallsRecorded(calls: List<RecordedCall>) {
        for (call in calls) {
            val method = call.matcher.method
            val stub = recorder.stubRepo[call.matcher.self] ?: continue
            val recordsPrivateCalls =
                when (stub) {
                    is MockKStub -> stub.recordPrivateCalls
                    is ConstructorStub -> stub.recordPrivateCalls
                    else -> true
                }
            if (method.privateCall && !recordsPrivateCalls) {
                throw MockKException(
                    "Calls of the private or protected function ${method.name} are not recorded by ${stub.toStr()}. " +
                        "Create the mock with recordPrivateCalls = true to verify them.",
                )
            }
        }
    }

    /**
     * A verification with timeout waits for late constructions to happen, the same way
     * regular zero-call verifications do.
     */
    private fun timeoutAware(verifier: CallVerifier): CallVerifier =
        if (params.timeout > 0) {
            TimeoutVerifier(recorder.stubRepo, verifier, constructorCallPlaceholders.map { it.cls })
        } else {
            verifier
        }

    private fun failIfNotPassed(
        outcome: VerificationResult,
        inverse: Boolean,
    ) {
        when (outcome) {
            is VerificationResult.OK ->
                if (inverse) {
                    val callsReport = VerificationHelpers.formatCalls(outcome.verifiedCalls)
                    throw AssertionError("Inverse verification failed.\n\nVerified calls:\n$callsReport")
                }
            is VerificationResult.Failure ->
                if (!inverse) {
                    throw AssertionError("Verification failed: ${outcome.message}")
                }
        }
    }

    private fun markVerified(outcome: VerificationResult) {
        if (outcome is VerificationResult.OK) {
            for (invocation in outcome.verifiedCalls) {
                recorder.ack.markCallVerified(invocation)
            }
        }
    }

    private fun checkWasNotCalled(
        mocks: List<RecordedCall>,
        callResults: List<RecordedCall>,
    ) {
        for (callResult in callResults) {
            checkCallWasNotCalled(callResult)
        }

        val mockTargets = mocks.map { it.matcher.self }
        val calledStubs = mutableListOf<Stub>()
        for (mock in mockTargets) {
            if (!MockKDsl.internalIsMockKMock(
                    mock = mock,
                    regular = true,
                    spy = true,
                    objectMock = true,
                    staticMock = true,
                    constructorMock = true,
                )
            ) {
                val placeholderHint =
                    if (recorder.stubRepo[mock] is ConstructorPrototypeStub) {
                        // The placeholder IS a mock, so the generic message alone reads like a
                        // user error. Point at the supported negation: the constructor-call
                        // verification with zero allowed calls.
                        val anyForm =
                            "verify(exactly = 0) { anyConstructed<T>() } or " +
                                "verify(exactly = 0) { constructedWith<T>(...) }"
                        "\n\nA constructor placeholder can't be negated with wasNot Called. " +
                            "To assert that nothing was constructed, verify the placeholder with zero calls: $anyForm."
                    } else {
                        ""
                    }
                throw MockKException("was not can only be called on a mocked object$placeholderHint")
            }
            val stub = recorder.stubRepo.stubFor(mock)
            val calls = stub.allRecordedCalls()
            if (calls.isNotEmpty()) {
                calledStubs += stub
            }
        }

        if (calledStubs.isNotEmpty()) {
            if (calledStubs.size == 1) {
                val calledStub = calledStubs[0]
                throw AssertionError(
                    recorder.safeExec {
                        "Verification failed: ${calledStub.toStr()} should not be called:\n" +
                            calledStub.allRecordedCalls().joinToString("\n")
                    },
                )
            } else {
                throw AssertionError(
                    recorder.safeExec {
                        "Verification failed: ${calledStubs.joinToString(", ") { it.toStr() }} should not be called:\n" +
                            calledStubs.flatMap { it.allRecordedCalls() }.joinToString("\n")
                    },
                )
            }
        }
    }

    /**
     * `mock.method(args) wasNot Called`: the receiver of `wasNot` is the result of a call
     * recorded inside the verify block, so the check applies to that call pattern and not
     * to the receiver object. Verifying it with zero allowed calls fails when the mock
     * recorded a matching invocation (issue #1290).
     *
     * [recordingDone] has already waited for the whole timeout before coming here, so the
     * check runs without one: keeping the original timeout would make its verifier wait a
     * second time (issue #1709).
     */
    private fun checkCallWasNotCalled(call: RecordedCall) {
        checkPrivateCallsRecorded(listOf(call))

        val wasNotParams =
            params.copy(
                ordering = Ordering.UNORDERED,
                min = 0,
                max = 0,
                timeout = 0,
            )
        val verifier = recorder.factories.verifier(wasNotParams)

        val outcome =
            recorder.safeExec {
                verifier.verify(listOf(call), wasNotParams)
            }

        if (outcome is VerificationResult.Failure) {
            throw AssertionError(
                recorder.safeExec {
                    "Verification failed: ${outcome.message}"
                },
            )
        }
    }

    companion object {
        val log = Logger<VerifyingState>()
    }
}
