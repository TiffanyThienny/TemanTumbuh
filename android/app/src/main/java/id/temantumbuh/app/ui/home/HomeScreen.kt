package id.temantumbuh.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.DateSort
import id.temantumbuh.app.data.demo.DemoFilters
import id.temantumbuh.app.data.demo.LearningHistoryEntry
import id.temantumbuh.app.data.demo.MergedBooking
import id.temantumbuh.app.data.demo.MergedSubscription
import id.temantumbuh.app.data.demo.ProgressStatus
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.formatDate
import id.temantumbuh.app.domain.formatTime
import id.temantumbuh.app.domain.learning.nextItemKey
import id.temantumbuh.app.domain.model.LearningContent
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.domain.parseInstant
import id.temantumbuh.app.ui.common.adaptiveColumns
import id.temantumbuh.app.ui.consultation.dateBlock
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.learning.LEARNING_CODES
import id.temantumbuh.app.ui.learning.activityCount
import id.temantumbuh.app.ui.learning.childLabel
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

/** Number of independent server requests on Home (me, catalogue, subscription, bookings, history, unread). */
const val HOME_SECTIONS = 6

data class HomeState(
    val loading: Boolean = true,
    val offline: Boolean = false,
    val userName: String? = null,
    /** Server subscription, or a running simulated monthly period in demo mode. */
    val subscription: MergedSubscription? = null,
    /** Upcoming bookings (server + simulated), soonest first. */
    val upcoming: List<MergedBooking> = emptyList(),
    /** Learning history (server sessions + local progress), newest first. */
    val history: List<LearningHistoryEntry> = emptyList(),
    val unread: Int = 0,
    val failedSections: Int = 0,
    /** The subscription request failed: do not claim "Belum berlangganan". */
    val subscriptionFailed: Boolean = false,
    /** The sessions request failed: do not claim this is the first session. */
    val sessionsFailed: Boolean = false,
    val bookingsFailed: Boolean = false,
    /** Materi Saya count (server + simulated); null when unknown. */
    val libraryCount: Int? = null,
    /** Published materials in the shop; null when unknown. */
    val catalogTotal: Int? = null,
    val contents: Map<String, List<LearningContent>> = emptyMap(),
    /** Demo mode: local progress of the selected child per category and content key. */
    val statuses: Map<String, Map<String, ProgressStatus>> = emptyMap(),
    val children: List<ChildProfileView> = emptyList(),
    val selectedChildId: String? = null,
    val demoMode: Boolean = false,
    /** Loading the child profiles failed: show a retry instead of inviting to add one (TT-031 review L7). */
    val childrenFailed: Boolean = false,
    /** A refused child selection (e.g. a profile deleted meanwhile), shown until dismissed. */
    val childError: UiText? = null,
) {
    /** Every request failed: show the full error view instead of an empty dashboard. */
    val allFailed: Boolean get() = failedSections >= HOME_SECTIONS
    val selectedChild: ChildProfileView? get() = children.firstOrNull { it.profile.id == selectedChildId }
}

