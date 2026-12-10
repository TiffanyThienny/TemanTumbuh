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
    private var lastPosition = 0L
    private var lastProgressAt = 0L
    private var fallbackStart: Long? = null
    @Volatile private var stopped = false
    @Volatile private var writeFailed = false
    private var writer: Thread? = null

    fun start() {
        startedAt = SystemClock.elapsedRealtime()
        lastProgressAt = startedAt
        val pcm = samples ?: return
        try {
            val minBuffer = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(minBuffer, sampleRate / 5 * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track = t
            t.setVolume(volume)
            t.play()
            writer = thread(name = "dance-music", isDaemon = true) {
                var offset = 0
                while (!stopped && offset < pcm.size) {
                    val n = try { t.write(pcm, offset, min(2048, pcm.size - offset)) }
                    catch (_: IllegalStateException) { AudioTrack.ERROR_INVALID_OPERATION }
                    if (n <= 0) {
                        writeFailed = true
                        break
                    }
                    offset += n
                }
            }
        } catch (e: Exception) {
            Log.w("DanceClock", "Music unavailable, using the plain clock", e)
            track?.release()
            track = null
        }
    }

    /** Milliseconds since the song started. */
    fun nowMs(): Long {
        val t = track
        val now = SystemClock.elapsedRealtime()
        fallbackStart?.let { return now - it }
        if (t != null && !stopped) {
            try {
                val position = t.playbackHeadPosition.toLong() * 1000 / sampleRate
                if (position > lastPosition) {
                    lastPosition = position
                    lastProgressAt = now
                }
                if (!writeFailed && now - lastProgressAt < 1_200) return lastPosition
            } catch (_: IllegalStateException) { /* fall through */ }
            fallbackStart = now - lastPosition
            runCatching { t.pause() }
            return now - checkNotNull(fallbackStart)
        }
        return now - startedAt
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
