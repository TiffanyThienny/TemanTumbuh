package id.temantumbuh.app.domain.learning

import id.temantumbuh.app.domain.model.LearningContent

/** What a learning card shows and speaks, resolved for one language ("id" | "en"). */
data class LearningItem(
    val id: String,
    val categoryCode: String,
    /** Big glyph: numeral, "Aa" letter pair, or empty for word-only cards. */
    val glyph: String,
    /** Emoji repeated `quantity` times for numbers, a single emoji otherwise. */
    val pictures: String,
    val word: String,
    val sentence: String?,
    /** Text passed to TextToSpeech. No audio files are used. */
    val speech: String,
    val imageUrl: String?,
    /** Stable content key (`apple`, `A`, `3`); the content id when the server sent no key. */
    val key: String = id,
)

object LearningItemMapper {
    private const val MAX_PICTURES = 20

    fun map(content: LearningContent, language: String): LearningItem {
        val en = language == "en"
        val word = (if (en) content.wordEn else content.wordId)
            ?: content.wordId ?: content.wordEn ?: content.display
        val sentence = if (en) content.sentenceEn ?: content.sentenceId else content.sentenceId ?: content.sentenceEn
        val speech = (if (en) content.audioTextEn else content.audioTextId)
            ?.takeIf { it.isNotBlank() } ?: sentence ?: word
        val emoji = content.emoji.orEmpty()
        val pictures = when (content.categoryCode) {
            "NUMBER" -> {
                val qty = (content.quantity ?: content.display.toIntOrNull() ?: 0).coerceIn(0, MAX_PICTURES)
                if (emoji.isEmpty()) "" else emoji.repeat(qty)
            }
            else -> emoji
        }
        val glyph = when (content.categoryCode) {
            "NUMBER" -> content.display
            "LETTER" -> content.display.let { d ->
                if (d.length == 1) d.uppercase() + d.lowercase() else d
            }
            else -> ""
        }
        return LearningItem(content.id, content.categoryCode, glyph, pictures, word, sentence, speech, content.imageUrl, content.key.ifBlank { content.id })
    }
}
