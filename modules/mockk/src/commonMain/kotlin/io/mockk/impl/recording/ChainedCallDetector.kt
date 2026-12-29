package io.mockk.impl.recording

import io.mockk.AllAnyMatcher
import io.mockk.ArrayMatcher
import io.mockk.ConstantMatcher
import io.mockk.EqMatcher
import io.mockk.InternalPlatformDsl.toArray
import io.mockk.InternalPlatformDsl.toStr
import io.mockk.InvocationMatcher
import io.mockk.Matcher
import io.mockk.MockKException
import io.mockk.NullCheckMatcher
import io.mockk.RecordedCall
import io.mockk.VarargArrayMatcher
import io.mockk.VarargMatcher
import io.mockk.impl.InternalPlatform
import io.mockk.impl.log.Logger
import io.mockk.impl.log.SafeToString
import io.mockk.impl.stub.ConstructorPrototypeStub
import io.mockk.impl.stub.ConstructorStub
import io.mockk.impl.stub.MockKStub
import io.mockk.impl.stub.MockType
import io.mockk.impl.stub.StubRepository
import kotlin.coroutines.Continuation

/**
 * An argument matcher that accepts the representative mock of a constructor placeholder
 * (`constructedWith<T>(...)` or `anyConstructed<T>()`), so the placeholder handed over as
 * an argument is recognized as taking part in the regular verification of the call
 * instead of being a constructor target of its own.
 */
internal interface PlaceholderArgMatcher {
    fun matchesPlaceholder(candidate: Any): Boolean
}

