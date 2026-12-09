package id.temantumbuh.app.domain.pose

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// "Gerak & Joget" (TT-036, ADR 0022): pure game logic for the pose dance game. No Android types, so it is
// unit tested on the JVM. Every measure is either a joint angle or a length divided by the player's own
// torso length, so a 95 cm child and a 170 cm adult are judged the same way at any distance from the camera.

/** One body landmark in image units (same scale on both axes, y grows downwards). */
data class Pt(val x: Float, val y: Float, val visibility: Float = 1f)

/** MediaPipe Pose landmark indices used by the game (33-point topology). */
object Lm {
    const val NOSE = 0
    const val L_SHOULDER = 11
    const val R_SHOULDER = 12
    const val L_ELBOW = 13
    const val R_ELBOW = 14
    const val L_WRIST = 15
    const val R_WRIST = 16
    const val L_HIP = 23
    const val R_HIP = 24
    const val L_KNEE = 25
    const val R_KNEE = 26
    const val L_ANKLE = 27
    const val R_ANKLE = 28
    const val COUNT = 33

    /** Head to feet: what calibration needs to see. */
    val FULL_BODY = intArrayOf(NOSE, L_SHOULDER, R_SHOULDER, L_HIP, R_HIP, L_KNEE, R_KNEE, L_ANKLE, R_ANKLE)

    /** Lines of the stick figure (camera overlay and the guide character). */
    val BONES = listOf(
        L_SHOULDER to R_SHOULDER, L_SHOULDER to L_ELBOW, L_ELBOW to L_WRIST, R_SHOULDER to R_ELBOW, R_ELBOW to R_WRIST,
        L_SHOULDER to L_HIP, R_SHOULDER to R_HIP, L_HIP to R_HIP,
        L_HIP to L_KNEE, L_KNEE to L_ANKLE, R_HIP to R_KNEE, R_KNEE to R_ANKLE,
    )
}

/** A landmark counts only at or above this visibility. */
const val MIN_VISIBILITY = 0.5f

class Body(val points: List<Pt>) {
    init {
        require(points.size >= Lm.COUNT) { "need ${Lm.COUNT} landmarks" }
    }

    operator fun get(i: Int): Pt = points[i]
    fun visible(vararg idx: Int): Boolean = idx.all { points[it].visibility >= MIN_VISIBILITY }
    val shoulderMid: Pt get() = mid(points[Lm.L_SHOULDER], points[Lm.R_SHOULDER])
    val hipMid: Pt get() = mid(points[Lm.L_HIP], points[Lm.R_HIP])
    /** Shoulder centre to hip centre: the player's own length unit. */
    val torso: Float get() = dist(shoulderMid, hipMid).coerceAtLeast(1e-4f)
    val shoulderWidth: Float get() = dist(points[Lm.L_SHOULDER], points[Lm.R_SHOULDER]).coerceAtLeast(1e-4f)

    fun shifted(dx: Float, dy: Float) = Body(points.map { it.copy(x = it.x + dx, y = it.y + dy) })
    fun scaled(f: Float) = Body(points.map { it.copy(x = it.x * f, y = it.y * f) })
}

fun mid(a: Pt, b: Pt) = Pt((a.x + b.x) / 2, (a.y + b.y) / 2, min(a.visibility, b.visibility))
fun dist(a: Pt, b: Pt): Float = hypot(a.x - b.x, a.y - b.y)

/** Angle at [b] between [a] and [c], in degrees (0..180). */
fun angleAt(a: Pt, b: Pt, c: Pt): Float {
    val ux = a.x - b.x; val uy = a.y - b.y
    val vx = c.x - b.x; val vy = c.y - b.y
    val n = hypot(ux, uy) * hypot(vx, vy)
    if (n < 1e-9f) return 0f
    val cos = ((ux * vx + uy * vy) / n).coerceIn(-1f, 1f)
    return Math.toDegrees(acos(cos).toDouble()).toFloat()
}

private fun clamp01(v: Float) = v.coerceIn(0f, 1f)

