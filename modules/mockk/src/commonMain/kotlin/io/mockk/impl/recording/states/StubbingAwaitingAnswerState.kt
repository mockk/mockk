package io.mockk.impl.recording.states

import io.mockk.Answer
import io.mockk.ConstantAnswer
import io.mockk.InternalPlatformDsl
import io.mockk.InvocationMatcher
import io.mockk.MockKGateway
import io.mockk.MockKSettings
import io.mockk.impl.log.Logger
import io.mockk.impl.recording.CommonCallRecorder
import io.mockk.impl.stub.AnswerAnsweringOpportunity
import io.mockk.impl.stub.MockKStub
import io.mockk.impl.stub.Stub

class StubbingAwaitingAnswerState(
    recorder: CommonCallRecorder,
) : CallRecordingState(recorder) {
    val log = recorder.safeToString(Logger<StubbingAwaitingAnswerState>())
    internal var lenientChainedCalls = false

    override fun answerOpportunity(): MockKGateway.AnswerOpportunity<*> {
        val calls = recorder.calls

        var answerOpportunity: AnswerAnsweringOpportunity<*>? = null

        for ((idx, recordedCall) in calls.withIndex()) {
            val lastCall = idx == calls.size - 1

            if (!lastCall && !recordedCall.isRetValueMock) continue

            val mock = recordedCall.matcher.self
            val stub = recorder.stubRepo.stubFor(mock)

            val ans =
                if (lastCall) {
                    answerOpportunity =
                        AnswerAnsweringOpportunity<Any>(
                            stub,
                            recordedCall.matcher,
                        ) {
                            recorder.safeExec { recordedCall.matcher.toString() }
                        }
                    answerOpportunity
                } else {
                    ConstantAnswer(recordedCall.retValue)
                }

            stub.addAnswer(recordedCall.matcher, ans)
            if (!lastCall && lenientChainedCalls) {
                stub.markAnswerLenient(recordedCall.matcher)
            }

            if (stub::class == MockKStub::class) {
                assignFieldIfMockingProperty(stub, mock, recordedCall.matcher, ans)
            }
        }

        calls.clear()

        log.trace { "Done stubbing. Still accepting additional answers" }

        recorder.state = recorder.factories.answeringState(recorder)
        return answerOpportunity!!
    }

    private fun assignFieldIfMockingProperty(
        stub: Stub,
        mock: Any,
        matcher: InvocationMatcher,
        ans: Answer<Any?>,
    ) {
        if (ans is AnswerAnsweringOpportunity<*>) {
            ans.onFirstAnswer { answer ->
                assignFieldIfMockingProperty(stub, mock, matcher, answer)
            }
            return
        }
        try {
            if (ans !is ConstantAnswer || matcher.method.paramTypes.isNotEmpty()) {
                return
            }
            val methodName = matcher.method.name
            val fieldName =
                when {
                    methodName.startsWith("get") ->
                        methodName
                            .substring("get".length)
                            .toCamelCase()
                    // Kotlin compiles properties whose name starts with "is" to a
                    // getter that keeps the property name as-is (`val isActive`
                    // becomes `fun isActive()`), with the backing field also named
                    // `isActive`.
                    methodName.startsWith("is") ->
                        methodName
                    else -> return
                }

            // The compiler adds a hash to the getter of a value class property, as in `getId-AbCdEfg`, and
            // the module name to the getter of an internal property, as in `getId$main`. The field has neither.
            val sourceName = fieldName.replace(mangledSuffix, "")
            if (InternalPlatformDsl.dynamicSetFieldIfPresent(mock, fieldName, ans.constantValue) ||
                sourceName != fieldName && InternalPlatformDsl.dynamicSetFieldIfPresent(mock, sourceName, ans.constantValue)
            ) {
                // The original method can read the field without calling the getter (#1345).
                stub.markAnswerUsed(matcher)
            }
        } catch (ex: Exception) {
            if (MockKSettings.failOnSetBackingFieldException) {
                log.error(ex) { "Failed to set backing field" }
                throw ex
            } else {
                log.warn(ex) { "Failed to set backing field (skipping)" }
            }
        }
    }

    private fun String.toCamelCase() = if (isEmpty()) this else substring(0, 1).lowercase() + substring(1)

    private companion object {
        private val mangledSuffix = Regex("(-[\\w-]{7})?(\\$.+)?$")
    }
}
