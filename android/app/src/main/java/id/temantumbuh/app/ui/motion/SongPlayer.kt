package id.temantumbuh.app.ui.motion

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import kotlin.concurrent.thread
import kotlin.math.min

/**
 * The dance clock (TT-036). With music it plays the synthesised PCM through a streaming [AudioTrack] and the
 * clock is the playback position, so moves stay on the beat the child hears. Without music (or if audio
 * fails) the clock is elapsed real time.
 */
internal class DanceClock(private val samples: ShortArray?, private val sampleRate: Int, private val volume: Float = 0.6f) {
    private var track: AudioTrack? = null
    private var startedAt = 0L
    @Volatile private var stopped = false
    private var writer: Thread? = null

    fun start() {
        startedAt = SystemClock.elapsedRealtime()
        val pcm = samples ?: return
        try {
            val minBuffer = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(minBuffer, sampleRate / 5 * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            t.setVolume(volume)
            t.play()
            track = t
            writer = thread(name = "dance-music", isDaemon = true) {
                var offset = 0
                while (!stopped && offset < pcm.size) {
                    val n = t.write(pcm, offset, min(2048, pcm.size - offset))
                    if (n <= 0) break
                    offset += n
                }
            }
        } catch (e: Exception) {
            Log.w("DanceClock", "Music unavailable, using the plain clock", e)
            track = null
        }
    }

    /** Milliseconds since the song started. */
    fun nowMs(): Long {
        val t = track
        if (t != null && !stopped) {
            try {
                return t.playbackHeadPosition.toLong() * 1000 / sampleRate
            } catch (_: IllegalStateException) { /* fall through */ }
        }
        return SystemClock.elapsedRealtime() - startedAt
    }

    fun stop() {
        if (stopped) return
        stopped = true
        track?.let { t ->
            try { t.pause(); t.flush(); t.stop() } catch (_: IllegalStateException) { }
            writer?.join(300)
            t.release()
        }
        track = null
    }
}
