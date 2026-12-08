package id.temantumbuh.app.domain.tracing

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// "Menggambar Ajaib" (TT-037, ADR 0023): tracing over dashed guides. Scoring is plain geometry (no AI model):
// how much of the guide the finger covered, how much ink stayed near it, and (higher levels) direction and
// stroke order. Coordinates are in a unit square (0..1, y down), so the result does not depend on screen size.

data class P(val x: Float, val y: Float)

fun dist(a: P, b: P): Float = hypot(a.x - b.x, a.y - b.y)

enum class TraceCategory { LINES, SHAPES, NUMBERS, LETTERS, PICTURES }

/**
 * A figure to trace: ordered strokes, each an ordered polyline (start = first point). [closed] figures (a
 * circle, a square) may be traced in either direction and from any point, so direction is not judged.
 */
class Figure(val id: String, val category: TraceCategory, val strokes: List<List<P>>, val closed: Boolean = false) {
    /** Strokes resampled every [SPACING]: what coverage and accuracy are measured against. */
    val samples: List<List<P>> by lazy { strokes.map { resample(it, SPACING) } }

    companion object {
        const val SPACING = 0.01f
    }
}

/** Points along [line] every [spacing] (keeps both ends). */
fun resample(line: List<P>, spacing: Float): List<P> {
    if (line.size < 2) return line
    val out = mutableListOf(line.first())
    var carry = 0f
    for (i in 1 until line.size) {
        val a = line[i - 1]; val b = line[i]
        val len = dist(a, b)
        if (len <= 0f) continue
        var d = spacing - carry
        while (d <= len) {
            val f = d / len
            out += P(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f)
            d += spacing
        }
        carry = len - (d - spacing)
    }
    if (dist(out.last(), line.last()) > spacing * 0.25f) out += line.last()
    return out
}

// ================================================================ levels

/** How the guide is drawn. */
enum class GuideStyle { THICK_DASHES, DASHES, SPARSE_DASHES }

/**
 * One of the 5 levels (TT-039): each level has its own content ([category]) and its own difficulty: guide
 * style, tolerance (unit square) and what is judged. [magnet] pulls the drawn ink gently towards the guide;
 * scoring always uses the real finger positions.
 */
data class TraceLevel(
    val number: Int,
    val category: TraceCategory,
    val guide: GuideStyle,
    val tolerance: Float,
    val judgeDirection: Boolean,
    val judgeOrder: Boolean,
    val magnet: Boolean,
) {
    companion object {
        /** Stars needed in a level to open the next one. */
        const val STARS_TO_UNLOCK = 6
        val ALL = listOf(
            TraceLevel(1, TraceCategory.LINES, GuideStyle.THICK_DASHES, 0.09f, judgeDirection = false, judgeOrder = false, magnet = true),
            TraceLevel(2, TraceCategory.SHAPES, GuideStyle.DASHES, 0.075f, judgeDirection = false, judgeOrder = false, magnet = false),
            TraceLevel(3, TraceCategory.NUMBERS, GuideStyle.DASHES, 0.065f, judgeDirection = true, judgeOrder = false, magnet = false),
            TraceLevel(4, TraceCategory.LETTERS, GuideStyle.SPARSE_DASHES, 0.06f, judgeDirection = true, judgeOrder = true, magnet = false),
            TraceLevel(5, TraceCategory.PICTURES, GuideStyle.DASHES, 0.06f, judgeDirection = true, judgeOrder = true, magnet = false),
        )
        val MAX = ALL.size
        fun of(n: Int) = ALL[(n - 1).coerceIn(0, ALL.lastIndex)]
        fun forCategory(c: TraceCategory) = ALL.first { it.category == c }

        /** Level 1 is always open; a later level opens with [STARS_TO_UNLOCK] stars in the level before it. */
        fun isUnlocked(number: Int, starsInLevel: (Int) -> Int): Boolean =
            number <= 1 || starsInLevel(number - 1) >= STARS_TO_UNLOCK
    }
}

// ================================================================ scoring

/** Scores 0..100. [direction] and [order] are null when the level does not judge them. */
data class TraceScore(val coverage: Int, val accuracy: Int, val direction: Int?, val order: Int?, val total: Int) {
    val stars: Int get() = when { total >= 85 -> 3; total >= 65 -> 2; else -> 1 }

    /** The weakest judged part, for the parent's tip. */
    val weakest: TraceAspect
        get() = listOfNotNull(
            TraceAspect.COVERAGE to coverage, TraceAspect.ACCURACY to accuracy,
            direction?.let { TraceAspect.DIRECTION to it }, order?.let { TraceAspect.ORDER to it },
        ).minBy { it.second }.first
}

enum class TraceAspect { COVERAGE, ACCURACY, DIRECTION, ORDER }

/** Index of the sample of [stroke] nearest to [p], and its distance. */
private fun nearest(stroke: List<P>, p: P): Pair<Int, Float> {
    var best = 0; var bestD = Float.MAX_VALUE
    stroke.forEachIndexed { i, q -> val d = dist(p, q); if (d < bestD) { bestD = d; best = i } }
    return best to bestD
}

/** Per guide sample: whether any ink point lies within [tolerance]. */
fun coveredSamples(figure: Figure, ink: List<List<P>>, tolerance: Float): List<BooleanArray> {
    val dense = ink.flatMap { resample(it, Figure.SPACING / 2) }
    return figure.samples.map { stroke -> BooleanArray(stroke.size) { i -> dense.any { dist(it, stroke[i]) <= tolerance } } }
}

