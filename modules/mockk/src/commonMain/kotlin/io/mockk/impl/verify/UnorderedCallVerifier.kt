package io.mockk.impl.verify

import io.mockk.CapturingSlotMatcher
import io.mockk.InternalPlatformDsl.toStr
import io.mockk.Invocation
import io.mockk.InvocationMatcher
import io.mockk.Matcher
import io.mockk.MethodDescription
import io.mockk.MockKException
import io.mockk.MockKGateway.CallVerifier
import io.mockk.MockKGateway.VerificationParameters
import io.mockk.MockKGateway.VerificationResult
import io.mockk.MockKSettings
import io.mockk.RecordedCall
import io.mockk.TypedMatcher
import io.mockk.checkTypeWithParameterType
import io.mockk.impl.InternalPlatform
import io.mockk.impl.Ref
import io.mockk.impl.log.SafeToString
import io.mockk.impl.stub.MockKStub
import io.mockk.impl.stub.StubRepository
import io.mockk.impl.verify.VerificationHelpers.formatCalls
import io.mockk.impl.verify.VerificationHelpers.stackTrace
import io.mockk.impl.verify.VerificationHelpers.stackTraces
import kotlin.reflect.KClass
import kotlin.reflect.full.declaredMemberProperties
import kotlin.reflect.jvm.javaGetter

