package id.temantumbuh.app.ui.landing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.components.TtPrimaryButton
import id.temantumbuh.app.ui.components.TtSecondaryButton
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtIllustration
import id.temantumbuh.app.ui.theme.TtIllustrationPalette
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import id.temantumbuh.app.ui.theme.TtTypeA

/**
 * First screen for a signed-out parent (TT-040; redesigned after the human's poster, 2026-12-10): puzzle
 * logo (mascots + wordmark) and tagline, a mother guiding her child on a tablet, four puzzle-piece
 * feature cards and a motto, then "Mulai Sekarang" / "Saya sudah punya akun". Warm Nature tokens only
 * (ADR 0016); every drawing is decorative. Long-press the logo to set the server address (TT-046).
 */
@Composable
fun LandingScreen(onRegister: () -> Unit, onLogin: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val art = TtIllustration
    var serverDialog by remember { mutableStateOf(false) }
    if (serverDialog) ServerAddressDialog(onDismiss = { serverDialog = false })
    Column(Modifier.fillMaxSize().background(cs.background)) {
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .drawBehind { cornerBlobs(art) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.statusBarsPadding().widthIn(max = TtSize.contentMaxWidth).fillMaxWidth()
                    .padding(horizontal = TtSpacing.screen),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(TtSpacing.s4))
                // The TemanTumbuh logo (puzzle mascots + wordmark, TT-045 rev 9) is the page title.
                val appName = stringResource(R.string.app_name)
                Image(
                    painterResource(R.drawable.tt_logo_full),
                    contentDescription = appName,
                    modifier = Modifier.fillMaxWidth(0.86f).widthIn(max = 360.dp)
                        .semantics { heading() }
                        .pointerInput(Unit) { detectTapGestures(onLongPress = { serverDialog = true }) },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Rays(Modifier.size(22.dp), flip = false)
                    Text(
                        stringResource(R.string.landing_tagline),
                        style = TtTypeA.tileTitle.copy(fontSize = 18.sp, fontWeight = FontWeight.ExtraBold),
                        color = cs.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = TtSpacing.s2).weight(1f, fill = false),
                    )
                    Rays(Modifier.size(22.dp), flip = true)
                }
                Underline(Modifier.padding(top = TtSpacing.s1).width(170.dp).height(10.dp))
                Spacer(Modifier.height(TtSpacing.s3))
                MotherAndChild(Modifier.fillMaxWidth().height(290.dp))
                Spacer(Modifier.height(TtSpacing.s3))
                PuzzleGrid()
                Spacer(Modifier.height(TtSpacing.s5))
                Surface(shape = CircleShape, color = cs.primary, modifier = Modifier.fillMaxWidth(0.92f)) {
                    Text(
                        stringResource(R.string.landing_motto),
                        style = TtTypeA.tileTitle.copy(fontSize = 17.sp, lineHeight = 24.sp),
                        color = cs.onPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s4),
                    )
                }
                Spacer(Modifier.height(TtSpacing.s6))
            }
        }
        // Actions stay visible at the bottom.
        Surface(color = cs.surface, border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant)) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s3),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
            ) {
                TtPrimaryButton(stringResource(R.string.landing_cta_start), onClick = onRegister, modifier = Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth())
                TtSecondaryButton(stringResource(R.string.landing_cta_login), onClick = onLogin, modifier = Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth())
            }
        }
    }
}

// ---------- decoration ----------

/** Soft sage and mustard blobs in the four corners of the scroll content. */
private fun DrawScope.cornerBlobs(art: TtIllustrationPalette) {
    val w = size.width
    val h = size.height
    val green = art.forest.copy(alpha = 0.22f)
    val yellow = art.mustard.copy(alpha = 0.45f)
    drawPath(Path().apply {
        moveTo(0f, 0f); lineTo(w * 0.42f, 0f)
        cubicTo(w * 0.3f, 60f, w * 0.18f, 150f, 0f, 230f); close()
    }, green)
    drawPath(Path().apply {
        moveTo(w, 0f); lineTo(w * 0.72f, 0f)
        cubicTo(w * 0.78f, 70f, w * 0.9f, 120f, w, 150f); close()
    }, yellow)
    drawCircle(green, radius = w * 0.22f, center = Offset(-w * 0.02f, h - 40f))
    drawCircle(yellow, radius = w * 0.2f, center = Offset(w * 1.02f, h - 20f))
}

