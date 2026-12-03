package id.temantumbuh.app.ui.learning

import id.temantumbuh.app.data.demo.DateSort
import id.temantumbuh.app.data.demo.DemoMerge
import id.temantumbuh.app.data.demo.LearningHistoryEntry
import id.temantumbuh.app.domain.model.LearningSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** TT-030: client-side filter and sort of the learning history (the endpoint has no filter parameters). */
class LearningHistoryLogicTest {
    private val zone = ZoneId.of("Asia/Jakarta")

    private fun e(id: String, at: String, code: String = "NUMBER", child: String? = null) =
        LearningHistoryEntry(id = id, categoryCodes = listOf(code), at = at, childProfileId = child, isSimulated = false)

    // Jakarta dates: s1 = 28 Nov, s2 = 29 Nov, s3 = 30 Nov (23:30Z on 29 Nov is 30 Nov 06:30 WIB), s4 = 1 Dec.
    private val entries = listOf(
        e("s1", "2026-11-28T02:00:00Z", "NUMBER", "nara"),
        e("s3", "2026-11-29T23:30:00Z", "LETTER", "bima"),
        e("s2", "2026-11-29T03:00:00Z", "LETTER", null),
        e("s4", "2026-12-01T01:00:00Z", "OBJECT", "nara"),
        e("bad", "not-a-date", "NUMBER", "nara"),
    )

    @Test
    fun `default is every entry newest first with undated last`() {
        assertEquals(listOf("s4", "s3", "s2", "s1", "bad"), LearningHistoryLogic.filter(entries, HistoryFilters(), zone).map { it.id })
    }

    @Test
    fun `oldest first sort`() {
        val rows = LearningHistoryLogic.filter(entries, HistoryFilters(sort = DateSort.OLDEST_FIRST), zone)
        assertEquals(listOf("s1", "s2", "s3", "s4", "bad"), rows.map { it.id })
    }

    @Test
    fun `category filter`() {
        assertEquals(listOf("s3", "s2"), LearningHistoryLogic.filter(entries, HistoryFilters(category = "LETTER"), zone).map { it.id })
    }

    @Test
    fun `child filter matches only that child`() {
        val rows = LearningHistoryLogic.filter(entries, HistoryFilters(childId = "nara"), zone)
        assertEquals(listOf("s4", "s1", "bad"), rows.map { it.id })
        assertFalse("a session without child is not shown for a child", rows.any { it.id == "s2" })
    }

    @Test
    fun `date range is inclusive in Jakarta time and excludes undated entries`() {
        val f = HistoryFilters().withRange(LocalDate.of(2026, 11, 29), LocalDate.of(2026, 11, 30))
        assertEquals(listOf("s3", "s2"), LearningHistoryLogic.filter(entries, f, zone).map { it.id })
        val single = HistoryFilters().withRange(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 30))
        assertEquals(listOf("s3"), LearningHistoryLogic.filter(entries, single, zone).map { it.id })
    }

    @Test
    fun `swapped range bounds are normalised and clearing keeps the sort`() {
        val f = HistoryFilters(sort = DateSort.OLDEST_FIRST, category = "NUMBER").withRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 11, 28))
        assertEquals(LocalDate.of(2026, 11, 28), f.from)
        assertEquals(LocalDate.of(2026, 12, 1), f.to)
        assertTrue(f.active && f.hasRange)
        val noRange = f.clearRange()
        assertNull(noRange.from); assertNull(noRange.to)
        assertTrue(noRange.active) // category still set
        val cleared = f.cleared()
        assertFalse(cleared.active)
        assertEquals(DateSort.OLDEST_FIRST, cleared.sort)
    }

    @Test
    fun `combined filters`() {
        val f = HistoryFilters(category = "NUMBER", childId = "nara").withRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))
        assertEquals(listOf("s1"), LearningHistoryLogic.filter(entries, f, zone).map { it.id })
    }

    @Test
    fun `recent takes the newest five regardless of the chosen sort`() {
        val many = (1..8).map { e("r$it", "2026-11-%02dT02:00:00Z".format(it)) }
        val recent = LearningHistoryLogic.recent(many, HistoryFilters(sort = DateSort.OLDEST_FIRST), zone = zone)
        assertEquals(listOf("r8", "r7", "r6", "r5", "r4"), recent.map { it.id })
        assertEquals(LearningHistoryLogic.RECENT_COUNT, recent.size)
        assertEquals(listOf("s4"), LearningHistoryLogic.recent(entries, HistoryFilters(category = "OBJECT"), zone = zone).map { it.id })
    }

    @Test
    fun `server sessions keep their child id in the history`() {
        val merged = DemoMerge.learning(
            listOf(LearningSession(id = "s", startedAt = "2026-12-01T01:00:00Z", childId = "c1")),
            emptyList(),
        )
        assertEquals("c1", merged.single().childProfileId)
    }
}
