package id.temantumbuh.app.ui.home

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.ui.theme.TtIllustration
import id.temantumbuh.app.ui.theme.TtIllustrationPalette

// Cartoon object drawings for Benda (TT-027 phase 2, human decision 1): apel, bola, kucing, mobil, gajah,
// buku, converted from the design canvas SVGs (viewBox 64 x 64) to Compose ImageVectors. Colours come only
// from TtIllustration (existing tokens). They replace the API emoji for OBJECT items: no emoji is shown for
// Benda/Hewan. An unknown key gets a neutral drawn placeholder, never an emoji.
// TT-029: counting objects of the number cards 6-10 (bintang, bunga, ikan, kupu-kupu, pisang; the words of the
// reference seed) are drawn here too, in the same style and palette. Original drawings made for this app (no
// external asset); they are only used through objectArtKey, so OBJECT_ART_KEYS stays the six Benda objects.
// TT-033: the eight Kosakata words (makan, minum, tidur, bermain, senang, besar, kecil, merah) get a drawing too,
// in the same style and palette (VOCABULARY_ART_KEYS); the seed key of "Bermain" is "main".

/** Art keys in display order (the six demo objects). */
val OBJECT_ART_KEYS = listOf("apel", "bola", "kucing", "mobil", "gajah", "buku")

/** Art keys of the eight Kosakata words (TT-033), in seed order. */
val VOCABULARY_ART_KEYS = listOf("makan", "minum", "tidur", "bermain", "senang", "besar", "kecil", "merah")

/**
 * Art key for a learning-content key, a simulation label or an object name (Indonesian or English);
 * null when no drawing exists (pure, unit-tested).
 */
fun objectArtKey(key: String?): String? = when (key?.trim()?.lowercase()) {
    "apel", "apple" -> "apel"
    "bola", "ball" -> "bola"
    "kucing", "cat" -> "kucing"
    "mobil", "car" -> "mobil"
    "gajah", "elephant" -> "gajah"
    "buku", "book" -> "buku"
    "bintang", "star" -> "bintang"
    "bunga", "flower" -> "bunga"
    "ikan", "fish" -> "ikan"
    "kupu-kupu", "butterfly", "butterflies" -> "kupu-kupu"
    "pisang", "banana" -> "pisang"
    "makan", "eat" -> "makan"
    "minum", "drink" -> "minum"
    "tidur", "sleep" -> "tidur"
    "bermain", "main", "play" -> "bermain"
    "senang", "happy" -> "senang"
    "besar", "big" -> "besar"
    "kecil", "small" -> "kecil"
    "merah", "red" -> "merah"
    else -> null
}

/**
 * Cartoon drawing for [key] (any form accepted by [objectArtKey]); the neutral placeholder when unknown.
 * Decorative by default; pass [contentDescription] when the drawing is the only label.
 */
@Composable
fun ObjectArt(key: String?, modifier: Modifier = Modifier, contentDescription: String? = null) {
    val artKey = objectArtKey(key)
    val vector = remember(artKey) { objectArtVector(artKey) }
    Image(
        rememberVectorPainter(vector),
        contentDescription = null,
        modifier = modifier.then(
            if (contentDescription == null) Modifier.clearAndSetSemantics { }
            else Modifier.semantics { this.contentDescription = contentDescription },
        ),
    )
}

/** The ImageVector of [artKey] ([objectArtKey] form); the placeholder for null or unknown keys. */
fun objectArtVector(artKey: String?, p: TtIllustrationPalette = TtIllustration): ImageVector {
    val b = ImageVector.Builder(
        name = "tt_art_${artKey ?: "placeholder"}",
        defaultWidth = 64.dp, defaultHeight = 64.dp, viewportWidth = 64f, viewportHeight = 64f,
    )
    val a = ArtBuilder(b, p)
    when (artKey) {
        "apel" -> a.apel()
        "bola" -> a.bola()
        "kucing" -> a.kucing()
        "mobil" -> a.mobil()
        "gajah" -> a.gajah()
        "buku" -> a.buku()
        "bintang" -> a.bintang()
        "bunga" -> a.bunga()
        "ikan" -> a.ikan()
        "kupu-kupu" -> a.kupuKupu()
        "pisang" -> a.pisang()
        "makan" -> a.makan()
        "minum" -> a.minum()
        "tidur" -> a.tidur()
        "bermain" -> a.bermain()
        "senang" -> a.senang()
        "besar" -> a.besar()
        "kecil" -> a.kecil()
        "merah" -> a.merah()
        else -> a.placeholder()
    }
    return b.build()
}

