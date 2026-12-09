package id.temantumbuh.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.ui.theme.TtIconSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import id.temantumbuh.app.ui.theme.TtTypeA

// Child-friendly art for the learning screens (TT-045, reference designs 1 and 2): soft mascots, a sky banner
// with clouds and hills, a round "go" arrow and a week tracker. Drawn with theme colours only (no image assets,
// no colour literals, no new dependency). The mascots are decorative: they never carry meaning on their own.

/** Component-internal sizes of the child-friendly art (not shared design tokens). */
object KidArtSize {
    val arrowCircle = 36.dp
    val dayDot = 28.dp
    val weekMedal = 60.dp
    val heroHeight = 176.dp
    val heroMascot = 96.dp
    val heroBuddy = 56.dp
    val feedbackMascot = 56.dp
    val hubMascot = 64.dp
}

/** A friendly round bear (mustard fur, cream muzzle). Decorative. */
@Composable
fun MascotBear(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    val fur = cs.tertiaryContainer
    val inner = c.accentDecor
    val ink = cs.onSurface
    val muzzle = cs.surface
    Canvas(modifier.clearAndSetSemantics { }) {
        val s = size.minDimension / 100f
        fun p(x: Float, y: Float) = Offset(x * s + (size.width - 100 * s) / 2, y * s + (size.height - 100 * s) / 2)
        // ears
        drawCircle(fur, 15 * s, p(24f, 26f)); drawCircle(inner, 8 * s, p(24f, 26f))
        drawCircle(fur, 15 * s, p(76f, 26f)); drawCircle(inner, 8 * s, p(76f, 26f))
        // head
        drawCircle(fur, 36 * s, p(50f, 56f))
        // muzzle
        drawOval(muzzle, topLeft = p(33f, 58f), size = Size(34 * s, 25 * s))
        // eyes with a highlight
        drawCircle(ink, 4.5f * s, p(37f, 49f)); drawCircle(muzzle, 1.5f * s, p(38.5f, 47.5f))
        drawCircle(ink, 4.5f * s, p(63f, 49f)); drawCircle(muzzle, 1.5f * s, p(64.5f, 47.5f))
        // nose and smile
        drawOval(ink, topLeft = p(44.5f, 61f), size = Size(11 * s, 7.5f * s))
        val smile = Path().apply { moveTo(p(43f, 72f).x, p(43f, 72f).y); quadraticTo(p(50f, 78f).x, p(50f, 78f).y, p(57f, 72f).x, p(57f, 72f).y) }
        drawPath(smile, ink, style = Stroke(width = 2.4f * s, cap = StrokeCap.Round))
        // cheeks
        drawCircle(inner.copy(alpha = 0.55f), 5.5f * s, p(27f, 66f))
        drawCircle(inner.copy(alpha = 0.55f), 5.5f * s, p(73f, 66f))
    }
}

/** A small white bunny with long ears. Decorative. */
@Composable
fun MascotBunny(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    val body = cs.surface
    val line = cs.outlineVariant
    val inner = c.accentContainer
    val ink = cs.onSurface
    Canvas(modifier.clearAndSetSemantics { }) {
        val s = size.minDimension / 100f
        fun p(x: Float, y: Float) = Offset(x * s + (size.width - 100 * s) / 2, y * s + (size.height - 100 * s) / 2)
        val earSize = Size(16 * s, 44 * s)
        rotate(-10f, p(38f, 34f)) {
            drawOval(body, topLeft = p(30f, 4f), size = earSize); drawOval(line, topLeft = p(30f, 4f), size = earSize, style = Stroke(1.6f * s))
            drawOval(inner, topLeft = p(34f, 11f), size = Size(8 * s, 30 * s))
        }
        rotate(10f, p(62f, 34f)) {
            drawOval(body, topLeft = p(54f, 4f), size = earSize); drawOval(line, topLeft = p(54f, 4f), size = earSize, style = Stroke(1.6f * s))
            drawOval(inner, topLeft = p(58f, 11f), size = Size(8 * s, 30 * s))
        }
        drawCircle(body, 29 * s, p(50f, 66f)); drawCircle(line, 29 * s, p(50f, 66f), style = Stroke(1.6f * s))
        drawCircle(ink, 3.6f * s, p(40f, 62f)); drawCircle(ink, 3.6f * s, p(60f, 62f))
        drawCircle(inner, 3.2f * s, p(50f, 71f))
        drawCircle(inner.copy(alpha = 0.8f), 4.5f * s, p(33f, 72f)); drawCircle(inner.copy(alpha = 0.8f), 4.5f * s, p(67f, 72f))
    }
}

