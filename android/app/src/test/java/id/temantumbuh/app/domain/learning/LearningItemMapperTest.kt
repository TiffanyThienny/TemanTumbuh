package id.temantumbuh.app.domain.learning

import id.temantumbuh.app.domain.model.LearningContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LearningItemMapperTest {

    private val one = LearningContent(
        id = "c1", categoryCode = "NUMBER", key = "1", display = "1", quantity = 1, emoji = "🐘",
        wordId = "satu", wordEn = "one", sentenceId = "Satu gajah", sentenceEn = "One elephant",
        audioTextId = "Satu gajah!", audioTextEn = "One elephant!",
    )

    @Test
    fun `indonesian uses audio_text_id for speech`() {
        val item = LearningItemMapper.map(one, "id")
        assertEquals("Satu gajah!", item.speech)
        assertEquals("satu", item.word)
        assertEquals("Satu gajah", item.sentence)
        assertEquals("1", item.glyph)
        assertEquals("🐘", item.pictures)
    }

    @Test
    fun `english uses audio_text_en for speech`() {
        val item = LearningItemMapper.map(one, "en")
        assertEquals("One elephant!", item.speech)
        assertEquals("one", item.word)
        assertEquals("One elephant", item.sentence)
    }

    @Test
    fun `missing audio text falls back to sentence then word`() {
        val noAudio = one.copy(audioTextEn = null, sentenceEn = null, sentenceId = null)
        assertEquals("one", LearningItemMapper.map(noAudio, "en").speech)
        val blankAudio = one.copy(audioTextId = "  ")
        assertEquals("Satu gajah", LearningItemMapper.map(blankAudio, "id").speech)
    }

    @Test
    fun `missing english word falls back to indonesian`() {
        val item = LearningItemMapper.map(one.copy(wordEn = null), "en")
        assertEquals("satu", item.word)
    }

    @Test
    fun `number repeats emoji by quantity and caps it`() {
        val three = one.copy(display = "3", quantity = 3)
        assertEquals("🐘🐘🐘", LearningItemMapper.map(three, "id").pictures)
        val many = one.copy(display = "50", quantity = 50)
        assertEquals(20 * "🐘".length, LearningItemMapper.map(many, "id").pictures.length)
    }

    @Test
    fun `letter glyph shows upper and lower case`() {
        val a = LearningContent(id = "l1", categoryCode = "LETTER", display = "a", wordId = "apel", emoji = "🍎")
        val item = LearningItemMapper.map(a, "id")
        assertEquals("Aa", item.glyph)
        assertEquals("🍎", item.pictures)
        assertNull(item.sentence)
        assertEquals("apel", item.speech)
    }
}
