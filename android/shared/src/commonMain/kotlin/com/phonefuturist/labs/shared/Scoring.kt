package com.phonefuturist.labs.shared

/**
 * Every score is stamped with the methodology that produced it. Free and Pro use the same
 * methodology; scores from different versions are never compared on the same board.
 */
data class ScoringVersion(val id: String, val published: String)

object Methodology {
    val bench = ScoringVersion(id = "pf-bench-native-1", published = "2026-12")
}

/** One measured category, e.g. CPU single-core. [coverage] is 0..1: a skipped test lowers it, never counts as a pass. */
data class CategoryScore(val name: String, val score: Int?, val coverage: Double)

data class ScoreCard(
    val version: ScoringVersion,
    val overall: Int?,
    val categories: List<CategoryScore>,
) {
    val coverage: Double get() =
        if (categories.isEmpty()) 0.0 else categories.sumOf { it.coverage } / categories.size
}
