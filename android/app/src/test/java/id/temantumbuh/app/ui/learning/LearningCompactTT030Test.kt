package id.temantumbuh.app.ui.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** TT-030: number-card drawing keys (incl. "Enam pisang") and the no-repeat sentence rule. */
class LearningCompactTT030Test {
    @Test
    fun `pisang maps for Indonesian and English data, other numbers unchanged`() {
        assertEquals("pisang", countingArtKey("Enam pisang"))
        assertEquals("pisang", countingArtKey("Enam pisang!"))
        assertEquals("pisang", countingArtKey("Six bananas"))
        assertEquals("pisang", countingArtKey("Sepuluh pisang"))
        assertEquals("bintang", countingArtKey("Enam bintang"))
        assertEquals("apel", countingArtKey("Tiga apel"))
        assertNull(countingArtKey(null))
    }

    @Test
    fun `card sentence is hidden when it only repeats the word`() {
        assertNull(cardSentence("Apel", "Apel!"))
        assertNull(cardSentence("Apel", " "))
        assertNull(cardSentence("Apel", null))
        assertEquals("Enam pisang", cardSentence("Enam", "Enam pisang"))
    }

    @Test
    fun `smaller numeral base keeps the one-line fit`() {
        assertEquals(LEARNING_NUMBER_BASE_CHECK, learningGlyphSizeDp(400f, "6", 1f, LEARNING_NUMBER_BASE_CHECK), 0.001f)
        assertEquals(GLYPH_BASE_SIZE, learningGlyphSizeDp(400f, "6", 1f), 0.001f)
    }

    private companion object { const val LEARNING_NUMBER_BASE_CHECK = 84f }
}