private fun star(c: Offset, r: Float): Path = Path().apply {
    for (i in 0 until 10) {
        val rad = if (i % 2 == 0) r else r * 0.45f
        val a = Math.toRadians((-90 + i * 36).toDouble())
        val p = Offset(c.x + (rad * kotlin.math.cos(a)).toFloat(), c.y + (rad * kotlin.math.sin(a)).toFloat())
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

/** Draws [block] in a fixed design space of [dw]×[dh] units, scaled to fit and centred. */
private inline fun DrawScope.design(dw: Float, dh: Float, block: DrawScope.() -> Unit) {
    val s = minOf(size.width / dw, size.height / dh)
    translate(left = (size.width - dw * s) / 2f, top = (size.height - dh * s) / 2f) {
        scale(s, s, pivot = Offset.Zero) { block() }
    }
}

@Composable
private fun Rays(modifier: Modifier, flip: Boolean) {
    val c = TtIllustration.mustard
    Canvas(modifier.clearAndSetSemantics { }) {
        design(22f, 22f) {
            val f = if (flip) -1f else 1f
            val x0 = if (flip) 22f else 0f
            drawLine(c, Offset(x0 + f * 4f, 4f), Offset(x0 + f * 12f, 8f), 3f, StrokeCap.Round)
            drawLine(c, Offset(x0 + f * 3f, 12f), Offset(x0 + f * 12f, 12f), 3f, StrokeCap.Round)
            drawLine(c, Offset(x0 + f * 4f, 19f), Offset(x0 + f * 12f, 16f), 3f, StrokeCap.Round)
        }
    }
}

@Composable
private fun Underline(modifier: Modifier) {
    val c = TtIllustration.mustard
    Canvas(modifier.clearAndSetSemantics { }) {
        val p = Path().apply {
            moveTo(3f, size.height * 0.7f)
            quadraticTo(size.width / 2f, size.height * 0.1f, size.width - 3f, size.height * 0.6f)
        }
        drawPath(p, c, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** A friendly face: eyes, smile, cheeks. */
private fun DrawScope.smiley(c: Offset, r: Float, art: TtIllustrationPalette, openMouth: Boolean = false) {
    drawCircle(art.ink, radius = r * 0.11f, center = Offset(c.x - r * 0.38f, c.y))
    drawCircle(art.ink, radius = r * 0.11f, center = Offset(c.x + r * 0.38f, c.y))
    drawCircle(art.cream, radius = r * 0.04f, center = Offset(c.x - r * 0.35f, c.y - r * 0.04f))
    drawCircle(art.cream, radius = r * 0.04f, center = Offset(c.x + r * 0.41f, c.y - r * 0.04f))
    if (openMouth) {
        val m = Path().apply {
            moveTo(c.x - r * 0.24f, c.y + r * 0.3f)
            quadraticTo(c.x, c.y + r * 0.78f, c.x + r * 0.24f, c.y + r * 0.3f); close()
        }
        drawPath(m, art.ink)
        drawCircle(art.terracotta, radius = r * 0.1f, center = Offset(c.x, c.y + r * 0.5f))
    } else {
        drawArc(
            art.ink, 20f, 140f, useCenter = false, topLeft = Offset(c.x - r * 0.25f, c.y + r * 0.05f), size = Size(r * 0.5f, r * 0.42f),
            style = Stroke(r * 0.09f, cap = StrokeCap.Round),
        )
    }
    drawCircle(art.terracotta.copy(alpha = 0.55f), radius = r * 0.15f, center = Offset(c.x - r * 0.68f, c.y + r * 0.3f))
    drawCircle(art.terracotta.copy(alpha = 0.55f), radius = r * 0.15f, center = Offset(c.x + r * 0.68f, c.y + r * 0.3f))
}

/** A mother in a sage cardigan points at a tablet her son holds; blocks, a toy car and plants around them. */
@Composable
private fun MotherAndChild(modifier: Modifier) {
    val art = TtIllustration
    val hair = TtTheme.colors.onAccentContainer
    val cardigan = art.forest.copy(alpha = 0.55f)
    Canvas(modifier.clearAndSetSemantics { }) {
        design(360f, 300f) {
            // backdrop and ground
            drawCircle(art.sage.copy(alpha = 0.8f), radius = 125f, center = Offset(220f, 150f))
            drawCircle(art.sage.copy(alpha = 0.6f), radius = 90f, center = Offset(100f, 175f))
            drawOval(art.mint, topLeft = Offset(8f, 246f), size = Size(344f, 50f))
            // plants and stars
            fun leaf(x: Float, y: Float, deg: Float, s: Float, c: Color) = rotate(deg, pivot = Offset(x, y)) {
                drawOval(c, topLeft = Offset(x, y - 6f * s), size = Size(30f * s, 12f * s))
            }
            drawLine(art.forest.copy(alpha = 0.5f), Offset(334f, 262f), Offset(322f, 150f), 3f, StrokeCap.Round)
            leaf(326f, 200f, -150f, 1.2f, art.forest.copy(alpha = 0.45f))
            leaf(324f, 175f, -40f, 1.1f, art.forest.copy(alpha = 0.45f))
            leaf(330f, 228f, -30f, 1.2f, art.forest.copy(alpha = 0.45f))
            leaf(30f, 120f, -60f, 1.3f, art.forest.copy(alpha = 0.35f))
            drawPath(star(Offset(52f, 70f), 12f), art.mustard)
            drawPath(star(Offset(300f, 58f), 8f), art.mustard)

            // ---- mother ----
            val back = Path().apply {
                moveTo(90f, 98f); cubicTo(84f, 36f, 176f, 36f, 170f, 98f)
                lineTo(176f, 196f); quadraticTo(152f, 212f, 132f, 200f)
                lineTo(108f, 206f); quadraticTo(86f, 210f, 80f, 192f); close()
            }
            drawPath(back, hair)
            drawPath(Path().apply {
                moveTo(66f, 268f); cubicTo(66f, 178f, 92f, 144f, 130f, 141f)
                cubicTo(168f, 144f, 190f, 178f, 192f, 250f); lineTo(192f, 268f); close()
            }, cardigan)
            drawPath(Path().apply { moveTo(112f, 148f); lineTo(150f, 148f); lineTo(152f, 236f); lineTo(110f, 236f); close() }, art.cream)
            drawOval(art.sand, topLeft = Offset(60f, 246f), size = Size(132f, 34f))
            drawRect(art.blush, topLeft = Offset(122f, 124f), size = Size(16f, 20f))
            drawCircle(art.blush, radius = 34f, center = Offset(130f, 100f))
            drawPath(Path().apply {
                moveTo(95f, 104f); cubicTo(90f, 56f, 170f, 56f, 166f, 104f)
                cubicTo(150f, 80f, 128f, 74f, 112f, 82f); cubicTo(104f, 88f, 99f, 96f, 95f, 104f); close()
            }, hair)
            smiley(Offset(131f, 106f), 26f, art, openMouth = true)
            // pointing arm
            drawLine(cardigan, Offset(166f, 168f), Offset(198f, 194f), 20f, StrokeCap.Round)
            drawCircle(art.blush, radius = 8f, center = Offset(204f, 198f))
            drawLine(art.blush, Offset(204f, 198f), Offset(216f, 200f), 5f, StrokeCap.Round)

            // ---- child ----
            drawPath(Path().apply {
                moveTo(204f, 266f); cubicTo(204f, 204f, 222f, 178f, 250f, 176f)
                cubicTo(280f, 178f, 298f, 204f, 298f, 254f); lineTo(298f, 266f); close()
            }, art.mustard)
            drawRoundRect(art.forest, topLeft = Offset(206f, 240f), size = Size(90f, 26f), cornerRadius = CornerRadius(12f))
            drawCircle(art.cream, radius = 12f, center = Offset(222f, 270f))
            drawCircle(art.cream, radius = 12f, center = Offset(262f, 274f))
            drawRect(art.blush, topLeft = Offset(242f, 162f), size = Size(16f, 18f))
            drawCircle(art.blush, radius = 7f, center = Offset(214f, 140f))
            drawCircle(art.blush, radius = 7f, center = Offset(286f, 140f))
            drawCircle(art.blush, radius = 36f, center = Offset(250f, 136f))
            drawPath(Path().apply {
                moveTo(214f, 134f); cubicTo(208f, 88f, 292f, 86f, 287f, 132f)
                cubicTo(280f, 114f, 264f, 106f, 250f, 112f); cubicTo(238f, 104f, 222f, 112f, 214f, 134f); close()
            }, hair)
            drawPath(Path().apply { moveTo(236f, 100f); lineTo(244f, 86f); lineTo(252f, 100f); close() }, hair)
            drawPath(Path().apply { moveTo(252f, 99f); lineTo(262f, 88f); lineTo(266f, 102f); close() }, hair)
            smiley(Offset(251f, 140f), 28f, art, openMouth = true)

            // ---- tablet ----
            rotate(-8f, pivot = Offset(228f, 212f)) {
                drawRoundRect(art.sand, topLeft = Offset(186f, 184f), size = Size(86f, 58f), cornerRadius = CornerRadius(9f))
                drawRoundRect(art.cream, topLeft = Offset(191f, 189f), size = Size(76f, 48f), cornerRadius = CornerRadius(6f))
                drawRoundRect(green(art), topLeft = Offset(218f, 204f), size = Size(11f, 11f), cornerRadius = CornerRadius(2f))
                drawRoundRect(art.mustard, topLeft = Offset(229f, 205f), size = Size(11f, 11f), cornerRadius = CornerRadius(2f))
            }
            drawCircle(art.blush, radius = 8f, center = Offset(266f, 226f))

            // ---- blocks and car ----
            drawRect(green(art), topLeft = Offset(16f, 236f), size = Size(30f, 30f))
            drawRect(art.mustard, topLeft = Offset(46f, 242f), size = Size(26f, 24f))
            drawRect(art.mustard, topLeft = Offset(22f, 206f), size = Size(38f, 30f))
            drawRect(art.cream, topLeft = Offset(34f, 216f), size = Size(12f, 20f))
            drawPath(Path().apply { moveTo(16f, 208f); lineTo(41f, 182f); lineTo(66f, 208f); close() }, art.terracotta)
            drawRoundRect(art.terracotta, topLeft = Offset(296f, 248f), size = Size(54f, 18f), cornerRadius = CornerRadius(7f))
            drawRoundRect(art.terracotta, topLeft = Offset(306f, 236f), size = Size(30f, 16f), cornerRadius = CornerRadius(6f))
            drawRect(art.cream, topLeft = Offset(311f, 240f), size = Size(9f, 8f))
            drawRect(art.cream, topLeft = Offset(323f, 240f), size = Size(9f, 8f))
            drawCircle(art.ink, radius = 6f, center = Offset(308f, 268f))
            drawCircle(art.ink, radius = 6f, center = Offset(338f, 268f))
        }
    }
}

private fun green(art: TtIllustrationPalette) = art.forest.copy(alpha = 0.6f)

// ---------- puzzle feature cards ----------

/** Rounded card with optional outward knobs (right/bottom) and inward notches (left/top) that interlock. */
private class PuzzleShape(
    private val knobRight: Boolean = false,
    private val knobBottom: Boolean = false,
    private val notchLeft: Boolean = false,
    private val notchTop: Boolean = false,
    private val gap: Dp,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val c = 22.dp.toPx()
        val k = 13.dp.toPx()
        val n = k + 3.dp.toPx()
        val g = gap.toPx() / 2f
        fun circle(x: Float, y: Float, r: Float) = Path().apply { addOval(Rect(Offset(x, y), r)) }
        var p = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(c))) }
        if (knobRight) p = Path.combine(PathOperation.Union, p, circle(size.width + g, size.height / 2f, k))
        if (knobBottom) p = Path.combine(PathOperation.Union, p, circle(size.width / 2f, size.height + g, k))
        if (notchLeft) p = Path.combine(PathOperation.Difference, p, circle(-g, size.height / 2f, n))
        if (notchTop) p = Path.combine(PathOperation.Difference, p, circle(size.width / 2f, -g, n))
        Outline.Generic(p)
    }
}

private enum class PuzzleIcon { CAMERA, BOOK, TEACHER, CHART }

@Composable
private fun PuzzleGrid() {
    val cs = MaterialTheme.colorScheme
    val green = cs.secondaryContainer
    val yellow = TtIllustration.mustard.copy(alpha = 0.5f)
    val gap = 10.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            PuzzleCard(PuzzleIcon.CAMERA, R.string.landing_puzzle_camera, green, PuzzleShape(knobRight = true, knobBottom = true, gap = gap), Modifier.weight(1f))
            PuzzleCard(PuzzleIcon.BOOK, R.string.landing_puzzle_guide, yellow, PuzzleShape(notchLeft = true, knobBottom = true, gap = gap), Modifier.weight(1f))
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            PuzzleCard(PuzzleIcon.TEACHER, R.string.landing_puzzle_consult, yellow, PuzzleShape(notchTop = true, knobRight = true, gap = gap), Modifier.weight(1f))
            PuzzleCard(PuzzleIcon.CHART, R.string.landing_puzzle_progress, green, PuzzleShape(notchLeft = true, notchTop = true, gap = gap), Modifier.weight(1f))
        }
    }
}

