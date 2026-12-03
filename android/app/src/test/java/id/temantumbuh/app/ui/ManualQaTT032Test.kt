package id.temantumbuh.app.ui

import id.temantumbuh.app.TestStrings
import id.temantumbuh.app.domain.model.Slot
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.consultation.PickDayState
import id.temantumbuh.app.ui.consultation.SlotChunk
import id.temantumbuh.app.ui.consultation.SlotDay
import id.temantumbuh.app.ui.consultation.SlotOption
import id.temantumbuh.app.ui.consultation.bookingDays
import id.temantumbuh.app.ui.consultation.bookingLimit
import id.temantumbuh.app.ui.consultation.bookingMonths
import id.temantumbuh.app.ui.consultation.bookingTooFarText
import id.temantumbuh.app.ui.consultation.isBookingTooFar
import id.temantumbuh.app.ui.consultation.mergeSlots
import id.temantumbuh.app.ui.consultation.pickDayA11y
import id.temantumbuh.app.ui.consultation.pickDayState
import id.temantumbuh.app.ui.consultation.slotChunks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** TT-032: manual QA fixes (summary navigation, audio controls, booking calendar). Pure logic only. */
class ManualQaTT032Test {

    // ------------------------------------------------------------ summary navigation

    @Test
    fun `Belajar lagi replaces the summary with a new learning screen of that category`() {
        for (summary in listOf(Routes.SUMMARY, Routes.LOCAL_SUMMARY)) {
            val plan = summaryExitPlan(SummaryExit.LEARN_AGAIN, summary, "OBJECT")
            assertEquals("learning/OBJECT", plan.route)
            assertEquals(summary, plan.popUpTo)
            assertTrue(plan.inclusive)
            // Always a new entry: a learning screen still below the summary is not reused.
            assertFalse(plan.singleTop)
            assertFalse(plan.saveState)
            assertFalse(plan.restoreState)
        }
    }

    @Test
    fun `Kembali ke Beranda pops to Home without saving or restoring the summary`() {
        val plan = summaryExitPlan(SummaryExit.HOME, Routes.SUMMARY)
        assertEquals(Routes.HOME, plan.route)
        assertEquals(Routes.HOME, plan.popUpTo)
        assertFalse(plan.inclusive)
        assertTrue(plan.singleTop)
        assertFalse(plan.saveState)
        assertFalse(plan.restoreState)
    }

    @Test
    fun `no summary exit ever saves or restores tab state`() {
        SummaryExit.entries.forEach { exit ->
            val plan = summaryExitPlan(exit, Routes.LOCAL_SUMMARY, "NUMBER")
            assertFalse("$exit saves", plan.saveState)
            assertFalse("$exit restores", plan.restoreState)
        }
        assertEquals(Routes.LEARN, summaryExitPlan(SummaryExit.LEARN_HUB, Routes.SUMMARY).route)
        assertEquals(Routes.HOME, summaryExitPlan(SummaryExit.LEARN_HUB, Routes.SUMMARY).popUpTo)
        assertEquals(Routes.HISTORY, summaryExitPlan(SummaryExit.HISTORY, Routes.SUMMARY).route)
    }

    @Test
    fun `tab presses keep tab stacks but never restore one onto Home`() {
        val home = tabNavPlan(Routes.HOME)
        assertTrue(home.saveState)
        assertFalse(home.restoreState)
        val learn = tabNavPlan(Routes.LEARN)
        assertTrue(learn.saveState)
        assertTrue(learn.restoreState)
        assertEquals(Routes.HOME, learn.popUpTo)
        assertTrue(learn.singleTop)
    }

    // Audio controls: the TT-032 mute and speed toggles were removed in TT-033 (see TtsDecisionTest).

    // ------------------------------------------------------------ booking calendar

    private val today = LocalDate.of(2026, 11, 29)

