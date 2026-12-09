package id.temantumbuh.app.domain.detection

import kotlin.math.sqrt

// "Benda Kesayanganku" (TT-035, ADR 0021): few-shot recognition of objects the parent taught. A photo is an
// L2-normalised embedding from the on-device image embedder; an object is the normalised mean of its photo
// embeddings (its prototype). Pure logic, unit-tested on the JVM.

object MyObjectRules {
    /** Raised from 20 at the human's request (2026-12-09); photos stay on the device. */
    const val MAX_OBJECTS = 100
    const val MAX_PHOTOS = 10
    /** Photos an object needs before it is used for recognition. */
    const val MIN_PHOTOS = 3
    const val NAME_MAX = 30

    /** Cosine similarity the best object needs (MobileNetV3 Small embeddings, centre crop). */
    const val MATCH_THRESHOLD = 0.60f
    /** How much the best object must beat the second best by. */
    const val MATCH_MARGIN = 0.05f

    /** Null when [name] is valid; [others] are the names of the other objects (case-insensitive unique). */
    fun nameError(name: String, others: Collection<String>): NameError? {
        val n = name.trim()
        return when {
            n.isEmpty() -> NameError.EMPTY
            n.length > NAME_MAX -> NameError.TOO_LONG
            others.any { it.trim().equals(n, ignoreCase = true) } -> NameError.DUPLICATE
            else -> null
        }
    }

    enum class NameError { EMPTY, TOO_LONG, DUPLICATE }
}

/** Unit-length copy of [v]; a zero vector stays zero. */
fun l2Normalize(v: FloatArray): FloatArray {
    var sum = 0.0
    for (x in v) sum += x * x
    val norm = sqrt(sum).toFloat()
    return if (norm == 0f) v.copyOf() else FloatArray(v.size) { v[it] / norm }
}

/** Cosine similarity; 0 when the sizes differ or a vector is zero. */
fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
    if (a.size != b.size || a.isEmpty()) return 0f
    var dot = 0.0
    var na = 0.0
    var nb = 0.0
    for (i in a.indices) {
        dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]
    }
    if (na == 0.0 || nb == 0.0) return 0f
    return (dot / (sqrt(na) * sqrt(nb))).toFloat()
}

/** Normalised mean of the (normalised) embeddings; null without embeddings or with mixed sizes. */
fun prototypeOf(embeddings: List<FloatArray>): FloatArray? {
    if (embeddings.isEmpty()) return null
    val size = embeddings.first().size
    if (size == 0 || embeddings.any { it.size != size }) return null
    val sum = FloatArray(size)
    embeddings.forEach { e -> val n = l2Normalize(e); for (i in 0 until size) sum[i] += n[i] }
    return l2Normalize(sum)
}

/** One taught object ready for matching. */
class ObjectPrototype(val id: String, val name: String, val vector: FloatArray)

/** Best match of one camera frame; [id] null means "not one of the taught objects". */
data class ObjectMatch(val id: String?, val name: String?, val score: Float)

/**
 * Compares [query] with every prototype. The best object is reported only when its similarity reaches
 * [threshold] and beats the second best by [margin]; otherwise the result is "unknown" (id null).
 */
fun matchObject(
    query: FloatArray,
    prototypes: List<ObjectPrototype>,
    threshold: Float = MyObjectRules.MATCH_THRESHOLD,
    margin: Float = MyObjectRules.MATCH_MARGIN,
): ObjectMatch {
    if (prototypes.isEmpty()) return ObjectMatch(null, null, 0f)
    val scored = prototypes.map { it to cosineSimilarity(query, it.vector) }.sortedByDescending { it.second }
    val (best, score) = scored.first()
    val second = scored.getOrNull(1)?.second ?: Float.NEGATIVE_INFINITY
    return if (score >= threshold && score - second >= margin) ObjectMatch(best.id, best.name, score)
    else ObjectMatch(null, null, score)
}

/**
 * Speaks an object only after the same result stayed for [stableForMs] (400 ms, as "Tebak Benda").
 * Unknown frames are never spoken. After [resetAfterUnknownMs] of unknown, the last spoken object may be
 * spoken again when it comes back.
 */
class StableMatchAnnouncement(
    private val stableForMs: Long = 400,
    private val resetAfterUnknownMs: Long = 1_500,
    private val maxFrameGapMs: Long = 1_500,
) {
    private var candidate: String? = null
    private var candidateSinceMs = 0L
    private var previousFrameMs: Long? = null
    private var lastSpoken: String? = null

    /** Object id to speak now, or null. */
    var pending: String? = null
        private set

    fun observe(id: String?, timeMs: Long) {
        val prev = previousFrameMs
        if (prev == null || timeMs < prev || timeMs - prev > maxFrameGapMs || id != candidate) {
            candidate = id
            candidateSinceMs = timeMs
        }
        previousFrameMs = timeMs
        val stableFor = timeMs - candidateSinceMs
        if (candidate == null && stableFor >= resetAfterUnknownMs) lastSpoken = null
        pending = candidate?.takeIf { it != lastSpoken && stableFor >= stableForMs }
    }

    fun spoken(id: String) {
        lastSpoken = id
        pending = null
    }
}

/** Child-friendly line for a recognised object ("Wah, ini Boneka Kelinci!" / "Look, it's Teddy!"). */
fun myObjectAnnouncement(name: String, language: String): String =
    if (language == "en") "Look, it's ${name.trim()}!" else "Wah, ini ${name.trim()}!"
