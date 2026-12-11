package id.temantumbuh.app.ui.tracing

import android.content.Context
import id.temantumbuh.app.data.myobjects.LocalChildKey
import id.temantumbuh.app.domain.tracing.Figures
import id.temantumbuh.app.domain.tracing.TraceLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Tracing progress kept on this device only (TT-037, TT-039): the best stars per figure, the last scores per
 * level. One file per child learning profile (human request 2026-12-10: a new account or another child starts
 * from zero). Nothing is sent to the backend.
 */
class TracingProgress private constructor(context: Context, childKey: String) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFIX + childKey, Context.MODE_PRIVATE)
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
        private const val PREFIX = "tracing_progress_"
        private const val LEGACY = "tracing_progress"
        private val instances = HashMap<String, TracingProgress>()
        @Volatile private var legacyChecked = false

        fun forChild(context: Context, childId: String): TracingProgress = synchronized(this) {
            // Before 2026-12-10 one file was shared by every account on the phone; its owner is unknown.
            if (!legacyChecked) { context.applicationContext.deleteSharedPreferences(LEGACY); legacyChecked = true }
            val key = LocalChildKey.of(childId)
            instances.getOrPut(key) { TracingProgress(context, key) }
        }

        /** Deletes the progress of a child whose profile was deleted. */
        fun deleteChild(context: Context, childId: String) = synchronized(this) {
            val key = LocalChildKey.of(childId)
            instances.remove(key)
            context.applicationContext.deleteSharedPreferences(PREFIX + key)
        }
    }
}
