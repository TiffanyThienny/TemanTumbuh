package id.temantumbuh.app.ui.common

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Number of grid columns that fit [availableWidthDp] (pure, unit-tested).
 *
 * The minimum item width grows with the user's font scale (capped at 2x) so cards with large text
 * fall back to fewer, wider columns instead of clipping. Always at least 1, at most [maxColumns].
 */
fun adaptiveColumns(
    availableWidthDp: Float,
    minItemWidthDp: Float,
    gapDp: Float,
    fontScale: Float = 1f,
    maxColumns: Int = 4,
): Int {
    val itemMin = minItemWidthDp * min(max(fontScale, 1f), 2f)
    val fit = floor((availableWidthDp + gapDp) / (itemMin + gapDp)).toInt()
    return fit.coerceIn(1, max(1, maxColumns))
}