    @Test
    fun `booking range is today through today plus one month inclusive`() {
        val days = bookingDays(today)
        assertEquals(today, days.first())
        assertEquals(LocalDate.of(2026, 12, 29), days.last())
        assertEquals(31, days.size)
        assertEquals(listOf(YearMonth.of(2026, 11), YearMonth.of(2026, 12)), bookingMonths(days))
    }

    @Test
    fun `month-end limit is capped like plusMonths`() {
        assertEquals(LocalDate.of(2027, 2, 28), bookingLimit(LocalDate.of(2027, 1, 31)))
        assertEquals(LocalDate.of(2028, 2, 29), bookingLimit(LocalDate.of(2028, 1, 31))) // leap year
        assertEquals(LocalDate.of(2027, 4, 30), bookingLimit(LocalDate.of(2027, 3, 31)))
        assertEquals(LocalDate.of(2027, 1, 31), bookingLimit(LocalDate.of(2026, 12, 31)))
        val janEnd = bookingDays(LocalDate.of(2027, 1, 31))
        assertEquals(LocalDate.of(2027, 2, 28), janEnd.last())
        assertEquals(29, janEnd.size)
    }

    @Test
    fun `slots are loaded in chunks of at most 14 days that cover the range`() {
        val days = bookingDays(today)
        val chunks = slotChunks(days)
        assertEquals(
            listOf(SlotChunk(today, 14), SlotChunk(LocalDate.of(2026, 12, 13), 14), SlotChunk(LocalDate.of(2026, 12, 27), 3)),
            chunks,
        )
        assertEquals(days.size, chunks.sumOf { it.days })
        assertTrue(chunks.all { it.days in 1..14 })
        // Longest month range (31 Dec -> 31 Jan, 32 days) still needs 3 requests.
        assertEquals(3, slotChunks(bookingDays(LocalDate.of(2026, 12, 31))).size)
    }

    @Test
    fun `chunk results are merged without duplicates in start order`() {
        val a = Slot("2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z")
        val b = Slot("2026-12-14T02:00:00Z", "2026-12-14T02:30:00Z")
        assertEquals(listOf(a, b), mergeSlots(listOf(listOf(b, a), listOf(a), emptyList())))
    }

    @Test
    fun `day states and labels`() {
        val free = Slot("2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z")
        val d = LocalDate.of(2026, 12, 1)
        assertEquals(PickDayState.OUT_OF_RANGE, pickDayState(null))
        assertEquals(PickDayState.NONE, pickDayState(SlotDay(d, emptyList())))
        assertEquals(PickDayState.MINE_ONLY, pickDayState(SlotDay(d, listOf(SlotOption(free, mine = true)))))
        assertEquals(PickDayState.FREE, pickDayState(SlotDay(d, listOf(SlotOption(free, mine = false)))))
        assertEquals("Selasa, 1 Desember, di luar rentang pemesanan", TestStrings.resolve(pickDayA11y(d, null)))
        assertEquals("Selasa, 1 Desember, 1 jam tersedia", TestStrings.resolve(pickDayA11y(d, SlotDay(d, listOf(SlotOption(free, false))))))
    }

    @Test
    fun `BOOKING_TOO_FAR shows the max date from details`() {
        assertTrue(isBookingTooFar("BOOKING_TOO_FAR"))
        assertFalse(isBookingTooFar("SLOT_UNAVAILABLE"))
        assertEquals(
            "Jadwal hanya bisa dipesan paling lambat Selasa, 29 Desember 2026. Pilih tanggal lain.",
            TestStrings.resolve(bookingTooFarText("2026-12-29")),
        )
        assertEquals(
            "Jadwal ini terlalu jauh. Pesan paling lambat 1 bulan dari hari ini.",
            TestStrings.resolve(bookingTooFarText(null)),
        )
        assertEquals(TestStrings.resolve(bookingTooFarText("bukan-tanggal")), TestStrings.resolve(bookingTooFarText(null)))
    }
}
