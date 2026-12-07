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