open class UnorderedCallVerifier(
    val stubRepo: StubRepository,
    val safeToString: SafeToString,
) : CallVerifier {
    private val captureBlocks = mutableListOf<() -> Unit>()

    override fun verify(
        verificationSequence: List<RecordedCall>,
        params: VerificationParameters,
    ): VerificationResult {
        captureBlocks.clear()
        val min = params.min
        val max = params.max

        val functionReceivers =
            if (min == 0 && max == 0) {
                verificationSequence
                    .mapNotNull { call ->
                        val receiver = call.selfChain ?: return@mapNotNull null
                        val getter = receiver.matcher.method
                        val method = call.matcher.method
                        if (method.isFnCall && method.name == "invoke" && getter.isPropertyGetter()) {
                            InternalPlatform.ref(receiver) to call.matcher.self
                        } else {
                            null
                        }
                    }.toMap()
            } else {
                emptyMap()
            }
        // The reads that only lead to another pattern of the block — the receiver a chained
        // call goes through (`mock.child` in `verify { mock.child.doIt() }`) or the producer
        // of a call-result argument (`mock.child` in `verify { mock.consume(mock.child) }`) —
        // are not demanded with the block's bounds. The bounds are the user's assertion about
        // the calls they wrote; a read is part of reaching them and can happen any number of
        // times while the test prepares other calls on the same receiver (#1684 made this the
        // counting rule of verifyAny for exactly the same reads). Their matches stay in the
        // verified calls, so `confirmVerified` treats them the same way as before.
        val leadingCalls =
            verificationSequence
                .flatMap { call ->
                    listOfNotNull(call.selfChain) + call.argChains.orEmpty().filterIsInstance<RecordedCall>()
                }.map { InternalPlatform.ref(it) }
                .toSet()

        val verifiedCalls = mutableSetOf<Ref>()
        for ((i, call) in verificationSequence.withIndex()) {
            val callIdxMsg = safeToString.exec { "call ${i + 1} of ${verificationSequence.size}: ${call.matcher}" }

            val function = if (functionReceivers.isEmpty()) null else functionReceivers[InternalPlatform.ref(call)]
            when (
                val result =
                    matchCall(
                        call,
                        min,
                        max,
                        callIdxMsg,
                        function,
                        InternalPlatform.ref(call) in leadingCalls,
                    )
            ) {
                is VerificationResult.OK ->
                    verifiedCalls.addAll(
                        result
                            .verifiedCalls
                            .map { InternalPlatform.ref(it) },
                    )
                is VerificationResult.Failure -> return result
            }
        }
        return VerificationResult.OK(verifiedCalls.map { it.value as Invocation })
    }

    private fun matchCall(
        recordedCall: RecordedCall,
        min: Int,
        max: Int,
        callIdxMsg: String,
        functionReceiver: Any?,
        isLeadingCall: Boolean,
    ): VerificationResult {
        val matcher = recordedCall.matcher
        val stub = stubRepo.stubFor(matcher.self)
        // The two lists are read independently, so while another thread records calls on the
        // same mock a call can land between the reads (issue #1221): allCallsForMockMethod
        // already holds it while allCallsForMock is still empty. The failure reports below are
        // built from allCallsForMockMethod / matchedCalls / onlyCall, which are self-consistent;
        // indexing into the possibly stale allCallsForMock is what crashed
        // verify(timeout = ..., exactly = n) with NoSuchElementException on an empty list.
        val allCallsForMock = stub.allRecordedCalls()
        // A function invocation also reads its property. A read of the same function
        // mock that invoke verifies does not count toward the zero-invocation check.
        val allCallsForMockMethod =
            if (functionReceiver != null && stub is MockKStub) {
                stub.callsExceptThoseReturningFunction(matcher.method, functionReceiver)
            } else {
                stub.allRecordedCalls(matcher.method)
            }
        val matchedCalls = allCallsForMockMethod.filter(matcher::match)

        if (matchedCalls.size > 1 && matcher.args.any { it is CapturingSlotMatcher<*> }) {
            val msg =
                "$matcher execution is being verified more than once and its arguments are being " +
                    "captured with a slot.\n" +
                    "This will store only the argument of the last invocation in the slot.\n" +
                    "If you want to store all the arguments, use a mutableList to capture arguments."
            throw MockKException(msg)
        }

        val result =
            if (min == 0 && max == 0) {
                // Zero-count verifications keep their own checks: `wasNot Called` re-checks,
                // `exactly = 0` and the function-property read rules run here unchanged, so a
                // leading read still fails a zero-count verification by itself.
                if (matchedCalls.isEmpty()) {
                    VerificationResult.OK(listOf())
                } else {
                    VerificationResult.Failure(
                        "$callIdxMsg should not be called" +
                            "\n\nCalls:\n" +
                            formatCalls(allCallsForMockMethod) +
                            "\n" +
                            if (MockKSettings.stackTracesOnVerify) {
                                "\n\nStack traces:\n" + stackTraces(allCallsForMockMethod)
                            } else {
                                ""
                            },
                    )
                }
            } else if (isLeadingCall) {
                VerificationResult.OK(matchedCalls)
            } else {
                when (allCallsForMockMethod.size) {
                    0 -> {
                        if (min == 0) {
                            VerificationResult.OK(listOf())
                        } else if (allCallsForMock.isEmpty()) {
                            VerificationResult.Failure("$callIdxMsg was not called")
                        } else {
                            VerificationResult.Failure(
                                safeToString.exec {
                                    "$callIdxMsg was not called." +
                                        "\n\nCalls to same mock:\n" +
                                        formatCalls(allCallsForMock) +
                                        "\n" +
                                        if (MockKSettings.stackTracesOnVerify) {
                                            "\n\nStack traces:\n" + stackTraces(allCallsForMock)
                                        } else {
                                            ""
                                        }
                                },
                            )
                        }
                    }
                    1 -> {
                        val onlyCall = allCallsForMockMethod[0]
                        if (matchedCalls.size == 1) {
                            if (1 in min..max) {
                                VerificationResult.OK(listOf(onlyCall))
                            } else {
                                VerificationResult.Failure(
                                    "$callIdxMsg. One matching call found, but needs ${callsBoundsMsg(min, max)}" +
                                        "\nCall: " + onlyCall +
                                        if (MockKSettings.stackTracesOnVerify) {
                                            "\nStack trace:\n" + stackTrace(0, onlyCall.callStack())
                                        } else {
                                            ""
                                        },
                                )
                            }
                        } else {
                            if (0 in min..max) {
                                VerificationResult.OK(listOf())
                            } else {
                                VerificationResult.Failure(
                                    safeToString.exec {
                                        "$callIdxMsg. Only one matching call to ${stub.toStr()}/${matcher.method.toStr()} happened, " +
                                            "but arguments are not matching:\n" +
                                            describeArgumentDifference(matcher, onlyCall) +
                                            if (MockKSettings.stackTracesOnVerify) {
                                                "\nStack trace:\n" + stackTrace(0, onlyCall.callStack())
                                            } else {
                                                ""
                                            }
                                    },
                                )
                            }
                        }
                    }
                    else -> {
                        val n = matchedCalls.count()
                        if (n in min..max) {
                            VerificationResult.OK(matchedCalls)
                        } else {
                            if (n == 0) {
                                VerificationResult.Failure(
                                    safeToString.exec {
                                        "$callIdxMsg. No matching calls found." +
                                            "\n\nCalls to same method:\n" +
                                            formatCalls(allCallsForMockMethod) +
                                            "\n" +
                                            if (MockKSettings.stackTracesOnVerify) {
                                                "\n\nStack traces:\n" + stackTraces(allCallsForMockMethod)
                                            } else {
                                                ""
                                            }
                                    },
                                )
                            } else {
                                VerificationResult.Failure(
                                    "$callIdxMsg. $n matching calls found, but needs ${callsBoundsMsg(min, max)}" +
                                        "\nCalls:\n" +
                                        formatCalls(allCallsForMock) +
                                        "\n" +
                                        if (MockKSettings.stackTracesOnVerify) {
                                            "\n\nStack traces:\n" + stackTraces(allCallsForMock)
                                        } else {
                                            ""
                                        },
                                )
                            }
                        }
                    }
                }
            }

        captureBlocks.add {
            for (call in matchedCalls) {
                matcher.captureAnswer(call)
            }
        }

        return result
    }

    private fun MethodDescription.isPropertyGetter(): Boolean =
        paramTypes.isEmpty() &&
            runCatching {
                declaringClass.declaredMemberProperties.any { it.javaGetter?.name == name }
            }.getOrDefault(false)

    override fun captureArguments() = captureBlocks.forEach { it() }

    private fun callsBoundsMsg(
        min: Int,
        max: Int,
    ): String =
        when {
            max == Int.MAX_VALUE -> "at least $min calls"
            min == max -> "exactly $min calls"
            else -> "at least $min and at most $max calls"
        }

    private fun describeArgumentDifference(
        matcher: InvocationMatcher,
        invocation: Invocation,
    ): String {
        val str = StringBuilder()
        for ((i, arg) in invocation.args.withIndex()) {
            val argMatcher = matcher.args[i]
            val (matches, typeMismatch) =
                matchArgForReport(argMatcher, matcher.matchedArgument(invocation, i), invocation.method.paramTypes.getOrNull(i))
            val argStr = safeToString.exec { arg.toStr() }
            val result =
                if (typeMismatch) {
                    "- (argument type mismatch: ${typeMismatchMsg(argMatcher, arg)})"
                } else {
                    if (matches) "+" else "-"
                }
            str.append("[$i]: argument: $argStr, matcher: $argMatcher, result: $result\n")
        }
        return str.toString()
    }

    /**
     * Evaluates a single argument matcher for the failure report.
     *
     * A matcher expecting a specific argument type is not run against an incompatible
     * recorded argument: custom matcher code may cast its argument and would throw a
     * [ClassCastException] instead of contributing a "no match" to the report.
     *
     * Returns whether the argument matches and whether a type mismatch was detected.
     */
    private fun matchArgForReport(
        argMatcher: Matcher<Any>,
        arg: Any?,
        parameterType: KClass<*>?,
    ): Pair<Boolean, Boolean> {
        // Check the type as InvocationMatcher does, so that the unboxed argument of a value-class
        // parameter is not reported as a type mismatch.
        if (arg != null && argMatcher is TypedMatcher && !argMatcher.checkTypeWithParameterType(arg, parameterType)) {
            return false to true
        }
        return try {
            argMatcher.match(arg) to false
        } catch (ignored: ClassCastException) {
            false to true
        }
    }

    private fun typeMismatchMsg(
        argMatcher: Matcher<Any>,
        arg: Any?,
    ): String {
        val expected = (argMatcher as? TypedMatcher)?.argumentType?.simpleName
        val actual =
            arg
                ?.let { it::class.simpleName ?: it::class.toString() }
                ?: "null"
        return if (expected == null) {
            "actual $actual"
        } else {
            "expected $expected, actual $actual"
        }
    }
}
