package id.temantumbuh.app.ui.learning

// Presentation-only copy for parent-guided learning (CLAUDE.md: screens address the parent; the child
// does not operate the phone). Pure functions, unit-tested.

/** One-line tip for the parent, shown above the learning card. */
fun parentHint(category: String): String = when (category) {
    "NUMBER" -> "Putar suaranya, hitung gambarnya bersama si kecil, lalu bantu ia memilih jawabannya."
    "LETTER" -> "Sebutkan hurufnya bersama, lalu ajak si kecil mencari benda yang berawalan huruf itu."
    "VOCABULARY" -> "Putar suaranya, tirukan kata itu bersama, lalu pakai dalam kalimat sederhana."
    "OBJECT" -> "Tunjukkan benda yang mirip di rumah sambil menyebut namanya bersama si kecil."
    else -> "Putar suaranya dan temani si kecil mengikuti setiap langkah."
}

/** Large glyph on learning tiles (text, so no extra image assets). */
fun categoryGlyph(code: String?): String = when (code) {
    "NUMBER" -> "123"
    "LETTER" -> "Aa"
    "VOCABULARY" -> "🗣️"
    "OBJECT" -> "🧸"
    else -> "⭐"
}

/** Short subtitle on learning tiles. */
fun categoryHint(code: String?): String = when (code) {
    "NUMBER" -> "Hitung bersama"
    "LETTER" -> "Kenali huruf"
    "VOCABULARY" -> "Kata baru"
    "OBJECT" -> "Benda di sekitar"
    else -> "Belajar bersama"
}

/** "3 dari 10" progress; 0f..1f for the bar (never NaN). */
fun progressText(index: Int, size: Int): String = if (size <= 0) "0 dari 0" else "${(index + 1).coerceIn(1, size)} dari $size"
fun progressFraction(index: Int, size: Int): Float = if (size <= 0) 0f else ((index + 1).toFloat() / size).coerceIn(0f, 1f)

/** Language toggle text: says what a tap does, not only the current state. */
fun languageToggleLabel(current: String): String = if (current == "id") "Ganti ke English" else "Ganti ke Bahasa Indonesia"
fun languageName(current: String): String = if (current == "en") "English" else "Bahasa Indonesia"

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
fun learningGlyphSizeDp(availableWidthDp: Float, glyph: String, fontScale: Float): Float {
    val scaled = GLYPH_BASE_SIZE * fontScale.coerceAtMost(GLYPH_MAX_FONT_SCALE)
    val chars = glyph.codePointCount(0, glyph.length).coerceAtLeast(1)
    val fit = availableWidthDp / (chars * GLYPH_CHAR_WIDTH_EM)
    return minOf(scaled, fit).coerceAtLeast(1f)
}
