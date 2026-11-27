package id.temantumbuh.app.domain.learning

import id.temantumbuh.app.domain.model.LearningContent
import org.junit.Assert.assertEquals
import org.junit.Test

/** Language selection (id/en) and quantity -> repeated emoji, complementing LearningItemMapperTest. */
class LearningLanguageMappingTest {

    private val word = LearningContent(
        id = "v1", categoryCode = "VOCABULARY", key = "cat", display = "Kucing", emoji = "🐱",
        wordId = "kucing", wordEn = "cat", sentenceId = "Ini kucing", sentenceEn = "This is a cat",
        audioTextId = "Kucing", audioTextEn = "Cat",
    )

    @Test
    fun `vocabulary card resolves word sentence and speech per language`() {
        val id = LearningItemMapper.map(word, "id")
        val en = LearningItemMapper.map(word, "en")
        assertEquals("kucing", id.word); assertEquals("Ini kucing", id.sentence); assertEquals("Kucing", id.speech)
        assertEquals("cat", en.word); assertEquals("This is a cat", en.sentence); assertEquals("Cat", en.speech)
        assertEquals("", id.glyph)
        assertEquals("🐱", id.pictures)
    }

    @Test
    fun `unknown language code falls back to indonesian`() {
        assertEquals("kucing", LearningItemMapper.map(word, "fr").word)
    }

    @Test
    fun `english sentence missing falls back to indonesian sentence`() {
        val item = LearningItemMapper.map(word.copy(sentenceEn = null, audioTextEn = null), "en")
        assertEquals("Ini kucing", item.sentence)
        assertEquals("Ini kucing", item.speech)
    }

    @Test
    fun `number quantity repeats emoji and uses display when quantity missing`() {
        val five = LearningContent(id = "n5", categoryCode = "NUMBER", display = "5", quantity = 5, emoji = "⭐")
        assertEquals("⭐⭐⭐⭐⭐", LearningItemMapper.map(five, "en").pictures)
        assertEquals("⭐⭐", LearningItemMapper.map(five.copy(display = "2", quantity = null), "id").pictures)
        assertEquals("", LearningItemMapper.map(five.copy(quantity = 0), "id").pictures)
        assertEquals("", LearningItemMapper.map(five.copy(emoji = null), "id").pictures)
        assertEquals("5", LearningItemMapper.map(five, "id").glyph)
    }
}
