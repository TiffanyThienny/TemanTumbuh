package id.temantumbuh.app.ui.theme

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// Non-colour design tokens (docs/design/design-system.md section 3, tokens.md section (a)).
// Screens use these instead of dp literals.

/** 4-pt spacing scale: s1 = 4dp … s16 = 64dp. Screen padding s4 (learning s5), card padding s4, card gap s3. */
object TtSpacing {
    val s0 = 0.dp
    val s1 = 4.dp
    val s2 = 8.dp
    val s3 = 12.dp
    val s4 = 16.dp
    val s5 = 20.dp
    val s6 = 24.dp
    val s8 = 32.dp
    val s10 = 40.dp
    val s12 = 48.dp
    val s16 = 64.dp

    val screen = s4
    val learningScreen = s5
    val cardPadding = s4
    val cardGap = s3
    val fieldGap = s4
}

/** Corner radius: xs tags/focus, sm menus, md buttons/inputs, lg cards, xl dialogs/sheets/learning tiles. */
object TtRadius {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

/** Shadow elevation (tonal elevation is always 0: surfaceTint is transparent). */
object TtElevation {
    val level0 = 0.dp
    val level1 = 1.dp   // cards
    val level2 = 3.dp   // sticky bars, menus
    val level3 = 6.dp   // dialogs, bottom sheets, snackbars
}

object TtBorderWidth {
    val hairline = 1.dp  // cards, dividers, inputs
    val strong = 2.dp    // focus ring, selected card, active filter chip, spinner stroke
    val simulation = 1.5.dp // dashed "Simulasi AI · Mode Demo" outline
    val indicator = 4.dp    // unread bar on notification rows
}

object TtIconSize {
    val xs = 12.dp           // badge leading icon
    val sm = 16.dp           // inline with caption text
    val md = 20.dp           // buttons, inputs, inline spinners
    val lg = 24.dp           // navigation, app bars, list items
    val xl = 32.dp           // empty/error states, statistic cards
    val illustration = 96.dp // empty states, payment result
}

/** Minimum component sizes. Text containers only ever use heightIn(min = …) so font scaling never clips. */
object TtSize {
    val minTouch = 48.dp
    val buttonHeight = 48.dp
    val inputHeight = 56.dp
    val chipHeight = 40.dp
    val listItemMin = 56.dp
    val listItemLarge = 72.dp
    val bottomNav = 80.dp
    val topBar = 64.dp
    val badgeHeight = 24.dp
    val learningControl = 64.dp
    val learningChoice = 72.dp
    val captureButton = 72.dp
    val learningTileMin = 120.dp
    /** Featured cards in a horizontal row take [featuredCardFraction] of the row width, capped here. */
    val featuredCardMaxWidth = 280.dp
    const val featuredCardFraction = 0.8f
    /** Minimum product-card width for the adaptive marketplace grid (scaled with font size). */
    val productCardMinWidth = 156.dp
    /** Minimum learning-tile width for the adaptive learning grids (scaled with font size). */
    val learningTileMinWidth = 128.dp
    /** Max readable width of single-column content on tablets / landscape. */
    val contentMaxWidth = 720.dp
    val unreadDot = 8.dp
    val avatar = 48.dp
    val formMaxWidth = 480.dp
    val dialogMaxWidth = 560.dp
}

/** Motion durations in ms (design-system section 3). Nothing on a user action runs longer than [slow]. */
object TtMotion {
    const val fast = 120
    const val base = 200
    const val slow = 300
    const val shimmer = 1200
}

/**
 * True when the user turned animations off ("Remove animations" / animator duration scale 0).
 * Animations added in the ui package must then switch to an instant change or a fade.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        isReducedMotion(
            runCatching {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            }.getOrDefault(1f),
        )
    }
}

/** Pure helper (unit-tested): animator scale 0 means "Remove animations". */
fun isReducedMotion(animatorScale: Float): Boolean = animatorScale == 0f
