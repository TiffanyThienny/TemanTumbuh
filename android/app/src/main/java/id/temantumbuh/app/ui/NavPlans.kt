package id.temantumbuh.app.ui

import id.temantumbuh.app.domain.navigation.Routes

/**
 * One navigation step as plain data (TT-032), so the back-stack rules are unit-testable without a NavController.
 * [popUpTo] null means nothing is popped.
 */
data class NavPlan(
    val route: String,
    val popUpTo: String?,
    val inclusive: Boolean = false,
    val singleTop: Boolean = false,
    val saveState: Boolean = false,
    val restoreState: Boolean = false,
)

/** The ways a learning summary (server or local) can be left. */
enum class SummaryExit { LEARN_AGAIN, LEARN_HUB, HOME, HISTORY }

/**
 * How a learning summary is left (TT-032). None of these saves or restores tab state: a summary must never end up
 * in a saved back stack, or a later Home or tab press restores it at once and the tap looks like it did nothing
 * (the TT-029 / TT-032 bug of `navigateTop` used from a summary).
 *
 * - LEARN_AGAIN replaces the summary with a new learning screen of [category] (always a new entry, so a learning
 *   screen still below, for example after the camera practice, is not reused with stale arguments).
 * - LEARN_HUB and HOME drop the whole flow back to Home first; HOME then stays on that Home entry.
 * - HISTORY replaces the summary with the history list.
 */
fun summaryExitPlan(exit: SummaryExit, summaryRoute: String, category: String? = null): NavPlan = when (exit) {
    SummaryExit.LEARN_AGAIN -> NavPlan(Routes.learning(requireNotNull(category) { "category" }), popUpTo = summaryRoute, inclusive = true)
    SummaryExit.LEARN_HUB -> NavPlan(Routes.LEARN, popUpTo = Routes.HOME, singleTop = true)
    SummaryExit.HOME -> NavPlan(Routes.HOME, popUpTo = Routes.HOME, singleTop = true)
    SummaryExit.HISTORY -> NavPlan(Routes.HISTORY, popUpTo = summaryRoute, inclusive = true)
}

/**
 * Bottom-navigation tab press: the tab that is left keeps its stack (saveState), and the chosen tab gets its own
 * stack back. Home is never restored: Home is the root of every stack, so a restore could only bring back
 * screens that were above it (TT-032), never a Home state.
 */
fun tabNavPlan(route: String): NavPlan =
    NavPlan(route, popUpTo = Routes.HOME, singleTop = true, saveState = true, restoreState = route != Routes.HOME)
