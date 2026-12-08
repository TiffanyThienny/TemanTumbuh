package id.temantumbuh.app.domain.pose

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renders a [Song] to 16-bit mono PCM (TT-036): a soft marimba-like melody, a round bass on every beat and a
 * light tick on the beat. Everything is generated from the song data, so no music file or licence is involved.
 * Deterministic: the same song always renders the same samples.
 */
object SongSynth {
    const val SAMPLE_RATE = 22_050
    private const val TAIL_MS = 1_200L

    fun frequency(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    fun sampleCount(song: Song, sampleRate: Int = SAMPLE_RATE): Int =
        ((song.durationMs + TAIL_MS) * sampleRate / 1000).toInt()

    fun render(song: Song, sampleRate: Int = SAMPLE_RATE): ShortArray {
        val out = FloatArray(sampleCount(song, sampleRate))
        val beat = song.beatMs * sampleRate / 1000.0
        val eighth = beat / 2
        // Melody: one note per eighth, repeating the phrase.
        for (e in 0 until song.totalBeats * 2) {
            val note = song.melody[e % song.melody.size]
            if (note > 0) addTone(out, (e * eighth).roundToInt(), (eighth * 1.8).roundToInt(), frequency(note), 0.28f, 6.0, harmonic = 0.3f, sampleRate)
        }
        for (b in 0 until song.totalBeats) {
            val start = (b * beat).roundToInt()
            // Bass: the bar's root, an octave pattern on beats 1 and 3.
            val root = song.bassRoots[(b / 4) % song.bassRoots.size] + if (b % 2 == 1) 12 else 0
            addTone(out, start, (beat * 0.95).roundToInt(), frequency(root), 0.22f, 3.5, harmonic = 0.15f, sampleRate)
            addTick(out, start, if (b % 4 == 0) 0.10f else 0.06f, sampleRate, seed = b)
        }
        // Fade out over the tail, then normalise to 80% of full scale.
        val fadeFrom = (song.durationMs * sampleRate / 1000).toInt()
        for (i in fadeFrom until out.size) out[i] *= 1f - (i - fadeFrom).toFloat() / (out.size - fadeFrom)
        val peak = out.maxOfOrNull { abs(it) }?.takeIf { it > 1e-6f } ?: 1f
        val gain = 0.8f / peak
        return ShortArray(out.size) { (out[it] * gain * Short.MAX_VALUE).roundToInt().coerceIn(-32767, 32767).toShort() }
    }

    private fun addTone(out: FloatArray, start: Int, length: Int, freq: Double, amp: Float, decay: Double, harmonic: Float, sampleRate: Int) {
        val attack = sampleRate * 0.006
        val end = min(out.size, start + length)
        for (i in start until end) {
            val n = i - start
            val t = n.toDouble() / sampleRate
            val env = min(1.0, n / attack) * exp(-t * decay)
            val w = 2 * PI * freq * t
            out[i] += (amp * env * (sin(w) + harmonic * sin(2 * w))).toFloat()
        }
    }

    /** A short soft noise tick (fixed pseudo-random sequence per beat). */
    private fun addTick(out: FloatArray, start: Int, amp: Float, sampleRate: Int, seed: Int) {
        var x = 0x2545F491 xor (seed * 0x9E3779B9.toInt())
        val length = (sampleRate * 0.035).toInt()
        val end = min(out.size, start + length)
        for (i in start until end) {
            x = x xor (x shl 13); x = x xor (x ushr 17); x = x xor (x shl 5)
            val noise = (x and 0xFFFF) / 32768f - 1f
            val env = exp(-(i - start).toDouble() / (sampleRate * 0.008)).toFloat()
            out[i] += amp * env * noise
        }
    }
}
