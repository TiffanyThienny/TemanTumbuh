package id.temantumbuh.app.ui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.R
import id.temantumbuh.app.domain.pose.DanceDirection
import id.temantumbuh.app.domain.pose.DanceLimb
import id.temantumbuh.app.domain.pose.RhythmMove

@Composable
internal fun RhythmMove.label(): String = stringResource(when (limb) {
    DanceLimb.LEFT_HAND -> R.string.rhythm_left_hand
    DanceLimb.RIGHT_HAND -> R.string.rhythm_right_hand
    DanceLimb.LEFT_FOOT -> R.string.rhythm_left_foot
    DanceLimb.RIGHT_FOOT -> R.string.rhythm_right_foot
})

@Composable
internal fun RhythmMove.instruction(): String = stringResource(
    if (direction == DanceDirection.UP) R.string.rhythm_up else R.string.rhythm_down, label(),
)

internal val RhythmMove.arrow: String get() = if (direction == DanceDirection.UP) "↑" else "↓"

@Composable
internal fun BoxScope.RhythmCue(move: RhythmMove, progress: Float, onBeat: Boolean) {
    val align = when (move.limb) {
        DanceLimb.LEFT_HAND -> Alignment.TopStart
        DanceLimb.RIGHT_HAND -> Alignment.TopEnd
        DanceLimb.LEFT_FOOT -> Alignment.BottomStart
        DanceLimb.RIGHT_FOOT -> Alignment.BottomEnd
    }
    val instruction = move.instruction()
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.align(align).padding(12.dp).size(72.dp)
            .background(if (onBeat) colors.primary else colors.surface, CircleShape)
            .border(2.dp, colors.primary, CircleShape)
            .semantics { contentDescription = instruction },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { progress }, modifier = Modifier.size(64.dp), strokeWidth = 3.dp,
            color = if (onBeat) colors.onPrimary else colors.primary,
        )
        Text(move.arrow, style = MaterialTheme.typography.headlineLarge,
            color = if (onBeat) colors.onPrimary else colors.onSurface)
    }
}