/** Booking statuses that still belong on "Jadwal konsultasi" (pure). */
private val INACTIVE_BOOKING = setOf("CANCELLED", "REJECTED", "EXPIRED", "COMPLETED", "NO_SHOW")

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    // The stored account name is known before the first request, so the greeting does not flicker.
    private val _state = MutableStateFlow(HomeState(userName = c.authRepository.currentUser.value?.name, demoMode = c.demo.enabled))
    val state: StateFlow<HomeState> = _state

    init { load() }

    fun load(showLoading: Boolean = true) {
        if (showLoading) _state.value = _state.value.copy(loading = true)
        viewModelScope.launch {
            val me = async { c.authRepository.refreshMe() }
            val catalog = async { c.catalogRepository.materials(null, null, null, 1) }
            val sub = async { c.demo.commerce.currentSubscription() }
            val bookings = async { c.demo.bookings.bookings("upcoming") }
            val history = async { c.demo.learning.history() }
            val unread = async { c.notificationRepository.unreadCount() }
            val library = async { c.demo.library.items() }
            val contents = LEARNING_CODES.map { code -> async { code to c.learningRepository.contents(code).getOrNull()?.data } }

            val childrenResult = c.demo.children.load()
            val children = childrenResult.getOrDefault(emptyList())
            val selectedId = c.demo.children.selectedId()
            val marks = c.demo.learning.progress(selectedId)
            val b = bookings.await()
            val h = history.await()
            val lib = library.await()
            val errors = listOf(
                me.await().exceptionOrNull(), catalog.await().exceptionOrNull(), sub.await().exceptionOrNull(),
                b.serverError, h.serverError, unread.await().exceptionOrNull(),
            )
            _state.value = HomeState(
                loading = false,
                offline = (errors + lib.serverError).any { it is AppError.Offline },
                userName = me.await().getOrNull()?.name ?: c.authRepository.currentUser.value?.name,
                subscription = sub.await().getOrNull(),
                upcoming = DemoFilters.sortByDate(
                    b.items.filter { it.booking.status !in INACTIVE_BOOKING }, DateSort.OLDEST_FIRST,
                ) { parseInstant(it.booking.startAt) }.take(2),
                history = DemoFilters.sortByDate(h.items, DateSort.NEWEST_FIRST) { parseInstant(it.at) },
                unread = unread.await().getOrDefault(0),
                failedSections = errors.count { it != null },
                subscriptionFailed = sub.await().isFailure,
                sessionsFailed = h.serverError != null,
                bookingsFailed = b.serverError != null,
                libraryCount = if (lib.serverOk || lib.items.isNotEmpty()) lib.items.size else null,
                catalogTotal = catalog.await().getOrNull()?.total,
                contents = contents.awaitAll().mapNotNull { (k, v) -> v?.let { k to it } }.toMap(),
                statuses = marks.groupBy { it.categoryCode }.mapValues { (_, l) -> l.associate { it.contentKey to it.status } },
                children = children,
                selectedChildId = selectedId,
                demoMode = c.demo.enabled,
                childrenFailed = childrenResult.isFailure,
                childError = _state.value.childError,
            )
        }
    }

}

/** Headline of the "continue learning" area; never claims a first session when the history did not load (pure). */
fun continueLearningTitle(hasLastSession: Boolean, sessionsFailed: Boolean): UiText = UiText.res(
    when {
        hasLastSession -> R.string.continue_learning
        sessionsFailed -> R.string.lets_learn
        else -> R.string.lets_learn_first
    },
)

/** Supporting line of the Langganan row when there is no active subscription to show (pure). */
fun homeSubscriptionText(failed: Boolean): UiText = UiText.res(if (failed) R.string.home_sub_failed else R.string.home_sub_none)

/** First name for the greeting, or the friendly fallback (pure, unit-tested). */
fun greetingName(name: String?): UiText =
    name?.trim()?.split(' ')?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { UiText.raw(it) } ?: UiText.res(R.string.parent_fallback)

/** Container colours for learning tiles (yellow, green, terracotta, blue), all AA with onSurface text. */
@Composable
fun learningTileColor(index: Int): Color = listOf(
    MaterialTheme.colorScheme.tertiaryContainer,
    MaterialTheme.colorScheme.primaryContainer,
    TtTheme.colors.accentContainer,
    TtTheme.colors.infoContainer,
)[Math.floorMod(index, 4)]

private val HOME_CODES = HOME_CATEGORIES.map { it.code }.toSet()

/** Newest history entry of one of the four learning categories (history is newest first) (pure). */
fun homeHero(history: List<LearningHistoryEntry>): LearningHistoryEntry? =
    history.firstOrNull { it.categoryCodes.firstOrNull() in HOME_CODES }