/** Fraction 0..1 of the whole guide covered so far (drives the live progress and auto-finish). */
fun coverage(figure: Figure, ink: List<List<P>>, tolerance: Float): Float {
    val c = coveredSamples(figure, ink, tolerance)
    val total = c.sumOf { it.size }
    return if (total == 0) 0f else c.sumOf { a -> a.count { it } }.toFloat() / total
}

fun scoreTrace(figure: Figure, ink: List<List<P>>, level: TraceLevel): TraceScore {
    val tol = level.tolerance
    val strokes = ink.filter { it.isNotEmpty() }
    val cov = coverage(figure, strokes, tol)
    val dense = strokes.map { resample(it, Figure.SPACING / 2) }
    val allGuide = figure.samples.flatten()
    val inkPoints = dense.flatten()
    // Ink further than 1.5× the tolerance from the guide counts as off the line.
    val acc = if (inkPoints.isEmpty()) 0f else inkPoints.count { p -> allGuide.any { dist(it, p) <= tol * 1.5f } }.toFloat() / inkPoints.size

    // For each guide stroke, the ink stroke that covers it most (or -1).
    val owner = figure.samples.map { guide ->
        dense.indices.maxByOrNull { u -> guide.count { g -> dense[u].any { dist(it, g) <= tol } } }
            ?.takeIf { u -> guide.any { g -> dense[u].any { dist(it, g) <= tol } } } ?: -1
    }

    val direction = if (!level.judgeDirection) null else if (figure.closed) 100 else {
        val parts = figure.samples.mapIndexedNotNull { s, guide ->
            val u = owner[s].takeIf { it >= 0 } ?: return@mapIndexedNotNull null
            // Every 4th ink point (about 2 guide samples apart) to smooth finger jitter.
            val idx = dense[u].filterIndexed { i, _ -> i % 4 == 0 }.mapNotNull { p -> nearest(guide, p).takeIf { it.second <= tol }?.first }
            // Jumps over half the stroke are a loop closing on itself (an O or a 6), not a reversal.
            val steps = idx.zipWithNext().filter { (a, b) -> a != b && kotlin.math.abs(b - a) <= guide.size / 2 }
            if (steps.isEmpty()) null else steps.count { (a, b) -> b > a }.toFloat() / steps.size
        }
        val forward = if (parts.isEmpty()) 0f else parts.average().toFloat()
        // Lenient: 90% of the movement forward counts as fully right, 50% (random) as zero.
        (((forward - 0.5f) / 0.4f).coerceIn(0f, 1f) * 100).roundToInt()
    }

    val order = if (!level.judgeOrder) null else if (figure.samples.size < 2) 100 else {
        val pairs = figure.samples.indices.flatMap { i -> (i + 1 until figure.samples.size).map { j -> i to j } }
        val good = pairs.count { (i, j) -> owner[i] >= 0 && owner[j] >= 0 && owner[i] <= owner[j] }
        (good * 100f / pairs.size).roundToInt()
    }

    val c = (cov * 100).roundToInt(); val a = (acc * 100).roundToInt()
    val total = when {
        direction == null -> 0.6f * c + 0.4f * a
        order == null -> 0.5f * c + 0.3f * a + 0.2f * direction
        else -> 0.45f * c + 0.25f * a + 0.15f * direction + 0.15f * order
    }
    return TraceScore(c, a, direction, order, total.roundToInt().coerceIn(0, 100))
}

/** Where [p] is drawn at magnet levels: halfway towards the guide when it is near. */
fun magnetize(figure: Figure, p: P, level: TraceLevel): P {
    if (!level.magnet) return p
    var best: P? = null; var bestD = Float.MAX_VALUE
    figure.samples.forEach { s -> s.forEach { q -> val d = dist(p, q); if (d < bestD) { bestD = d; best = q } } }
    val q = best ?: return p
    return if (bestD <= level.tolerance * 2) P((p.x + q.x) / 2, (p.y + q.y) / 2) else p
}

// ================================================================ level advice

enum class LevelAdvice { STAY, SUGGEST_NEXT, SUGGEST_PREVIOUS }

/**
 * After each try (scores newest last): the last 2 both below 50 suggest practising the easier previous level
 * (never at level 1); an average of the last 3 at or above 85 suggests the next level.
 */
fun levelAdvice(level: Int, recent: List<Int>): LevelAdvice = when {
    level > 1 && recent.size >= 2 && recent.takeLast(2).all { it < 50 } -> LevelAdvice.SUGGEST_PREVIOUS
    level < TraceLevel.MAX && recent.size >= 3 && recent.takeLast(3).average() >= 85 -> LevelAdvice.SUGGEST_NEXT
    else -> LevelAdvice.STAY
}

// ================================================================ building figures

class StrokeBuilder {
    internal val points = mutableListOf<P>()
    fun m(x: Float, y: Float) { points += P(x, y) }
    fun l(x: Float, y: Float) { points += P(x, y) }

    /** Elliptic arc around ([cx],[cy]); angles in degrees, 0 = right, 90 = down (screen coordinates). */
    fun arc(cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Float, sweepDeg: Float) {
        val steps = max(2, (kotlin.math.abs(sweepDeg) / 5f).roundToInt())
        for (k in 0..steps) {
            val a = Math.toRadians((startDeg + sweepDeg * k / steps).toDouble())
            points += P((cx + rx * cos(a)).toFloat(), (cy + ry * sin(a)).toFloat())
        }
    }
}

fun stroke(block: StrokeBuilder.() -> Unit): List<P> = StrokeBuilder().apply(block).points.toList()
