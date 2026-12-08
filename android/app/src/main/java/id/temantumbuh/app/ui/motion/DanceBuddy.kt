package id.temantumbuh.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import id.temantumbuh.app.domain.pose.Body
import id.temantumbuh.app.domain.pose.Lm
import id.temantumbuh.app.domain.pose.PoseId
import id.temantumbuh.app.ui.theme.TtIllustration
import kotlin.math.min

/**
 * "Tumbu", the guide character (TT-036): an original round-headed figure drawn from the pose template, so the
 * child sees exactly the pose that is scored. Changes of pose are animated; [bounce] (0..1) bobs it to the beat.
 * Decorative: the screen names the pose in text next to it.
 */
@Composable
internal fun DanceBuddy(pose: PoseId?, modifier: Modifier = Modifier, bounce: Float = 0f) {
    val target = pose?.template ?: STANDING
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target !== to) {
            from = lerpBody(from, to, progress.value)
            to = target
            progress.snapTo(0f)
            progress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        }
    }
    val body = lerpBody(from, to, progress.value)
    val palette = TtIllustration

    Canvas(modifier.clearAndSetSemantics { }) {
        // Template space: x -1.8..1.8, y -2.6..2.0 (hip centre at 0, torso length 1).
        val unit = min(size.width / 3.6f, size.height / 4.6f)
        val ox = size.width / 2
        val oy = size.height / 2 + 0.3f * unit - bounce * 0.12f * unit
        fun p(i: Int) = Offset(ox + body[i].x * unit, oy + body[i].y * unit)
        val groundY = oy + 1.85f * unit + bounce * 0.12f * unit
        drawLine(palette.sand, Offset(ox - 1.3f * unit, groundY), Offset(ox + 1.3f * unit, groundY), strokeWidth = 0.12f * unit, cap = StrokeCap.Round)

        val limb = 0.2f * unit
        // Legs, then shirt, then arms, then head, so arms stay in front of the body.
        listOf(Lm.L_HIP to Lm.L_KNEE, Lm.L_KNEE to Lm.L_ANKLE, Lm.R_HIP to Lm.R_KNEE, Lm.R_KNEE to Lm.R_ANKLE).forEach { (a, b) ->
            drawLine(palette.forest, p(a), p(b), strokeWidth = limb, cap = StrokeCap.Round)
        }
        listOf(Lm.L_ANKLE, Lm.R_ANKLE).forEach { drawCircle(palette.ink, radius = 0.13f * unit, center = p(it)) }
        val shirt = Path().apply {
            moveTo(p(Lm.L_SHOULDER).x, p(Lm.L_SHOULDER).y)
            lineTo(p(Lm.R_SHOULDER).x, p(Lm.R_SHOULDER).y)
            lineTo(p(Lm.R_HIP).x, p(Lm.R_HIP).y)
            lineTo(p(Lm.L_HIP).x, p(Lm.L_HIP).y)
            close()
        }
        drawPath(shirt, palette.mint)
        drawPath(shirt, palette.forest, style = Stroke(width = 0.14f * unit, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        listOf(Lm.L_SHOULDER to Lm.L_ELBOW, Lm.L_ELBOW to Lm.L_WRIST, Lm.R_SHOULDER to Lm.R_ELBOW, Lm.R_ELBOW to Lm.R_WRIST).forEach { (a, b) ->
            drawLine(palette.ochre, p(a), p(b), strokeWidth = limb * 0.9f, cap = StrokeCap.Round)
        }
        listOf(Lm.L_WRIST, Lm.R_WRIST).forEach { drawCircle(palette.blush, radius = 0.14f * unit, center = p(it)) }

        val head = p(Lm.NOSE).let { Offset(it.x, it.y - 0.05f * unit) }
        val r = 0.38f * unit
        drawCircle(palette.mustard, radius = r, center = head)
        drawCircle(palette.ink, radius = r, center = head, style = Stroke(width = 0.07f * unit))
        // Leaf sprout on top.
        drawLine(palette.forest, Offset(head.x, head.y - r), Offset(head.x + 0.12f * unit, head.y - r - 0.22f * unit), strokeWidth = 0.08f * unit, cap = StrokeCap.Round)
        drawCircle(palette.forest, radius = 0.09f * unit, center = Offset(head.x + 0.17f * unit, head.y - r - 0.24f * unit))
        drawCircle(palette.ink, radius = 0.055f * unit, center = Offset(head.x - 0.13f * unit, head.y - 0.06f * unit))
        drawCircle(palette.ink, radius = 0.055f * unit, center = Offset(head.x + 0.13f * unit, head.y - 0.06f * unit))
        drawCircle(palette.terracotta, radius = 0.06f * unit, center = Offset(head.x - 0.24f * unit, head.y + 0.08f * unit))
        drawCircle(palette.terracotta, radius = 0.06f * unit, center = Offset(head.x + 0.24f * unit, head.y + 0.08f * unit))
        drawArc(
            palette.ink, startAngle = 20f, sweepAngle = 140f, useCenter = false,
            topLeft = Offset(head.x - 0.14f * unit, head.y - 0.04f * unit),
            size = androidx.compose.ui.geometry.Size(0.28f * unit, 0.22f * unit),
            style = Stroke(width = 0.05f * unit, cap = StrokeCap.Round),
        )
    }
}

/** Standing with arms down: the resting pose between moves. */
private val STANDING: Body by lazy {
    val t = PoseId.AIRPLANE.template
    val down = mapOf(Lm.L_ELBOW to (0.45f to -0.4f), Lm.R_ELBOW to (-0.45f to -0.4f), Lm.L_WRIST to (0.5f to 0.15f), Lm.R_WRIST to (-0.5f to 0.15f))
    Body(t.points.mapIndexed { i, p -> down[i]?.let { (x, y) -> p.copy(x = x, y = y) } ?: p })
}

private fun lerpBody(a: Body, b: Body, f: Float): Body =
    if (f >= 1f) b else Body(a.points.zip(b.points) { p, q -> p.copy(x = p.x + (q.x - p.x) * f, y = p.y + (q.y - p.y) * f) })
