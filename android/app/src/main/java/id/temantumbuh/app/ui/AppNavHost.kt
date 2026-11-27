package id.temantumbuh.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import id.temantumbuh.app.R
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.domain.navigation.DeepLinkParser
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.account.*
import id.temantumbuh.app.ui.auth.LoginScreen
import id.temantumbuh.app.ui.auth.RegisterScreen
import id.temantumbuh.app.ui.commerce.*
import id.temantumbuh.app.ui.components.TtNavItem
import id.temantumbuh.app.ui.theme.TtElevation
import id.temantumbuh.app.ui.consultation.*
import id.temantumbuh.app.ui.home.HomeScreen
import id.temantumbuh.app.ui.learning.*
import id.temantumbuh.app.ui.marketplace.*
import id.temantumbuh.app.ui.notifications.NotificationsScreen
import id.temantumbuh.app.ui.simulation.GestureSimulationScreen
import id.temantumbuh.app.ui.simulation.ObjectSimulationScreen

/** Bottom-navigation destination; [iconRes] is a bundled Material icon when the core set has none. */
private data class TopItem(val route: String, val label: String, val icon: ImageVector? = null, @DrawableRes val iconRes: Int? = null)

private val topItems = listOf(
    TopItem(Routes.HOME, "Beranda", icon = Icons.Filled.Home),
    TopItem(Routes.LEARN, "Belajar", iconRes = R.drawable.ic_tt_school),
    // TT-022 D-A: short nav label "Toko"; the screen title, route and API names stay "Marketplace".
    TopItem(Routes.MARKETPLACE, "Toko", iconRes = R.drawable.ic_tt_store),
    TopItem(Routes.CONSULT, "Konsultasi", iconRes = R.drawable.ic_tt_forum),
    TopItem(Routes.ACCOUNT, "Akun", icon = Icons.Filled.AccountCircle),
)

/** Bottom-navigation (route, label) pairs in display order; exposed for unit tests. */
internal fun bottomNavLabels(): List<Pair<String, String>> = topItems.map { it.route to it.label }

/**
 * @param pendingDeepLink raw `deep_link` from a push notification intent; consumed after login.
 */
@Composable
fun AppNavHost(container: AppContainer, pendingDeepLink: String?, onDeepLinkConsumed: () -> Unit) {
    val nav = rememberNavController()
    val tokens by container.tokenStore.tokens.collectAsState()
    var sessionLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { container.tokenStore.load(); sessionLoaded = true }

    // Refresh token rejected anywhere -> back to login.
    LaunchedEffect(Unit) {
        container.sessionExpired.collect {
            container.authRepository.setUser(null)
            nav.navigate(Routes.LOGIN) { popUpTo(0) }
        }
    }
    // Navigate to a notification deep link once logged in.
    LaunchedEffect(pendingDeepLink, tokens, sessionLoaded) {
        if (sessionLoaded && tokens != null && pendingDeepLink != null) {
            DeepLinkParser.parse(pendingDeepLink)?.let { nav.navigate(it) }
            onDeepLinkConsumed()
        }
    }
    LaunchedEffect(tokens) {
        // Register the FCM token on app start for an existing session (no-op without Firebase).
        if (tokens != null) container.deviceRegistrar.registerCurrentToken()
    }
    if (tokens != null) NotificationPermissionRequest()

    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = currentRoute in topItems.map { it.route }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = TtElevation.level0) {
                    topItems.forEach { item ->
                        val selected = currentRoute == item.route
                        TtNavItem(
                            label = item.label,
                            icon = item.icon ?: ImageVector.vectorResource(item.iconRes!!),
                            selected = selected,
                            // Re-selecting the current tab does nothing (no reload, no extra back-stack entry).
                            onClick = { if (!selected) nav.navigateTop(item.route) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        // consumeWindowInsets: inner TopAppBars and imePadding() must not add the system-bar insets again.
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (!sessionLoaded) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                NavGraph(nav, container, startLoggedIn = tokens != null)
            }
        }
    }
}

