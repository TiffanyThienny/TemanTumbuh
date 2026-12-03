package id.temantumbuh.app.ui.learning

import androidx.annotation.StringRes
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

// Presentation-only copy for parent-guided learning (CLAUDE.md: screens address the parent; the child
// does not operate the phone). Pure functions, unit-tested.

/** One-line tip for the parent, shown above the learning card. */
fun parentHint(category: String): UiText = UiText.res(
    when (category) {
        "NUMBER" -> R.string.hint_number
        "LETTER" -> R.string.hint_letter
        "VOCABULARY" -> R.string.hint_vocabulary
        "OBJECT" -> R.string.hint_object
        else -> R.string.hint_default
    },
)

/** Large glyph on learning tiles (text, so no extra image assets). */
fun categoryGlyph(code: String?): String = when (code) {
    "NUMBER" -> "123"
    "LETTER" -> "Aa"
    "VOCABULARY" -> "🗣️"
    "OBJECT" -> "🧸"
    else -> "⭐"
}

/** Short subtitle on learning tiles. */
fun categoryHint(code: String?): UiText = UiText.res(
    when (code) {
        "NUMBER" -> R.string.cat_hint_number
        "LETTER" -> R.string.cat_hint_letter
        "VOCABULARY" -> R.string.cat_hint_vocabulary
        "OBJECT" -> R.string.cat_hint_object
        else -> R.string.cat_hint_default
    },
)

/** "3 dari 10" progress; 0f..1f for the bar (never NaN). */
fun progressText(index: Int, size: Int): UiText =
    if (size <= 0) UiText.res(R.string.progress_of, 0, 0) else UiText.res(R.string.progress_of, (index + 1).coerceIn(1, size), size)
fun progressFraction(index: Int, size: Int): Float = if (size <= 0) 0f else ((index + 1).toFloat() / size).coerceIn(0f, 1f)

/** Language toggle text: says what a tap does, not only the current state. */
fun languageToggleLabel(current: String): UiText =
    UiText.res(if (current == "id") R.string.switch_to_english else R.string.switch_to_indonesian)
fun languageName(current: String): UiText = UiText.res(if (current == "en") R.string.language_name_en else R.string.language_name_id)

/** Base size of the big numeral / letter glyph (TtLearningType.glyph), in dp-equivalent units. */
const val GLYPH_BASE_SIZE = 120f
/** The glyph is already very large: it follows the font scale only up to this factor. */
const val GLYPH_MAX_FONT_SCALE = 1.3f
/** Conservative average advance width of one glyph character in em (Nunito ExtraBold, wide letters such as "Mm"). */
const val GLYPH_CHAR_WIDTH_EM = 0.9f

/**
 * Size of the big learning glyph so it stays on ONE line (pure, unit-tested). At font scale 2.0 on a
 * 320–360dp phone a 120sp "10" or "Aa" used to break into two lines ("1" / "0"), which reads as two
 * different numbers. The size follows the font scale up to [GLYPH_MAX_FONT_SCALE] and then shrinks
 * just enough to fit [availableWidthDp]. At the default font scale nothing changes for 1–2 characters.
 */
fun learningGlyphSizeDp(availableWidthDp: Float, glyph: String, fontScale: Float, baseSize: Float = GLYPH_BASE_SIZE): Float {
    val scaled = baseSize * fontScale.coerceAtMost(GLYPH_MAX_FONT_SCALE)
    val chars = glyph.codePointCount(0, glyph.length).coerceAtLeast(1)
    val fit = availableWidthDp / (chars * GLYPH_CHAR_WIDTH_EM)
    return minOf(scaled, fit).coerceAtLeast(1f)
}

// ---------------------------------------------------------------- TT-027 Design A copy (pure, unit-tested)

/** "si kecil" when no child profile is selected; otherwise the nickname. */
fun childLabel(nickname: String?): UiText = nickname?.trim()?.takeIf { it.isNotEmpty() }?.let { UiText.raw(it) } ?: UiText.res(R.string.child_default)

/** One-line description of a category in the Belajar panel. */
fun categoryGuide(code: String?): UiText = UiText.res(
    when (code) {
        "NUMBER" -> R.string.guide_number
        "LETTER" -> R.string.guide_letter
        "VOCABULARY" -> R.string.guide_vocabulary
        "OBJECT" -> R.string.guide_object
        else -> R.string.guide_default
    },
)

/** Parent note on the sage strip of the Belajar panel. */
fun categoryParentNote(code: String?): UiText = UiText.res(
    when (code) {
        "NUMBER" -> R.string.note_number
        "LETTER" -> R.string.note_letter
        "VOCABULARY" -> R.string.note_vocabulary
        "OBJECT" -> R.string.note_object
        else -> R.string.note_default
    },
)

/** "11 kegiatan" (or "Belum ada kegiatan"). */
fun activityCount(n: Int): UiText = if (n <= 0) UiText.res(R.string.no_activities) else UiText.plural(R.plurals.activity_count, n, n)

/** Title, subtitle and disc glyph of one item on the Belajar path ([title] is learning content). */
data class PathRowText(val title: String, val subtitle: UiText, val glyph: String)

/**
 * Path-row text from server learning content (pure). OBJECT rows never use the API emoji: the UI draws
 * the cartoon instead, so [PathRowText.glyph] stays empty for them.
 */
