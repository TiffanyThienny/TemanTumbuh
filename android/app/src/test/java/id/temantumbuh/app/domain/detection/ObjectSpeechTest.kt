package id.temantumbuh.app.domain.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObjectSpeechTest {
    private val person = checkNotNull(CocoLabels.find("person"))
    private val chair = checkNotNull(CocoLabels.find("chair"))
    private val visible = mapOf(person to 2, chair to 1)

    @Test fun waitsForStableCountsAndIgnoresBoxOrderingAndRepeatedFrames() {
        val speech = StableObjectAnnouncement()
        speech.observe(visible, 0)
        speech.observe(visible, 999)
        assertNull(speech.pending)
        speech.observe(linkedMapOf(chair to 1, person to 2), 1_000)
        assertEquals(visible, speech.pending)
        speech.spoken(visible)
        speech.observe(visible, 1_600)
        assertNull(speech.pending)
    }

    @Test fun brieflyMissingObjectsDoNotResetTheLastSpokenResult() {
        val speech = StableObjectAnnouncement()
        speech.spoken(visible)
        speech.observe(emptyMap(), 1_500)
        speech.observe(visible, 1_800)
        speech.observe(visible, 2_800)
        assertNull(speech.pending)
    }

    @Test fun stableChangeReplacesAnUnspokenResultAndCanAnnounceAnEmptySceneOnce() {
        val speech = StableObjectAnnouncement()
        speech.observe(visible, 0)
        speech.observe(visible, 1_000)
        val changed = mapOf(chair to 2)
        speech.observe(changed, 1_200)
        assertNull(speech.pending)
        speech.observe(changed, 2_200)
        assertEquals(changed, speech.pending)
        speech.spoken(changed)
        speech.observe(emptyMap(), 2_500)
        speech.observe(emptyMap(), 3_500)
        assertEquals(emptyMap<CocoLabel, Int>(), speech.pending)
        speech.spoken(emptyMap())
        speech.observe(emptyMap(), 4_000)
        assertNull(speech.pending)
    }

    @Test fun longPauseDoesNotCountAsStabilityAndInitialEmptySceneIsSilent() {
        val speech = StableObjectAnnouncement()
        speech.observe(emptyMap(), 0)
        speech.observe(emptyMap(), 1_000)
        assertNull(speech.pending)
        speech.observe(visible, 1_500)
        speech.observe(visible, 4_000)
        assertNull(speech.pending)
        speech.observe(visible, 5_000)
        assertEquals(visible, speech.pending)
    }

    @Test fun formatsIndonesianAndEnglishWithStableOrderAndEnglishPlural() {
        val sortedDifferently = linkedMapOf(chair to 1, person to 2)
        assertEquals("Terdeteksi dua orang dan satu kursi.", objectAnnouncement(sortedDifferently, "id"))
        assertEquals("Detected two people and one chair.", objectAnnouncement(sortedDifferently, "en"))
        assertEquals("Detected two chairs.", objectAnnouncement(mapOf(chair to 2), "en"))
        assertEquals("Tidak ada benda terdeteksi.", objectAnnouncement(emptyMap(), "id"))
        assertNull(CocoLabels.find("???"))
    }
}
