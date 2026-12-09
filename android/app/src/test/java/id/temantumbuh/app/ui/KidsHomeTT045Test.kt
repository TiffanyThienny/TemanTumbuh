package id.temantumbuh.app.ui

import id.temantumbuh.app.data.demo.LearningHistoryEntry
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.ui.home.weekLearningDays
import id.temantumbuh.app.ui.home.weekdayIndex
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** TT-045: the Beranda week tracker shows only days with real learning history, Monday first, in Jakarta time. */
class KidsHomeTT045Test {
    private fun entry(id: String, at: String) = LearningHistoryEntry(id, listOf("NUMBER"), at = at, isSimulated = false)

    // Wednesday 9 December 2026.
    private val today = LocalDate.of(2026, 12, 9)

    @Test
    fun `days of the current week with history are marked, Monday first`() {
        val history = listOf(
            entry("a", "2026-12-07T02:00:00Z"), // Monday
            entry("b", "2026-12-09T03:00:00Z"), // Wednesday
            entry("c", "2026-12-09T05:00:00Z"), // Wednesday again: still one day
        )
        assertEquals(listOf(true, false, true, false, false, false, false), weekLearningDays(history, today, JAKARTA))
    }

    @Test
    fun `uses Jakarta dates and ignores other weeks and bad timestamps`() {
        val history = listOf(
            entry("late", "2026-12-07T18:30:00Z"), // 01:30 WIB on Tuesday 8 December
            entry("lastWeek", "2026-12-06T03:00:00Z"), // Sunday of the previous week
            entry("bad", "not-a-date"),
        )
        assertEquals(listOf(false, true, false, false, false, false, false), weekLearningDays(history, today, JAKARTA))
    }

    @Test
    fun `no history means no marked day`() {
        assertEquals(List(7) { false }, weekLearningDays(emptyList(), today, JAKARTA))
        assertEquals(2, weekdayIndex(today))
        assertEquals(6, weekdayIndex(LocalDate.of(2026, 12, 13)))
    }
}
