package com.phonefuturist.labs.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ScoringTest {
    @Test fun missingTestsLowerCoverage() {
        val card = ScoreCard(Methodology.bench, 7000, listOf(CategoryScore("CPU", 7000, 1.0), CategoryScore("GPU", null, 0.0)))
        assertEquals(0.5, card.coverage)
    }

    @Test fun unknownCapabilityIsNotAvailable() {
        assertFalse(CapabilityRegistry(emptyMap()).has(Capability.CpuTemperatures))
    }
}

class BenchScoringTest {
    @Test fun referenceTimesScoreOneThousand() {
        assertEquals(1000, BenchScoring.singleCore(BenchScoring.workloads.map { it.referenceMs }))
    }

    @Test fun twiceAsFastScoresDouble() {
        assertEquals(2000, BenchScoring.singleCore(BenchScoring.workloads.map { it.referenceMs / 2 }))
    }

    @Test fun missingGpuIsLeftOutNotZero() {
        val card = BenchScoring.card(1000, 4000, null, 1000, 1000)
        assertEquals(1414, card.overall)
        assertEquals(0.8, card.coverage)
    }
}