/** Small mark text of a category tile ("5", "Aa", "Kt"); Benda uses the cartoon instead. */
fun categoryMarkText(code: String): String = when (code) {
    "NUMBER" -> "5"
    "LETTER" -> "Aa"
    "VOCABULARY" -> "Kt"
    else -> ""
}

@Composable
fun HomeScreen(container: AppContainer, navigate: (String) -> Unit) {
    val vm = viewModel { HomeViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    // "Now" for the greeting and relative times; refreshed on every (re)load.
    val now = remember(s.loading) { ZonedDateTime.now(JAKARTA) }
    val listState = rememberLazyListState()
    var resumed by remember { mutableStateOf(false) }
    // Returning from learning or a simulated purchase: refresh quietly (no skeleton).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (resumed) vm.load(showLoading = false); resumed = true }

    Column(Modifier.fillMaxSize()) {
        // TT-040: the badge follows the shared unread count, which drops as soon as a notification is read.
        val unread by container.notificationRepository.unread.collectAsStateWithLifecycle()
        HomeHeader(s.userName, unread, now, scrolled = !s.loading && listState.canScrollBackward) { navigate(Routes.NOTIFICATIONS) }
        when {
            s.loading -> HomeSkeleton()
            s.allFailed -> ErrorView(stringResource(R.string.home_load_failed), s.offline, { vm.load() })
            else -> {
                if (s.offline) OfflineBanner()
                HomeContent(s, now, listState, navigate, onRetry = { vm.load() })
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------------------------

private val ID = Locale("id", "ID")

/**
 * Personal header: today's date, a time-of-day greeting with the parent's first name, and the
 * notification bell. It stays in place and gets a hairline once the content scrolls under it.
 */
@Composable
private fun HomeHeader(name: String?, unread: Int, now: ZonedDateTime, scrolled: Boolean, onBell: () -> Unit) {
    val divider = MaterialTheme.colorScheme.outlineVariant
    // At large font scales the fixed header must not eat the screen: drop the date and use a smaller heading.
    val showDate = LocalDensity.current.fontScale <= 1.3f
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind { if (scrolled) drawLine(divider, Offset(0f, size.height), Offset(size.width, size.height), 1f) }
            .padding(start = TtSpacing.learningScreen, end = TtSpacing.learningScreen, top = TtSpacing.s4, bottom = TtSpacing.s3),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(end = TtSpacing.s3)) {
            Text(
                stringResource(R.string.greeting_line, timeGreeting(now.hour).asString(), greetingName(name).asString()),
                style = if (showDate) TtTypeA.screenTitle else MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            // TT-045 (reference design 1): a short friendly line under the greeting instead of the date.
            if (showDate) {
                Text(stringResource(R.string.home_subtitle), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
        ) { NotificationBell(unread, onBell) }
    }
}

@Composable
fun NotificationBell(unread: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.sizeIn(minWidth = TtSize.minTouch, minHeight = TtSize.minTouch)) {
        BadgedBox(
            badge = {
                if (unread > 0) Badge(containerColor = TtTheme.colors.accent, contentColor = TtTheme.colors.onAccent) {
                    Text(if (unread > 99) "99+" else unread.toString(), textAlign = TextAlign.Center)
                }
            },
        ) {
            Icon(Icons.Filled.Notifications, contentDescription = if (unread > 0) pluralStringResource(R.plurals.notifications_unread, unread, unread) else stringResource(R.string.notifications))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Content
// ---------------------------------------------------------------------------------------------

@Composable
private fun HomeContent(
    s: HomeState,
    now: ZonedDateTime,
    listState: LazyListState,
    navigate: (String) -> Unit,
    onRetry: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            // Max readable width on tablets / landscape; full width on phones.
            modifier = Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxSize(),
            contentPadding = PaddingValues(start = TtSpacing.learningScreen, end = TtSpacing.learningScreen, top = TtSpacing.s1, bottom = TtSpacing.s8),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
        ) {
            if (s.failedSections > 0) {
                item(key = "partial") { TtBanner(stringResource(R.string.home_partial), BadgeTone.WARNING, actionLabel = stringResource(R.string.action_retry), onAction = onRetry, live = true) }
            }
            // TT-034: no child-profile row on Beranda; the profile used for learning is chosen on Akun (profile tiles).
            item(key = "kids-hero") { KidsHero(s, navigate) }
            item(key = "hero") { ContinueLearning(s, now, navigate) }
            item(key = "categories") {
                // TT-034: the "Simulasi AI · Mode Demo" badge is not shown on Beranda; the Tebak Benda screen keeps
                // the label and the disclaimer (CLAUDE.md).
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    TtSectionLabel(stringResource(R.string.learning_activities), Modifier.padding(top = TtSpacing.s2))
                    CategoryGrid(s, navigate)
                }
            }
            item(key = "week") {
                val today = now.toLocalDate()
                val days = weekLearningDays(s.history, today)
                val count = days.count { it }
                WeekTracker(
                    title = stringResource(R.string.week_title),
                    summary = stringResource(R.string.week_summary, count),
                    days = days,
                    todayIndex = weekdayIndex(today),
                    labels = shortWeekdayNames(),
                    count = count,
                    countLabel = stringResource(R.string.week_days_label),
                    modifier = Modifier.padding(top = TtSpacing.s2),
                )
            }
            item(key = "bookings") {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    TtSectionLabel(stringResource(R.string.consultation_schedule), Modifier.padding(top = TtSpacing.s2))
                    BookingsGroup(s, navigate)
                }
            }
            item(key = "materials") {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    TtSectionLabel(stringResource(R.string.materials_and_subscription), Modifier.padding(top = TtSpacing.s2))
                    MaterialsGroup(s, navigate)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Lanjutkan belajar
// ---------------------------------------------------------------------------------------------

/**
 * Child-friendly banner (TT-045, reference design 1): sky, clouds and hills with the bear and bunny mascots, a
 * short invitation that names the selected child, and one button to the learning activities.
 */
@Composable
private fun KidsHero(s: HomeState, navigate: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val child = s.children.firstOrNull { it.profile.id == s.selectedChildId }?.profile?.nickname
    KidsSkyCard(Modifier.fillMaxWidth().heightIn(min = KidArtSize.heroHeight)) {
        Row(Modifier.fillMaxWidth().padding(TtSpacing.s4), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                Text(stringResource(R.string.kids_hero_title), style = TtTypeA.cardTitle, color = cs.onSurface)
                Text(
                    stringResource(R.string.kids_hero_sub, childLabel(child).asString()),
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurface,
                )
                Spacer(Modifier.height(TtSpacing.s1))
                TtButton(stringResource(R.string.kids_hero_cta), onClick = { navigate(Routes.LEARN) }, leadingIcon = Icons.Filled.PlayArrow)
            }
            Box(Modifier.size(KidArtSize.heroMascot + TtSpacing.s4, KidArtSize.heroMascot + TtSpacing.s2)) {
                MascotBunny(Modifier.size(KidArtSize.heroBuddy).align(Alignment.BottomStart))
                MascotBear(Modifier.size(KidArtSize.heroMascot).align(Alignment.TopEnd))
            }
        }
    }
}

/**
 * Compact "Lanjutkan belajar" card (TT-034): the category art, the category name, one small progress line with real
 * numbers ("0/2 tuntas") and a play mark; the whole card is one touch target. Without any history it invites to the
 * first activity; when the history failed to load it never claims a first session.
 */
@Composable
private fun ContinueLearning(s: HomeState, now: ZonedDateTime, navigate: (String) -> Unit) {
    val hero = homeHero(s.history)
    if (hero == null) {
        SlimLearningCard(
            kicker = stringResource(if (s.sessionsFailed) R.string.learn_title else R.string.start_learning_label),
            title = if (s.sessionsFailed) continueLearningTitle(hasLastSession = false, sessionsFailed = true).asString() else stringResource(R.string.start_from_numbers),
            line = stringResource(if (s.sessionsFailed) R.string.home_history_failed_short else R.string.home_free_note),
            progress = null,
            actionLabel = stringResource(R.string.view_learning_activities),
            onClick = { navigate(Routes.LEARN) },
            art = { SproutArt(Modifier.fillMaxSize()) },
        )
        return
    }
    val code = hero.categoryCodes.first()
    val label = homeCategoryLabel(code).asString()
    val contents = s.contents[code].orEmpty()
    val keys = contents.map { it.key.ifBlank { it.id } }
    val statuses = s.statuses[code].orEmpty()
    val itemName = hero.contentKey?.let { k -> contents.firstOrNull { (it.key.ifBlank { it.id }) == k }?.let { it.wordId ?: it.display } }
    // Real numbers only: local progress of the category, or completed / attempted of the server session.
    val progress = if (hero.isSimulated && contents.isNotEmpty()) {
        val done = keys.count { statuses[it] == ProgressStatus.DONE }
        done.toFloat() / contents.size to homeProgressText(done, contents.size).asString()
    } else if (!hero.isSimulated && hero.activitiesAttempted > 0) {
        val p = SessionProgress(hero.activitiesCompleted.coerceIn(0, hero.activitiesAttempted), hero.activitiesAttempted)
        p.fraction to homeProgressText(p.completed, p.attempted).asString()
    } else null
    SlimLearningCard(
        kicker = continueLearningTitle(hasLastSession = true, sessionsFailed = false).asString(),
        title = listOfNotNull(label, itemName).joinToString(" · "),
        line = relativeSessionTime(hero.at, now)?.asString(),
        progress = progress,
        actionLabel = stringResource(R.string.continue_category, label),
        onClick = { navigate(Routes.learning(code, if (hero.isSimulated) nextItemKey(keys, statuses) else null)) },
        simulated = hero.isSimulated,
        art = { CategoryArt(code, Modifier.fillMaxSize()) },
    )
}

/** One slim card: art, a small kicker, the title, a progress line (or a note) and a play mark. */
@Composable
private fun SlimLearningCard(
    kicker: String,
    title: String,
    line: String?,
    progress: Pair<Float, String>?,
    actionLabel: String,
    onClick: () -> Unit,
    art: @Composable () -> Unit,
    simulated: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val open = onClick
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = cs.surface,
        border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant),
        // TalkBack: "double-tap to <Lanjutkan Angka>" instead of a generic "activate".
        modifier = Modifier.fillMaxWidth().semantics { onClick(label = actionLabel) { open(); true } },
    ) {
        Row(
            Modifier.heightIn(min = TtSize.listItemLarge).padding(TtSpacing.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(HomeArtSize.slimArtWidth, HomeArtSize.slimArtHeight)) { art() }
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(kicker, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = TtTypeA.tileTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (simulated) { Spacer(Modifier.width(TtSpacing.s2)); TtSimulatedTag() }
                }
                if (progress != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TtProgressBar(progress.first, Modifier.weight(1f), height = TtSpacing.s1)
                        Spacer(Modifier.width(TtSpacing.s2))
                        Text(progress.second, style = MaterialTheme.typography.labelMedium, color = TtTheme.colors.mutedText)
                    }
                } else if (line != null) {
                    Text(line, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(TtSpacing.s3))
            Box(Modifier.size(HomeArtSize.playMark).background(cs.primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = cs.onPrimary)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Kegiatan belajar
// ---------------------------------------------------------------------------------------------

/** 2 columns on phones, 4 in one row on wide screens, 1 (horizontal tiles) when the text needs the width. */
fun homeCategoryColumns(availableWidthDp: Float, gapDp: Float, fontScale: Float): Int {
    val fit = adaptiveColumns(availableWidthDp, TtSize.learningTileMinWidth.value, gapDp, fontScale, maxColumns = 4)
    return when {
        fit >= 4 -> 4
        fit >= 2 -> 2
        else -> 1
    }
}

@Composable
private fun CategoryGrid(s: HomeState, navigate: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = homeCategoryColumns(maxWidth.value, TtSpacing.cardGap.value, LocalDensity.current.fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
            HOME_CATEGORIES.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                    row.forEach { cat ->
                        val contents = s.contents[cat.code]
                        val keys = contents.orEmpty().map { it.key.ifBlank { it.id } }
                        CategoryTile(cat, contents?.size, Modifier.weight(1f).fillMaxHeight()) {
                            navigate(Routes.learning(cat.code, nextItemKey(keys, s.statuses[cat.code].orEmpty()).takeIf { s.demoMode }))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Category tile (TT-034): the drawn category illustration large on a soft tint of the category colour, the name, the
 * item count and a subtle chevron. One touch target; TalkBack reads "name, count".
 */
@Composable
private fun CategoryTile(cat: HomeCategory, count: Int?, modifier: Modifier, onClick: () -> Unit) {
    val palette = categoryPalette(cat.code)
    val label = stringResource(cat.label)
    val sub = count?.let { activityCount(it).asString() } ?: stringResource(cat.hint)
    val a11y = stringResource(R.string.comma_join, label, sub)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = palette.container.copy(alpha = HomeArtSize.TILE_TINT),
        modifier = modifier.clearAndSetSemantics { contentDescription = a11y; role = Role.Button },
    ) {
        Column(Modifier.padding(TtSpacing.s3)) {
            CategoryArt(cat.code, Modifier.fillMaxWidth().height(HomeArtSize.tileArtHeight))
            Spacer(Modifier.height(TtSpacing.s3))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = TtSpacing.s1)) {
                    Text(label, style = TtTypeA.tileTitle, color = MaterialTheme.colorScheme.onSurface)
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = palette.onContainer)
                }
                ArrowCircle()
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Jadwal konsultasi, materi dan langganan
// ---------------------------------------------------------------------------------------------

@Composable
private fun BookingsGroup(s: HomeState, navigate: (String) -> Unit) {
    if (s.upcoming.isEmpty()) {
        val cs = MaterialTheme.colorScheme
        Surface(
            shape = MaterialTheme.shapes.large,
            color = cs.surface,
            border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                    Box(
                        Modifier.size(TtSize.minTouch).background(cs.secondaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            androidx.compose.ui.res.painterResource(R.drawable.ic_tt_schedule),
                            contentDescription = null,
                            tint = cs.primary,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1 / 2)) {
                        Text(
                            stringResource(if (s.bookingsFailed) R.string.home_bookings_failed else R.string.home_no_bookings),
                            style = TtTypeA.rowTitle,
                        )
                        if (!s.bookingsFailed) {
                            Text(
                                stringResource(R.string.home_no_bookings_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = TtTheme.colors.mutedText,
                            )
                        }
                    }
                }
                if (s.bookingsFailed) {
                    TtSecondaryButton(stringResource(R.string.view_my_bookings), onClick = { navigate(Routes.BOOKINGS) }, modifier = Modifier.fillMaxWidth())
                } else {
                    TtSecondaryButton(stringResource(R.string.find_teacher_consult), onClick = { navigate(Routes.CONSULT) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        // The booking detail also handles simulated SIM-BK-* bookings in demo mode (S4).
        s.upcoming.forEach { m -> HomeBookingCard(m) { navigate(Routes.booking(m.booking.id)) } }
        TtTextButton(stringResource(R.string.view_all_bookings), onClick = { navigate(Routes.BOOKINGS) })
    }
}

/**
 * Schedule card (TT-034): a date block on the left (day, date, month), then the title on at most two lines (no word
 * is split), the teacher and the time on one line ("Pak Bayu · 11:15–12:00 WIB") and the status pill below, so
 * nothing is squeezed into a narrow column. Names come from the API as they are.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeBookingCard(m: MergedBooking, onClick: () -> Unit) {
    val b = m.booking
    val cs = MaterialTheme.colorScheme
    val (dow, day, mon) = dateBlock(b.startAt)
    val fullDate = formatDate(b.startAt)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = cs.surface,
        border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(TtSpacing.s3), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.widthIn(min = HomeArtSize.dateBlock)
                    .background(cs.secondaryContainer, MaterialTheme.shapes.medium)
                    .padding(horizontal = TtSpacing.s2, vertical = TtSpacing.s2)
                    .clearAndSetSemantics { contentDescription = fullDate },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(dow, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = cs.primary)
                Text(day, style = TtTypeA.dateNumber, color = cs.onSecondaryContainer)
                Text(mon, style = MaterialTheme.typography.labelMedium, color = cs.onSecondaryContainer)
            }
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(
                    b.service?.title ?: stringResource(R.string.order_type_consultation),
                    style = TtTypeA.rowTitle.copy(lineBreak = LineBreak.Paragraph, hyphens = Hyphens.None),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    homeBookingMeta(b.teacher?.name, b.startAt, b.endAt).asString(),
                    style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
                ) {
                    StatusBadge(b.status)
                    if (m.showSimulationLabel) TtSimulatedTag()
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TtTheme.colors.mutedText)
        }
    }
}

/**
 * Materi Saya, Toko, the subscription status and the transactions as one quiet group: the subscription
 * reads as an account status (plan and end date, or "Belum berlangganan" with a reassurance).
 */
@Composable
private fun MaterialsGroup(s: HomeState, navigate: (String) -> Unit) {
    val muted = TtTheme.colors.mutedText
    TtRowGroup {
        TtCompactRow(
            stringResource(R.string.library_title), onClick = { navigate(Routes.LIBRARY) },
            trailing = { Text(s.libraryCount?.let { if (it == 0) stringResource(R.string.none_yet) else pluralStringResource(R.plurals.material_count, it, it) } ?: "-", style = MaterialTheme.typography.bodyMedium, color = muted) },
        )
        TtListDivider()
        TtCompactRow(
            stringResource(R.string.teacher_store), onClick = { navigate(Routes.MARKETPLACE) },
            trailing = { s.catalogTotal?.let { Text(pluralStringResource(R.plurals.material_count, it, it), style = MaterialTheme.typography.bodyMedium, color = muted) } },
        )
        TtListDivider()
        val sub = s.subscription
        TtCompactRow(
            stringResource(R.string.account_subscription), onClick = { navigate(Routes.SUBSCRIPTION) },
            meta = if (sub != null) stringResource(R.string.subscription_until, sub.subscription.plan.name, formatDate(sub.subscription.endsAt)) else homeSubscriptionText(s.subscriptionFailed).asString(),
            trailing = {
                if (sub != null) {
                    if (sub.isSimulated) TtSimulatedTag() else StatusBadge(sub.subscription.status)
                }
            },
        )
        TtListDivider()
        TtCompactRow(stringResource(R.string.account_order_history), onClick = { navigate(Routes.ORDERS) })
    }
}

// ---------------------------------------------------------------------------------------------
// Loading
// ---------------------------------------------------------------------------------------------

/** Skeleton in the shape of the real page (hero, then the category tiles); announced once as "Memuat". */
@Composable
private fun HomeSkeleton() {
    val loadingLabel = stringResource(R.string.a11y_loading)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = TtSpacing.learningScreen, vertical = TtSpacing.s1)
            .semantics(mergeDescendants = true) { contentDescription = loadingLabel },
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
    ) {
        // Compact "Lanjutkan belajar" card (TT-034: no child row above it).
        SkeletonBlock(height = TtSize.listItemLarge + TtSpacing.s6)
        Spacer(Modifier.height(TtSpacing.s2))
        SkeletonBlock(Modifier.fillMaxWidth(0.45f), height = TtSpacing.s5)
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                repeat(2) { SkeletonBlock(Modifier.weight(1f), height = HomeArtSize.skeletonTile) }
            }
        }
    }
}
