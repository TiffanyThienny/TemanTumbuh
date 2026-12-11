package id.temantumbuh.app.ui

import id.temantumbuh.app.ui.access.AiGate
import id.temantumbuh.app.ui.access.ChildGate
import id.temantumbuh.app.ui.marketplace.LocalPublicMedia
import id.temantumbuh.app.ui.marketplace.MaterialMediaScreen
import id.temantumbuh.app.ui.landing.LandingScreen
import id.temantumbuh.app.ui.motion.MotionGameScreen
import id.temantumbuh.app.domain.tracing.TraceCategory
import id.temantumbuh.app.ui.tracing.TracingCategoryScreen
import id.temantumbuh.app.ui.tracing.TracingHomeScreen
import id.temantumbuh.app.ui.tracing.TracingPlayScreen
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import kotlinx.coroutines.launch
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
import id.temantumbuh.app.ui.auth.LegalScreen
import id.temantumbuh.app.ui.auth.LoginScreen
import id.temantumbuh.app.ui.auth.RegisterScreen
import id.temantumbuh.app.ui.auth.VerifyEmailScreen
import id.temantumbuh.app.ui.commerce.*
import id.temantumbuh.app.ui.components.TtNavItem
import id.temantumbuh.app.ui.theme.TtElevation
import id.temantumbuh.app.ui.consultation.*
import id.temantumbuh.app.ui.home.HomeScreen
import id.temantumbuh.app.ui.learning.*
import id.temantumbuh.app.ui.marketplace.*
import id.temantumbuh.app.ui.notifications.NotificationsScreen
import id.temantumbuh.app.ui.simulation.GestureSimulationScreen
import id.temantumbuh.app.ui.simulation.ObjectDetectionScreen
import id.temantumbuh.app.ui.simulation.MyObjectEditScreen
import id.temantumbuh.app.ui.simulation.MyObjectsPlayScreen
import id.temantumbuh.app.ui.simulation.MyObjectsScreen
import id.temantumbuh.app.ui.simulation.ObjectSimulationScreen

import androidx.compose.ui.res.stringResource

/** Bottom-navigation destination; [iconRes] is a bundled Material icon when the core set has none. */
private data class TopItem(val route: String, @StringRes val label: Int, val icon: ImageVector? = null, @DrawableRes val iconRes: Int? = null)

private val topItems = listOf(
    TopItem(Routes.HOME, R.string.nav_home, icon = Icons.Filled.Home),
    TopItem(Routes.LEARN, R.string.nav_learn, iconRes = R.drawable.ic_tt_school),
    // TT-022 D-A: short nav label "Toko"; the screen title, route and API names stay "Marketplace".
    TopItem(Routes.MARKETPLACE, R.string.nav_store, iconRes = R.drawable.ic_tt_store),
    TopItem(Routes.CONSULT, R.string.nav_consult, iconRes = R.drawable.ic_tt_forum),
    TopItem(Routes.ACCOUNT, R.string.nav_account, icon = Icons.Filled.AccountCircle),
)

/** Bottom-navigation (route, label) pairs in display order; exposed for unit tests. */
internal fun bottomNavLabels(): List<Pair<String, Int>> = topItems.map { it.route to it.label }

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
            // Local demo data belongs to the signed-out account (ADR 0017); no-op outside demo mode.
            runCatching { container.demoAccount.onSignedOut() }
            nav.resetForAccountChange(Routes.LOGIN)
            container.forgetAccountChoices()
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
                            label = stringResource(item.label),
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

/**
 * Login, logout and session expiry (TT-030 review M-1): navigate to [route] with an empty back stack and drop the
 * saved tab back stacks (and their ViewModels), so no screen or state of the previous account can be restored by
 * the bottom navigation's restoreState.
 */
private fun NavHostController.resetForAccountChange(route: String) {
    navigate(route) { popUpTo(0) }
    topItems.forEach { clearBackStack(it.route) }
}

/** Signed out (logout or session expiry): forget per-account local choices (review L-3: the selected child). */
private fun AppContainer.forgetAccountChoices() {
    id.temantumbuh.app.ui.access.ChildGateMemory.clear()
    appScope.launch { preferences.setSelectedChildId(null) }
}

private fun NavHostController.navigateTop(route: String) = navigateBy(tabNavPlan(route))

/** Applies a [NavPlan] (TT-032: the back-stack rules live in pure, unit-tested functions). */
private fun NavHostController.navigateBy(plan: NavPlan) = navigate(plan.route) {
    plan.popUpTo?.let { target -> popUpTo(target) { inclusive = plan.inclusive; saveState = plan.saveState } }
    launchSingleTop = plan.singleTop
    restoreState = plan.restoreState
}