private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float) =
    "M${cx - rx},${cy}a$rx,$ry 0 1,0 ${2 * rx},0a$rx,$ry 0 1,0 ${-2 * rx},0z"

private fun circle(cx: Float, cy: Float, r: Float) = ellipse(cx, cy, r, r)

/** Tiny SVG-like builder: `fill`, optional `stroke`; [outlined] = the canvas's 2.5 cocoa round outline. */
private class ArtBuilder(val b: ImageVector.Builder, val p: TtIllustrationPalette) {
    fun shape(
        d: String,
        fill: Color? = null,
        stroke: Color? = null,
        width: Float = 2.5f,
        alpha: Float = 1f,
        cap: StrokeCap = StrokeCap.Round,
        join: StrokeJoin = StrokeJoin.Round,
    ) {
        b.addPath(
            pathData = addPathNodes(d),
            fill = fill?.let { SolidColor(it) },
            fillAlpha = alpha,
            stroke = stroke?.let { SolidColor(it) },
            strokeLineWidth = if (stroke != null) width else 0f,
            strokeLineCap = cap,
            strokeLineJoin = join,
        )
    }

    fun outlined(d: String, fill: Color?) = shape(d, fill, p.ink, 2.5f)

    fun apel() {
        outlined("M32 18c-4-4-14-5-18 4-4 9 0 22 8 28 4 3 7 2 10 0 3 2 6 3 10 0 8-6 12-19 8-28-4-9-14-8-18-4z", p.terracotta)
        outlined("M32 18c0-5 1-8 4-10", null)
        outlined("M35 13c4-5 10-5 13-3-3 5-9 6-13 3z", p.forest)
        shape(ellipse(21f, 28f, 2.5f, 5f), p.cream, alpha = 0.8f)
        shape(circle(27f, 34f, 2.2f), p.ink)
        shape(circle(37f, 34f, 2.2f), p.ink)
        outlined("M28 40q4 3 8 0", null)
    }

    fun bola() {
        shape(ellipse(32f, 56f, 16f, 3f), p.sand)
        outlined(circle(32f, 32f, 20f), p.mustard)
        shape("M13 28q19 9 38 0", stroke = p.forest, width = 5f, cap = StrokeCap.Butt)
        shape("M32 12q-10 20 0 40", stroke = p.terracotta, width = 5f, cap = StrokeCap.Butt)
        outlined(circle(32f, 32f, 20f), null)
        // Highlight rotated -30 degrees around (24, 20), as in the SVG transform.
        b.addGroup(rotate = -30f, pivotX = 24f, pivotY = 20f)
        shape(ellipse(24f, 20f, 5f, 3f), p.cream, alpha = 0.85f)
        b.clearGroup()
    }

    fun kucing() {
        outlined("M13 28L15 8L28 18z", p.mustard)
        outlined("M51 28L49 8L36 18z", p.mustard)
        shape("M17 20L18 13L23 17z", p.terracotta)
        shape("M47 20L46 13L41 17z", p.terracotta)
        outlined(ellipse(32f, 35f, 20f, 17f), p.mustard)
        shape("M28 19v5M32 18v6M36 19v5", stroke = p.ochre, width = 2.2f)
        shape(ellipse(24f, 33f, 2.6f, 3.6f), p.ink)
        shape(ellipse(40f, 33f, 2.6f, 3.6f), p.ink)
        shape(circle(25f, 31.5f, 1f), p.cream)
        shape(circle(41f, 31.5f, 1f), p.cream)
        shape("M29.5 39h5l-2.5 3z", p.terracotta, p.ink, 1.5f)
        shape("M32 42q-1.5 3-5 2M32 42q1.5 3 5 2", stroke = p.ink, width = 1.8f)
        shape("M8 37h10M9 43l9-2M56 37H46M55 43l-9-2", stroke = p.ink, width = 1.5f)
        shape(circle(19f, 40f, 3f), p.terracotta, alpha = 0.6f)
        shape(circle(45f, 40f, 3f), p.terracotta, alpha = 0.6f)
    }

    fun mobil() {
        shape("M5 50h54", stroke = p.mint, width = 3f)
        outlined("M7 42v-7c0-3 2-5 5-5h7l6-9h15l8 9h5c3 0 5 2 5 5v7z", p.forest)
        shape("M27 24h6v6H22z", p.sage, p.ink, 2f)
        shape("M37 24h2l5 6h-7z", p.sage, p.ink, 2f)
        shape(circle(19f, 43f, 6f), p.ink)
        shape(circle(19f, 43f, 2.5f), p.cream)
        shape(circle(45f, 43f, 6f), p.ink)
        shape(circle(45f, 43f, 2.5f), p.cream)
        shape(circle(54f, 35f, 2.2f), p.mustard, p.ink, 1.5f)
        shape("M12 34h5", stroke = p.cream, width = 2.5f)
    }

