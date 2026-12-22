package io.mockk.impl.recording.states

import io.mockk.Invocation
import io.mockk.impl.recording.CommonCallRecorder
import io.mockk.impl.stub.SpyKStub
import io.mockk.impl.stub.Stub

/**
 * The state while MockK writes a log message. The logging framework may call a function the test has
 * mocked: Logback reads `Clock.systemUTC()` for every event, which fails with `mockkStatic(Clock::class)`
 * (issue #1075). Such a call belongs to neither the test nor the tested code, so it runs the original
 * function, without being recorded and without using up a stubbed answer.
 */
internal class LoggingState(
    recorder: CommonCallRecorder,
) : CallRecordingState(recorder) {
    override fun call(invocation: Invocation): Any? {
        val method = invocation.method
        val isStdMethod = method.isToString() || method.isHashCode() || method.isEquals()
        val stub = invocation.stub as Stub
        return if (stub is SpyKStub<*> && !isStdMethod) {
            invocation.originalCall()
        } else {
            stub.stdObjectAnswer(invocation)
        }
    }
}
