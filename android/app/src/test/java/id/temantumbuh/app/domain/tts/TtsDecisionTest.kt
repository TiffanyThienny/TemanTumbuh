package id.temantumbuh.app.domain.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
}