    fun gajah() {
        outlined("M22 18c-11-3-16 7-14 15 2 7 9 9 14 5z", p.mint)
        shape("M19 23c-5 0-7 6-5 9 2 2 5 2 7 0z", p.blush)
        outlined("M28 41v10h6v-7M23 39v11h5", p.sage)
        outlined(ellipse(34f, 29f, 16f, 15f), p.sage)
        outlined("M42 37c0 8 1 14 7 15 3 0 4-3 2-4-3-1-3-5-3-11", p.sage)
        shape(circle(38f, 26f, 2.4f), p.ink)
        shape(circle(38.8f, 25.2f, 0.9f), p.cream)
        shape(circle(45f, 32f, 2.6f), p.terracotta, alpha = 0.6f)
    }

    fun buku() {
        outlined("M7 18v32c9-3 17-2 25 3 8-5 16-6 25-3V18", p.forest)
        outlined("M10 15c8-3 15-2 22 3v32c-7-5-14-6-22-3z", p.cream)
        outlined("M54 15c-8-3-15-2-22 3v32c7-5 14-6 22-3z", p.cream)
        shape("M15 24q6-2 12 1M15 30q6-2 12 1M15 36q6-2 12 1M37 25q6-3 12-1M37 31q6-3 12-1", stroke = p.mint, width = 2.2f)
        shape("M44 14v13l3-2.5 3 2.5V14", p.mustard, p.ink, 2f)
    }

    fun bintang() {
        shape(ellipse(32f, 57f, 14f, 2.5f), p.sand)
        outlined("M32 11L38.2 25.5L53.9 26.9L42 37.2L45.5 52.6L32 44.5L18.5 52.6L22 37.2L10.1 26.9L25.8 25.5z", p.mustard)
        shape(ellipse(26f, 26f, 2f, 3.5f), p.cream, alpha = 0.85f)
        shape(circle(28f, 33f, 1.9f), p.ink)
        shape(circle(36f, 33f, 1.9f), p.ink)
        outlined("M29 38q3 2.5 6 0", null)
    }

    fun bunga() {
        shape(ellipse(32f, 58f, 12f, 2.5f), p.sand)
        shape("M32 32v24", stroke = p.forest, width = 3f)
        outlined("M32 48c-8-1-12-6-12-10 6 0 11 4 12 10z", p.mint)
        outlined(circle(32f, 13f, 7f), p.terracotta)
        outlined(circle(42.5f, 20.6f, 7f), p.terracotta)
        outlined(circle(38.5f, 33f, 7f), p.terracotta)
        outlined(circle(25.5f, 33f, 7f), p.terracotta)
        outlined(circle(21.5f, 20.6f, 7f), p.terracotta)
        outlined(circle(32f, 24f, 6.5f), p.mustard)
        shape(circle(30f, 22.5f, 1.4f), p.ink)
        shape(circle(34f, 22.5f, 1.4f), p.ink)
    }

    fun ikan() {
        shape("M8 54q6-3 12 0t12 0 12 0 12 0", stroke = p.mint, width = 2.5f)
        outlined("M44 32l14-11v22z", p.forest)
        outlined(ellipse(28f, 32f, 19f, 13f), p.mint)
        outlined("M24 20q6-8 14-2", p.sage)
        shape("M30 28q4 4 0 8M36 27q4 5 0 10", stroke = p.forest, width = 2f)
        shape(circle(17f, 29f, 2.6f), p.ink)
        shape(circle(17.8f, 28.2f, 0.9f), p.cream)
        outlined("M11 35q3 2 6 0", null)
    }

    fun kupuKupu() {
        shape("M30 15q-3-7-8-8M34 15q3-7 8-8", stroke = p.ink, width = 2f)
        shape(circle(22f, 7f, 1.8f), p.ink)
        shape(circle(42f, 7f, 1.8f), p.ink)
        outlined(ellipse(20f, 25f, 12f, 10f), p.terracotta)
        outlined(ellipse(44f, 25f, 12f, 10f), p.terracotta)
        outlined(ellipse(22f, 42f, 9f, 8f), p.mustard)
        outlined(ellipse(42f, 42f, 9f, 8f), p.mustard)
        shape(circle(19f, 24f, 3.5f), p.cream, alpha = 0.8f)
        shape(circle(45f, 24f, 3.5f), p.cream, alpha = 0.8f)
        outlined(ellipse(32f, 33f, 3.5f, 15f), p.forest)
    }

