package id.temantumbuh.app.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.ui.theme.Nunito
import id.temantumbuh.app.ui.theme.TtTheme
import kotlin.math.min

// Drawn illustrations for Beranda (TT-023). They replace the emoji glyphs: every shape is drawn with
// theme colours only (no colour literals, no image assets, no new dependency). All of them are
// decorative: they carry no semantics, and the text next to them says what the element is.
//
// Category illustrations are drawn on a 160 x 96 virtual canvas, scaled uniformly and centred, so
// they keep their proportions at every tile width; the background shape fills the whole area.

/** Component-internal sizes of the Home illustrations (not shared design tokens). */
object HomeArtSize {
    val tileArtHeight = 84.dp
    val wideTileArtWidth = 112.dp
    val wideTileArtHeight = 76.dp
    val heroArtWidth = 104.dp
    val heroArtHeight = 80.dp
    val mark = 40.dp
    val arrowDot = 28.dp
    /** Design A category tile mark (rounded square) and its cartoon. */
    val categoryMark = 36.dp
    val categoryMarkArt = 30.dp
    /** Date block of schedule rows ("RAB / 2 / Des"). */
    val dateBlock = 52.dp
    val skeletonTile = 96.dp
    /** Compact "Lanjutkan belajar" card (TT-034): art area and the play mark. */
    val slimArtWidth = 72.dp
    val slimArtHeight = 56.dp
    val playMark = 40.dp
    /** Alpha of the soft category tint behind a category tile (the art draws the full-colour shape on it). */
    const val TILE_TINT = 0.4f
}

/** Container (background shape), ink (strong accent, icons) and text colour of one category. */
@Immutable
data class CategoryPalette(val container: Color, val ink: Color, val onContainer: Color)

@Composable
fun categoryPalette(code: String?): CategoryPalette {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    return when (code) {
        "NUMBER" -> CategoryPalette(cs.tertiaryContainer, cs.tertiary, cs.onTertiaryContainer)
        "LETTER" -> CategoryPalette(cs.primaryContainer, cs.primary, cs.onPrimaryContainer)
        "VOCABULARY" -> CategoryPalette(c.accentContainer, c.accent, c.onAccentContainer)
        "OBJECT" -> CategoryPalette(c.infoContainer, c.info, c.onInfoContainer)
        else -> CategoryPalette(c.neutralContainer, c.mutedText, cs.onSurface)
    }
}

/** Theme colours the illustrations use, read once in composition. */
@Immutable
private data class ArtInk(
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val secondaryContainer: Color,
    val surface: Color,
    val onSurface: Color,
    val tertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val accent: Color,
    val accentDecor: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val muted: Color,
)

@Composable
private fun artInk(): ArtInk {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    return ArtInk(
        primary = cs.primary, onPrimary = cs.onPrimary, secondary = cs.secondary, secondaryContainer = cs.secondaryContainer,
        surface = cs.surface, onSurface = cs.onSurface, tertiary = cs.tertiary, tertiaryContainer = cs.tertiaryContainer,
        onTertiaryContainer = cs.onTertiaryContainer, accent = c.accent, accentDecor = c.accentDecor,
        accentContainer = c.accentContainer, onAccentContainer = c.onAccentContainer, muted = c.mutedText,
    )
}

/** Maps virtual-canvas units to pixels (uniform scale [k], centred at [ox], [oy]). */
private class Frame(private val ox: Float, private val oy: Float, val k: Float) {
    fun p(x: Float, y: Float) = Offset(ox + x * k, oy + y * k)
    fun d(v: Float) = v * k
    fun size(w: Float, h: Float) = Size(w * k, h * k)
}

private fun DrawScope.frame(w: Float, h: Float): Frame {
    val k = min(size.width / w, size.height / h)
    return Frame((size.width - w * k) / 2f, (size.height - h * k) / 2f, k)
}

/** Draws [text] centred on [center] at [sizePx] (independent of the font scale: it is a drawing). */
private fun DrawScope.glyph(
    m: TextMeasurer, text: String, center: Offset, sizePx: Float, color: Color, weight: FontWeight = FontWeight.ExtraBold,
) {
    val sp = sizePx.toSp()
    val layout = m.measure(
        text,
        TextStyle(
            fontFamily = Nunito, fontWeight = weight, fontSize = sp, lineHeight = sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        ),
    )
    drawText(layout, color, Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f))
}

