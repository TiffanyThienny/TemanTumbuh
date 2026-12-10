package id.temantumbuh.app.domain.pose

import kotlin.math.abs

enum class DanceLimb(val right: Boolean, val hand: Boolean, val joint: Int, val otherJoint: Int) {
    LEFT_HAND(false, true, Lm.L_WRIST, Lm.R_WRIST),
    RIGHT_HAND(true, true, Lm.R_WRIST, Lm.L_WRIST),
    LEFT_FOOT(false, false, Lm.L_ANKLE, Lm.R_ANKLE),
    RIGHT_FOOT(true, false, Lm.R_ANKLE, Lm.L_ANKLE),
}

enum class DanceDirection { UP, DOWN }

data class RhythmMove(val limb: DanceLimb, val direction: DanceDirection)

internal const val RHYTHM_GOOD_MS = 420L
internal const val RHYTHM_PERFECT_MS = 165L

/** Joint indices are anatomical. Mirroring the camera image does not swap them. */
internal class RhythmTracker(private val move: RhythmMove) {
    private var startHeight: Float? = null
    private var lastFrame: Long? = null

    fun observe(body: Body?, elapsedMs: Long, expectedMs: Long, standing: Calibration?): StepRating? {
        val limb = move.limb
        val gap = lastFrame?.let { elapsedMs - it }
        lastFrame = elapsedMs
        if (gap != null && (gap < 0 || gap > 400)) startHeight = null
        val anchors = if (limb.hand) intArrayOf(Lm.L_SHOULDER, Lm.R_SHOULDER, Lm.L_HIP, Lm.R_HIP)
            else intArrayOf(Lm.L_HIP, Lm.R_HIP, limb.otherJoint)
        if (body == null || !body.visible(limb.joint, *anchors)) {
            startHeight = null
            return null
        }
        val baseline = if (limb.hand) body.shoulderMid.y else body[limb.otherJoint].y
        val scale = standing?.torso ?: body.torso
        val height = (baseline - body[limb.joint].y) / scale
        val ownHeight = ((if (limb.hand) baseline else body.hipMid.y) - body[limb.joint].y) / scale
        val high = height >= if (limb.hand) .30f else .24f
        val low = height <= if (limb.hand) -.32f else .09f
        val up = move.direction == DanceDirection.UP
        if (startHeight == null && (if (up) low else high)) startHeight = ownHeight
        val start = startHeight ?: return null
        val displacement = if (up) ownHeight - start else start - ownHeight
        if (!(if (up) high else low) || displacement < .20f) return null
        // A move completed too early must start again. Holding the end position is never enough.
        startHeight = null
        val offset = abs(elapsedMs - expectedMs)
        return when {
            offset <= RHYTHM_PERFECT_MS -> StepRating.GREAT
            offset <= RHYTHM_GOOD_MS -> StepRating.GOOD
            else -> null
        }
    }
}

internal fun Song.cueStart(index: Int): Long = if (steps[index].motion == null) windowStart(index)
    else timeOfBeat(steps[index].atBeat - 2.0)

internal fun Song.cueEnd(index: Int): Long = if (steps[index].motion == null) windowEnd(index)
    else windowStart(index) + RHYTHM_GOOD_MS + 1

internal fun Song.visibleCue(nowMs: Long): Int? =
    steps.indices.firstOrNull { nowMs >= cueStart(it) && nowMs < cueEnd(it) }

internal fun Song.withRhythm(): Song {
    val pattern = listOf(
        RhythmMove(DanceLimb.RIGHT_HAND, DanceDirection.UP),
        RhythmMove(DanceLimb.RIGHT_HAND, DanceDirection.DOWN),
        RhythmMove(DanceLimb.LEFT_HAND, DanceDirection.UP),
        RhythmMove(DanceLimb.LEFT_HAND, DanceDirection.DOWN),
        RhythmMove(DanceLimb.RIGHT_FOOT, DanceDirection.UP),
        RhythmMove(DanceLimb.LEFT_FOOT, DanceDirection.UP),
        RhythmMove(DanceLimb.RIGHT_FOOT, DanceDirection.DOWN),
        RhythmMove(DanceLimb.LEFT_FOOT, DanceDirection.DOWN),
    )
    return copy(steps = steps.mapIndexed { index, step -> step.copy(motion = pattern[index % pattern.size]) })
}
