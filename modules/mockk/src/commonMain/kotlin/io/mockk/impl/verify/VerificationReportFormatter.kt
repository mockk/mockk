package io.mockk.impl.verify

import io.mockk.Invocation

internal object VerificationReportFormatter {
    fun reportNotVerified(
        nTotal: Int,
        notVerified: List<Invocation>,
    ): String =
        "\n\nVerified call count: ${nTotal - notVerified.size}\n" +
            "Recorded call count: $nTotal\n" +
            "\n\nNot verified calls:\n" +
            VerificationHelpers.formatCalls(notVerified) +
            "\n\nStack traces:\n" +
            VerificationHelpers.stackTraces(notVerified)
}