/** Width of [text] in pixels at [sizePx] (for speech bubbles that hug their word). */
private fun DrawScope.glyphWidth(m: TextMeasurer, text: String, sizePx: Float, weight: FontWeight): Float =
    m.measure(text, TextStyle(fontFamily = Nunito, fontWeight = weight, fontSize = sizePx.toSp())).size.width.toFloat()

/** Learning-category illustration: background shape plus the category motif. */
@Composable
fun CategoryArt(code: String?, modifier: Modifier = Modifier) {
    val palette = categoryPalette(code)
    val ink = artInk()
    val m = rememberTextMeasurer()
    // TT-027: Benda shows the cartoon cat and ball (same drawings as the item list), not generic shapes.
    val cat = rememberVectorPainter(remember { objectArtVector("kucing") })
    val ball = rememberVectorPainter(remember { objectArtVector("bola") })
    Canvas(modifier) {
        backgroundShape(code, palette.container)
        val f = frame(160f, 96f)
        when (code) {
            "NUMBER" -> drawAbacus(f, ink, m)
            "LETTER" -> drawLetterBlocks(f, ink, m)
            "VOCABULARY" -> drawWordBubbles(f, ink, m)
            "OBJECT" -> {
                val catAt = f.p(22f, 6f)
                translate(catAt.x, catAt.y) { with(cat) { draw(f.size(84f, 84f)) } }
                val ballAt = f.p(96f, 30f)
                translate(ballAt.x, ballAt.y) { with(ball) { draw(f.size(58f, 58f)) } }
            }
            else -> drawCircle(ink.muted.copy(alpha = 0.4f), f.d(14f), f.p(80f, 48f))
        }
    }
}

/** Each category has its own background silhouette, so the four tiles are related but not identical. */
private fun DrawScope.backgroundShape(code: String?, color: Color) {
    val w = size.width
    val h = size.height
    val r = 16.dp.toPx()
    when (code) {
        // Arch: soft dome, flat base.
        "NUMBER" -> drawPath(
            Path().apply {
                addRoundRect(
                    RoundRect(
                        Rect(0f, 0f, w, h),
                        topLeft = CornerRadius(w * 0.5f, h * 0.5f), topRight = CornerRadius(w * 0.5f, h * 0.5f),
                        bottomRight = CornerRadius(r), bottomLeft = CornerRadius(r),
                    ),
                )
            },
            color,
        )
        // Tilted soft square, like a play mat.
        "LETTER" -> rotate(-3f) {
            drawRoundRect(color, Offset(w * 0.03f, h * 0.05f), Size(w * 0.94f, h * 0.9f), CornerRadius(r * 1.5f))
        }
        // Speech bubble with a tail.
        "VOCABULARY" -> {
            val tail = 8.dp.toPx()
            drawRoundRect(color, Offset.Zero, Size(w, h - tail), CornerRadius(r * 1.5f))
            drawPath(
                Path().apply {
                    moveTo(w * 0.16f, h - tail - 1f); lineTo(w * 0.1f, h); lineTo(w * 0.32f, h - tail - 1f); close()
                },
                color,
            )
        }
        // Pebble.
        "OBJECT" -> drawRoundRect(color, cornerRadius = CornerRadius(w * 0.3f, h * 0.5f))
        else -> drawRoundRect(color, cornerRadius = CornerRadius(r))
    }
}

/** Angka: a small abacus with 3 + 2 beads and the numeral 5 (the total). */
private fun DrawScope.drawAbacus(f: Frame, ink: ArtInk, m: TextMeasurer) {
    val post = f.d(4f)
    drawLine(ink.tertiary, f.p(18f, 24f), f.p(18f, 80f), post, StrokeCap.Round)
    drawLine(ink.tertiary, f.p(104f, 24f), f.p(104f, 80f), post, StrokeCap.Round)
    listOf(40f, 66f).forEach { y -> drawLine(ink.tertiary.copy(alpha = 0.55f), f.p(18f, y), f.p(104f, y), f.d(3f), StrokeCap.Round) }
    val r = 8f
    fun bead(x: Float, y: Float, fill: Color, outlined: Boolean = false) {
        drawCircle(fill, f.d(r), f.p(x, y))
        if (outlined) drawCircle(ink.tertiary.copy(alpha = 0.5f), f.d(r), f.p(x, y), style = Stroke(f.d(1.5f)))
        else drawCircle(ink.surface.copy(alpha = 0.35f), f.d(2.4f), f.p(x - 2.6f, y - 2.6f))
    }
    bead(33f, 40f, ink.primary); bead(50f, 40f, ink.accentDecor); bead(67f, 40f, ink.surface, outlined = true)
    bead(33f, 66f, ink.accentDecor); bead(50f, 66f, ink.primary)
    glyph(m, "5", f.p(134f, 52f), f.d(60f), ink.onTertiaryContainer)
}