@Composable
private fun NavGraph(nav: NavHostController, c: AppContainer, startLoggedIn: Boolean) {
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    // Pop only when the screen asking is still the current one: a double tap on a top-bar back arrow (or a
    // second "Kembali" during the exit transition) would otherwise pop the screen below too, and from a
    // first-level screen it pops the start destination and leaves an empty NavHost (blank screen).
    val backFrom: (NavBackStackEntry) -> () -> Unit = { entry -> { if (nav.currentBackStackEntry?.id == entry.id) nav.popBackStack() } }
    // Account changes reset the whole navigation state (review M-1); toLogin is used after a logout.
    val toHome: () -> Unit = { nav.resetForAccountChange(Routes.HOME) }
    val toLogin: () -> Unit = { nav.resetForAccountChange(Routes.LOGIN); c.forgetAccountChoices() }
    // A deliberate logout returns to the landing page (human request 2026-12-09); a password change still asks
    // to sign in again, and session expiry still opens the login form.
    val toLanding: () -> Unit = { nav.resetForAccountChange(Routes.LANDING); c.forgetAccountChoices() }
    // Leaving a learning summary (TT-029, TT-032). navigateTop() must never be used from a summary: it saves the
    // stack (summary included) and restores it at once, so the tap looked like it did nothing. Summary exits
    // never save or restore state (summaryExitPlan), so a summary can't come back from a saved tab stack either.
    val fromSummary: (SummaryExit, String, String?) -> Unit = { exit, summaryRoute, category ->
        nav.navigateBy(summaryExitPlan(exit, summaryRoute, category))
    }
    val idArg = listOf(navArgument("id") { type = NavType.StringType })

    // TT-040: a signed-out start opens the landing page first; logout returns there too.
    // TT-042: covers in lists and details load through the credential-free client.
    CompositionLocalProvider(LocalPublicMedia provides c.publicMedia) {
    NavHost(nav, startDestination = remember { if (startLoggedIn) Routes.HOME else Routes.LANDING }) {
        composable(Routes.LANDING) {
            LandingScreen(onRegister = { go(Routes.REGISTER) }, onLogin = { go(Routes.LOGIN) })
        }
        composable(Routes.LOGIN) {
            LoginScreen(
                c, onLoggedIn = toHome, onRegister = { go(Routes.REGISTER) },
                // TT-034: an unverified account (403 EMAIL_NOT_VERIFIED) verifies first; a new code is sent once.
                onVerify = { email -> go(Routes.verifyEmail(email, resend = true)) },
            )
        }
        composable(Routes.REGISTER) { e ->
            RegisterScreen(
                c, onRegistered = toHome, onBack = backFrom(e),
                onOpenLegal = { tab -> go(Routes.legal(tab)) },
                // "Sudah punya akun? Masuk" opens Login in place of Register (also when Register came from the landing page).
                onLogin = { nav.navigate(Routes.LOGIN) { popUpTo(Routes.REGISTER) { inclusive = true }; launchSingleTop = true } },
                // Register is replaced by the verify screen: back from there returns to Login (or the landing page).
                onVerify = { email, sent ->
                    val anchor = if (runCatching { nav.getBackStackEntry(Routes.LOGIN) }.isSuccess) Routes.LOGIN else Routes.LANDING
                    nav.navigate(Routes.verifyEmail(email, resend = false, sent = sent)) { popUpTo(anchor); launchSingleTop = true }
                },
            )
        }
        composable(Routes.LEGAL, listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })) { e ->
            LegalScreen(e.arguments?.getInt("tab") ?: 0, backFrom(e))
        }
        composable(
            Routes.VERIFY_EMAIL,
            listOf(
                navArgument("email") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("resend") { type = NavType.BoolType; defaultValue = false },
                navArgument("sent") { type = NavType.BoolType; defaultValue = true },
            ),
        ) { e ->
            val email = e.arguments?.getString("email")?.trim()
            if (email.isNullOrEmpty()) {
                // Never shown without an email: go back to Login.
                LaunchedEffect(Unit) { nav.resetForAccountChange(Routes.LOGIN) }
            } else {
                VerifyEmailScreen(
                    c, email, autoResend = e.arguments?.getBoolean("resend") ?: false, onVerified = toHome, onBack = backFrom(e),
                    emailSent = e.arguments?.getBoolean("sent") ?: true,
                )
            }
        }

        composable(Routes.HOME) { HomeScreen(c, go) }
        // TT-042: every learning menu needs a child learning profile first.
        val addChild = { go(Routes.CHILD_NEW) }
        composable(Routes.LEARN) { ChildGate(c, addChild) { LearningHubScreen(c, go) } }
        composable(Routes.MARKETPLACE) { MarketplaceScreen(c, go) }
        composable(Routes.CONSULT) { ConsultationsScreen(c, go) }
        composable(Routes.ACCOUNT) { AccountScreen(c, go, onLoggedOut = toLanding) }

        composable(
            Routes.LEARNING,
            listOf(
                navArgument("category") { type = NavType.StringType },
                navArgument("item") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { e ->
            val cat = e.arguments?.getString("category").orEmpty()
            ChildGate(c, addChild, backFrom(e)) { LearningScreen(
                c, cat, onExit = backFrom(e),
                onFinished = { sid -> nav.navigate(Routes.summary(sid)) { popUpTo(Routes.LEARNING) { inclusive = true } } },
                startItem = e.arguments?.getString("item"),
                // Demo mode (ADR 0017): no server session exists, so the summary is the local one.
                onLocalFinished = { r -> nav.navigate(Routes.localSummary(cat, r.done, r.seen)) { popUpTo(Routes.LEARNING) { inclusive = true } } },
                onOpenCamera = { go(Routes.OBJECT_CAMERA) },
            ) }
        }
        composable(
            Routes.LOCAL_SUMMARY,
            listOf(
                navArgument("category") { type = NavType.StringType },
                navArgument("done") { type = NavType.IntType },
                navArgument("seen") { type = NavType.IntType },
            ),
        ) { e ->
            LocalSessionSummaryScreen(
                c, e.arguments?.getString("category").orEmpty(), e.arguments?.getInt("done") ?: 0, e.arguments?.getInt("seen") ?: 0,
                onAgain = { cat -> fromSummary(SummaryExit.LEARN_AGAIN, Routes.LOCAL_SUMMARY, cat) },
                onLearnHub = { fromSummary(SummaryExit.LEARN_HUB, Routes.LOCAL_SUMMARY, null) },
                onHome = { fromSummary(SummaryExit.HOME, Routes.LOCAL_SUMMARY, null) },
                onHistory = { fromSummary(SummaryExit.HISTORY, Routes.LOCAL_SUMMARY, null) },
            )
        }
        composable(Routes.SUMMARY, listOf(navArgument("sessionId") { type = NavType.StringType })) { e ->
            SessionSummaryScreen(
                c, e.arguments?.getString("sessionId").orEmpty(),
                onAgain = { cat -> fromSummary(SummaryExit.LEARN_AGAIN, Routes.SUMMARY, cat) },
                onLearnHub = { fromSummary(SummaryExit.LEARN_HUB, Routes.SUMMARY, null) },
                onHome = { fromSummary(SummaryExit.HOME, Routes.SUMMARY, null) },
                onHistory = { fromSummary(SummaryExit.HISTORY, Routes.SUMMARY, null) },
            )
        }
        composable(Routes.HISTORY) { e -> LearningHistoryScreen(c, backFrom(e), go) }
        composable(Routes.HISTORY_ALL) { e -> LearningHistoryAllScreen(c, backFrom(e), go) }
        composable(Routes.LEARN_CATEGORY, listOf(navArgument("category") { type = NavType.StringType })) { e ->
            ChildGate(c, addChild, backFrom(e)) { LearningCategoryScreen(c, e.arguments?.getString("category").orEmpty(), backFrom(e), go) }
        }
        composable(Routes.GESTURE) { e ->
            ChildGate(c, addChild, backFrom(e)) { GestureSimulationScreen(c, backFrom(e)) { sid -> if (sid != null) nav.navigate(Routes.summary(sid)) { popUpTo(Routes.GESTURE) { inclusive = true } } else backFrom(e)() } }
        }
        // TT-040 (ADR 0024): the interactive features open with a Main Ajaib / Tumbuh Lengkap plan or the 3-day trial.
        val plans = { go(Routes.SUBSCRIPTION) }
        composable(Routes.OBJECT_CAMERA) { e ->
            LearnAiGate(c, backFrom(e), plans, addChild) { ObjectDetectionScreen(backFrom(e), onOpenDemo = { go(Routes.OBJECT_SIM) }) }
        }
        composable(Routes.MY_OBJECTS) { e ->
            LearnAiGate(c, backFrom(e), plans, addChild) {
                MyObjectsScreen(
                    backFrom(e), onAdd = { go(Routes.MY_OBJECT_NEW) }, onEdit = { go(Routes.myObjectEdit(it)) },
                    onPlay = { go(Routes.MY_OBJECTS_PLAY) },
                )
            }
        }
        composable(Routes.MY_OBJECT_NEW) { e -> LearnAiGate(c, backFrom(e), plans, addChild) { MyObjectEditScreen(null, backFrom(e)) } }
        composable(Routes.MY_OBJECT_EDIT, idArg) { e -> LearnAiGate(c, backFrom(e), plans, addChild) { MyObjectEditScreen(e.arguments?.getString("id"), backFrom(e)) } }
        composable(Routes.MY_OBJECTS_PLAY) { e ->
            LearnAiGate(c, backFrom(e), plans, addChild) {
                MyObjectsPlayScreen(backFrom(e), onManage = { nav.navigate(Routes.MY_OBJECTS) { popUpTo(Routes.MY_OBJECTS_PLAY) { inclusive = true }; launchSingleTop = true } })
            }
        }
        composable(Routes.MOTION_GAME) { e -> LearnAiGate(c, backFrom(e), plans, addChild) { MotionGameScreen(backFrom(e)) } }
        composable(Routes.TRACING) { e -> LearnAiGate(c, backFrom(e), plans, addChild) { TracingHomeScreen(backFrom(e)) { go(Routes.tracingCategory(it.name)) } } }
        composable(Routes.TRACING_CATEGORY, listOf(navArgument("category") { type = NavType.StringType })) { e ->
            val category = TraceCategory.entries.firstOrNull { it.name == e.arguments?.getString("category") } ?: TraceCategory.LINES
            LearnAiGate(c, backFrom(e), plans, addChild) { TracingCategoryScreen(
                    category, backFrom(e),
                    onOpenLevel = { next -> nav.navigate(Routes.tracingCategory(next.name)) { popUpTo(Routes.TRACING_CATEGORY) { inclusive = true } } },
                ) { go(Routes.tracingPlay(it)) } }
        }
        composable(Routes.TRACING_PLAY, listOf(navArgument("figure") { type = NavType.StringType })) { e ->
            LearnAiGate(c, backFrom(e), plans, addChild) {
                TracingPlayScreen(e.arguments?.getString("figure").orEmpty(), backFrom(e)) { next ->
                    nav.navigate(Routes.tracingPlay(next)) { popUpTo(Routes.TRACING_PLAY) { inclusive = true } }
                }
            }
        }
        composable(Routes.OBJECT_SIM) { e ->
            ObjectSimulationScreen(c, backFrom(e)) { sid ->
                if (sid != null) nav.navigate(Routes.summary(sid)) { popUpTo(Routes.OBJECT_SIM) { inclusive = true } }
                else backFrom(e)()
            }
        }

        composable(Routes.MATERIAL, idArg) { e -> MaterialDetailScreen(c, e.arguments?.getString("id").orEmpty(), backFrom(e), go) }
        composable(
            Routes.MATERIAL_MEDIA,
            listOf(
                navArgument("file") { type = NavType.StringType },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
                navArgument("cover") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { e ->
            MaterialMediaScreen(
                c, e.arguments?.getString("file").orEmpty(), e.arguments?.getString("title").orEmpty(),
                e.arguments?.getString("cover").orEmpty().ifBlank { null }, backFrom(e),
            )
        }
        composable(
            Routes.MATERIAL_PDF,
            listOf(navArgument("file") { type = NavType.StringType }, navArgument("title") { type = NavType.StringType; defaultValue = "" }),
        ) { e ->
            MaterialPdfViewerScreen(
                fileName = e.arguments?.getString("file").orEmpty(),
                title = e.arguments?.getString("title").orEmpty(),
                onBack = backFrom(e),
            )
        }
        composable(Routes.LIBRARY) { e -> LibraryScreen(c, backFrom(e), go) }
        composable(Routes.ORDERS) { e -> OrderHistoryScreen(c, backFrom(e), go) }
        composable(Routes.ORDER, idArg) { e ->
            val fromOrders = nav.previousBackStackEntry?.destination?.route == Routes.ORDERS
            val toHome: () -> Unit = { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME); launchSingleTop = true } }
            val onOrderBack: () -> Unit = if (fromOrders) backFrom(e) else toHome
            if (!fromOrders) androidx.activity.compose.BackHandler(onBack = toHome)
            OrderStatusScreen(c, e.arguments?.getString("id").orEmpty(), onOrderBack) { route ->
                if (!fromOrders && route in setOf(Routes.BOOKINGS, Routes.ORDERS, Routes.SUBSCRIPTION, Routes.LIBRARY)) {
                    nav.navigate(route) { popUpTo(Routes.HOME); launchSingleTop = true }
                } else {
                    go(route)
                }
            }
        }
        composable(Routes.CHECKOUT, listOf(navArgument("type") { type = NavType.StringType }, navArgument("id") { type = NavType.StringType })) { e ->
            CheckoutScreen(c, e.arguments?.getString("type").orEmpty(), e.arguments?.getString("id").orEmpty(), backFrom(e)) { route ->
                nav.navigate(route) { popUpTo(Routes.CHECKOUT) { inclusive = true } }
            }
        }
        composable(Routes.SUBSCRIPTION) { e -> SubscriptionScreen(c, backFrom(e), go) }

        composable(Routes.TEACHER, idArg) { e -> TeacherProfileScreen(c, e.arguments?.getString("id").orEmpty(), backFrom(e), go) }
        composable(Routes.BOOK, listOf(navArgument("teacherId") { type = NavType.StringType }, navArgument("serviceId") { type = NavType.StringType })) { e ->
            BookingScreen(
                c, e.arguments?.getString("teacherId").orEmpty(), e.arguments?.getString("serviceId").orEmpty(), backFrom(e), go,
                // Done state (TT-027 S4): the booking flow screens leave the back stack.
                onOpenSchedule = { nav.navigate(Routes.BOOKINGS) { popUpTo(Routes.TEACHER) { inclusive = true }; launchSingleTop = true } },
                // No saveState here: a later tab switch must not restore the finished booking flow.
                onHome = { nav.navigate(Routes.HOME) { popUpTo(Routes.HOME); launchSingleTop = true } },
            )
        }
        composable(Routes.BOOKINGS) { e ->
            MyBookingsScreen(c, backFrom(e), go, onFindTeacher = { nav.navigate(Routes.CONSULT) { popUpTo(Routes.HOME); launchSingleTop = true } })
        }
        composable(Routes.BOOKING, idArg) { e -> BookingDetailScreen(c, e.arguments?.getString("id").orEmpty(), backFrom(e), go) }
        composable(Routes.RESCHEDULE, idArg) { e -> RescheduleScreen(c, e.arguments?.getString("id").orEmpty(), backFrom(e), go) }
        // TT-031 (ADR 0019): in-app consultation chat; the session ends when the parent leaves it or the app.
        composable(Routes.CONSULTATION_CHAT, idArg) { e -> ConsultationChatScreen(c, e.arguments?.getString("id").orEmpty(), backFrom(e)) }

        composable(Routes.NOTIFICATIONS) { e -> NotificationsScreen(c.notificationRepository, backFrom(e), go) }
        composable(Routes.PROFILE) { e -> ProfileEditScreen(c, backFrom(e)) }
        composable(Routes.PASSWORD) { e -> ChangePasswordScreen(c, backFrom(e), onLoggedOut = toLogin) }
        composable(Routes.NOTIF_PREFS) { e -> NotificationPrefsScreen(c, backFrom(e)) }
        composable(Routes.HELP) { e -> HelpScreen(backFrom(e)) }
        // Local child learning profiles (TT-027 S5, demo mode; ADR 0007 data rules).
        // TT-030/TT-033: demo mode off uses the server profiles; without an ACTIVE subscription "Tambah anak"
        // opens the offer instead (also for the first profile).
        composable(Routes.CHILD_NEW) { e ->
            ChildProfileFormScreen(c, id = null, onBack = backFrom(e), onOpenPremium = {
                nav.navigate(Routes.premium()) { popUpTo(Routes.CHILD_NEW) { inclusive = true } }
            })
        }
        composable(Routes.CHILD_EDIT, idArg) { e ->
            ChildProfileFormScreen(c, id = e.arguments?.getString("id").orEmpty(), onBack = backFrom(e))
        }
        // The `renew` argument (TT-030 locked profiles) is still accepted in the route but no longer used (TT-033).
        composable(Routes.PREMIUM, listOf(navArgument("renew") { type = NavType.BoolType; defaultValue = false })) { e ->
            PremiumOfferScreen(
                c, onBack = backFrom(e),
                onCheckout = { planId -> go(Routes.checkout("SUBSCRIPTION", planId)) },
                // Only after the server reports an ACTIVE subscription: the add-child form replaces the offer.
                onActive = { nav.navigate(Routes.CHILD_NEW) { popUpTo(Routes.PREMIUM) { inclusive = true } } },
            )
        }
    }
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

/** TT-042: the interactive features need a child learning profile first, then a plan or the trial (ADR 0024). */
@Composable
private fun LearnAiGate(c: AppContainer, onBack: () -> Unit, onPlans: () -> Unit, onAddChild: () -> Unit, content: @Composable () -> Unit) {
    ChildGate(c, onAddChild, onBack) { AiGate(c, onBack, onPlans, content) }
}