/** 1 at [target], falling linearly to 0 at [tolerance] degrees away. */
private fun joint(actual: Float, target: Float, tolerance: Float) = clamp01(1f - abs(actual - target) / tolerance)

/** 0 at [zero], 1 at [full] (either direction), linear in between. */
private fun ramp(v: Float, zero: Float, full: Float) = clamp01((v - zero) / (full - zero))

/** Both sides must take part: half the average, half the weaker side (one arm alone stays below 50). */
private inline fun bothSides(side: (left: Boolean) -> Float): Float {
    val l = side(true); val r = side(false)
    return 0.5f * (l + r) / 2f + 0.5f * min(l, r)
}

// ================================================================ poses

/** The standing body every template starts from: hip centre at (0,0), torso length 1, y down. */
private val STAND: Map<Int, Pair<Float, Float>> = mapOf(
    Lm.NOSE to (0f to -1.45f),
    Lm.L_SHOULDER to (0.4f to -1f), Lm.R_SHOULDER to (-0.4f to -1f),
    Lm.L_ELBOW to (0.45f to -0.4f), Lm.R_ELBOW to (-0.45f to -0.4f),
    Lm.L_WRIST to (0.5f to 0.15f), Lm.R_WRIST to (-0.5f to 0.15f),
    Lm.L_HIP to (0.25f to 0f), Lm.R_HIP to (-0.25f to 0f),
    Lm.L_KNEE to (0.25f to 0.9f), Lm.R_KNEE to (-0.25f to 0.9f),
    Lm.L_ANKLE to (0.25f to 1.75f), Lm.R_ANKLE to (-0.25f to 1.75f),
)

/** [STAND] with mirrored left/right overrides ([sym], given for the left side) and a whole-body vertical shift. */
private fun template(shiftY: Float = 0f, extra: Map<Int, Pair<Float, Float>> = emptyMap(), sym: Map<Int, Pair<Float, Float>> = emptyMap()): Body {
    val map = STAND.toMutableMap()
    sym.forEach { (left, p) ->
        map[left] = p
        map[left + 1] = -p.first to p.second // MediaPipe: right index = left index + 1 for these joints
    }
    map.putAll(extra)
    val nose = map.getValue(Lm.NOSE)
    return Body(List(Lm.COUNT) { i -> (map[i] ?: nose).let { Pt(it.first, it.second + shiftY) } })
}

/**
 * The poses of the game. Each has a [template] (also drawn as the guide character) and a scoring rule. Targets
 * for joint angles are read from the template, so the template itself always scores 100.
 */
enum class PoseId {
    /** Both arms straight up (gross motor). */
    HANDS_UP,
    /** Arms straight out to the sides (coordination). */
    AIRPLANE,
    /** Hands together above the head (coordination). */
    CLAP_UP,
    /** Knees bent, hips down (gross motor). */
    SQUAT,
    /** Stand on one leg, either leg (balance). */
    STORK,
    /** Hips go up from the standing height (gross motor). */
    JUMP,
    /** Arms up and out, legs apart (coordination). */
    STAR,
    ;

    val template: Body by lazy { templateOf(this) }
}