private fun NavHostController.navigateTop(route: String) = navigate(route) {
    popUpTo(Routes.HOME) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun NavGraph(nav: NavHostController, c: AppContainer, startLoggedIn: Boolean) {
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    // Pop only when the screen asking is still the current one: a double tap on a top-bar back arrow (or a
    // second "Kembali" during the exit transition) would otherwise pop the screen below too, and from a
    // first-level screen it pops the start destination and leaves an empty NavHost (blank screen).
    val backFrom: (NavBackStackEntry) -> () -> Unit = { entry -> { if (nav.currentBackStackEntry?.id == entry.id) nav.popBackStack() } }
    val toHome: () -> Unit = { nav.navigate(Routes.HOME) { popUpTo(0) } }
    val toLogin: () -> Unit = { nav.navigate(Routes.LOGIN) { popUpTo(0) } }
    val idArg = listOf(navArgument("id") { type = NavType.StringType })

    NavHost(nav, startDestination = remember { if (startLoggedIn) Routes.HOME else Routes.LOGIN }) {
        composable(Routes.LOGIN) { LoginScreen(c, onLoggedIn = toHome, onRegister = { go(Routes.REGISTER) }) }
        composable(Routes.REGISTER) { e -> RegisterScreen(c, onRegistered = toHome, onBack = backFrom(e)) }

        composable(Routes.HOME) { HomeScreen(c, go) }
        composable(Routes.LEARN) { LearningHubScreen(c, go) }
        composable(Routes.MARKETPLACE) { MarketplaceScreen(c, go) }
        composable(Routes.CONSULT) { ConsultationsScreen(c, go) }
        composable(Routes.ACCOUNT) { AccountScreen(c, go, onLoggedOut = toLogin) }

        composable(Routes.LEARNING, listOf(navArgument("category") { type = NavType.StringType })) { e ->
            val cat = e.arguments?.getString("category").orEmpty()
            LearningScreen(c, cat, onExit = backFrom(e), onFinished = { sid -> nav.navigate(Routes.summary(sid)) { popUpTo(Routes.LEARNING) { inclusive = true } } })
        }
        composable(Routes.SUMMARY, listOf(navArgument("sessionId") { type = NavType.StringType })) { e ->
            SessionSummaryScreen(c, e.arguments?.getString("sessionId").orEmpty(), onAgain = { nav.navigateTop(Routes.LEARN) }, onHome = { nav.navigateTop(Routes.HOME) })
        }
        composable(Routes.HISTORY) { e -> LearningHistoryScreen(c, backFrom(e), go) }
        composable(Routes.GESTURE) { e ->
            GestureSimulationScreen(c, backFrom(e)) { sid -> if (sid != null) nav.navigate(Routes.summary(sid)) { popUpTo(Routes.GESTURE) { inclusive = true } } else backFrom(e)() }
        }
        composable(Routes.OBJECT_SIM) { e ->
            ObjectSimulationScreen(c, backFrom(e)) { sid -> if (sid != null) nav.navigate(Routes.summary(sid)) { popUpTo(Routes.OBJECT_SIM) { inclusive = true } } else backFrom(e)() }
        }

        composable(Routes.MATERIAL, idArg) { e -> MaterialDetailScreen(c, e.arguments?.getString("id").orEmpty(), backFrom(e), go) }
        composable(Routes.LIBRARY) { e -> LibraryScreen(c, backFrom(e), go) }
        composable(Routes.ORDERS) { e -> OrderHistoryScreen(c, backFrom(e), go) }
        composable(Routes.ORDER, idArg) { e -> OrderStatusScreen(c, e.arguments?.getString("id").orEmpty(), backFrom(e), go) }
        composable(Routes.CHECKOUT, listOf(navArgument("type") { type = NavType.StringType }, navArgument("id") { type = NavType.StringType })) { e ->
            CheckoutScreen(c, e.arguments?.getString("type").orEmpty(), e.arguments?.getString("id").orEmpty(), backFrom(e)) { route ->
                nav.navigate(route) { popUpTo(Routes.CHECKOUT) { inclusive = true } }
            }
        }
        composable(Routes.SUBSCRIPTION) { e -> SubscriptionScreen(c, backFrom(e), go) }

        composable(Routes.TEACHER, idArg) { e -> TeacherProfileScreen(c, e.arguments?.getString("id").orEmpty(), backFrom(e), go) }
        composable(Routes.BOOK, listOf(navArgument("teacherId") { type = NavType.StringType }, navArgument("serviceId") { type = NavType.StringType })) { e ->
            BookingScreen(c, e.arguments?.getString("teacherId").orEmpty(), e.arguments?.getString("serviceId").orEmpty(), backFrom(e), go)
        }
        composable(Routes.BOOKINGS) { e -> MyBookingsScreen(c, backFrom(e), go) }
        composable(Routes.BOOKING, idArg) { e -> BookingDetailScreen(c, e.arguments?.getString("id").orEmpty(), backFrom(e), go) }

        composable(Routes.NOTIFICATIONS) { e -> NotificationsScreen(c.notificationRepository, backFrom(e), go) }
        composable(Routes.PROFILE) { e -> ProfileEditScreen(c, backFrom(e)) }
        composable(Routes.PASSWORD) { e -> ChangePasswordScreen(c, backFrom(e), onLoggedOut = toLogin) }
        composable(Routes.NOTIF_PREFS) { e -> NotificationPrefsScreen(c, backFrom(e)) }
        composable(Routes.HELP) { e -> HelpScreen(backFrom(e)) }
    }
}

@Composable
private fun NotificationPermissionRequest() {
    if (Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { /* in-app list works either way */ }
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
