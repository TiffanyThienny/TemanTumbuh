package id.temantumbuh.app.domain.pose

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RhythmMoveTest {
    private fun body(rightHand: Float = .55f, leftHand: Float = .55f, rightFoot: Float = 2f, leftFoot: Float = 2f): Body {
        val heights = mapOf(Lm.L_HIP to 1f, Lm.R_HIP to 1f, Lm.R_WRIST to rightHand,
            Lm.L_WRIST to leftHand, Lm.R_ANKLE to rightFoot, Lm.L_ANKLE to leftFoot)
        return Body(List(Lm.COUNT) { Pt(0f, heights[it] ?: 0f) })
    }

    @Test fun rightHandCueIgnoresLeftHandAndRequiresDownwardMotion() {
        val tracker = RhythmTracker(RhythmMove(DanceLimb.RIGHT_HAND, DanceDirection.DOWN))
        assertNull(tracker.observe(body(), 1_700, 2_000, null))
        assertNull(tracker.observe(body(leftHand = -.6f), 1_800, 2_000, null))
        assertNull(tracker.observe(body(), 1_900, 2_000, null))
        assertNull(tracker.observe(body(rightHand = -.6f), 1_960, 2_000, null))
        assertEquals(StepRating.GREAT, tracker.observe(body(), 2_100, 2_000, null))
    }

    @Test fun requiresANewMoveWhenAlreadyRaisedOrCompletedTooEarly() {
        val tracker = RhythmTracker(RhythmMove(DanceLimb.LEFT_HAND, DanceDirection.UP))
        val raised = body(leftHand = -.6f)
        assertNull(tracker.observe(body(), 1_300, 2_000, null))
        assertNull(tracker.observe(raised, 1_500, 2_000, null))
        assertNull(tracker.observe(raised, 1_800, 2_000, null))
        assertNull(tracker.observe(raised, 2_000, 2_000, null))
        assertNull(tracker.observe(body(), 2_050, 2_000, null))
        assertEquals(StepRating.GOOD, tracker.observe(raised, 2_280, 2_000, null))
    }

    @Test fun onlyTheCuedFootCountsAndMissingFramesResetTheMove() {
        val tracker = RhythmTracker(RhythmMove(DanceLimb.RIGHT_FOOT, DanceDirection.UP))
        assertNull(tracker.observe(body(), 1_600, 2_000, null))
        assertNull(tracker.observe(body(leftFoot = 1.6f), 1_750, 2_000, null))
        assertNull(tracker.observe(null, 1_800, 2_000, null))
        assertNull(tracker.observe(body(rightFoot = 1.6f), 1_900, 2_000, null))
        assertNull(tracker.observe(body(), 1_950, 2_000, null))
        assertEquals(StepRating.GREAT, tracker.observe(body(rightFoot = 1.6f), 2_010, 2_000, null))
    }

    @Test fun allTenSongsHaveDistinctMelodiesAndPlayableNonOverlappingCues() {
        assertEquals(10, Songs.ALL.size)
        assertEquals(10, Songs.ALL.map { it.melody }.toSet().size)
        assertEquals(10, Songs.ALL.map { it.bpm }.toSet().size)
        Songs.ALL.forEach { song ->
            assertEquals(DanceLimb.entries.toSet(), song.steps.mapNotNull { it.motion?.limb }.toSet())
            song.steps.indices.forEach { i ->
                assertNotNull(song.visibleCue(song.windowStart(i)))
                assertTrue(song.cueEnd(i) <= song.durationMs)
                if (i > 0) assertTrue(song.cueEnd(i - 1) <= song.cueStart(i))
            }
        }
        listOf(Songs.CLOUDS, Songs.RAINDROPS, Songs.KITES, Songs.COMET).forEach { song ->
            val audio = SongSynth.render(song)
            assertEquals(SongSynth.sampleCount(song), audio.size)
            assertTrue(song.id, audio.any { it > 10_000 })
        }
    }

    @Test fun loweringTheOtherFootCannotSimulateRaisingTheCuedFoot() {
        val tracker = RhythmTracker(RhythmMove(DanceLimb.RIGHT_FOOT, DanceDirection.UP))
        assertNull(tracker.observe(body(rightFoot = 1.65f, leftFoot = 1.7f), 1_850, 2_000, null))
        assertNull(tracker.observe(body(rightFoot = 1.65f, leftFoot = 2f), 2_000, 2_000, null))
    }

    @Test fun originalFiveSlotsNowUseTheFiveBundledIndonesianVocalStems() {
        val tracks = Songs.ALL.filter { it.hasVocals }
        assertEquals(listOf("morning", "high_five", "parade", "sway", "move_party"), tracks.map { it.id })
        tracks.forEach { song ->
            val bytes = File("src/main/assets/dance/${song.id}.pcm").readBytes()
            assertEquals(0, bytes.size % 2)
            val vocals = SongSynth.decodeVocalPcm(bytes)
            val samples = song.durationMs * SongSynth.SAMPLE_RATE / 1000
            assertTrue(kotlin.math.abs(vocals.size - samples) <= 24)
            assertTrue(vocals.sliceArray(vocals.size / 2 until vocals.size).any { it > 5_000 })
            val mix = SongSynth.render(song, vocals = vocals)
            assertEquals(SongSynth.sampleCount(song), mix.size)
            assertTrue(!mix.contentEquals(SongSynth.render(song)))
        }
    }
}