private fun templateOf(p: PoseId): Body = when (p) {
    PoseId.HANDS_UP -> template(sym = mapOf(Lm.L_ELBOW to (0.45f to -1.6f), Lm.L_WRIST to (0.5f to -2.15f)))
    PoseId.AIRPLANE -> template(sym = mapOf(Lm.L_ELBOW to (1.0f to -1f), Lm.L_WRIST to (1.55f to -1f)))
    PoseId.CLAP_UP -> template(sym = mapOf(Lm.L_ELBOW to (0.75f to -1.5f), Lm.L_WRIST to (0.05f to -2.0f)))
    PoseId.SQUAT -> template(
        shiftY = 0.45f,
        sym = mapOf(Lm.L_ELBOW to (0.5f to -0.45f), Lm.L_WRIST to (0.45f to 0.05f), Lm.L_KNEE to (0.45f to 0.35f), Lm.L_ANKLE to (0.35f to 1.1f)),
    )
    PoseId.STORK -> template(
        sym = mapOf(Lm.L_ELBOW to (0.9f to -0.8f), Lm.L_WRIST to (1.4f to -0.7f)),
        extra = mapOf(Lm.L_KNEE to (0.3f to 0.1f), Lm.L_ANKLE to (0.2f to 0.75f)),
    )
    PoseId.JUMP -> template(
        shiftY = -0.3f,
        sym = mapOf(Lm.L_ELBOW to (0.6f to -1.55f), Lm.L_WRIST to (0.8f to -2.05f), Lm.L_KNEE to (0.3f to 0.75f), Lm.L_ANKLE to (0.35f to 1.45f)),
    )
    PoseId.STAR -> template(sym = mapOf(Lm.L_ELBOW to (0.85f to -1.45f), Lm.L_WRIST to (1.3f to -1.9f), Lm.L_KNEE to (0.55f to 0.85f), Lm.L_ANKLE to (0.85f to 1.65f)))
}

/** Hip, shoulder, elbow angle of one side (0 = arm down along the body, 180 = straight up). */
private fun shoulderAngle(b: Body, left: Boolean) =
    if (left) angleAt(b[Lm.L_HIP], b[Lm.L_SHOULDER], b[Lm.L_ELBOW]) else angleAt(b[Lm.R_HIP], b[Lm.R_SHOULDER], b[Lm.R_ELBOW])

private fun elbowAngle(b: Body, left: Boolean) =
    if (left) angleAt(b[Lm.L_SHOULDER], b[Lm.L_ELBOW], b[Lm.L_WRIST]) else angleAt(b[Lm.R_SHOULDER], b[Lm.R_ELBOW], b[Lm.R_WRIST])

/** Vertical hip-to-knee distance over the torso: about 0.9 standing, small when the thigh is raised or bent. */
private fun thighDrop(b: Body, left: Boolean) =
    if (left) (b[Lm.L_KNEE].y - b[Lm.L_HIP].y) / b.torso else (b[Lm.R_KNEE].y - b[Lm.R_HIP].y) / b.torso

private val ARMS = intArrayOf(Lm.L_SHOULDER, Lm.R_SHOULDER, Lm.L_ELBOW, Lm.R_ELBOW, Lm.L_WRIST, Lm.R_WRIST, Lm.L_HIP, Lm.R_HIP)
private val LEGS = intArrayOf(Lm.L_SHOULDER, Lm.R_SHOULDER, Lm.L_HIP, Lm.R_HIP, Lm.L_KNEE, Lm.R_KNEE)

/** Standing reference measured before the dance (see [CalibrationTracker]). */
data class Calibration(val torso: Float, val hipY: Float, val shoulderWidth: Float) {
    companion object {
        fun of(b: Body) = Calibration(b.torso, b.hipMid.y, b.shoulderWidth)
    }
}

/**
 * Score 0..100 of how well [body] matches [pose], or null when the joints the pose needs are not visible
 * (the UI then asks the player to step back instead of judging). [JUMP] also needs [calibration].
 */
