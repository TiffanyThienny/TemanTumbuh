package id.temantumbuh.app.domain.pose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseGameTest {
    private val standing = Body(PoseId.HANDS_UP.template.points.indices.map { i -> standPoint(i) })
    private val cal = Calibration.of(standing)

    /** The standing template, taken from a pose whose legs are unchanged and with arms down. */
    private fun standPoint(i: Int): Pt {
        val airplane = PoseId.AIRPLANE.template[i]
        val down = mapOf(Lm.L_ELBOW to Pt(0.45f, -0.4f), Lm.R_ELBOW to Pt(-0.45f, -0.4f), Lm.L_WRIST to Pt(0.5f, 0.15f), Lm.R_WRIST to Pt(-0.5f, 0.15f))
        return down[i] ?: airplane
    }

    @Test
    fun everyTemplateScoresFullMarksOnItsOwnPose() {
        PoseId.entries.forEach { p -> assertEquals(p.name, 100, scorePose(p, p.template, cal)) }
    }

    @Test
    fun standingStillPassesNoPose() {
        PoseId.entries.forEach { p ->
            val s = scorePose(p, standing, cal) ?: 0
            assertTrue("${p.name} scored $s when standing", s < 50)
        }
    }

    @Test
    fun scoreIsTheSameForAChildAndAnAdultAtAnyPlace() {
        // A small child far from the camera, and a tall adult close to it: same pose, same score.
        val child = Body(PoseId.STAR.template.points.map { it }).scaled(95f).shifted(300f, 400f)
        val adult = PoseId.STAR.template.scaled(240f).shifted(120f, 900f)
        val childCal = Calibration.of(standing.scaled(95f).shifted(300f, 400f))
        val adultCal = Calibration.of(standing.scaled(240f).shifted(120f, 900f))
        assertEquals(scorePose(PoseId.STAR, child, childCal), scorePose(PoseId.STAR, adult, adultCal))
        assertEquals(100, scorePose(PoseId.STAR, child, childCal))
    }

    @Test
    fun jumpIsMeasuredAgainstTheCalibratedStandingHeight() {
        val calibration = Calibration.of(standing.scaled(100f))
        assertEquals(0, scorePose(PoseId.JUMP, standing.scaled(100f), calibration))
        assertEquals(100, scorePose(PoseId.JUMP, standing.scaled(100f).shifted(0f, -25f), calibration))
        assertNull(scorePose(PoseId.JUMP, standing, null))
    }

    @Test
    fun storkAcceptsEitherLegAndRejectsSquat() {
        val mirrored = Body(PoseId.STORK.template.points.mapIndexed { i, _ ->
            val other = when (i) { Lm.L_KNEE -> Lm.R_KNEE; Lm.R_KNEE -> Lm.L_KNEE; Lm.L_ANKLE -> Lm.R_ANKLE; Lm.R_ANKLE -> Lm.L_ANKLE; else -> i }
            val p = PoseId.STORK.template[other]
            if (other != i) p.copy(x = -p.x) else p
        })
        assertEquals(100, scorePose(PoseId.STORK, mirrored, cal))
        assertTrue(scorePose(PoseId.STORK, PoseId.SQUAT.template, cal)!! < 70)
    }

    @Test
    fun hiddenJointsGiveNoScore() {
        val hidden = Body(PoseId.HANDS_UP.template.points.mapIndexed { i, p -> if (i == Lm.L_WRIST) p.copy(visibility = 0.1f) else p })
        assertNull(scorePose(PoseId.HANDS_UP, hidden, cal))
    }

    @Test
    fun oneArmUpIsNotEnoughForHandsUp() {
        val up = PoseId.HANDS_UP.template
        val oneArm = Body(standing.points.mapIndexed { i, p -> if (i == Lm.L_ELBOW || i == Lm.L_WRIST) up[i] else p })
        assertTrue(scorePose(PoseId.HANDS_UP, oneArm, cal)!! < 50)
        val oneWing = Body(standing.points.mapIndexed { i, p -> if (i == Lm.L_ELBOW || i == Lm.L_WRIST) PoseId.AIRPLANE.template[i] else p })
        assertTrue(scorePose(PoseId.AIRPLANE, oneWing, cal)!! < 50)
    }

    @Test
    fun calibrationNeedsTheWholeBodyStandingStill() {
        val tracker = CalibrationTracker(holdMs = 1_000)
        val hidden = Body(standing.points.mapIndexed { i, p -> if (i == Lm.L_ANKLE) p.copy(visibility = 0f) else p })
        assertEquals(CalibrationStatus.NOT_VISIBLE, tracker.observe(hidden, 0))
        assertEquals(CalibrationStatus.NOT_STANDING, tracker.observe(PoseId.HANDS_UP.template, 100))
        var t = 200L
        while (t < 1_200) { assertEquals(CalibrationStatus.HOLDING, tracker.observe(standing, t)); t += 100 }
        assertEquals(CalibrationStatus.DONE, tracker.observe(standing, 1_200))
        assertEquals(1f, tracker.calibration!!.torso, 1e-4f)
    }

    @Test
    fun calibrationRestartsWhenThePlayerMoves() {
        val tracker = CalibrationTracker(holdMs = 1_000)
        tracker.observe(standing, 0)
        tracker.observe(standing, 600)
        assertEquals(CalibrationStatus.MOVING, tracker.observe(standing.shifted(0.5f, 0f), 700))
        assertEquals(0f, tracker.progress)
        assertNull(tracker.calibration)
    }

    @Test
    fun judgePassesOnlyAfterHoldingAboveThreshold() {
        val judge = StepJudge(DanceStep(PoseId.STORK, 0, 8, holdMs = 1_000, threshold = 70))
        assertFalse(judge.observe(80, 0))
        assertFalse(judge.observe(60, 300)) // dropped below: the hold restarts
        assertFalse(judge.observe(80, 400))
        assertFalse(judge.observe(80, 800))
        assertFalse(judge.observe(null, 1_000)) // body lost: restarts
        assertFalse(judge.observe(85, 1_100))
        assertFalse(judge.observe(85, 1_500))
        assertFalse(judge.observe(90, 1_900))
        assertTrue(judge.observe(95, 2_100))
        assertFalse(judge.observe(95, 2_200)) // reported once
        assertEquals(StepRating.GREAT, judge.rating)
    }

    @Test
    fun zeroHoldPassesOnFirstGoodFrameAndRatingsFollowThreshold() {
        val jump = StepJudge(DanceStep(PoseId.JUMP, 0, 4, 0, 70))
        assertTrue(jump.observe(72, 10))
        assertEquals(StepRating.GOOD, jump.rating)
        assertEquals(StepRating.TRY_AGAIN, StepJudge(DanceStep(PoseId.JUMP, 0, 4, 0, 70)).rating)
    }

    @Test
    fun starsRewardTakingPart() {
        fun judges(passed: Int, total: Int) = List(total) { i ->
            StepJudge(DanceStep(PoseId.JUMP, 0, 4, 0, 50)).also { if (i < passed) it.observe(80, 0) }
        }
        assertEquals(1, danceResult(judges(0, 6)).stars)
        assertEquals(2, danceResult(judges(3, 6)).stars)
        assertEquals(3, danceResult(judges(5, 6)).stars)
        assertEquals(DanceResult(2, 4, 2 * (50 + 40), 2), danceResult(judges(2, 4)))
    }

    @Test
    fun songWindowsDoNotOverlapAndFitTheSong() {
        Songs.ALL.forEach { song ->
            song.steps.zipWithNext().forEach { (a, b) ->
                assertTrue("${song.id}: ${a.pose}@${a.atBeat} overlaps", a.atBeat + a.windowBeats <= b.atBeat)
            }
            val last = song.steps.last()
            assertTrue(song.id, last.atBeat + last.windowBeats <= song.totalBeats)
            song.steps.forEach { s ->
                assertTrue("${song.id}: hold longer than window", s.holdMs < song.timeOfBeat(s.windowBeats.toDouble()) - 1_000)
                assertTrue(s.threshold in 50..90)
            }
            assertEquals(song.steps.map { it.pose }.toSet().size > 3, true)
        }
        assertEquals(setOf(SongLevel.EASY, SongLevel.MEDIUM, SongLevel.LIVELY), Songs.ALL.map { it.level }.toSet())
        // At least five dances with distinct ids (human request 2026-12-09).
        assertTrue(Songs.ALL.size >= 5)
        assertEquals(Songs.ALL.size, Songs.ALL.map { it.id }.toSet().size)
    }

    @Test
    fun timelineFindsActiveAndNextStep() {
        val song = Songs.ALL.first()
        assertNull(song.activeStep(0))
        assertEquals(0, song.nextStep(0))
        val inFirst = song.windowStart(0) + 100
        assertEquals(0, song.activeStep(inFirst))
        assertEquals(1, song.nextStep(inFirst))
        assertNull(song.activeStep(song.durationMs))
    }

    @Test
    fun synthRendersTheWholeSongDeterministically() {
        val song = Songs.ALL.first()
        val a = SongSynth.render(song)
        assertEquals(SongSynth.sampleCount(song), a.size)
        assertTrue(a.any { it > 10_000 })
        assertTrue(a.copyOfRange(a.size - 50, a.size).all { kotlin.math.abs(it.toInt()) < 2_000 })
        assertTrue(a.contentEquals(SongSynth.render(song)))
        assertEquals(440.0, SongSynth.frequency(69), 1e-9)
        assertNotNull(Songs.ALL.firstOrNull { it.id == "move_party" })
    }
}
