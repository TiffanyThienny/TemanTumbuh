package id.temantumbuh.app.ui.tracing

import android.content.Context
import id.temantumbuh.app.domain.tracing.Figures
import id.temantumbuh.app.domain.tracing.TraceLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Tracing progress kept on this device only (TT-037, TT-039): the best stars per figure, the last scores per
 * level, and whether the parent opened all levels. Nothing is sent to the backend.
 */
class TracingProgress private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tracing_progress", Context.MODE_PRIVATE)
    private val _version = MutableStateFlow(0)
    /** Bumped on every change, so screens can re-read. */
    val version: StateFlow<Int> = _version

    fun bestStars(figureId: String): Int = prefs.getInt("stars_$figureId", 0)

    fun starsInLevel(level: Int): Int = Figures.of(TraceLevel.of(level).category).sumOf { bestStars(it.id) }

    fun isUnlocked(level: Int): Boolean = allUnlocked() || TraceLevel.isUnlocked(level, ::starsInLevel)

    fun allUnlocked(): Boolean = prefs.getBoolean("unlock_all", false)

    fun setAllUnlocked(on: Boolean) {
        prefs.edit().putBoolean("unlock_all", on).apply()
        _version.value++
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
