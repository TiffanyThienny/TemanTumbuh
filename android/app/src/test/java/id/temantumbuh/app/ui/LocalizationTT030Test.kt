package id.temantumbuh.app.ui

import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.domain.AppLocale
import id.temantumbuh.app.domain.formatDate
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.inEn
import id.temantumbuh.app.inId
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.ui.components.simulationDisclaimerText
import id.temantumbuh.app.ui.learning.isSessionGone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/** TT-030 A2: string resources in Indonesian and English, one app language, localized error mapping. */
class LocalizationTT030Test {

    @After fun resetLocale() { AppLocale.language = "id" }

    private fun res(dir: String): String =
        listOf("src/main/res/$dir/strings.xml", "app/src/main/res/$dir/strings.xml").map(::File).first { it.exists() }.readText()

    private fun entries(xml: String): Map<String, String> =
        Regex("""<(string|plurals) name="([^"]+)"[^>]*>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .associate { it.groupValues[2] to it.groupValues[3] }

    private fun placeholders(text: String): Set<String> = Regex("""%(\d+\$)?[sd]""").findAll(text).map { it.value }.toSet()

    @Test fun `Indonesian and English have the same keys and the same placeholders`() {
        val id = entries(res("values")) - "notification_channel_id" // translatable="false"
        val en = entries(res("values-en"))
        assertEquals(id.keys, en.keys)
        assertTrue("expected a full UI catalogue", id.size > 800)
        id.forEach { (k, v) -> assertEquals("placeholders of $k", placeholders(v), placeholders(en.getValue(k))) }
    }

    @Test fun `AI honesty labels exist in both languages`() {
        assertEquals("Simulasi AI · Mode Demo", UiText.res(R.string.sim_badge).inId)
        assertEquals("AI Simulation · Demo Mode", UiText.res(R.string.sim_badge).inEn)
        assertEquals("This result is a simulation, not a real AI prediction.", simulationDisclaimerText(null).inEn)
        assertEquals("Hasil ini adalah simulasi, bukan prediksi AI sungguhan.", simulationDisclaimerText("").inId)
    }

    @Test fun `language tags are normalised to id or en`() {
        assertEquals("en", AppLocale.normalize("en-US"))
        assertEquals("id", AppLocale.normalize("in"))
        assertEquals("id", AppLocale.normalize("id-ID"))
        assertNull(AppLocale.normalize("fr"))
        assertNull(AppLocale.normalize(null))
    }

    @Test fun `errors show app text when known and the server text otherwise`() {
        assertEquals("No internet connection", AppError.Offline(IOException()).userMessage.inEn)
        assertEquals("Something went wrong", AppError.Unknown(IllegalStateException("x")).userMessage.inEn)
        assertEquals("Materi tidak ditemukan", AppError.Api(404, "NOT_FOUND", "Materi tidak ditemukan").userMessage.inEn)
        assertEquals("Demo Mode: changes are only saved on this device.", AppError.Api(403, "DEMO_READ_ONLY", "raw").userMessage.inEn)
    }

    @Test fun `a deleted learning session is recognised by its 404`() {
        assertTrue(isSessionGone(AppError.Api(404, "NOT_FOUND", "x")))
        assertFalse(isSessionGone(AppError.Api(409, "CHILD_LOCKED", "x")))
        assertFalse(isSessionGone(null))
    }

    @Test fun `plurals follow the language`() {
        assertEquals("1 material", UiText.plural(R.plurals.material_count, 1, 1).inEn)
        assertEquals("3 materials", UiText.plural(R.plurals.material_count, 3, 3).inEn)
        assertEquals("3 materi", UiText.plural(R.plurals.material_count, 3, 3).inId)
    }

    @Test fun `numbers and dates follow the app language, amounts stay Rupiah`() {
        assertEquals("Rp 25.000", formatRupiah(25_000))
        assertEquals("1 Des 2026", formatDate("2026-12-01T03:00:00Z"))
        AppLocale.language = "en"
        assertEquals("Rp 25,000", formatRupiah(25_000))
        assertEquals("1 Dec 2026", formatDate("2026-12-01T03:00:00Z"))
    }
}
