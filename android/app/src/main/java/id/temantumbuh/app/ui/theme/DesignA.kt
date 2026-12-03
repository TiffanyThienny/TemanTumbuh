package id.temantumbuh.app.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Text styles of Design A "Warm Nature Minimalist" (TT-027 phase 2, human decision 1). Nunito only, sizes
 * from the design canvas (390 x 844). These are derived styles for the shared components; the colour and
 * spacing tokens in docs/design/tokens.md are unchanged.
 */
object TtTypeA {
    private fun nunito(size: Int, line: Int, weight: FontWeight) =
        TextStyle(fontFamily = Nunito, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

    /** Screen heading in a custom header ("Belajar", "Selamat sore, Rina"). */
    val screenTitle = nunito(26, 34, FontWeight.ExtraBold)
    /** Secondary screen heading ("Riwayat belajar"). */
    val pageTitle = nunito(22, 28, FontWeight.ExtraBold)
    /** Uppercase section label ("KEGIATAN BELAJAR"). */
    val sectionLabel = nunito(13, 18, FontWeight.ExtraBold).copy(letterSpacing = 0.04.em)
    /** Title inside a hero card. */
    val cardTitle = nunito(22, 28, FontWeight.ExtraBold)
    /** Title of a selected panel ("Huruf"). */
    val panelTitle = nunito(20, 26, FontWeight.ExtraBold)
    /** Title of a list row or tile. */
    val rowTitle = nunito(15, 20, FontWeight.ExtraBold)
    val tileTitle = nunito(16, 22, FontWeight.ExtraBold)
    /** Learning detail word ("Helikopter"). */
    val learningWord = nunito(34, 42, FontWeight.ExtraBold)
    /** Date block number in schedule and history rows. */
    val dateNumber = nunito(20, 24, FontWeight.ExtraBold)
}
