package id.temantumbuh.app.ui

import id.temantumbuh.app.data.demo.DateRange
import id.temantumbuh.app.inId
import id.temantumbuh.app.data.demo.ProgressStatus
import id.temantumbuh.app.domain.learning.nextItemKey
import id.temantumbuh.app.domain.learning.progressLabel
import id.temantumbuh.app.domain.model.SIMULATION_DISCLAIMER
import id.temantumbuh.app.domain.model.SimulationConfig
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.domain.simulation.DEMO_OBJECTS
import id.temantumbuh.app.domain.simulation.LocalSimulatedObjectRecognizer
import id.temantumbuh.app.domain.simulation.RecognitionOutcome
import id.temantumbuh.app.ui.components.DatePreset
import id.temantumbuh.app.ui.components.DateRangeSelection
import id.temantumbuh.app.ui.components.dateRangeText
import id.temantumbuh.app.ui.home.OBJECT_ART_KEYS
import id.temantumbuh.app.ui.home.objectArtKey
import id.temantumbuh.app.ui.learning.pathIndentDp
import id.temantumbuh.app.ui.learning.pathRowText
import id.temantumbuh.app.ui.learning.shortItemLabel
import id.temantumbuh.app.ui.learning.showsPictures
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** TT-027 S2: pure logic behind the Design A learning screens. */
class DesignATT027Test {

    @Test
    fun `every demo object has a cartoon and unknown keys have none`() {
        DEMO_OBJECTS.forEach { assertTrue(it.label, objectArtKey(it.label) in OBJECT_ART_KEYS) }
        assertEquals("kucing", objectArtKey("Kucing"))
        assertEquals("apel", objectArtKey(" apple "))
        assertNull(objectArtKey("robot"))
        assertNull(objectArtKey(null))
    }

    @Test
    fun `local object recognizer is simulated, honours the admin switch and never calls a server`() = runTest {
        val r = LocalSimulatedObjectRecognizer()
        val on = SimulationConfig(objectEnabled = true)
        assertEquals(DEMO_OBJECTS.map { it.label }, r.availableLabels(on))
        val ok = r.recognize(on, "cat", null) as RecognitionOutcome.Simulated
        assertEquals("SIMULATED", ok.result.mode)
        assertEquals("OBJECT", ok.result.kind)
        assertEquals(SIMULATION_DISCLAIMER, ok.result.disclaimer)
        assertFalse(ok.result.eventRecorded)
        assertEquals(RecognitionOutcome.Disabled, r.recognize(SimulationConfig(objectEnabled = false), "cat", null))
        assertTrue(r.recognize(on, "robot", null) is RecognitionOutcome.InvalidLabel)
    }

    @Test
    fun `path rows never use emoji for Benda and stagger the indent`() {
        val obj = pathRowText("OBJECT", "apple", "Apel", "Apple", "Ini apel", id.temantumbuh.app.R.string.object_group_kitchen)
        assertEquals("Apel · Apple", obj.title)
        assertEquals("Benda dapur", obj.subtitle.inId)
        assertEquals("", obj.glyph)
        assertEquals("A untuk apel", pathRowText("LETTER", "A", "Apel", "Apple", "A untuk apel").title)
        assertEquals("3", pathRowText("NUMBER", "3", "Tiga", "Three", "Tiga apel").glyph)
        assertEquals(listOf(0, 28, 8, 36, 0), (0..4).map { pathIndentDp(it) })
        assertTrue(showsPictures("NUMBER"))
        assertFalse(showsPictures("OBJECT"))
    }

    @Test
    fun `progress labels and the continue item`() {
        assertEquals(id.temantumbuh.app.R.string.progress_done, progressLabel(ProgressStatus.DONE))
        assertEquals(id.temantumbuh.app.R.string.progress_in_progress, progressLabel(ProgressStatus.IN_PROGRESS))
        assertNull(progressLabel(null))
        val keys = listOf("A", "B", "C")
        assertEquals("B", nextItemKey(keys, mapOf("A" to ProgressStatus.DONE, "B" to ProgressStatus.IN_PROGRESS)))
        assertEquals("A", nextItemKey(keys, keys.associateWith { ProgressStatus.DONE }))
        assertNull(nextItemKey(emptyList(), emptyMap()))
        assertEquals("H", shortItemLabel("Hh", "Helikopter"))
        assertEquals("10", shortItemLabel("10", "Sepuluh"))
        assertEquals("Apel", shortItemLabel("", "Apel"))
    }

    @Test
    fun `date range presets, custom swap and text`() {
        val today = LocalDate.of(2026, 11, 29)
        assertEquals(DateRange(LocalDate.of(2026, 11, 23), today), DateRangeSelection(DatePreset.LAST_7).resolve(today))
        assertEquals(DateRange.ALL, DateRangeSelection(DatePreset.ALL).resolve(today))
        val swapped = DateRangeSelection.custom(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 2))
        assertEquals(LocalDate.of(2026, 11, 2), swapped.from)
        assertEquals("semua tanggal", dateRangeText(DateRange.ALL).inId)
        assertEquals("22–29 Nov 2026", dateRangeText(DateRange(LocalDate.of(2026, 11, 22), today)).inId)
        assertTrue(dateRangeText(DateRange(LocalDate.of(2026, 10, 28), today)).inId.endsWith("29 Nov 2026"))
    }

    @Test
    fun `learning route carries the optional item`() {
        assertEquals("learning/LETTER", Routes.learning("LETTER"))
        assertEquals("learning/LETTER?item=H", Routes.learning("LETTER", "H"))
        assertEquals("learning/VOCABULARY?item=yo-yo", Routes.learning("VOCABULARY", "yo-yo"))
        assertEquals("learning/local-summary/OBJECT/2/3", Routes.localSummary("OBJECT", 2, 3))
    }
}

class CountingArtTT027Test {
    @Test
    fun `number cards draw the counted object instead of the emoji`() {
        org.junit.Assert.assertEquals("gajah", id.temantumbuh.app.ui.learning.countingArtKey("Satu gajah"))
        org.junit.Assert.assertEquals("apel", id.temantumbuh.app.ui.learning.countingArtKey("Three apples!"))
        // TT-029: the counting objects of 6-10 have drawings too.
        org.junit.Assert.assertEquals("bintang", id.temantumbuh.app.ui.learning.countingArtKey("Enam bintang"))
        org.junit.Assert.assertEquals("pisang", id.temantumbuh.app.ui.learning.countingArtKey("Ten bananas!"))
        org.junit.Assert.assertEquals("kupu-kupu", id.temantumbuh.app.ui.learning.countingArtKey("Nine butterflies"))
        org.junit.Assert.assertNull(id.temantumbuh.app.ui.learning.countingArtKey("Nol"))
        org.junit.Assert.assertEquals(0, id.temantumbuh.app.ui.learning.countingQuantity("0"))
        org.junit.Assert.assertEquals(20, id.temantumbuh.app.ui.learning.countingQuantity("99"))
    }
}
