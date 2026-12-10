package id.temantumbuh.app.domain.pose

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renders a [Song] to 16-bit mono PCM (TT-036): a soft marimba-like melody, a round bass on every beat and a
 * percussion and optional vocals. Given the same notes and vocal stem, the mix is deterministic.
 */
object SongSynth {
    const val SAMPLE_RATE = 22_050
    private const val TAIL_MS = 1_200L

    fun frequency(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    fun sampleCount(song: Song, sampleRate: Int = SAMPLE_RATE): Int =
        ((song.durationMs + TAIL_MS) * sampleRate / 1000).toInt()

    internal fun decodeVocalPcm(bytes: ByteArray): ShortArray {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(buffer.remaining()).also { buffer.get(it) }
    }

    fun render(song: Song, sampleRate: Int = SAMPLE_RATE, vocals: ShortArray? = null): ShortArray {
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
            if (b % 2 == 0) addKick(out, start, sampleRate, if (b % 4 == 0) .34f else .27f)
            else addTick(out, start, .20f, sampleRate, seed = b)
            addTick(out, start + eighth.roundToInt(), .06f, sampleRate, seed = b + song.totalBeats)
        }
        // Fade out over the tail, then normalise to 80% of full scale.
        val fadeFrom = (song.durationMs * sampleRate / 1000).toInt()
        for (i in fadeFrom until out.size) out[i] *= 1f - (i - fadeFrom).toFloat() / (out.size - fadeFrom)
        if (vocals != null) {
            require(sampleRate == SAMPLE_RATE) { "Vocal stems use the default sample rate" }
            for (i in out.indices) {
                out[i] = out[i] * .60f + (vocals.getOrNull(i) ?: 0).toFloat() / Short.MAX_VALUE * .76f
            }
        }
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

    private fun addKick(out: FloatArray, start: Int, sampleRate: Int, amp: Float) {
        val end = min(out.size, start + (sampleRate * .18).toInt())
        for (i in start until end) {
            val t = (i - start).toDouble() / sampleRate
            val phase = 2 * PI * (48 * t + 1.5 * (1 - exp(-65 * t)))
            out[i] += (amp * sin(phase) * exp(-24 * t)).toFloat()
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