fun scorePose(pose: PoseId, body: Body, calibration: Calibration?): Int? {
    val t = pose.template
    val score: Float = when (pose) {
        PoseId.HANDS_UP -> {
            if (!body.visible(*ARMS)) return null
            bothSides { left ->
                val wristY = body[if (left) Lm.L_WRIST else Lm.R_WRIST].y
                val shoulderY = body[if (left) Lm.L_SHOULDER else Lm.R_SHOULDER].y
                // Elbow and wrist only count once the upper arm points the right way.
                joint(shoulderAngle(body, left), shoulderAngle(t, left), 45f) * (
                    0.5f + 0.3f * joint(elbowAngle(body, left), elbowAngle(t, left), 50f) +
                        0.2f * ramp((shoulderY - wristY) / body.torso, 0.3f, 1.0f)
                    )
            }
        }
        PoseId.AIRPLANE -> {
            if (!body.visible(*ARMS)) return null
            bothSides { left ->
                joint(shoulderAngle(body, left), shoulderAngle(t, left), 35f) *
                    (0.6f + 0.4f * joint(elbowAngle(body, left), elbowAngle(t, left), 45f))
            }
        }
        PoseId.CLAP_UP -> {
            if (!body.visible(Lm.NOSE, Lm.L_SHOULDER, Lm.R_SHOULDER, Lm.L_HIP, Lm.R_HIP, Lm.L_WRIST, Lm.R_WRIST)) return null
            val close = ramp(dist(body[Lm.L_WRIST], body[Lm.R_WRIST]) / body.torso, 0.8f, 0.3f)
            val high = ramp((body[Lm.NOSE].y - mid(body[Lm.L_WRIST], body[Lm.R_WRIST]).y) / body.torso, -0.1f, 0.4f)
            0.5f * close + 0.5f * high
        }
        PoseId.SQUAT -> {
            if (!body.visible(*LEGS)) return null
            val bend = bothSides { ramp(thighDrop(body, it), 0.8f, 0.4f) }
            if (calibration == null) bend
            else 0.6f * bend + 0.4f * ramp((body.hipMid.y - calibration.hipY) / calibration.torso, 0.05f, 0.35f)
        }
        PoseId.STORK -> {
            if (!body.visible(*LEGS)) return null
            listOf(true, false).maxOf { raised ->
                val lift = ramp(thighDrop(body, raised), 0.75f, 0.35f)
                val straight = ramp(thighDrop(body, !raised), 0.5f, 0.75f)
                lift * (0.4f + 0.6f * straight)
            }
        }
        PoseId.JUMP -> {
            if (calibration == null || !body.visible(Lm.L_SHOULDER, Lm.R_SHOULDER, Lm.L_HIP, Lm.R_HIP)) return null
            ramp((calibration.hipY - body.hipMid.y) / calibration.torso, 0.03f, 0.18f)
        }
        PoseId.STAR -> {
            if (!body.visible(*ARMS, Lm.L_ANKLE, Lm.R_ANKLE)) return null
            val arms = bothSides { joint(shoulderAngle(body, it), shoulderAngle(t, it), 40f) }
            val legs = ramp(abs(body[Lm.L_ANKLE].x - body[Lm.R_ANKLE].x) / body.shoulderWidth, 1.0f, 1.9f)
            0.55f * arms + 0.45f * legs
        }
    }
    return (clamp01(score) * 100).roundToInt()
}

// ================================================================ calibration

enum class CalibrationStatus { NOT_VISIBLE, NOT_STANDING, MOVING, HOLDING, DONE }

/**
 * Measures the player's standing body: head to feet visible, standing straight with hands down, still for
 * [holdMs]. The result ([calibration]) is the average of the frames held, and gives the per-person torso
 * length and standing hip height that [scorePose] compares against.
 */
class CalibrationTracker(private val holdMs: Long = 2_000, private val maxGapMs: Long = 600) {
    var calibration: Calibration? = null
        private set
    var progress: Float = 0f
        private set
    private val samples = mutableListOf<Calibration>()
    private var since: Long? = null
    private var last: Body? = null
    private var lastAt: Long? = null

    fun observe(body: Body?, nowMs: Long): CalibrationStatus {
        calibration?.let { return CalibrationStatus.DONE }
        val previous = last
        val gap = lastAt?.let { nowMs - it } ?: 0L
        last = body
        lastAt = nowMs
        val status = when {
            body == null || !body.visible(*Lm.FULL_BODY) -> CalibrationStatus.NOT_VISIBLE
            !isStanding(body) -> CalibrationStatus.NOT_STANDING
            previous != null && previous.visible(Lm.L_HIP, Lm.R_HIP) &&
                dist(previous.hipMid, body.hipMid) / body.torso > 0.12f -> CalibrationStatus.MOVING
            else -> CalibrationStatus.HOLDING
        }
        if (status != CalibrationStatus.HOLDING || gap > maxGapMs) {
            samples.clear(); since = null; progress = 0f
            return if (status == CalibrationStatus.HOLDING) CalibrationStatus.MOVING else status
        }
        val start = since ?: nowMs.also { since = it }
        samples += Calibration.of(body!!)
        progress = ((nowMs - start).toFloat() / holdMs).coerceIn(0f, 1f)
        if (nowMs - start >= holdMs) {
            calibration = Calibration(samples.map { it.torso }.average().toFloat(), samples.map { it.hipY }.average().toFloat(), samples.map { it.shoulderWidth }.average().toFloat())
            return CalibrationStatus.DONE
        }
        return CalibrationStatus.HOLDING
    }

