package com.phonefuturist.labs.shared

/** Posting app results without an account. The server checks a Play Integrity nonce built from this string. */
object AppPost {
    /** Must match canonicalPayload() in src/lib/labs/app-results.ts on the website. */
    fun canonical(
        installId: String, timestamp: Long, overall: Int, singleCore: Int, multiCore: Int, gpu: Int?, memory: Int, storage: Int?,
    ): String = listOf(BenchScoring.version.id, installId, timestamp, overall, singleCore, multiCore, gpu ?: "", memory, storage ?: "").joinToString("|")

    /** Results that never count on the public board, so the app can say so before posting. */
    fun boardReason(charging: Boolean, coverage: Double): String? = when {
        charging -> "Runs on a charger don't count on the leaderboard."
        coverage < 0.8 -> "Runs where under 80% of tests ran don't count on the leaderboard."
        else -> null
    }
}