    fun pisang() {
        shape(ellipse(34f, 54f, 18f, 3f), p.sand)
        outlined("M14 16c0 22 14 34 40 30 2-1 2-4-1-4-18 2-30-8-33-26z", p.mustard)
        shape("M20 22c3 13 13 21 28 21", stroke = p.ochre, width = 2f)
        outlined("M13 17l-1-6 5-1 3 6z", p.ochre)
        shape("M53 42l3 1", stroke = p.ink, width = 3f)
    }

    /** Makan: a smiling bowl of rice with a spoon and steam. */
    fun makan() {
        shape(ellipse(32f, 57f, 18f, 3f), p.sand)
        shape("M24 17q-3-4 0-8M32 15q-3-4 0-8M40 17q-3-4 0-8", stroke = p.mint, width = 2.2f)
        outlined("M41 30L53 12", null)
        shape("M41 30L53 12", stroke = p.ochre, width = 1.5f)
        outlined("M13 34c2-9 10-13 19-13s17 4 19 13z", p.cream)
        shape(circle(24f, 28f, 1.2f), p.sand)
        shape(circle(31f, 26f, 1.2f), p.sand)
        shape(circle(38f, 29f, 1.2f), p.sand)
        outlined("M9 34h46c0 12-10 20-23 20S9 46 9 34z", p.forest)
        shape(circle(26f, 41f, 2f), p.cream)
        shape(circle(38f, 41f, 2f), p.cream)
        shape("M29 46q3 2 6 0", stroke = p.cream, width = 2f)
        shape(circle(20f, 45f, 2.5f), p.terracotta, alpha = 0.7f)
        shape(circle(44f, 45f, 2.5f), p.terracotta, alpha = 0.7f)
    }

    /** Minum: a glass of water with a straw and bubbles. */
    fun minum() {
        shape(ellipse(32f, 57f, 14f, 3f), p.sand)
        outlined("M37 28L45 5h5", null)
        shape("M37 28L45 5h5", stroke = p.terracotta, width = 1.5f)
        shape("M20.6 24h22.8l-2.6 29H23.2z", p.mint)
        outlined("M17 12h30l-4 43H21z", null)
        shape(circle(27f, 38f, 1.8f), p.cream, alpha = 0.9f)
        shape(circle(35f, 44f, 1.4f), p.cream, alpha = 0.9f)
        shape(circle(29f, 49f, 1.2f), p.cream, alpha = 0.9f)
        shape("M21 15v6", stroke = p.sage, width = 2.5f)
        shape(circle(27f, 30f, 1.8f), p.ink)
        shape(circle(37f, 30f, 1.8f), p.ink)
        shape("M30 34q2 1.5 4 0", stroke = p.ink, width = 1.6f)
    }

    /** Tidur: a sleeping crescent moon with closed eyes and "Z z". */
    fun tidur() {
        outlined("M40 10A22 22 0 1 0 52 46A20 20 0 0 1 40 10z", p.mustard)
        shape("M17 32q3 3 6 0", stroke = p.ink, width = 2f)
        shape("M20 40q3 2 6 0", stroke = p.ink, width = 1.8f)
        shape(circle(15f, 38f, 2.5f), p.terracotta, alpha = 0.6f)
        shape("M44 21h7l-7 8h7", stroke = p.forest, width = 2.2f)
        shape("M53 9h5l-5 6h5", stroke = p.forest, width = 2f)
        shape(circle(10f, 14f, 1.5f), p.ochre)
        shape(circle(57f, 36f, 1.2f), p.ochre)
    }

    /** Bermain: a teddy bear toy. */
    fun bermain() {
        shape(ellipse(32f, 58f, 16f, 3f), p.sand)
        outlined(ellipse(32f, 46f, 13f, 11f), p.mustard)
        shape(ellipse(32f, 47f, 7f, 6f), p.cream)
        outlined(ellipse(18f, 42f, 5f, 4f), p.mustard)
        outlined(ellipse(46f, 42f, 5f, 4f), p.mustard)
        outlined(circle(20f, 14f, 6f), p.mustard)
        outlined(circle(44f, 14f, 6f), p.mustard)
        shape(circle(20f, 14f, 3f), p.terracotta)
        shape(circle(44f, 14f, 3f), p.terracotta)
        outlined(circle(32f, 24f, 13f), p.mustard)
        shape(ellipse(32f, 29f, 5.5f, 4f), p.cream)
        shape(ellipse(32f, 27.5f, 2f, 1.4f), p.ink)
        shape("M30 31q2 1.5 4 0", stroke = p.ink, width = 1.5f)
        shape(circle(27f, 22f, 1.9f), p.ink)
        shape(circle(37f, 22f, 1.9f), p.ink)
        shape(circle(24f, 28f, 2.2f), p.terracotta, alpha = 0.6f)
        shape(circle(40f, 28f, 2.2f), p.terracotta, alpha = 0.6f)
    }