@Composable
private fun PuzzleCard(icon: PuzzleIcon, label: Int, tone: Color, shape: Shape, modifier: Modifier) {
    Box(
        modifier.fillMaxHeight().background(tone, shape).semantics(mergeDescendants = true) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s5),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PuzzleArt(icon, Modifier.size(64.dp))
            Spacer(Modifier.height(TtSpacing.s2))
            Text(
                stringResource(label),
                style = TtTypeA.tileTitle.copy(fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PuzzleArt(icon: PuzzleIcon, modifier: Modifier) {
    val art = TtIllustration
    val hair = TtTheme.colors.onAccentContainer
    Canvas(modifier.clearAndSetSemantics { }) {
        design(64f, 64f) {
            when (icon) {
                PuzzleIcon.CAMERA -> {
                    drawRoundRect(art.forest, topLeft = Offset(16f, 12f), size = Size(14f, 8f), cornerRadius = CornerRadius(2f))
                    drawRoundRect(art.cream, topLeft = Offset(6f, 18f), size = Size(52f, 36f), cornerRadius = CornerRadius(8f))
                    drawRoundRect(art.forest, topLeft = Offset(6f, 18f), size = Size(52f, 36f), cornerRadius = CornerRadius(8f), style = Stroke(3f))
                    drawRect(art.forest.copy(alpha = 0.35f), topLeft = Offset(7.5f, 30f), size = Size(49f, 10f))
                    drawCircle(art.forest, radius = 12f, center = Offset(32f, 36f))
                    drawCircle(art.cream, radius = 8f, center = Offset(32f, 36f))
                    drawCircle(art.ink, radius = 4.5f, center = Offset(32f, 36f))
                    drawLine(art.mustard, Offset(52f, 6f), Offset(50f, 12f), 2.5f, StrokeCap.Round)
                    drawLine(art.mustard, Offset(58f, 10f), Offset(54f, 14f), 2.5f, StrokeCap.Round)
                }
                PuzzleIcon.BOOK -> {
                    drawRoundRect(art.mustard, topLeft = Offset(6f, 40f), size = Size(52f, 10f), cornerRadius = CornerRadius(3f))
                    val left = Path().apply { moveTo(32f, 18f); quadraticTo(20f, 12f, 8f, 14f); lineTo(8f, 44f); quadraticTo(20f, 42f, 32f, 48f); close() }
                    val right = Path().apply { moveTo(32f, 18f); quadraticTo(44f, 12f, 56f, 14f); lineTo(56f, 44f); quadraticTo(44f, 42f, 32f, 48f); close() }
                    drawPath(left, art.cream); drawPath(right, art.cream)
                    drawPath(left, art.forest, style = Stroke(2.5f)); drawPath(right, art.forest, style = Stroke(2.5f))
                    listOf(24f, 30f, 36f).forEach { y ->
                        drawLine(art.forest.copy(alpha = 0.5f), Offset(13f, y), Offset(27f, y + 1.5f), 2f, StrokeCap.Round)
                        drawLine(art.forest.copy(alpha = 0.5f), Offset(37f, y + 1.5f), Offset(51f, y), 2f, StrokeCap.Round)
                    }
                }
                PuzzleIcon.TEACHER -> {
                    drawRoundRect(hair, topLeft = Offset(16f, 10f), size = Size(32f, 36f), cornerRadius = CornerRadius(14f))
                    drawPath(Path().apply { moveTo(12f, 64f); cubicTo(12f, 48f, 20f, 42f, 32f, 42f); cubicTo(44f, 42f, 52f, 48f, 52f, 64f); close() }, art.mustard)
                    drawCircle(art.blush, radius = 13f, center = Offset(32f, 26f))
                    drawArc(hair, 180f, 180f, useCenter = true, topLeft = Offset(19f, 12f), size = Size(26f, 18f))
                    drawCircle(art.ink, radius = 4.5f, center = Offset(26.5f, 27f), style = Stroke(1.6f))
                    drawCircle(art.ink, radius = 4.5f, center = Offset(37.5f, 27f), style = Stroke(1.6f))
                    drawLine(art.ink, Offset(31f, 27f), Offset(33f, 27f), 1.6f)
                    drawArc(art.ink, 20f, 140f, useCenter = false, topLeft = Offset(28.5f, 30f), size = Size(7f, 5f), style = Stroke(1.6f, cap = StrokeCap.Round))
                    drawRoundRect(art.forest, topLeft = Offset(22f, 48f), size = Size(20f, 13f), cornerRadius = CornerRadius(2f))
                    drawLine(art.cream, Offset(32f, 49f), Offset(32f, 60f), 1.5f)
                }
                PuzzleIcon.CHART -> {
                    drawRoundRect(art.forest.copy(alpha = 0.6f), topLeft = Offset(8f, 40f), size = Size(12f, 16f), cornerRadius = CornerRadius(3f))
                    drawRoundRect(art.forest.copy(alpha = 0.8f), topLeft = Offset(26f, 30f), size = Size(12f, 26f), cornerRadius = CornerRadius(3f))
                    drawRoundRect(art.forest, topLeft = Offset(44f, 20f), size = Size(12f, 36f), cornerRadius = CornerRadius(3f))
                    drawLine(art.mustard, Offset(8f, 30f), Offset(36f, 14f), 3f, StrokeCap.Round)
                    drawPath(Path().apply { moveTo(38f, 10f); lineTo(30f, 12f); lineTo(36f, 18f); close() }, art.mustard)
                    drawPath(star(Offset(52f, 9f), 7f), art.mustard)
                }
            }
        }
    }
}
