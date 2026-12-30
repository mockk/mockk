package io.mockk.impl.verify

import io.mockk.CapturingMatcher
import io.mockk.InternalPlatformDsl.toStr
import io.mockk.MockKGateway.CallVerifier
import io.mockk.MockKGateway.ConstructorMockFactory
import io.mockk.MockKGateway.VerificationParameters
import io.mockk.MockKGateway.VerificationResult
import io.mockk.RecordedCall
import io.mockk.impl.log.SafeToString
import io.mockk.impl.recording.ConstructorCallPlaceholder

internal class ConstructorCallVerifier(
    private val constructorMockFactory: ConstructorMockFactory,
    private val safeToString: SafeToString,
    private val placeholders: List<ConstructorCallPlaceholder>,
) : CallVerifier {
    private val captureBlocks = mutableListOf<() -> Unit>()

    override fun verify(
        verificationSequence: List<RecordedCall>,
        params: VerificationParameters,
    ): VerificationResult {
        captureBlocks.clear()
        for (placeholder in placeholders) {
            val matchingCalls = constructorMockFactory.constructorCalls(placeholder.cls, placeholder.matchers)
            placeholder.matchers.checkSlotCapture(matchingCalls.size, placeholder)
            if (matchingCalls.size !in params.min..params.max) {
                return VerificationResult.Failure(failureMessage(placeholder, matchingCalls.size, params))
            }
            captureBlocks.add {
                for (args in matchingCalls) {
                    for ((matcher, arg) in placeholder.matchers.zip(args)) {
                        if (matcher is CapturingMatcher) matcher.capture(arg)
                    }
                }
            }
        }
        return VerificationResult.OK(listOf())
    }

    override fun captureArguments() = captureBlocks.forEach { it() }

    private fun failureMessage(
        placeholder: ConstructorCallPlaceholder,
        nMatching: Int,
        params: VerificationParameters,
    ): String =
        safeToString.exec {
            val allCalls = constructorMockFactory.constructorCalls(placeholder.cls)
            "$placeholder. $nMatching matching constructor calls found, but needs ${callsBoundsMsg(params.min, params.max)}" +
                if (allCalls.isEmpty()) {
                    ""
                } else {
                    allCalls
                        .mapIndexed { i, args -> "${i + 1}) ${placeholder.cls.toStr()}(${args.joinToString(", ") { it.toStr() }})" }
                        .joinToString("\n", prefix = "\n\nConstructor calls:\n", postfix = "\n") +
                        arityHint(placeholder, allCalls)
                }
        }

    /**
     * A matcher list can only match a recorded call with the same argument count. Constructor
     * calls record every argument, also the one a caller omitted because it is defaulted, so a
     * partial matcher list can never match and the listing above shows a call that looks like a
     * match. When no recorded call even has the matched argument count, point at that with the
     * same guidance the no-matchers case gives.
     */
    private fun arityHint(
        placeholder: ConstructorCallPlaceholder,
        allCalls: List<List<Any?>>,
    ): String =
        if (placeholder.matchers.isNotEmpty() && allCalls.none { it.size == placeholder.matchers.size }) {
            "\n\nHint: no recorded constructor call has ${placeholder.matchers.size} argument(s), so a list of " +
                "${placeholder.matchers.size} matcher(s) cannot match any call. Pass one matcher for each constructor " +
                "parameter, also for a parameter with a default value; ConstantMatcher(true) accepts any value."
        } else {
            ""
        }

    private fun callsBoundsMsg(
        min: Int,
        max: Int,
    ): String =
        when {
            max == Int.MAX_VALUE -> "at least $min calls"
            min == max -> "exactly $min calls"
            else -> "at least $min and at most $max calls"
        }
}
