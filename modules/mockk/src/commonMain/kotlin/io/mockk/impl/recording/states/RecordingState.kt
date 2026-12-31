package io.mockk.impl.recording.states

import io.mockk.Invocation
import io.mockk.Matcher
import io.mockk.MockKException
import io.mockk.RecordedCall
import io.mockk.impl.InternalPlatform
import io.mockk.impl.eval.RecordedBlockEvaluator
import io.mockk.impl.log.Logger
import io.mockk.impl.recording.CallRound
import io.mockk.impl.recording.CallRoundBuilder
import io.mockk.impl.recording.CommonCallRecorder
import io.mockk.impl.recording.SignedCall
import kotlin.reflect.KClass

abstract class RecordingState(
    recorder: CommonCallRecorder,
) : CallRecordingState(recorder) {
    val log = recorder.safeToString(Logger<RecordingState>())

    private var callRoundBuilder: CallRoundBuilder? = null
    private val callRounds = mutableListOf<CallRound>()

    override fun round(
        round: Int,
        total: Int,
    ) {
        val builder = callRoundBuilder
        if (builder != null) {
            callRounds.add(builder.build())
        }

        callRoundBuilder = recorder.factories.callRoundBuilder()
        recorder.childHinter = recorder.factories.childHinter()

        if (round == total) {
            signMatchers()
            workaroundBoxedNumbers()
            mockPermanently()
            disposeLeftoverTemporaryMocks()
        }
    }

    private fun signMatchers() {
        val detector = recorder.factories.signatureMatcherDetector()
        detector.detect(callRounds)

        recorder.calls.clear()
        recorder.calls.addAll(detector.calls)
    }

    override fun <T : Any> matcher(
        matcher: Matcher<*>,
        cls: KClass<T>,
    ): T {
        val signatureValue =
            recorder.signatureValueGenerator.signatureValue(
                cls,
                recorder.anyValueGenerator,
                recorder.instantiator,
            )

        val packRef: Any =
            InternalPlatform.packRef(signatureValue)
                ?: error("null packRef for $cls signature $signatureValue")

        builder().addMatcher(matcher, packRef)

        return signatureValue
    }

    protected fun addWasNotCalled(list: List<Any>) {
        builder().addWasNotCalled(list)
    }

    override fun call(invocation: Invocation): Any? {
        if (isCalledByStaticInitializer(invocation)) {
            return recorder.factories.answeringState(recorder).call(invocation)
        }

        val retType = recorder.childHinter.nextChildType { invocation.method.returnType }
        var isTemporaryMock = false
        val temporaryMock: () -> Any = {
            isTemporaryMock = true
            recorder.mockFactory.temporaryMock(retType)
        }
        val retValue =
            when {
                invocation.method.isToString() -> recorder.stubRepo[invocation.self]?.toStr() ?: ""
                retType in CollectionTypes || retType.java.name in RealRelaxedValueTypeNames -> temporaryMock()
                else ->
                    recorder
                        .anyValueGenerator()
                        .anyValue(retType, invocation.method.returnTypeNullable, orInstantiateVia = temporaryMock)
            }

        if (retValue == null) {
            isTemporaryMock = false
        }

        builder().addSignedCall(
            retValue,
            isTemporaryMock,
            retType,
            invocation,
        )

        return retValue
    }

    /**
     * The first use of a class inside the recorded block runs its static initializer, and the
     * initializer may call mocks (issue #560). These calls are not part of the block: they happen
     * in one round only, and what they return stays in the static fields of the class. So they
     * are answered like any call made outside of the block.
     *
     * An initializer may also record a block of its own. The calls of that block are recorded,
     * because on the stack the block is closer to them than the initializer is.
     */
    private fun isCalledByStaticInitializer(invocation: Invocation): Boolean {
        val closest =
            invocation.callStack().firstOrNull {
                it.methodName == STATIC_INITIALIZER || it.className == RecordedBlockEvaluatorName
            }

        return closest?.methodName == STATIC_INITIALIZER
    }

    private fun callIsNumberUnboxing(call: RecordedCall): Boolean {
        val matcher = call.matcher
        return matcher.self is Number &&
            matcher.method.name.endsWith("Value") &&
            matcher.method.paramTypes.isEmpty()
    }

    /**
     * A value-class result is unboxed by its synthetic `unbox-impl` method. When the result is the
     * temporary mock of a call with a generic return type, such as `get(): T` of a `Repo<Amount>`,
     * the unboxing is recorded as a call on that mock. It is not part of the chain the block stubs
     * or verifies.
     */
    private fun callIsValueClassUnboxing(call: RecordedCall): Boolean {
        val matcher = call.matcher
        return matcher.method.name.endsWith("unbox-impl") &&
            matcher.method.paramTypes.isEmpty()
    }

    private fun callIsUnboxing(call: RecordedCall): Boolean = callIsNumberUnboxing(call) || callIsValueClassUnboxing(call)

    private fun workaroundBoxedNumbers() {
        // issue #36
        if (recorder.calls.size == 1) {
            return
        }

        val callsWithoutCasts =
            recorder.calls.filterNot {
                callIsUnboxing(it)
            }

        if (callsWithoutCasts.size != recorder.calls.size) {
            val callsWithCasts =
                recorder.calls.filter {
                    callIsUnboxing(it)
                }
            log.debug { "Removed ${callsWithCasts.size} unboxing calls:\n${callsWithCasts.joinToString("\n")}" }
        }

        recorder.calls.clear()
        recorder.calls.addAll(callsWithoutCasts)
    }

    internal open val isVerifying: Boolean = false

    /** Whether all recorded calls were made while `constructedWith` compared its matchers. */
    internal open val hasOnlyPlaceholderCalls: Boolean = false

    fun mockPermanently() {
        if (hasOnlyPlaceholderCalls) {
            recorder.calls.clear()
            return
        }

        val mocker = recorder.factories.permanentMocker()

        val resultCalls = if (isVerifying) mocker.mockForVerification(recorder.calls) else mocker.mock(recorder.calls)

        recorder.calls.clear()
        recorder.calls.addAll(resultCalls)
    }

    override fun nCalls(): Int = callRoundBuilder?.signedCalls?.size ?: 0

    override fun isLastCallReturnsNothing(): Boolean {
        val lastCall =
            callRoundBuilder?.signedCalls?.lastOrNull()
                ?: return false

        return lastCall.method.returnsNothing
    }

    /**
     * Main idea is to have enough random information
     * to create signature for the argument.
     *
     * Max 40 calls looks like reasonable compromise
     */
    @Suppress("DEPRECATION_ERROR")
    override fun estimateCallRounds(): Int {
        // Matchers are tied to call arguments by their generated signature values, which only
        // disambiguate when they differ between the rounds of the recorded block (see
        // SignatureMatcherDetector). Without matchers there is nothing to tie, so re-running
        // the block would change nothing and only multiply the side effects the block
        // performs - up to 40 rounds when a Boolean argument is recorded (issue #1362).
        if (builder().signedMatchers.isEmpty()) {
            return 1
        }

        val regularArguments =
            builder()
                .signedCalls
                .flatMap { it.args }
                // A boxed value class (e.g. a nullable one) is matched by its underlying value,
                // so estimate the rounds from that value too.
                .mapNotNull { InternalPlatform.packRef(it) }
                .map(this::typeEstimation)
                .maxOfOrNull { it } ?: 1

        val varargArguments =
            builder()
                .signedCalls
                .mapNotNull {
                    if (it.method.varArgsArg != -1) {
                        it.method.paramTypes[it.method.varArgsArg]
                    } else {
                        null
                    }
                }.map(this::varArgTypeEstimation)
                .maxOfOrNull { it } ?: 1

        // A vararg of a boxed or generic type (vararg Boolean?, vararg T) is passed as an
        // object array, so its type gives no estimation: estimate from its elements instead.
        val varargElements =
            builder()
                .signedCalls
                .flatMap {
                    val varArgsArg = it.method.varArgsArg
                    if (varArgsArg != -1) {
                        (it.args.getOrNull(varArgsArg) as? Array<*>)?.toList().orEmpty()
                    } else {
                        emptyList()
                    }
                }.mapNotNull { InternalPlatform.packRef(it) }
                .map(this::typeEstimation)
                .maxOfOrNull { it } ?: 1

        return maxOf(regularArguments, varargArguments, varargElements)
    }

    private fun typeEstimation(it: Any): Int =
        when (it::class) {
            Boolean::class -> 40
            Byte::class -> 8
            Char::class -> 4
            Short::class -> 4
            Int::class -> 2
            Float::class -> 2
            else -> 1
        }

    private fun varArgTypeEstimation(it: KClass<*>): Int =
        when (it) {
            BooleanArray::class -> 40
            ByteArray::class -> 8
            CharArray::class -> 4
            ShortArray::class -> 4
            IntArray::class -> 2
            FloatArray::class -> 2
            else -> 1
        }

    override fun discardLastCallRound() {
        disposeTemporaryMocksOf(
            callRoundBuilder?.signedCalls ?: emptyList(),
        )
        callRoundBuilder = null
    }

    /**
     * Temporary mocks that appear as return values of recorded calls exist only to let
     * the recorded block continue past the call. At the end of the session the first
     * round's ones are replaced by permanent child mocks ([mockPermanently]), but the
     * rounds run beyond the first one exist only to help signature detection: their
     * temporary mocks are never replaced by anything, so nothing would cancel the
     * agent-level class transformation they requested and the whole hierarchy of the
     * return type (e.g. `java.util.HashMap`) stays intercepted (issue #1289). The stub
     * of a temporary mock is registered for exactly this purpose; mocks already
     * replaced and disposed are not in the repository anymore and are skipped.
     */
    private fun disposeLeftoverTemporaryMocks() {
        for (callRound in callRounds) {
            disposeTemporaryMocksOf(callRound.calls)
        }
    }

    private fun disposeTemporaryMocksOf(signedCalls: List<SignedCall>) {
        for (signedCall in signedCalls) {
            val retValue = signedCall.retValue
            if (signedCall.isRetValueMock && retValue != null) {
                recorder.stubRepo.remove(retValue)?.dispose()
            }
        }
    }

    private fun builder(): CallRoundBuilder =
        callRoundBuilder
            ?: throw MockKException("Call builder is not initialized. Bad state")

    private companion object {
        private const val STATIC_INITIALIZER = "<clinit>"

        private val RecordedBlockEvaluatorName = RecordedBlockEvaluator::class.java.name

        private val CollectionTypes =
            listOf(
                List::class,
                Map::class,
                Set::class,
                ArrayList::class,
                HashMap::class,
                HashSet::class,
            )

        // Like CollectionTypes above, JvmAnyValueGenerator returns real instances of these types
        // for relaxed mocks: empty Optional instances (#973) and the epoch kotlinx.datetime.Instant
        // (#1220). During recording, bypass the generator so chained calls such as
        // `findById(id).orElse(null)` or `now().toEpochMilliseconds()` execute on a temporary mock
        // and get recorded (#1667). Matched by class name rather than class literal so Android
        // API < 24 never resolves `java.util.Optional` at class-load time, and MockK does not
        // depend on kotlinx-datetime.
        private val RealRelaxedValueTypeNames =
            setOf(
                "java.util.Optional",
                "java.util.OptionalInt",
                "java.util.OptionalLong",
                "java.util.OptionalDouble",
                "kotlinx.datetime.Instant",
            )
    }
}
