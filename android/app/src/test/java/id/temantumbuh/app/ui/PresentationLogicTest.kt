package id.temantumbuh.app.ui

import id.temantumbuh.app.domain.model.Notification
import id.temantumbuh.app.inId
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.SIMULATION_DISCLAIMER
import id.temantumbuh.app.ui.account.currentPasswordError
import id.temantumbuh.app.ui.account.repeatPasswordError
import id.temantumbuh.app.ui.auth.FormFeedback
import id.temantumbuh.app.ui.commerce.checkoutTypeLabel
import id.temantumbuh.app.ui.commerce.planPriceLabel
import id.temantumbuh.app.ui.common.adaptiveColumns
import id.temantumbuh.app.ui.components.placeholderIndex
import id.temantumbuh.app.ui.components.ratingDescription
import id.temantumbuh.app.ui.components.simulationDisclaimerText
import id.temantumbuh.app.ui.consultation.ratingSummary
import id.temantumbuh.app.ui.home.HOME_SECTIONS
import id.temantumbuh.app.ui.home.HomeState
import id.temantumbuh.app.ui.home.greetingName
import id.temantumbuh.app.ui.learning.categoryGlyph
import id.temantumbuh.app.ui.learning.languageToggleLabel
import id.temantumbuh.app.ui.learning.parentHint
import id.temantumbuh.app.ui.learning.progressFraction
import id.temantumbuh.app.ui.learning.progressText
import id.temantumbuh.app.ui.notifications.notificationA11y
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** TT-020 phase 2: pure presentation helpers behind the redesigned Parent screens. */
class PresentationLogicTest {

    @Test
    fun `adaptive columns from 320dp`() {
        // available width = screen width - 2 x 16dp padding; product card min 156dp, gap 12dp
        assertEquals(1, adaptiveColumns(320f - 32f, 156f, 12f))
        assertEquals(2, adaptiveColumns(360f - 32f, 156f, 12f))
        assertEquals(2, adaptiveColumns(411f - 32f, 156f, 12f))
        assertEquals(3, adaptiveColumns(600f - 32f, 156f, 12f))
        assertEquals(4, adaptiveColumns(1200f, 156f, 12f))
        // large font: fewer, wider columns
        assertEquals(1, adaptiveColumns(411f - 32f, 156f, 12f, fontScale = 1.5f))
        // learning tiles (min 128dp, learning padding 20dp): 2 columns already at 320dp
        assertEquals(2, adaptiveColumns(320f - 40f, 128f, 12f))
        assertEquals(1, adaptiveColumns(10f, 128f, 12f))
    }

    @Test
    fun `placeholder colour index is stable and in range`() {
        assertEquals(placeholderIndex("cat-1", 4), placeholderIndex("cat-1", 4))
        assertEquals(0, placeholderIndex(null, 4))
        (0..50).forEach { assertTrue(placeholderIndex("k$it", 4) in 0..3) }
    }

    @Test
    fun `ratings are spoken as text and never invented`() {
        assertEquals("Rating 4 dari 5", ratingDescription(4).inId)
        assertEquals("Rating 5 dari 5", ratingDescription(9).inId)
        assertEquals("Belum ada ulasan", ratingSummary(0.0, 0).inId)
        assertEquals("4,5 (12 ulasan)", ratingSummary(4.5, 12).inId)
    }

    @Test
    fun `simulation disclaimer is always present`() {
        assertEquals(SIMULATION_DISCLAIMER, simulationDisclaimerText("").inId)
        assertEquals(SIMULATION_DISCLAIMER, simulationDisclaimerText(null).inId)
        assertEquals("Teks server", simulationDisclaimerText("Teks server").inId)
    }

    @Test
    fun `unread notification is announced in words`() {
        val now = Instant.parse("2026-11-21T10:00:00Z")
        val n = Notification(id = "n1", title = "Pembayaran berhasil", createdAt = "2026-11-21T09:58:00Z")
        assertEquals("Belum dibaca. Pembayaran berhasil. 2 menit lalu", notificationA11y(n, now).inId)
        assertEquals("Pembayaran berhasil. 2 menit lalu", notificationA11y(n.copy(readAt = "2026-11-21T09:59:00Z"), now).inId)
    }

    @Test
    fun `learning copy addresses the parent`() {
        assertTrue(parentHint("NUMBER").inId.contains("si kecil"))
        assertTrue(parentHint("UNKNOWN").inId.isNotBlank())
        assertEquals("123", categoryGlyph("NUMBER"))
        assertEquals("3 dari 10", progressText(2, 10).inId)
        assertEquals("0 dari 0", progressText(0, 0).inId)
        assertEquals(0.3f, progressFraction(2, 10), 0.0001f)
        assertEquals(0f, progressFraction(0, 0), 0f)
        assertEquals("Ganti ke English", languageToggleLabel("id").inId)
    }

    @Test
    fun `home greeting and full failure`() {
        assertEquals("Rina", greetingName("Rina Putri").inId)
        assertEquals("Ayah/Bunda", greetingName(null).inId)
        assertEquals("Ayah/Bunda", greetingName("  ").inId)
        assertTrue(HomeState(loading = false, failedSections = HOME_SECTIONS).allFailed)
        assertFalse(HomeState(loading = false, failedSections = 2).allFailed)
    }

    @Test
    fun `commerce labels use server values`() {
        assertEquals("Rp 49.000 / 30 hari", planPriceLabel(Plan(id = "p", name = "Bulanan", price = 49_000, durationDays = 30)).inId)
        assertEquals("Paket langganan", checkoutTypeLabel("SUBSCRIPTION").inId)
        assertEquals("Materi", checkoutTypeLabel("MATERIAL").inId)
    }

    @Test
    fun `password form validation`() {
        assertEquals("Kata sandi saat ini wajib diisi", currentPasswordError("")?.inId)
        assertNull(currentPasswordError("x")?.inId)
        assertNull(repeatPasswordError("abc12345", "abc12345")?.inId)
        assertEquals("Konfirmasi kata sandi tidak sama", repeatPasswordError("abc12345", "abc")?.inId)
    }

    @Test
    fun `form feedback survives a save and restore round trip`() {
        val fb = FormFeedback()
            .blurred("email")
            .withServerErrors(mapOf("email" to "Email sudah terdaftar"), mapOf("email" to "a@b.c"))
        val saved = listOf(
            fb.submitted.toString(), fb.touched.size.toString(), *fb.touched.toTypedArray(),
            "email", "Email sudah terdaftar", "a@b.c",
        )
        val restored = FormFeedback.restore(saved)
        assertEquals(fb, restored)
        assertEquals("Email sudah terdaftar", restored.errorFor("email", "a@b.c", null))
        assertNull(restored.errorFor("email", "changed@b.c", null))
        assertEquals(FormFeedback(), FormFeedback.restore(emptyList()))
    }
}