fun pathRowText(
    categoryCode: String,
    display: String,
    wordId: String?,
    wordEn: String?,
    sentenceId: String?,
    @StringRes group: Int? = null,
): PathRowText {
    val word = wordId ?: wordEn ?: display
    val pair = listOfNotNull(wordId, wordEn).distinct().joinToString(" · ").ifBlank { word }
    return when (categoryCode) {
        "NUMBER" -> PathRowText(word, UiText.raw(sentenceId ?: display), display)
        "LETTER" -> PathRowText(sentenceId ?: word, UiText.raw(pair), display.take(1).uppercase())
        "VOCABULARY" -> PathRowText(pair, UiText.raw(sentenceId.orEmpty()), word.take(2).replaceFirstChar { it.uppercase() })
        "OBJECT" -> PathRowText(pair, UiText.res(group ?: R.string.object_group_default), "")
        else -> PathRowText(word, UiText.raw(sentenceId.orEmpty()), display.take(2))
    }
}

/** Horizontal indent pattern of the B-style learning path (dp), repeated every four rows. */
val PATH_INDENTS_DP = listOf(0, 28, 8, 36)

fun pathIndentDp(index: Int): Int = PATH_INDENTS_DP[Math.floorMod(index, PATH_INDENTS_DP.size)]

/** Steps for the parent on the learning detail ("Cara memandu Nara"). */
fun parentSteps(category: String, glyph: String, word: String, child: UiText): List<UiText> = when (category) {
    "NUMBER" -> listOf(
        UiText.res(R.string.step_number_1, child),
        UiText.res(R.string.step_number_2),
        UiText.res(R.string.step_number_3, child),
    )
    "LETTER" -> {
        val letter = glyph.take(1).ifBlank { word.take(1) }.uppercase()
        listOf(
            UiText.res(R.string.step_letter_1, letter),
            UiText.res(R.string.step_letter_2, child),
            UiText.res(R.string.step_letter_3, letter),
        )
    }
    "VOCABULARY" -> listOf(
        UiText.res(R.string.step_vocab_1, word),
        UiText.res(R.string.step_vocab_2, child),
        UiText.res(R.string.step_vocab_3),
    )
    "OBJECT" -> listOf(
        UiText.res(R.string.step_object_1, word, child),
        UiText.res(R.string.step_object_2),
        UiText.res(R.string.step_object_3),
    )
    else -> listOf(UiText.res(R.string.step_default, child))
}

/** Text after "Tandai tuntas" ("Hebat! H ditandai tuntas. Lanjut ke I bila Nara masih semangat."). */
fun doneMessage(label: String, nextLabel: String?, child: UiText): UiText =
    if (nextLabel != null) UiText.res(R.string.done_next, label, nextLabel, child)
    else UiText.res(R.string.done_last, label)

/** Short label of an item for the prev/next buttons ("H", "3", "Apel"). */
fun shortItemLabel(glyph: String, word: String): String =
    glyph.takeIf { it.isNotBlank() }?.take(2)?.let { if (it.length == 2 && it[0].equals(it[1], ignoreCase = true)) it.take(1) else it }
        ?: word.take(10)

/**
 * Cartoon drawn for a learning item (TT-033) (pure): OBJECT always gets one (its key; unknown keys show the drawn
 * placeholder, as before), VOCABULARY gets one when the key or one of its words has a drawing (the eight Kosakata
 * words), NUMBER and LETTER never (null = no drawing; the glyph is shown).
 */
fun learningArtKey(categoryCode: String, key: String, vararg words: String?): String? = when (categoryCode) {
    "OBJECT" -> key
    "VOCABULARY" -> id.temantumbuh.app.ui.home.objectArtKey(key)
        ?: words.firstNotNullOfOrNull { id.temantumbuh.app.ui.home.objectArtKey(it) }
    else -> null
}

/** True when the learning card shows the API's picture string (counting pictures for numbers only). */
fun showsPictures(category: String): Boolean = category == "NUMBER"

/**
 * Cartoon key for the counted object of a number card, from its sentence ("Tiga apel", "Three apples");
 * null when there is no drawing (the card then draws neutral dots, never the API emoji) (pure).
 */
fun countingArtKey(sentence: String?): String? {
    val word = sentence?.trim()?.trimEnd('!', '.')?.split(' ')?.lastOrNull()?.lowercase() ?: return null
    return id.temantumbuh.app.ui.home.objectArtKey(word) ?: id.temantumbuh.app.ui.home.objectArtKey(word.removeSuffix("s"))
}

/**
 * Category that "Belajar lagi" reopens (TT-029): the first of [codes] that is a learning category of the app
 * (NUMBER, LETTER, VOCABULARY, OBJECT); null when none is (for example a camera-simulation session) (pure).
 */
fun repeatCategory(codes: List<String>): String? =
    codes.firstOrNull { c -> id.temantumbuh.app.ui.home.HOME_CATEGORIES.any { it.code == c } }

/** Number of counting pictures for a number card (0..20) (pure). */
fun countingQuantity(glyph: String): Int = (glyph.toIntOrNull() ?: 0).coerceIn(0, 20)

/**
 * Sentence shown under the word on the learning card (TT-030: no repeated information): null when it is empty or
 * only repeats the word ("Apel" / "Apel!") (pure).
 */
fun cardSentence(word: String, sentence: String?): String? {
    val text = sentence?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val bare = text.trimEnd('!', '.', '?').trim()
    return if (bare.equals(word.trim(), ignoreCase = true)) null else text
}
