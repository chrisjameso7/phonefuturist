package com.phonefuturist.labs.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CameraScoringTest {
    private val reference = CameraScoring.Measured(600, 400, 400, 400, 1000, 1920, 1080, 30, 3000, 3333)
    // The same phone is in tests/labs-app-tests.test.ts: the website must agree on every score.
    private val example = CameraScoring.Measured(742, 388, 512, 634, 1480, 1920, 1080, 30, 2996, 3412)

    @Test fun referenceScoresOneThousand() = assertEquals(CameraScoring.Scores(1000, 1000, 1000), CameraScoring.score(reference))

    @Test fun matchesTheWebsite() = assertEquals(CameraScoring.Scores(867, 753, 999), CameraScoring.score(example))

    @Test fun halfTheTimeIsTwiceTheSpeed() =
        assertEquals(2000, CameraScoring.speed(reference.copy(startMs = 300, focusMs = 200, photoMs = 200, burstMs = 200, qualityMs = 500)))

    @Test fun fixedFocusIsLeftOutNotZero() = assertEquals(1000, CameraScoring.speed(reference.copy(focusMs = null)))

    @Test fun fourTimesThePixelsIsTwiceTheVideoScore() = assertEquals(2000, CameraScoring.video(reference.copy(width = 3840, height = 2160)))

    @Test fun unevenFramesCost() = assertTrue(CameraScoring.video(reference.copy(p99X100 = 6667)) < 780)

    @Test fun oddTimesCannotRunAway() = assertEquals(10000, CameraScoring.speed(reference.copy(startMs = 1, focusMs = 1, photoMs = 1, burstMs = 1, qualityMs = 1)))

    @Test fun aLitRoomPassesAndADarkOneDoesNot() {
        assertTrue(CameraScoring.ev100(1.8f, 20_000_000, 200) > CameraScoring.MIN_EV)
        assertTrue(CameraScoring.ev100(1.8f, 60_000_000, 1600) < CameraScoring.MIN_EV)
    }
}
