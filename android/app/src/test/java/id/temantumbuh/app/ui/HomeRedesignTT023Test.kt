package id.temantumbuh.app.ui

import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.inId
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.ui.home.HOME_CATEGORIES
import id.temantumbuh.app.ui.home.continueLearningTitle
import id.temantumbuh.app.ui.home.heroSession
import id.temantumbuh.app.ui.home.homeCategoryColumns
import id.temantumbuh.app.ui.home.homeCategoryLabel
import id.temantumbuh.app.ui.home.homeDateLine
import id.temantumbuh.app.ui.home.homeSubscriptionText
import id.temantumbuh.app.ui.home.previousSessions
import id.temantumbuh.app.ui.home.relativeSessionTime
import id.temantumbuh.app.ui.home.sessionMeta
import id.temantumbuh.app.ui.home.sessionProgress
import id.temantumbuh.app.ui.home.sessionTitle
import id.temantumbuh.app.ui.home.shortDuration
import id.temantumbuh.app.ui.home.timeGreeting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

/** TT-023: pure presentation helpers of the redesigned Beranda. */
class HomeRedesignTT023Test {
    private val now: ZonedDateTime = ZonedDateTime.of(2026, 11, 25, 16, 30, 0, 0, JAKARTA)

    private fun session(id: String, vararg codes: String, attempted: Int = 0, completed: Int = 0, startedAt: String = "2026-11-25T05:00:00Z", duration: Long? = null) =
        LearningSession(id = id, categoryCodes = codes.toList(), activitiesAttempted = attempted, activitiesCompleted = completed, startedAt = startedAt, durationSeconds = duration)

    @Test fun `four categories route to the existing learning codes`() {
        assertEquals(listOf("NUMBER", "LETTER", "VOCABULARY", "OBJECT"), HOME_CATEGORIES.map { it.code })
        assertEquals(listOf("Angka", "Huruf", "Kosakata", "Benda"), HOME_CATEGORIES.map { id.temantumbuh.app.ui.common.UiText.res(it.label).inId })
        // No emoji or pictographs in the Home category copy (the illustrations are drawn).
        HOME_CATEGORIES.forEach { c ->
            val text = id.temantumbuh.app.ui.common.UiText.res(c.label).inId + id.temantumbuh.app.ui.common.UiText.res(c.hint).inId
            text.forEach { ch -> assertTrue("'$ch' in $text", ch.code < 0x2000) }
        }
    }

    @Test fun `greeting follows the time of day`() {
        assertEquals("Selamat pagi", timeGreeting(6).inId)
        assertEquals("Selamat siang", timeGreeting(12).inId)
        assertEquals("Selamat sore", timeGreeting(16).inId)
        assertEquals("Selamat malam", timeGreeting(20).inId)
        assertEquals("Selamat malam", timeGreeting(2).inId)
    }

    @Test fun `header date is the Indonesian long date`() {
        assertEquals("Rabu, 25 November", homeDateLine(LocalDate.of(2026, 11, 25)))
    }

    @Test fun `relative time uses today, yesterday or the short date in Jakarta time`() {
        assertEquals("Hari ini, 12.00", relativeSessionTime("2026-11-25T05:00:00Z", now)?.inId)
        assertEquals("Kemarin, 19.20", relativeSessionTime("2026-11-24T12:20:00Z", now)?.inId)
        assertEquals("Sen, 23 Nov, 08.05", relativeSessionTime("2026-11-23T01:05:00Z", now)?.inId)
        // 23:30 UTC on the 24th is already the 25th in Jakarta.
        assertEquals("Hari ini, 06.30", relativeSessionTime("2026-11-24T23:30:00Z", now)?.inId)
        assertNull(relativeSessionTime("not-a-date", now)?.inId)
        assertNull(relativeSessionTime(null, now)?.inId)
    }

    @Test fun `short duration is honest about missing and tiny values`() {
        assertNull(shortDuration(null)?.inId)
        assertEquals("<1 mnt", shortDuration(40)?.inId)
        assertEquals("8 mnt", shortDuration(8 * 60 + 5)?.inId)
        assertEquals("1 jam", shortDuration(3600)?.inId)
        assertEquals("1 jam 5 mnt", shortDuration(3900)?.inId)
    }

    @Test fun `progress only exists when something was attempted and never exceeds it`() {
        assertNull(sessionProgress(session("a", "NUMBER")))
        val p = sessionProgress(session("a", "NUMBER", attempted = 6, completed = 5))!!
        assertEquals("5 dari 6 aktivitas tuntas", p.text.inId)
        assertEquals(5f / 6f, p.fraction, 0.0001f)
        assertEquals(1f, sessionProgress(session("b", "NUMBER", attempted = 2, completed = 9))!!.fraction, 0f)
    }

    @Test fun `hero is the newest learning-category session and is not repeated below`() {
        val gesture = session("g", "GESTURE")
        val letter = session("l", "LETTER")
        val number = session("n", "NUMBER")
        val all = listOf(gesture, letter, number)
        assertEquals("l", heroSession(all)?.id)
        assertEquals(listOf("g", "n"), previousSessions(all, heroSession(all)).map { it.id })
        assertNull(heroSession(listOf(gesture, session("e"))))
        assertEquals(listOf("g"), previousSessions(listOf(gesture), null).map { it.id })
        assertEquals(3, previousSessions((1..8).map { session("s$it", "NUMBER") }, null).size)
    }

    @Test fun `session rows show only known facts`() {
        val s = session("a", "NUMBER", "LETTER", completed = 4, startedAt = "2026-11-25T05:00:00Z", duration = 480)
        assertEquals("Angka, Huruf", sessionTitle(s).inId)
        assertEquals("Hari ini, 12.00 · 4 aktivitas selesai · 8 mnt", sessionMeta(s, now).inId)
        assertEquals("0 aktivitas selesai", sessionMeta(session("b", startedAt = "x"), now).inId)
        assertEquals("Sesi belajar", sessionTitle(session("c")).inId)
        assertEquals("Gerakan Jari (simulasi)", homeCategoryLabel("GESTURE").inId)
    }

    @Test fun `category grid uses 4, 2 or 1 columns, never 3`() {
        assertEquals(2, homeCategoryColumns(328f, 12f, 1f))   // 360dp phone
        assertEquals(2, homeCategoryColumns(288f, 12f, 1f))   // 320dp phone
        assertEquals(1, homeCategoryColumns(288f, 12f, 2f))   // 320dp phone at font scale 2
        assertEquals(2, homeCategoryColumns(440f, 12f, 1f))   // would fit 3: stays 2
        assertEquals(4, homeCategoryColumns(688f, 12f, 1f))   // tablet / landscape
    }

    @Test fun `hero and subscription copy stay honest`() {
        assertEquals("Lanjutkan belajar", continueLearningTitle(true, false).inId)
        assertFalse(continueLearningTitle(false, true).inId.contains("pertama"))
        assertTrue(homeSubscriptionText(false).inId.startsWith("Belum berlangganan"))
        assertFalse(homeSubscriptionText(true).inId.contains("Belum berlangganan"))
    }
}