/** Huruf: two wooden letter blocks, a capital and a small letter. */
private fun DrawScope.drawLetterBlocks(f: Frame, ink: ArtInk, m: TextMeasurer) {
    fun block(cx: Float, cy: Float, s: Float, deg: Float, face: Color, depth: Color, letter: String, letterColor: Color) {
        rotate(deg, pivot = f.p(cx, cy)) {
            val topLeft = f.p(cx - s / 2f, cy - s / 2f)
            val corner = CornerRadius(f.d(s * 0.2f))
            drawRoundRect(depth, topLeft + Offset(0f, f.d(5f)), f.size(s, s), corner)
            drawRoundRect(face, topLeft, f.size(s, s), corner)
            glyph(m, letter, f.p(cx, cy), f.d(s * 0.66f), letterColor)
        }
    }
    block(64f, 50f, 48f, -8f, ink.tertiaryContainer, ink.tertiary.copy(alpha = 0.45f), "A", ink.onTertiaryContainer)
    block(114f, 58f, 38f, 7f, ink.surface, ink.primary.copy(alpha = 0.35f), "a", ink.primary)
    drawCircle(ink.primary.copy(alpha = 0.3f), f.d(3.5f), f.p(24f, 24f))
    drawCircle(ink.surface.copy(alpha = 0.85f), f.d(2.5f), f.p(142f, 24f))
}

/** Kosakata: the same word in two languages ("apel" / "apple"), with a small sound mark. */
private fun DrawScope.drawWordBubbles(f: Frame, ink: ArtInk, m: TextMeasurer) {
    val textSize = f.d(18f)
    val pad = 12f
    val h = 30f
    fun bubble(word: String, left: Float?, right: Float?, top: Float, fill: Color, textColor: Color, tailLeft: Boolean): Float {
        val w = glyphWidth(m, word, textSize, FontWeight.Bold) / f.k + pad * 2
        val x = left ?: (right!! - w)
        drawRoundRect(fill, f.p(x, top), f.size(w, h), CornerRadius(f.d(12f)))
        val baseY = top + h - 1f
        val tipY = top + h + 9f
        val xs = if (tailLeft) Triple(x + 10f, x + 6f, x + 24f) else Triple(x + w - 10f, x + w - 6f, x + w - 24f)
        val tail = Path().apply {
            val p1 = f.p(xs.first, baseY); val p2 = f.p(xs.second, tipY); val p3 = f.p(xs.third, baseY)
            moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
        }
        drawPath(tail, fill)
        glyph(m, word, f.p(x + w / 2f, top + h / 2f), textSize, textColor, FontWeight.Bold)
        return x + w
    }
    val firstEnd = bubble("apel", left = 16f, right = null, top = 12f, fill = ink.surface, textColor = ink.onSurface, tailLeft = true)
    bubble("apple", left = null, right = 146f, top = 50f, fill = ink.primary, textColor = ink.onPrimary, tailLeft = false)
    // Sound mark (the app reads every word aloud): three short bars next to the first bubble.
    val x0 = firstEnd + 8f
    listOf(6f, 12f, 8f).forEachIndexed { i, len ->
        val x = x0 + i * 6f
        drawLine(ink.accent, f.p(x, 27f - len / 2f), f.p(x, 27f + len / 2f), f.d(3f), StrokeCap.Round)
    }
}

