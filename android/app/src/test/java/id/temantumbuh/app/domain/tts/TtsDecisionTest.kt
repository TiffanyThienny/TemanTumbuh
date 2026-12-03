package id.temantumbuh.app.domain.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsDecisionTest {

    @Test
    fun `missing language data falls back to text only`() {
        val a = TtsDecision.decide(TtsCodes.SUCCESS, TtsCodes.LANG_MISSING_DATA, "id")
        assertEquals(TtsAvailability.LanguageUnavailable("id", missingData = true), a)
        assertNotNull(TtsDecision.notice(a))
    }

    @Test
    fun `unsupported language falls back to text only`() {
        val a = TtsDecision.decide(TtsCodes.SUCCESS, TtsCodes.LANG_NOT_SUPPORTED, "en")
        assertEquals(TtsAvailability.LanguageUnavailable("en", missingData = false), a)
        assertNotNull(TtsDecision.notice(a))
    }

    @Test
    fun `init failure means engine unavailable regardless of language result`() {
        assertEquals(TtsAvailability.EngineUnavailable, TtsDecision.decide(TtsCodes.ERROR, null, "id"))
        assertEquals(TtsAvailability.EngineUnavailable, TtsDecision.decide(TtsCodes.ERROR, TtsCodes.LANG_AVAILABLE, "id"))
        assertNotNull(TtsDecision.notice(TtsAvailability.EngineUnavailable))
    }

    @Test
    fun `available language variants are ready with no notice`() {
        listOf(TtsCodes.LANG_AVAILABLE, TtsCodes.LANG_COUNTRY_AVAILABLE, TtsCodes.LANG_COUNTRY_VAR_AVAILABLE).forEach {
            val a = TtsDecision.decide(TtsCodes.SUCCESS, it, "id")
            assertEquals(TtsAvailability.Ready, a)
            assertNull(TtsDecision.notice(a))
        }
    }

    @Test
    fun `language not yet set is initializing`() {
        assertEquals(TtsAvailability.Initializing, TtsDecision.decide(TtsCodes.SUCCESS, null, "id"))
    }

    @Test
    fun `TT-033 auto-play and the play button depend only on the engine (no mute or speed)`() {
        assertTrue(TtsDecision.autoPlay(TtsAvailability.Ready))
        assertTrue(TtsDecision.canSpeak(TtsAvailability.Ready))
        assertFalse(TtsDecision.autoPlay(TtsAvailability.Initializing))
        assertFalse(TtsDecision.canSpeak(TtsAvailability.EngineUnavailable))
        assertFalse(TtsDecision.canSpeak(TtsAvailability.LanguageUnavailable("id", missingData = true)))
        assertEquals(PlayButtonState.READY, TtsDecision.playButton(TtsAvailability.Ready))
        assertEquals(PlayButtonState.UNAVAILABLE, TtsDecision.playButton(TtsAvailability.Initializing))
        assertEquals(PlayButtonState.UNAVAILABLE, TtsDecision.playButton(TtsAvailability.EngineUnavailable))
        assertEquals(listOf(PlayButtonState.READY, PlayButtonState.UNAVAILABLE), PlayButtonState.entries.toList())
        assertEquals(1.0f, TtsDecision.SPEECH_RATE)
    }
}