class ChainedCallDetector internal constructor(
    safeToString: SafeToString,
    private val stubRepo: StubRepository?,
) {
    constructor(safeToString: SafeToString) : this(safeToString, null)

    val log = safeToString(Logger<ChainedCallDetector>())

    val argMatchers = mutableListOf<Matcher<*>>()

    lateinit var call: RecordedCall

    fun detect(
        callRounds: List<CallRound>,
        callN: Int,
        matcherMap: HashMap<List<Any>, Matcher<*>>,
    ) {
        val callInAllRounds = callRounds.map { it.calls[callN] }
        val zeroCall = callInAllRounds[0]
        var allAny = false

        log.trace { "Processing call #$callN: ${zeroCall.method.toStr()}" }

        fun buildMatcher(
            isStart: Boolean,
            zeroCallValue: Any?,
            matcherBySignature: Matcher<*>?,
        ): Matcher<*> {
            if (isStart && matcherBySignature is AllAnyMatcher) {
                allAny = true
                return ConstantMatcher<Any>(true)
            }

            return matcherBySignature
                ?: constructedMockMatcher(zeroCallValue)
                ?: if (allAny) ConstantMatcher<Any>(true) else eqOrNullMatcher(zeroCallValue)
        }

        fun regularArgument(nArgument: Int): Matcher<*> {
            val signature =
                callInAllRounds
                    .map {
                        InternalPlatform.packRef(it.args[nArgument])
                    }.toList()

            log.trace { "Signature for $nArgument argument of ${zeroCall.method.toStr()}: $signature" }

            val matcherBySignature = matcherMap.remove(signature)

            return buildMatcher(
                nArgument == 0,
                zeroCall.args[nArgument],
                matcherBySignature,
            )
        }

        @Suppress("UNCHECKED_CAST")
        fun composeVarArgMatcher(matchers: List<Matcher<*>>): Matcher<*> {
            val idx = matchers.indexOfFirst { it is VarargMatcher<*> }

            val prefix = matchers.subList(0, idx) as List<Matcher<Any>>
            val postfix = matchers.subList(idx + 1, matchers.size) as List<Matcher<Any>>

            val matcher = matchers[idx] as VarargMatcher<*>
            return matcher.copy(prefix = prefix, postfix = postfix)
        }

        @Suppress("UNCHECKED_CAST")
        fun varArgArgument(nArgument: Int): Matcher<*> {
            val varArgMatchers = mutableListOf<Matcher<*>>()

            val zeroCallArg = zeroCall.args[nArgument]!!.toArray()
            repeat(zeroCallArg.size) { nVarArg ->
                val signature =
                    callInAllRounds
                        .map {
                            val arg = it.args[nArgument]!!.toArray()
                            InternalPlatform.packRef(arg[nVarArg])
                        }.toList()

                log.trace { "Signature for $nArgument/$nVarArg argument of ${zeroCall.method.toStr()}: $signature" }

                val matcherBySignature = matcherMap.remove(signature)
                if (matcherBySignature is VarargArrayMatcher) {
                    if (zeroCallArg.size != 1) {
                        throw MockKException("varargArray must be the only matcher or value in the vararg")
                    }
                    return matcherBySignature
                }
                varArgMatchers.add(
                    buildMatcher(
                        nArgument == 0 && nVarArg == 0,
                        zeroCallArg[nVarArg],
                        matcherBySignature,
                    ),
                )
            }

            return when (
                varArgMatchers.count { it is VarargMatcher<*> }
            ) {
                0 -> ArrayMatcher<Any>(varArgMatchers.map { it } as List<Matcher<Any>>)
                1 -> composeVarArgMatcher(varArgMatchers)
                else -> throw MockKException("using more then one vararg VarargMatcher in one expression is not possible: $varArgMatchers")
            }
        }

        fun detectArgMatchers() {
            allAny = false

            val varArgsArg = zeroCall.method.varArgsArg

            repeat(zeroCall.args.size) { nArgument ->
                val matcher =
                    if (varArgsArg == nArgument) {
                        varArgArgument(nArgument)
                    } else {
                        regularArgument(nArgument)
                    }

                argMatchers.add(matcher)
            }
        }

        @Suppress("UNCHECKED_CAST")
        fun buildRecordedCall(): RecordedCall {
            fun SignedCall.isSuspend() =
                when {
                    method.isSuspend -> true
                    method.isFnCall ->
                        args.lastOrNull()?.let {
                            Continuation::class.isInstance(it)
                        } ?: false
                    else -> false
                }

            if (zeroCall.isSuspend()) {
                log.trace { "Suspend function found. Replacing continuation with any() matcher" }
                argMatchers[argMatchers.size - 1] = ConstantMatcher<Any>(true)
            }

            val im =
                InvocationMatcher(
                    zeroCall.self,
                    zeroCall.method,
                    argMatchers.toList() as List<Matcher<Any>>,
                    allAny,
                )
            log.trace { "Built matcher: $im" }

            return RecordedCall(
                zeroCall.retValue,
                zeroCall.isRetValueMock,
                zeroCall.retType,
                im,
                null,
                null,
            )
        }

        detectArgMatchers()
        call = buildRecordedCall()
    }

    // A top-level extension receiver is a static method argument on the JVM. Resolve a
    // constructor prototype at each argument position, including repeated uses of the same prototype.
    private fun constructedMockMatcher(value: Any?): Matcher<Any>? {
        if (value == null || stubRepo == null) return null
        val stub = stubRepo[value] as? MockKStub ?: return null
        return if (stub.mockType == MockType.CONSTRUCTOR) ConstructedMockMatcher(stub, stubRepo) else null
    }

    private data class ConstructedMockMatcher(
        val representative: MockKStub,
        val stubRepo: StubRepository,
    ) : Matcher<Any>,
        PlaceholderArgMatcher {
        override fun match(arg: Any?): Boolean {
            val stub = arg?.let(stubRepo::get) ?: return false
            val prototype = (stub as? ConstructorStub)?.stub ?: stub
            return prototype === representative || (prototype as? ConstructorPrototypeStub)?.fallback === representative
        }

        override fun matchesPlaceholder(candidate: Any): Boolean = match(candidate)

        override fun toString(): String = "constructedInstanceOf(${representative.name})"
    }

    companion object {
        fun eqOrNullMatcher(arg: Any?): Matcher<Any> =
            if (arg == null) {
                NullCheckMatcher(false)
            } else {
                EqMatcher(arg)
            }
    }
}