/** Benda: a ball, a toy block and a cup standing on the floor. */
private fun DrawScope.drawEverydayObjects(f: Frame, ink: ArtInk) {
    drawOval(ink.onSurface.copy(alpha = 0.08f), f.p(22f, 76f), f.size(120f, 9f))
    // Ball with a curved stripe and a highlight.
    val ballC = f.p(50f, 56f)
    val ballR = f.d(24f)
    drawCircle(ink.accentDecor, ballR, ballC)
    clipPath(Path().apply { addOval(Rect(ballC, ballR)) }) {
        val stripe = Path().apply {
            val a = f.p(22f, 44f); val c = f.p(50f, 74f); val b = f.p(78f, 44f)
            moveTo(a.x, a.y); quadraticTo(c.x, c.y, b.x, b.y)
        }
        drawPath(stripe, ink.surface, style = Stroke(f.d(5f)))
    }
    drawCircle(ink.surface.copy(alpha = 0.5f), f.d(4f), f.p(41f, 45f))
    // Toy block.
    drawRoundRect(ink.tertiaryContainer, f.p(84f, 52f), f.size(28f, 28f), CornerRadius(f.d(5f)))
    drawRoundRect(ink.tertiary.copy(alpha = 0.55f), f.p(84f, 52f), f.size(28f, 28f), CornerRadius(f.d(5f)), style = Stroke(f.d(1.5f)))
    drawCircle(ink.tertiary, f.d(4.5f), f.p(98f, 66f))
    // Cup with a handle.
    val cup = Path().apply {
        val a = f.p(118f, 56f); val b = f.p(140f, 56f); val c = f.p(137f, 80f); val d = f.p(121f, 80f)
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
    }
    drawArc(ink.primary, -80f, 160f, false, f.p(133f, 60f), f.size(13f, 14f), style = Stroke(f.d(3.5f)))
    drawPath(cup, ink.primary)
    drawLine(ink.surface.copy(alpha = 0.5f), f.p(121f, 61f), f.p(137f, 61f), f.d(2f), StrokeCap.Round)
}

/** Brand sprout in a pot ("TemanTumbuh": growing together), for the first-session empty state. */
@Composable
fun SproutArt(modifier: Modifier = Modifier) {
    val ink = artInk()
    Canvas(modifier) {
        val f = frame(120f, 100f)
        drawCircle(ink.secondaryContainer, f.d(46f), f.p(60f, 54f))
        drawCircle(ink.tertiaryContainer, f.d(7f), f.p(98f, 16f))
        // Stem and two leaves.
        val stem = Path().apply { val a = f.p(60f, 64f); val c = f.p(57f, 46f); val b = f.p(60f, 30f); moveTo(a.x, a.y); quadraticTo(c.x, c.y, b.x, b.y) }
        drawPath(stem, ink.primary, style = Stroke(f.d(4f), cap = StrokeCap.Round))
        fun leaf(from: Offset, c1: Offset, c2: Offset, tip: Offset, c3: Offset, c4: Offset, color: Color) = drawPath(
            Path().apply {
                moveTo(from.x, from.y); cubicTo(c1.x, c1.y, c2.x, c2.y, tip.x, tip.y); cubicTo(c3.x, c3.y, c4.x, c4.y, from.x, from.y); close()
            },
            color,
        )
        leaf(f.p(59f, 46f), f.p(50f, 32f), f.p(34f, 30f), f.p(26f, 36f), f.p(32f, 48f), f.p(48f, 52f), ink.primary)
        leaf(f.p(61f, 36f), f.p(70f, 20f), f.p(88f, 16f), f.p(96f, 22f), f.p(90f, 36f), f.p(74f, 42f), ink.secondary)
        // Pot.
        val pot = Path().apply { val a = f.p(38f, 70f); val b = f.p(82f, 70f); val c = f.p(76f, 96f); val d = f.p(44f, 96f); moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close() }
        drawPath(pot, ink.accentDecor)
        drawRoundRect(ink.accent, f.p(33f, 62f), f.size(54f, 10f), CornerRadius(f.d(3f)))
    }
}

/**
 * Calm celebration for the end of a learning session (TT-032): a sage disc, a big mustard star with a soft face,
 * the brand sprout leaves and a few confetti dots. Decorative only (the headline next to it says what happened).
 */