    /** Skips the hold: calibrates from [body] if at least shoulders and hips are visible. */
    fun calibrateNow(body: Body?): Boolean {
        if (body == null || !body.visible(Lm.L_SHOULDER, Lm.R_SHOULDER, Lm.L_HIP, Lm.R_HIP)) return false
        calibration = Calibration.of(body)
        progress = 1f
        return true
    }

    private fun isStanding(b: Body): Boolean {
        val legs = thighDrop(b, true) > 0.6f && thighDrop(b, false) > 0.6f
        val handsDown = listOf(Lm.L_WRIST to Lm.L_SHOULDER, Lm.R_WRIST to Lm.R_SHOULDER).all { (w, s) ->
            b[w].visibility < MIN_VISIBILITY || b[w].y > b[s].y
        }
        return legs && handsDown
    }
}

// ================================================================ songs and choreography

enum class SongLevel { EASY, MEDIUM, LIVELY }

/**
 * One move of a choreography: the [pose] must reach [threshold] and stay there for [holdMs] within the window
 * that opens on beat [atBeat] and lasts [windowBeats] beats. Thresholds differ per pose and per song.
 */
data class DanceStep(val pose: PoseId, val atBeat: Int, val windowBeats: Int, val holdMs: Long, val threshold: Int)

/**
 * A song: tempo, length, choreography and an original melody (MIDI note per eighth, 0 = rest) with one bass
 * root per bar. The audio is synthesised on the device ([SongSynth]); no recorded music is bundled.
 */
data class Song(
    val id: String,
    val bpm: Int,
    val level: SongLevel,
    val totalBeats: Int,
    val steps: List<DanceStep>,
    val melody: List<Int>,
    val bassRoots: List<Int>,
) {
    val beatMs: Double get() = 60_000.0 / bpm
    fun timeOfBeat(beat: Double): Long = (beat * beatMs).roundToInt().toLong()
    val durationMs: Long get() = timeOfBeat(totalBeats.toDouble())
    fun windowStart(i: Int): Long = timeOfBeat(steps[i].atBeat.toDouble())
    fun windowEnd(i: Int): Long = timeOfBeat((steps[i].atBeat + steps[i].windowBeats).toDouble())

    /** Index of the step whose window contains [nowMs], or null. */
    fun activeStep(nowMs: Long): Int? = steps.indices.firstOrNull { nowMs >= windowStart(it) && nowMs < windowEnd(it) }

    /** The next step that has not opened yet at [nowMs], or null. */
    fun nextStep(nowMs: Long): Int? = steps.indices.firstOrNull { windowStart(it) > nowMs }
}

object Songs {
    /** "Kebun Ceria": slow, wide windows, gentle thresholds (55–70). */
    val GARDEN = Song(
        id = "garden", bpm = 84, level = SongLevel.EASY, totalBeats = 64,
        steps = listOf(
            DanceStep(PoseId.HANDS_UP, 8, 6, 800, 60),
            DanceStep(PoseId.AIRPLANE, 16, 6, 800, 60),
            DanceStep(PoseId.SQUAT, 24, 6, 600, 55),
            DanceStep(PoseId.CLAP_UP, 32, 6, 600, 60),
            DanceStep(PoseId.STORK, 40, 8, 1_500, 70),
            DanceStep(PoseId.HANDS_UP, 52, 6, 800, 60),
        ),
        melody = listOf(
            64, 0, 67, 0, 69, 67, 64, 0,
            62, 0, 64, 0, 67, 0, 0, 0,
            64, 0, 67, 0, 72, 69, 67, 0,
            69, 67, 64, 62, 60, 0, 0, 0,
        ),
        bassRoots = listOf(48, 45, 41, 43),
    )

