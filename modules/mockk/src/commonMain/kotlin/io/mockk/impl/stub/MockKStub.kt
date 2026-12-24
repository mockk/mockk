package io.mockk.impl.stub

import io.mockk.Answer
import io.mockk.AnyTypedMatcher
import io.mockk.BackingFieldValueProvider
import io.mockk.Call
import io.mockk.ConstantAnswer
import io.mockk.EqMatcher
import io.mockk.InternalPlatformDsl
import io.mockk.InternalPlatformDsl.toStr
import io.mockk.Invocation
import io.mockk.InvocationMatcher
import io.mockk.MethodDescription
import io.mockk.MockKException
import io.mockk.MockKGateway
import io.mockk.NullCheckMatcher
import io.mockk.StackElement
import io.mockk.checkTypeWithParameterType
import io.mockk.impl.InternalPlatform
import io.mockk.impl.InternalPlatform.customComputeIfAbsent
import io.mockk.impl.WeakRef
import io.mockk.impl.log.Logger
import kotlin.reflect.KClass

open class MockKStub(
    override val type: KClass<*>,
    override val name: String,
    val relaxed: Boolean = false,
    val relaxUnitFun: Boolean = false,
    val gatewayAccess: StubGatewayAccess,
    val recordPrivateCalls: Boolean,
    val mockType: MockType,
) : Stub {
    val log = gatewayAccess.safeToString(Logger<MockKStub>())

    override val threadId: Long = Thread.currentThread().id

    private val answers = InternalPlatform.synchronizedMutableList<InvocationAnswer>()
    private val childs = InternalPlatform.synchronizedMutableMap<InvocationMatcher, Any>()
    private val recordedCalls = InternalPlatform.synchronizedMutableList<Invocation>()
    private val recordedCallsByMethod =
        InternalPlatform.synchronizedMutableMap<MethodDescription, MutableList<Invocation>>()
    private val recordedFunctionReturns = lazy { InternalPlatform.weakMap<Invocation, WeakRef>() }
    private val exclusions = InternalPlatform.synchronizedMutableList<InvocationMatcher>()
    private val verifiedCalls = InternalPlatform.synchronizedMutableList<Invocation>()
    private val unansweredCalls = InternalPlatform.synchronizedMutableList<Invocation>()
    private val relaxedReturnTypes = InternalPlatform.synchronizedMutableMap<MethodDescription, KClass<*>>()

    lateinit var hashCodeStr: String

    var disposeRoutine: () -> Unit = {}

    override fun addAnswer(
        matcher: InvocationMatcher,
        answer: Answer<*>,
    ) {
        val invocationAnswer = InvocationAnswer(matcher, answer, 0)
        answers.add(invocationAnswer)
    }

    override fun answer(invocation: Invocation): Any? = answerWithRecordStep(invocation) {}

    override fun answerWithRecordStep(
        invocation: Invocation,
        recordCallStep: () -> Unit,
    ): Any? = answerWithSelectedAnswer(invocation) { recordCallStep() }

    internal fun answerAndRecord(invocation: Invocation): Any? =
        answerWithSelectedAnswer(invocation) { answer ->
            val recorded = invocation.copy(originalCall = { null })
            val function = (answer as? ConstantAnswer<*>)?.constantValue as? Function<*>
            recordCall(recorded, function)
        }

    private fun answerWithSelectedAnswer(
        invocation: Invocation,
        recordCallStep: (Answer<*>?) -> Unit,
    ): Any? {
        val invocationAndMatcher =
            InternalPlatform.synchronized(answers) {
                answers
                    .findLast { it.matcher.match(invocation) }
                    ?.also { it.usageCount++ }
            }

        if (invocationAndMatcher == null) {
            return answerWhenMissing(invocation) { recordCallStep(null) }
        }

        return with(invocationAndMatcher) {
            try {
                matcher.captureAnswer(invocation)

                // The call becomes visible to verifiers only after its capture slots are
                // filled: verify(timeout) polls the recorded-calls lists and is woken by the
                // recording, so it can never pass while the captured arguments are still
                // missing (issue #1169).
                recordCallStep(answer)

                val call =
                    Call(
                        invocation.method.returnType,
                        invocation,
                        matcher,
                        invocation.fieldValueProvider,
                    )

                answer.answer(call)
            } catch (ex: Exception) {
                markCallUnanswered(invocation)
                throw ex
            }
        }
    }

    internal open fun answerWhenMissing(
        invocation: Invocation,
        recordCallStep: () -> Unit,
    ): Any? {
        recordCallStep()
        return defaultAnswer(invocation)
    }

    protected inline fun stdObjectFunctions(
        self: Any,
        method: MethodDescription,
        args: List<Any?>,
        otherwise: () -> Any?,
    ): Any? =
        when {
            method.isToString() -> toStr()
            method.isHashCode() -> InternalPlatformDsl.identityHashCode(self)
            method.isEquals() -> self === args[0]
            else -> otherwise()
        }

    override fun stdObjectAnswer(invocation: Invocation): Any? =
        stdObjectFunctions(invocation.self, invocation.method, invocation.args) {
            throw MockKException("No other calls allowed in stdObjectAnswer than equals/hashCode/toString")
        }

    protected open fun defaultAnswer(invocation: Invocation): Any? =
        stdObjectFunctions(invocation.self, invocation.method, invocation.args) {
            if (shouldRelax(invocation)) {
                if (invocation.method.returnsUnit) return Unit
                val returnType = relaxedReturnType(invocation.method)
                if (returnType == Unit::class) return Unit
                return gatewayAccess.anyValueGenerator().anyValue(
                    returnType,
                    invocation.method.returnTypeNullable,
                ) {
                    childMockK(invocation.allEqMatcher(), returnType)
                }
            } else {
                val signature = invocation.method.typedSignature()
                val configuredAnswers =
                    answers.joinToString(separator = "\n") { answer ->
                        val matcher = answer.matcher
                        gatewayAccess.safeToString.exec {
                            "${matcher.self}.${matcher.method.name}(${matcher.args.joinToString(
                                ", ",
                            )}) [${matcher.method.typedSignature()}]"
                        }
                    }
                markCallUnanswered(invocation)
                throw MockKException(
                    "no answer found for ${
                        gatewayAccess.safeToString.exec {
                            "${invocation.self}.${invocation.method.name}(${invocation.args.joinToString(
                                ", ",
                            ) { it.toStr() }}) [$signature]"
                        }
                    }" +
                        " among the configured answers: ($configuredAnswers)",
                )
            }
        }

    /**
     * The class a relaxed answer to [method] is made of: the one the mocked type gives to a type
     * parameter the method returns, the declared return type otherwise.
     */
    private fun relaxedReturnType(method: MethodDescription): KClass<*> =
        relaxedReturnTypes.getOrPut(method) {
            InternalPlatform.boundReturnType(type, method) ?: method.returnType
        }

    private fun shouldRelax(invocation: Invocation) =
        when {
            relaxed -> true
            relaxUnitFun &&
                invocation.method.returnsUnit -> true
            isValueClassUnboxingMember(invocation) -> true
            else -> false
        }

    /**
     * Kotlin lowers a member call on a value-class-typed value to a read of the synthetic
     * `unbox-impl` member followed by the static `...-impl(...)` function of the member, so
     * simply assigning a mock of a value class to a local dispatches the read to the stub in
     * the answering state and fails with "no answer found for X.unbox-impl()" (issue #948).
     * The member itself is never stubbable (the static `-impl` function is not dispatched to
     * the mock), so the read is relaxed like a relaxed answer would fabricate the value.
     * Calls made while recording a block never reach here: they are recorded and later
     * removed as unboxing casts, which keeps the recording of value-class results intact.
     */
    private fun isValueClassUnboxingMember(invocation: Invocation) =
        invocation.method.name.endsWith("unbox-impl") &&
            invocation.method.paramTypes.isEmpty()

    override fun recordCall(invocation: Invocation) = recordCall(invocation, null)

    private fun recordCall(
        invocation: Invocation,
        function: Function<*>?,
    ) {
        val record =
            when {
                checkExcluded(invocation) -> {
                    log.debug { "Call excluded: $invocation" }
                    false
                }
                recordPrivateCalls -> true
                else -> !invocation.method.privateCall
            }

        if (record) {
            recordedCalls.add(invocation)

            InternalPlatform.synchronized(recordedCallsByMethod) {
                // Publish the selected constant with the method record that verification reads.
                if (function != null) {
                    recordedFunctionReturns.value[invocation] = InternalPlatform.weakRef(function)
                }
                recordedCallsByMethod
                    .getOrPut(invocation.method) { mutableListOf() }
                    .add(invocation)
            }

            gatewayAccess.stubRepository.notifyCallRecorded(this)
        }
    }

    private fun checkExcluded(invocation: Invocation) =
        InternalPlatform.synchronized(exclusions) {
            exclusions.any { it.match(invocation) }
        }

    override fun allRecordedCalls(): List<Invocation> {
        InternalPlatform.synchronized(recordedCalls) {
            return recordedCalls.toList()
        }
    }

    override fun allRecordedCalls(method: MethodDescription): List<Invocation> {
        InternalPlatform.synchronized(recordedCallsByMethod) {
            return recordedCallsByMethod[method]?.toList() ?: listOf()
        }
    }

    internal open fun callsExceptThoseReturningFunction(
        method: MethodDescription,
        function: Any,
    ): List<Invocation> =
        InternalPlatform.synchronized(recordedCallsByMethod) {
            val calls = recordedCallsByMethod[method].orEmpty()
            if (recordedFunctionReturns.isInitialized()) {
                calls.filterNot { recordedFunctionReturns.value[it]?.value === function }
            } else {
                calls.toList()
            }
        }

    /**
     * Marks [invocation] as reached-but-unanswered: it either found no stubbed answer
     * (and the mock is not relaxed, see [defaultAnswer]) or its matched answer threw
     * during execution (see [answer]). Purely informational: the ordered/sequence
     * verifiers use it to append a divergence hint to failure messages (issue #959),
     * it never affects matching or pass/fail decisions.
     */
    private fun markCallUnanswered(invocation: Invocation) {
        unansweredCalls.add(invocation)
    }

    internal fun allUnansweredCalls(): List<Invocation> {
        InternalPlatform.synchronized(unansweredCalls) {
            return unansweredCalls.toList()
        }
    }

    override fun excludeRecordedCalls(
        params: MockKGateway.ExclusionParameters,
        matcher: InvocationMatcher,
    ) {
        exclusions.add(matcher)

        if (params.current) {
            InternalPlatform.synchronized(recordedCalls) {
                val callsToExclude =
                    recordedCalls
                        .filter(matcher::match)

                if (callsToExclude.isNotEmpty()) {
                    log.debug {
                        "Calls excluded: " + callsToExclude.joinToString(", ")
                    }
                }

                callsToExclude
                    .forEach { recordedCalls.remove(it) }

                InternalPlatform.synchronized(recordedCallsByMethod) {
                    recordedCallsByMethod[matcher.method]?.apply {
                        filter(matcher::match)
                            .forEach { remove(it) }
                    }
                }

                InternalPlatform.synchronized(verifiedCalls) {
                    verifiedCalls
                        .filter(matcher::match)
                        .forEach { verifiedCalls.remove(it) }
                }

                InternalPlatform.synchronized(unansweredCalls) {
                    unansweredCalls
                        .filter(matcher::match)
                        .forEach { unansweredCalls.remove(it) }
                }
            }
        }
    }

    override fun markCallVerified(invocation: Invocation) {
        verifiedCalls.add(invocation)
    }

    override fun markAnswerUsed(matcher: InvocationMatcher) {
        InternalPlatform.synchronized(answers) {
            answers.lastOrNull { it.matcher == matcher }?.let { it.usageCount++ }
        }
    }

    override fun markAnswerLenient(matcher: InvocationMatcher) {
        InternalPlatform.synchronized(answers) {
            answers.lastOrNull { it.matcher == matcher }?.lenient = true
        }
    }

    override fun verifiedCalls(): List<Invocation> {
        InternalPlatform.synchronized(verifiedCalls) {
            return verifiedCalls.toList()
        }
    }

    override fun matcherUsages(): Map<InvocationMatcher, Int> =
        InternalPlatform.synchronized(answers) {
            answers.associate { it.matcher to it.usageCount }
        }

    override fun lenientMatchers(): Set<InvocationMatcher> =
        InternalPlatform.synchronized(answers) {
            // Keep the last answer for each matcher, just as matcherUsages does.
            answers
                .associate { it.matcher to it.lenient }
                .filterValues { it }
                .keys
        }

    override fun toStr() = "${type.simpleName}($name)"

    internal fun findChildForVerification(matcher: InvocationMatcher): Any? {
        if (!relaxed || matcher.args.none { it is AnyTypedMatcher }) return null

        stubbedMockFor(matcher)?.let { return it }
        val children =
            InternalPlatform.synchronized(childs) {
                childs[matcher]?.let { return it }
                childs.toList()
            }

        // Relaxed calls cache children by concrete arguments. Never bind a wildcard to an arbitrary branch.
        return children
            .singleOrNull { (key, _) ->
                key.self === matcher.self &&
                    key.method == matcher.method &&
                    key.args.size == matcher.args.size &&
                    key.args.indices.all { i ->
                        val actual = key.args[i]
                        val expected = matcher.args[i]
                        val value =
                            when {
                                actual is EqMatcher && !actual.inverse && !actual.ref -> actual.value
                                actual is NullCheckMatcher && !actual.inverse -> null
                                else -> return@all false
                            }
                        if (expected is AnyTypedMatcher) {
                            expected.checkTypeWithParameterType(value, matcher.method.paramTypes.getOrNull(i))
                        } else {
                            expected == actual
                        }
                    }
            }?.second
    }

    override fun childMockK(
        matcher: InvocationMatcher,
        childType: KClass<*>,
    ): Any =
        stubbedMockFor(matcher) ?: InternalPlatform.synchronized(childs) {
            gatewayAccess.safeToString.exec {
                childs.customComputeIfAbsent(matcher) {
                    gatewayAccess.mockFactory!!.mockk(
                        childType,
                        childName(this.name),
                        moreInterfaces = arrayOf(),
                        relaxed = relaxed,
                        relaxUnitFun = relaxUnitFun,
                    )
                }
            }
        }

    // A chained call such as `every { mock.child.op() }` or `verify { mock.child.op() }` goes on
    // through the mock that `mock.child` was already stubbed to return, so the chain neither
    // replaces that mock (dropping its own stubs) nor verifies a fresh child that was never
    // called (#1055).
    private fun stubbedMockFor(matcher: InvocationMatcher): Any? {
        val answer =
            InternalPlatform.synchronized(answers) {
                answers.lastOrNull { it.matcher == matcher }?.answer
            }
        val provided = (answer as? AnswerAnsweringOpportunity<*>)?.providedAnswer ?: answer
        val value = (provided as? ConstantAnswer<*>)?.constantValue ?: return null
        return value.takeIf { gatewayAccess.stubRepository[it] != null }
    }

    internal fun getChildrenKeys() = childs.values

    private fun childName(name: String): String {
        val result = childOfRegex.matchEntire(name)
        return if (result != null) {
            val group = result.groupValues[2]
            val childN = if (group.isEmpty()) 1 else group.toInt()
            "child^" + (childN + 1) + " of " + result.groupValues[3]
        } else {
            "child of $name"
        }
    }

    override fun handleInvocation(
        self: Any,
        method: MethodDescription,
        originalCall: () -> Any?,
        originalCallWithArgs: ((List<Any?>) -> Any?)?,
        args: Array<out Any?>,
        fieldValueProvider: BackingFieldValueProvider,
    ): Any? {
        val originalPlusToString = {
            if (method.isToString()) {
                toStr()
            } else {
                originalCall()
            }
        }

        fun List<StackElement>.cutMockKCallProxyCall(): List<StackElement> {
            fun search(
                cls: String,
                mtd: String,
            ): Int? =
                indexOfFirst {
                    it.className == cls && it.methodName == mtd
                }.let { if (it == -1) null else it }

            val idx =
                search("io.mockk.proxy.MockKCallProxy", "call")
                    ?: search("io.mockk.proxy.MockKProxyInterceptor", "intercept")
                    ?: search("io.mockk.proxy.MockKProxyInterceptor", "interceptNoSuper")
                    ?: return this

            return this.drop(idx + 1)
        }

        val stackTraceHolder = InternalPlatform.captureStackTrace()

        val invocation =
            Invocation(
                self,
                this,
                method,
                args.toList(),
                InternalPlatform.time(),
                {
                    stackTraceHolder()
                        .cutMockKCallProxyCall()
                },
                originalPlusToString,
                fieldValueProvider,
                originalCallWithArgs,
            )

        return gatewayAccess.callRecorder().call(invocation)
    }

    override fun clear(options: MockKGateway.ClearOptions) {
        if (options.answers) {
            this.answers.clear()
        }
        if (options.recordedCalls) {
            this.recordedCalls.clear()
            InternalPlatform.synchronized(recordedCallsByMethod) {
                recordedCallsByMethod.clear()
                if (recordedFunctionReturns.isInitialized()) recordedFunctionReturns.value.clear()
            }
            this.unansweredCalls.clear()
        }
        if (options.childMocks) {
            this.childs.clear()
        }
        if (options.verificationMarks) {
            this.verifiedCalls.clear()
        }
        if (options.exclusionRules) {
            this.exclusions.clear()
        }
    }

    companion object {
        val childOfRegex = Regex("child(\\^(\\d+))? of (.+)")
    }

    private data class InvocationAnswer(
        val matcher: InvocationMatcher,
        val answer: Answer<*>,
        var usageCount: Int,
        var lenient: Boolean = false,
    )

    protected fun Invocation.allEqMatcher() =
        InvocationMatcher(
            self,
            method,
            args.map {
                if (it == null) {
                    NullCheckMatcher()
                } else {
                    EqMatcher(it)
                }
            },
            false,
        )

    private fun MethodDescription.typedSignature(): String =
        "$name(${paramTypes.joinToString(
            ", ",
        ) { it.simpleName ?: it.toString() }}): ${returnType.simpleName ?: returnType.toString()}${if (returnTypeNullable) "?" else ""}"

    override fun dispose() {
        // Child mocks are released together with their parent: when the parent stub is
        // disposed (e.g. by `unmockkAll` for an object or static mock) the children
        // become unreachable, but their stubs still own the agent-level class
        // transformation of the child type, which is never cancelled and leaks
        // interception records for classes such as `java.util.HashMap` (issue #1289).
        InternalPlatform.synchronized(childs) {
            for (childMock in childs.values) {
                gatewayAccess.stubRepository.remove(childMock)?.dispose()
            }
        }
        clear(
            MockKGateway.ClearOptions(
                answers = true,
                recordedCalls = true,
                childMocks = true,
                verificationMarks = true,
                exclusionRules = true,
            ),
        )
        disposeRoutine.invoke()
    }
}
