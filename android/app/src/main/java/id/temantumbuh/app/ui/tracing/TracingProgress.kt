package id.temantumbuh.app.ui.tracing

import android.content.Context
import id.temantumbuh.app.domain.tracing.Figures
import id.temantumbuh.app.domain.tracing.TraceLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Tracing progress kept on this device only (TT-037, TT-039): the best stars per figure, the last scores per
 * level. Nothing is sent to the backend.
 */
class TracingProgress private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tracing_progress", Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0)
    /** Bumped on every change, so screens can re-read. */
    val version: StateFlow<Int> = _version

    fun bestStars(figureId: String): Int = prefs.getInt("stars_$figureId", 0)

    fun starsInLevel(level: Int): Int = Figures.of(TraceLevel.of(level).category).sumOf { bestStars(it.id) }

    /** Every drawing of the level has been done at least once. */
    fun levelDone(level: Int): Boolean = Figures.of(TraceLevel.of(level).category).all { bestStars(it.id) > 0 }

    fun isUnlocked(level: Int): Boolean = TraceLevel.isUnlocked(level, ::levelDone)

    init {
        // The old "open all levels" parent switch was removed (levels open strictly in order).
        if (prefs.contains("unlock_all")) prefs.edit().remove("unlock_all").apply()
    }

    private fun recent(level: Int): List<Int> =
        prefs.getString("recent_$level", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }

    /** Records a finished try and returns the updated recent scores of the level (newest last, at most 5). */
    fun record(level: Int, figureId: String, total: Int, stars: Int): List<Int> {
        val recent = (recent(level) + total).takeLast(5)
        val edit = prefs.edit().putString("recent_$level", recent.joinToString(","))
        if (stars > bestStars(figureId)) edit.putInt("stars_$figureId", stars)
        edit.apply()
        _version.value++
        return recent
    }

    companion object {
        @Volatile private var instance: TracingProgress? = null
        fun get(context: Context): TracingProgress =
            instance ?: synchronized(this) { instance ?: TracingProgress(context).also { instance = it } }
    }
}