    /** "Hewan Menari": medium tempo, adds star and jump (60–75). */
    val ANIMALS = Song(
        id = "animals", bpm = 96, level = SongLevel.MEDIUM, totalBeats = 64,
        steps = listOf(
            DanceStep(PoseId.AIRPLANE, 8, 5, 800, 65),
            DanceStep(PoseId.STAR, 14, 5, 800, 65),
            DanceStep(PoseId.SQUAT, 20, 5, 700, 60),
            DanceStep(PoseId.STORK, 26, 7, 2_000, 75),
            DanceStep(PoseId.CLAP_UP, 34, 5, 600, 65),
            DanceStep(PoseId.JUMP, 40, 4, 0, 70),
            DanceStep(PoseId.STAR, 46, 5, 800, 70),
            DanceStep(PoseId.HANDS_UP, 52, 5, 800, 65),
        ),
        melody = listOf(
            60, 64, 67, 64, 69, 0, 67, 0,
            64, 67, 72, 67, 69, 0, 0, 0,
            72, 69, 67, 64, 62, 64, 67, 0,
            64, 62, 60, 62, 60, 0, 0, 0,
        ),
        bassRoots = listOf(48, 41, 45, 43),
    )

    /** "Lompat Bintang": lively, short windows, stricter thresholds (65–80). */
    val STARS = Song(
        id = "stars", bpm = 110, level = SongLevel.LIVELY, totalBeats = 72,
        steps = listOf(
            DanceStep(PoseId.JUMP, 8, 4, 0, 70),
            DanceStep(PoseId.STAR, 13, 4, 600, 70),
            DanceStep(PoseId.CLAP_UP, 18, 4, 500, 70),
            DanceStep(PoseId.SQUAT, 23, 4, 600, 65),
            DanceStep(PoseId.JUMP, 28, 4, 0, 75),
            DanceStep(PoseId.AIRPLANE, 33, 4, 600, 70),
            DanceStep(PoseId.STORK, 38, 7, 2_000, 80),
            DanceStep(PoseId.HANDS_UP, 46, 4, 600, 70),
            DanceStep(PoseId.JUMP, 51, 4, 0, 75),
            DanceStep(PoseId.STAR, 56, 5, 800, 75),
            DanceStep(PoseId.SQUAT, 62, 4, 600, 65),
            DanceStep(PoseId.CLAP_UP, 67, 4, 500, 70),
        ),
        melody = listOf(
            67, 67, 69, 67, 72, 0, 69, 67,
            64, 64, 67, 64, 69, 0, 0, 0,
            72, 72, 74, 72, 69, 67, 64, 67,
            69, 67, 64, 62, 60, 0, 60, 0,
        ),
        bassRoots = listOf(48, 45, 41, 43),
    )

    /** "Robot Lucu": slow and stiff like a robot; easy windows and thresholds (55–70). */
    val ROBOT = Song(
        id = "robot", bpm = 88, level = SongLevel.EASY, totalBeats = 64,
        steps = listOf(
            DanceStep(PoseId.AIRPLANE, 8, 6, 800, 60),
            DanceStep(PoseId.HANDS_UP, 16, 6, 800, 60),
            DanceStep(PoseId.CLAP_UP, 24, 6, 600, 60),
            DanceStep(PoseId.SQUAT, 32, 6, 600, 55),
            DanceStep(PoseId.AIRPLANE, 40, 6, 800, 60),
            DanceStep(PoseId.STORK, 48, 8, 1_500, 70),
        ),
        melody = listOf(
            60, 0, 62, 0, 64, 0, 0, 0,
            67, 67, 0, 64, 62, 0, 0, 0,
            60, 0, 64, 0, 67, 0, 72, 0,
            71, 0, 67, 0, 62, 0, 0, 0,
        ),
        bassRoots = listOf(48, 43, 45, 41),
    )

