package id.temantumbuh.app.ui.simulation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import id.temantumbuh.app.R
import id.temantumbuh.app.domain.detection.ObjectGroup
import id.temantumbuh.app.ui.components.TtPrimaryButton
import id.temantumbuh.app.ui.theme.TtIllustration
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme

// TT-042: shared parts of the camera feature start screens (Tebak Benda, Benda Kesayanganku): a bottom bar that
// keeps the start button within thumb reach, and short picture steps instead of long text.

/** Sticky bottom bar: the "read aloud" switch and one big start button. */
@Composable
internal fun CameraStartBar(sound: Boolean, onSound: (Boolean) -> Unit, startLabel: String, enabled: Boolean = true, onStart: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s3),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = sound, role = Role.Switch, onValueChange = onSound),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(TtSpacing.s2))
                Text(stringResource(R.string.detection_sound), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = sound, onCheckedChange = null)
            }
            TtPrimaryButton(startLabel, onStart, Modifier.fillMaxWidth(), enabled = enabled, leadingIcon = Icons.Filled.PlayArrow)
        }
    }
}

/** Three short picture steps side by side. */
@Composable
internal fun PictureSteps(steps: List<Pair<ImageVector, String>>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        steps.forEachIndexed { i, (icon, text) ->
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(TtSpacing.s3), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(28.dp))
                        Text(
                            "${i + 1}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.primary, CircleShape).padding(horizontal = 6.dp),
                        )
                    }
                    Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Container colour of an object group tile (theme tokens only). */
@Composable
internal fun groupColor(g: ObjectGroup): Color {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    return when (g) {
        ObjectGroup.PEOPLE_ANIMALS -> cs.primaryContainer
        ObjectGroup.FOOD -> c.accentContainer
        ObjectGroup.KITCHEN -> cs.tertiaryContainer
        ObjectGroup.HOME -> cs.secondaryContainer
        ObjectGroup.ELECTRONICS -> c.infoContainer
        ObjectGroup.TOYS_SPORTS -> cs.tertiaryContainer
        ObjectGroup.BAGS_CLOTHES -> c.accentContainer
        ObjectGroup.VEHICLES_STREET -> c.infoContainer
    }
}

/** Small decorative drawing per object group (the tile carries the text). */
@Composable
internal fun ObjectGroupIcon(g: ObjectGroup, modifier: Modifier) {
    val ink = TtIllustration.ink
    Canvas(modifier.clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.06f)
        when (g) {
            ObjectGroup.PEOPLE_ANIMALS -> { // paw
                drawCircle(TtIllustration.terracotta, w * 0.22f, Offset(w * 0.5f, h * 0.64f))
                listOf(0.22f to 0.36f, 0.4f to 0.22f, 0.6f to 0.22f, 0.78f to 0.36f).forEach { (x, y) -> drawCircle(TtIllustration.terracotta, w * 0.1f, Offset(w * x, h * y)) }
            }
            ObjectGroup.FOOD -> { // apple
                drawCircle(TtIllustration.terracotta, w * 0.32f, Offset(w * 0.5f, h * 0.58f))
                drawOval(TtIllustration.forest, Offset(w * 0.52f, h * 0.12f), Size(w * 0.24f, h * 0.14f))
            }
            ObjectGroup.KITCHEN -> { // cup
                drawRoundRect(TtIllustration.forest, Offset(w * 0.2f, h * 0.3f), Size(w * 0.46f, h * 0.48f), CornerRadius(w * 0.08f))
                drawCircle(TtIllustration.forest, w * 0.13f, Offset(w * 0.7f, h * 0.52f), style = stroke)
            }
            ObjectGroup.HOME -> { // house
                drawRect(TtIllustration.cream, Offset(w * 0.24f, h * 0.48f), Size(w * 0.52f, h * 0.36f))
                drawRect(ink, Offset(w * 0.24f, h * 0.48f), Size(w * 0.52f, h * 0.36f), style = Stroke(w * 0.04f))
                drawPath(Path().apply { moveTo(w * 0.14f, h * 0.5f); lineTo(w * 0.5f, h * 0.16f); lineTo(w * 0.86f, h * 0.5f); close() }, TtIllustration.terracotta)
            }
            ObjectGroup.ELECTRONICS -> { // tv
                drawRoundRect(ink, Offset(w * 0.14f, h * 0.24f), Size(w * 0.72f, h * 0.48f), CornerRadius(w * 0.06f))
                drawRect(TtIllustration.mint, Offset(w * 0.2f, h * 0.3f), Size(w * 0.6f, h * 0.36f))
                drawLine(ink, Offset(w * 0.4f, h * 0.84f), Offset(w * 0.6f, h * 0.84f), w * 0.06f)
            }
            ObjectGroup.TOYS_SPORTS -> { // ball
                drawCircle(TtIllustration.ochre, w * 0.34f, Offset(w * 0.5f, h * 0.5f))
                drawLine(ink, Offset(w * 0.16f, h * 0.5f), Offset(w * 0.84f, h * 0.5f), w * 0.04f)
                drawArc(ink, -60f, 120f, false, Offset(w * 0.3f, h * 0.16f), Size(w * 0.4f, h * 0.68f), style = Stroke(w * 0.04f))
            }
            ObjectGroup.BAGS_CLOTHES -> { // bag
                drawRoundRect(TtIllustration.forest, Offset(w * 0.2f, h * 0.36f), Size(w * 0.6f, h * 0.46f), CornerRadius(w * 0.1f))
                drawArc(TtIllustration.forest, 180f, 180f, false, Offset(w * 0.34f, h * 0.16f), Size(w * 0.32f, h * 0.4f), style = stroke)
            }
            ObjectGroup.VEHICLES_STREET -> { // car
                drawRoundRect(TtIllustration.terracotta, Offset(w * 0.1f, h * 0.42f), Size(w * 0.8f, h * 0.28f), CornerRadius(w * 0.08f))
                drawRoundRect(TtIllustration.terracotta, Offset(w * 0.26f, h * 0.24f), Size(w * 0.46f, h * 0.24f), CornerRadius(w * 0.08f))
                drawCircle(ink, w * 0.1f, Offset(w * 0.3f, h * 0.72f))
                drawCircle(ink, w * 0.1f, Offset(w * 0.7f, h * 0.72f))
            }
        }
    }
}