/** A little round blue bird. Decorative. */
@Composable
fun MascotBird(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    val body = c.infoContainer
    val wing = c.info.copy(alpha = 0.55f)
    val beak = cs.tertiaryContainer
    val ink = cs.onSurface
    val belly = cs.surface
    Canvas(modifier.clearAndSetSemantics { }) {
        val s = size.minDimension / 100f
        fun p(x: Float, y: Float) = Offset(x * s + (size.width - 100 * s) / 2, y * s + (size.height - 100 * s) / 2)
        // tuft
        drawOval(wing, topLeft = p(44f, 12f), size = Size(10 * s, 16 * s))
        drawCircle(body, 34 * s, p(50f, 56f))
        drawOval(belly, topLeft = p(32f, 58f), size = Size(36 * s, 28 * s))
        rotate(-25f, p(20f, 60f)) { drawOval(wing, topLeft = p(8f, 52f), size = Size(26 * s, 16 * s)) }
        rotate(25f, p(80f, 60f)) { drawOval(wing, topLeft = p(66f, 52f), size = Size(26 * s, 16 * s)) }
        drawCircle(ink, 4.2f * s, p(39f, 48f)); drawCircle(belly, 1.4f * s, p(40.5f, 46.5f))
        drawCircle(ink, 4.2f * s, p(61f, 48f)); drawCircle(belly, 1.4f * s, p(62.5f, 46.5f))
        val b = Path().apply { moveTo(p(44f, 55f).x, p(44f, 55f).y); lineTo(p(56f, 55f).x, p(56f, 55f).y); lineTo(p(50f, 63f).x, p(50f, 63f).y); close() }
        drawPath(b, beak)
    }
}

/** Sky, clouds and two soft hills behind a banner's content. */
private fun DrawScope.drawSkyScene(sky: Color, cloud: Color, hillBack: Color, hillFront: Color) {
    drawRect(Brush.verticalGradient(listOf(sky, sky.copy(alpha = 0.35f))))
    fun cloudAt(x: Float, y: Float, r: Float) {
        drawCircle(cloud, r, Offset(x, y)); drawCircle(cloud, r * 0.8f, Offset(x - r * 0.9f, y + r * 0.25f)); drawCircle(cloud, r * 0.75f, Offset(x + r * 0.9f, y + r * 0.3f))
        drawRect(cloud, topLeft = Offset(x - r * 1.5f, y + r * 0.2f), size = Size(r * 3f, r * 0.8f))
    }
    val w = size.width
    val h = size.height
    cloudAt(w * 0.62f, h * 0.18f, h * 0.07f)
    cloudAt(w * 0.9f, h * 0.30f, h * 0.06f)
    val back = Path().apply { moveTo(0f, h * 0.86f); quadraticTo(w * 0.35f, h * 0.66f, w * 0.7f, h * 0.84f); quadraticTo(w * 0.88f, h * 0.74f, w, h * 0.76f); lineTo(w, h); lineTo(0f, h); close() }
    drawPath(back, hillBack)
    val front = Path().apply { moveTo(w * 0.3f, h); quadraticTo(w * 0.65f, h * 0.78f, w, h * 0.88f); lineTo(w, h); close() }
    drawPath(front, hillFront)
}

/** Rounded banner with the sky scene; [content] is laid out on top of it. */
@Composable
fun KidsSkyCard(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    val shape = RoundedCornerShape(24.dp)
    Box(modifier.clip(shape).background(cs.surface)) {
        Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
            drawSkyScene(sky = c.infoContainer, cloud = cs.surface, hillBack = cs.secondaryContainer, hillFront = cs.primaryContainer)
        }
        content()
    }
}

/** Round "go" mark used at the corner of activity tiles (decorative: the tile is the button). */
@Composable
fun ArrowCircle(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.size(KidArtSize.arrowCircle).background(cs.primary, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(TtIconSize.md))
    }
}

/**
 * Week tracker (reference design 1): seven day dots, Monday first. A day with learning activity is a filled
 * sage dot with a check; today without activity is outlined. [labels] are the short day names and
 * [summary] the text equivalent read by TalkBack ("3 hari belajar minggu ini").
 */
@Composable
fun WeekTracker(
    title: String,
    summary: String,
    days: List<Boolean>,
    todayIndex: Int,
    labels: List<String>,
    count: Int,
    countLabel: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.secondaryContainer, contentColor = cs.onSecondaryContainer, shape = RoundedCornerShape(24.dp), modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(TtSpacing.s4).clearAndSetSemantics { contentDescription = "$title. $summary" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                Text(title, style = TtTypeA.rowTitle)
                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                    days.forEachIndexed { i, done ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            val today = i == todayIndex
                            Box(
                                Modifier.size(KidArtSize.dayDot)
                                    .background(if (done) cs.primary else cs.surface, CircleShape)
                                    .then(if (today && !done) Modifier.border(2.dp, cs.primary, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (done) Icon(Icons.Filled.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(TtIconSize.sm))
                            }
                            Spacer(Modifier.size(TtSpacing.s1))
                            Text(
                                labels.getOrElse(i) { "" },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (today) FontWeight.ExtraBold else FontWeight.Normal),
                                maxLines = 1, textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.width(TtSpacing.s3))
            Box(
                Modifier.size(KidArtSize.weekMedal).background(cs.tertiaryContainer, CircleShape).border(3.dp, cs.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(count.toString(), style = TtTypeA.cardTitle, color = cs.onTertiaryContainer)
                    Text(countLabel, style = MaterialTheme.typography.labelSmall, color = cs.onTertiaryContainer, maxLines = 1)
                }
            }
        }
    }
}

/** Mascot next to a short cheer ("Hebat!") and a line of text, for learning feedback (reference design 1). */
@Composable
fun MascotCheer(title: String, text: String, positive: Boolean, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    Surface(
        color = if (positive) c.successContainer else cs.tertiaryContainer.copy(alpha = 0.55f),
        contentColor = if (positive) c.onSuccessContainer else cs.onTertiaryContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(KidArtSize.feedbackMascot)) {
                if (positive) MascotBear(Modifier.fillMaxSize()) else MascotBird(Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f)) {
                Text(title, style = TtTypeA.tileTitle)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