    /** "Pelangi Riang": medium tempo with a jump and a long balance (60–75). */
    val RAINBOW = Song(
        id = "rainbow", bpm = 100, level = SongLevel.MEDIUM, totalBeats = 64,
        steps = listOf(
            DanceStep(PoseId.STAR, 8, 5, 800, 65),
            DanceStep(PoseId.HANDS_UP, 14, 5, 800, 65),
            DanceStep(PoseId.SQUAT, 20, 5, 700, 60),
            DanceStep(PoseId.JUMP, 26, 4, 0, 70),
            DanceStep(PoseId.AIRPLANE, 31, 5, 800, 65),
            DanceStep(PoseId.STORK, 37, 7, 2_000, 75),
            DanceStep(PoseId.CLAP_UP, 45, 5, 600, 65),
            DanceStep(PoseId.STAR, 51, 5, 800, 70),
        ),
        melody = listOf(
            64, 67, 69, 72, 69, 0, 67, 0,
            65, 64, 62, 64, 60, 0, 0, 0,
            62, 64, 65, 69, 67, 0, 64, 0,
            62, 60, 62, 64, 60, 0, 0, 0,
        ),
        bassRoots = listOf(48, 41, 43, 48),
    )

    /** At least five dances, from easy to lively. */
    val ALL = listOf(GARDEN, ROBOT, ANIMALS, RAINBOW, STARS)
}

// ================================================================ judging

enum class StepRating { GREAT, GOOD, TRY_AGAIN }

/**
 * Judges one [DanceStep]: passed once the score stays at or above the step's threshold for its hold time.
 * A missing body or a frame gap longer than [maxGapMs] restarts the hold.
 */
class StepJudge(val step: DanceStep, private val maxGapMs: Long = 500) {
    var best: Int = 0
        private set
    var passed: Boolean = false
        private set
    var lastScore: Int? = null
        private set
    private var aboveSince: Long? = null
    private var lastAt: Long? = null

    /** Returns true exactly when this call makes the step pass. */
    fun observe(score: Int?, nowMs: Long): Boolean {
        val gap = lastAt?.let { nowMs - it } ?: 0L
        lastAt = nowMs
        lastScore = score
        if (score == null) { aboveSince = null; return false }
        best = max(best, score)
        if (passed) return false
        if (score < step.threshold || gap > maxGapMs) {
            aboveSince = if (score >= step.threshold) nowMs else null
            return false
        }
        val since = aboveSince ?: nowMs.also { aboveSince = it }
        if (nowMs - since >= step.holdMs) {
            passed = true
            return true
        }
        return false
    }

    /** 0..1 of the hold time reached so far. */
    fun holdProgress(nowMs: Long): Float = when {
        passed -> 1f
        step.holdMs <= 0 -> 0f
        else -> aboveSince?.let { ((nowMs - it).toFloat() / step.holdMs).coerceIn(0f, 1f) } ?: 0f
    }

    val rating: StepRating
        get() = when {
            passed && best >= step.threshold + 20 -> StepRating.GREAT
            passed -> StepRating.GOOD
            else -> StepRating.TRY_AGAIN
        }
}

data class DanceResult(val passed: Int, val total: Int, val points: Int, val stars: Int)

/**
 * Stars reward taking part: 1 star for finishing, 2 for at least half of the moves, 3 for at least 80%.
 * Points: each passed move gives 50 plus half of its best score.
 */
fun danceResult(judges: List<StepJudge>): DanceResult {
    val passed = judges.count { it.passed }
    val total = judges.size
    val fraction = if (total == 0) 0f else passed.toFloat() / total
    val stars = 1 + (if (fraction >= 0.5f) 1 else 0) + (if (fraction >= 0.8f) 1 else 0)
    val points = judges.filter { it.passed }.sumOf { 50 + it.best / 2 }
    return DanceResult(passed, total, points, stars)
}