@Composable
fun CelebrationArt(modifier: Modifier = Modifier) {
    val ink = artInk()
    Canvas(modifier) {
        val f = frame(160f, 120f)
        drawCircle(ink.secondaryContainer, f.d(54f), f.p(80f, 62f))
        // Confetti: small dots and short streamers around the disc.
        drawCircle(ink.accentDecor, f.d(5f), f.p(22f, 30f))
        drawCircle(ink.primary, f.d(4f), f.p(138f, 24f))
        drawCircle(ink.tertiary, f.d(3.5f), f.p(146f, 82f))
        drawCircle(ink.accentDecor.copy(alpha = 0.7f), f.d(3f), f.p(16f, 92f))
        drawLine(ink.tertiary, f.p(30f, 56f), f.p(38f, 50f), f.d(3f), StrokeCap.Round)
        drawLine(ink.primary.copy(alpha = 0.7f), f.p(124f, 44f), f.p(132f, 50f), f.d(3f), StrokeCap.Round)
        drawLine(ink.accentDecor, f.p(118f, 104f), f.p(126f, 98f), f.d(3f), StrokeCap.Round)
        // Leaves behind the star.
        fun leaf(from: Offset, c1: Offset, c2: Offset, tip: Offset, c3: Offset, c4: Offset, color: Color) = drawPath(
            Path().apply {
                moveTo(from.x, from.y); cubicTo(c1.x, c1.y, c2.x, c2.y, tip.x, tip.y); cubicTo(c3.x, c3.y, c4.x, c4.y, from.x, from.y); close()
            },
            color,
        )
        leaf(f.p(70f, 96f), f.p(58f, 104f), f.p(42f, 100f), f.p(36f, 90f), f.p(46f, 84f), f.p(62f, 86f), ink.primary)
        leaf(f.p(90f, 96f), f.p(102f, 104f), f.p(118f, 100f), f.p(124f, 90f), f.p(114f, 84f), f.p(98f, 86f), ink.secondary)
        // Five-point star (rounded by a stroke in the same colour).
        val star = Path().apply {
            val cx = 80f; val cy = 60f; val outer = 36f; val inner = 16f
            for (i in 0 until 10) {
                val r = if (i % 2 == 0) outer else inner
                val a = Math.toRadians(-90.0 + i * 36.0)
                val pt = f.p(cx + (r * kotlin.math.cos(a)).toFloat(), cy + (r * kotlin.math.sin(a)).toFloat())
                if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
            }
            close()
        }
        drawPath(star, ink.tertiaryContainer)
        drawPath(star, ink.tertiary, style = Stroke(f.d(3f), join = androidx.compose.ui.graphics.StrokeJoin.Round))
        // Friendly face.
        drawCircle(ink.onTertiaryContainer, f.d(2.6f), f.p(73f, 58f))
        drawCircle(ink.onTertiaryContainer, f.d(2.6f), f.p(87f, 58f))
        drawArc(ink.onTertiaryContainer, 20f, 140f, false, f.p(73f, 58f), f.size(14f, 10f), style = Stroke(f.d(2.2f), cap = StrokeCap.Round))
        drawCircle(ink.accentDecor.copy(alpha = 0.5f), f.d(3f), f.p(67f, 66f))
        drawCircle(ink.accentDecor.copy(alpha = 0.5f), f.d(3f), f.p(93f, 66f))
    }
}

/** Small round category mark for compact rows (sessions). */
@Composable
fun CategoryMark(code: String?, modifier: Modifier = Modifier) {
    val palette = categoryPalette(code)
    val ink = artInk()
    val m = rememberTextMeasurer()
    Canvas(modifier) {
        val s = size.minDimension
        val c = center
        drawCircle(palette.container, s / 2f, c)
        when (code) {
            "NUMBER" -> listOf(ink.primary, ink.accentDecor, ink.tertiary).forEachIndexed { i, col ->
                drawCircle(col, s * 0.09f, Offset(c.x + (i - 1) * s * 0.21f, c.y))
            }
            "LETTER" -> glyph(m, "A", c, s * 0.5f, palette.onContainer)
            "VOCABULARY" -> {
                drawRoundRect(ink.surface, Offset(c.x - s * 0.26f, c.y - s * 0.19f), Size(s * 0.52f, s * 0.32f), CornerRadius(s * 0.1f))
                drawPath(Path().apply { moveTo(c.x - s * 0.16f, c.y + s * 0.12f); lineTo(c.x - s * 0.2f, c.y + s * 0.24f); lineTo(c.x - s * 0.04f, c.y + s * 0.12f); close() }, ink.surface)
                (-1..1).forEach { i -> drawCircle(ink.accent, s * 0.035f, Offset(c.x + i * s * 0.12f, c.y - s * 0.03f)) }
            }
            "OBJECT" -> {
                val r = s * 0.22f
                drawCircle(ink.accentDecor, r, c)
                clipPath(Path().apply { addOval(Rect(c, r)) }) {
                    val stripe = Path().apply { moveTo(c.x - r, c.y - r * 0.3f); quadraticTo(c.x, c.y + r * 0.9f, c.x + r, c.y - r * 0.3f) }
                    drawPath(stripe, ink.surface, style = Stroke(s * 0.05f))
                }
            }
            else -> drawCircle(palette.ink.copy(alpha = 0.6f), s * 0.12f, c)
        }
    }
}