    /** Senang: a big smiling face with happy eyes and small sparkles. */
    fun senang() {
        shape("M8 12l2 4M5 23h4M56 12l-2 4M59 23h-4", stroke = p.ochre, width = 2f)
        outlined(circle(32f, 33f, 21f), p.mustard)
        shape("M21 28q3-4 6 0M37 28q3-4 6 0", stroke = p.ink, width = 2.4f)
        outlined("M21 37q11 13 22 0z", p.terracotta)
        shape(circle(17f, 36f, 3f), p.terracotta, alpha = 0.5f)
        shape(circle(47f, 36f, 3f), p.terracotta, alpha = 0.5f)
        shape(ellipse(24f, 19f, 3f, 2f), p.cream, alpha = 0.8f)
    }

    /** Besar: a big elephant next to a tiny mouse (size comparison). */
    fun besar() {
        shape("M3 57h58", stroke = p.sand, width = 3f)
        b.addGroup(scaleX = 1.08f, scaleY = 1.08f, pivotX = 30f, pivotY = 52f, translationX = -4f)
        gajah()
        b.clearGroup()
        shape(ellipse(55f, 53f, 4.5f, 3f), p.sand, p.ink, 1.5f)
        shape(circle(52f, 49.5f, 1.8f), p.blush, p.ink, 1.2f)
        shape(circle(52.6f, 52.5f, 0.7f), p.ink)
        shape("M59.5 53.5q2 1 1.5 3", stroke = p.ink, width = 1.2f)
    }

    /** Kecil: a tiny ant under a magnifying glass. */
    fun kecil() {
        shape("M41 41L55 55", stroke = p.ink, width = 7f)
        shape("M42 42L54 54", stroke = p.ochre, width = 4f)
        shape(circle(28f, 28f, 17f), p.cream, alpha = 0.9f)
        shape("M21 32l-3 4M25 33v5M29 33l3 4M21 24l-3-3M25 23v-4M30 26l3-4", stroke = p.ink, width = 1.4f)
        shape("M18 23q-3-5-6-5M20 22q0-5 3-7", stroke = p.ink, width = 1.2f)
        shape(circle(19f, 27f, 3f), p.ink)
        shape(circle(25f, 28f, 2.6f), p.ink)
        shape(ellipse(32f, 30f, 4.5f, 3.6f), p.ink)
        shape(circle(18.2f, 26f, 0.8f), p.cream)
        outlined(circle(28f, 28f, 17f), null)
        shape("M17 19q4-6 11-6", stroke = p.mint, width = 2.5f)
    }

    /** Merah: a red paint splash with drops (Art Red, TT-033 review M-1). */
    fun merah() {
        outlined(
            "M42 32Q48.5 39.7 38.5 40.5Q37.7 50.5 30 44Q22.3 50.5 21.5 40.5Q11.5 39.7 18 32Q11.5 24.3 21.5 23.5" +
                "Q22.3 13.5 30 20Q37.7 13.5 38.5 23.5Q48.5 24.3 42 32z",
            p.red,
        )
        outlined(circle(50f, 16f, 3f), p.red)
        outlined(circle(12f, 51f, 2.5f), p.red)
        outlined(circle(51f, 49f, 2f), p.red)
        shape(ellipse(24f, 28f, 2f, 3f), p.cream, alpha = 0.8f)
        shape(circle(27f, 32f, 1.6f), p.ink)
        shape(circle(33f, 32f, 1.6f), p.ink)
        shape("M28 36q2 1.6 4 0", stroke = p.ink, width = 1.6f)
    }

    /** Neutral drawn placeholder (a closed toy box): never an emoji. */
    fun placeholder() {
        shape(ellipse(32f, 54f, 18f, 3f), p.sand)
        outlined("M14 26h36v24H14z", p.sage)
        outlined("M11 18h42v8H11z", p.mint)
        shape("M32 18v32", stroke = p.ink, width = 2f)
    }
}
