package io.mockk.impl.recording

import io.mockk.Invocation
import io.mockk.MockKGateway
import io.mockk.impl.InternalPlatform
import io.mockk.impl.log.SafeToString
import io.mockk.impl.stub.Stub
import io.mockk.impl.stub.StubRepository
import io.mockk.impl.verify.VerificationReportFormatter

class CommonVerificationAcknowledger(
    val stubRepo: StubRepository,
    val safeToString: SafeToString,
) : MockKGateway.VerificationAcknowledger {
    override fun markCallVerified(invocation: Invocation) {
        (invocation.stub as? Stub)?.markCallVerified(invocation)
    }

    override fun acknowledgeVerified() {
        stubRepo.allStubs.forEach { acknowledgeVerificationHelper(it) }
    }

    override fun acknowledgeVerified(mock: Any) {
        val stub = stubRepo.stubFor(mock)
        acknowledgeVerificationHelper(stub)
    }

    override fun checkUnnecessaryStub() {
        stubRepo.allStubs.forEach { checkUnnecessaryStubHelper(it) }
    }

    override fun checkUnnecessaryStub(mock: Any) {
        val stub = stubRepo.stubFor(mock)
        checkUnnecessaryStubHelper(stub)
    }

    private fun acknowledgeVerificationHelper(stub: Stub) {
        val allCalls = stub.allRecordedCalls().map { InternalPlatform.ref(it) }.toHashSet()
        val verifiedCalls = stub.verifiedCalls().map { InternalPlatform.ref(it) }.toHashSet()

        // Verification marks can outlive the recorded calls they refer to when only the
        // recorded calls are cleared (`clearMocks(recordedCalls = true, verificationMarks = false)`).
        // What has to be confirmed is that every recorded call was verified, so the
        // acknowledgment fails only for calls that were recorded and never verified.
        if (allCalls.all { it in verifiedCalls }) return

        val nonVerifiedReport =
            safeToString.exec {
                VerificationReportFormatter.reportNotVerified(
                    allCalls.size,
                    verifiedCalls.size,
                    stub.allRecordedCalls() - stub.verifiedCalls().toSet(),
                )
            }
        throw AssertionError("Verification acknowledgment failed$nonVerifiedReport")
    }

    private fun checkUnnecessaryStubHelper(stub: Stub) {
        val lenientMatchers = stub.lenientMatchers()
        val unnecessaryMatcher =
            stub
                .matcherUsages()
                .filterValues { it == 0 }
                .keys
                .filterNot { it in lenientMatchers }

        if (unnecessaryMatcher.isEmpty()) return

        val report =
            "Unnecessary stubbings detected.\nFollowing stubbings are not used, either because " +
                "there are unnecessary or because tested code doesn't call them :\n\n" +
                unnecessaryMatcher
                    .mapIndexed { idx, matcher -> "${idx + 1}) $matcher" }
                    .joinToString("\n")
        throw AssertionError(report)
    }
}
