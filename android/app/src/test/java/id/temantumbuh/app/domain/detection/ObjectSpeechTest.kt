package id.temantumbuh.app.domain.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObjectSpeechTest {
    private val person = checkNotNull(CocoLabels.find("person"))
    private val chair = checkNotNull(CocoLabels.find("chair"))
    private val visible = mapOf(person to 2, chair to 1)

    @Test fun defaultAnnouncesAfter250MillisecondsAndEmptyOnlyAfterLonger() {
        val speech = StableObjectAnnouncement()
        speech.observe(visible, 0)
        speech.observe(visible, 249)
        assertNull(speech.pending)
        speech.observe(visible, 250)
        assertEquals(visible, speech.pending)
        speech.spoken(visible)
        speech.observe(emptyMap(), 300)
        speech.observe(emptyMap(), 1_300)
        assertNull(speech.pending)
        speech.observe(emptyMap(), 2_800)
        assertEquals(emptyMap<CocoLabel, Int>(), speech.pending)
    }

    @Test fun smootherDropsOneFrameFlickersAndSteadiesCounts() {
        val smoother = DetectionSmoother()
        val cup = checkNotNull(CocoLabels.find("cup"))
        // A chair seen in one frame only never appears; cups flicker 1/2/1 and settle on 1.
        assertEquals(mapOf(cup to 1), smoother.add(mapOf(cup to 1), 0))
        assertEquals(emptyMap<CocoLabel, Int>(), smoother.add(mapOf(chair to 1), 60).filterKeys { it == chair })
        smoother.add(mapOf(cup to 2), 120)
        val out = smoother.add(mapOf(cup to 1), 180)
        assertEquals(mapOf(cup to 1), out)
        // Old frames expire: after a long pause only the new frame counts.
        assertEquals(mapOf(chair to 1), smoother.add(mapOf(chair to 1), 5_000))
    }

    @Test fun waitsForStableCountsAndIgnoresBoxOrderingAndRepeatedFrames() {
        val speech = StableObjectAnnouncement(stableForMs = 1_000)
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
        val speech = StableObjectAnnouncement(stableForMs = 1_000)
        speech.spoken(visible)
        speech.observe(emptyMap(), 1_500)
        speech.observe(visible, 1_800)
        speech.observe(visible, 2_800)
        assertNull(speech.pending)
    }

    @Test fun stableChangeReplacesAnUnspokenResultAndCanAnnounceAnEmptySceneOnce() {
        val speech = StableObjectAnnouncement(stableForMs = 1_000, emptyStableForMs = 1_000)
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
        val speech = StableObjectAnnouncement(stableForMs = 1_000)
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
        assertEquals("Wah, ada dua orang dan satu kursi!", objectAnnouncement(sortedDifferently, "id"))
        assertEquals("Look, two people and one chair!", objectAnnouncement(sortedDifferently, "en"))
        assertEquals("Look, two chairs!", objectAnnouncement(mapOf(chair to 2), "en"))
        assertEquals("Hmm, belum ada apa-apa. Ayo cari benda lain!", objectAnnouncement(emptyMap(), "id"))
        assertNull(CocoLabels.find("???"))
    }
}
