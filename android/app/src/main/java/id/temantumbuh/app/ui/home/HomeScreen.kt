package id.temantumbuh.app.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.formatDate
import id.temantumbuh.app.domain.formatDateTime
import id.temantumbuh.app.domain.model.*
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.common.adaptiveColumns
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.learning.parentHint
import id.temantumbuh.app.ui.marketplace.MaterialCard
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/** Number of independent requests on Home (me, featured, subscription, bookings, sessions, unread). */
const val HOME_SECTIONS = 6

data class HomeState(
    val loading: Boolean = true,
    val offline: Boolean = false,
    val userName: String? = null,
    val featured: List<Material> = emptyList(),
    val subscription: Subscription? = null,
    val upcoming: List<Booking> = emptyList(),
    /** Newest first (api.md). The first learning-category session is the hero; the next ones are listed. */
    val sessions: List<LearningSession> = emptyList(),
    val unread: Int = 0,
    val failedSections: Int = 0,
    /** The subscription request failed: do not claim "Belum berlangganan". */
    val subscriptionFailed: Boolean = false,
    /** The sessions request failed: do not claim this is the first session. */
    val sessionsFailed: Boolean = false,
) {
    /** Every request failed: show the full error view instead of an empty dashboard. */
    val allFailed: Boolean get() = failedSections >= HOME_SECTIONS
}

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    // The stored account name is known before the first request, so the greeting does not flicker.
    private val _state = MutableStateFlow(HomeState(userName = c.authRepository.currentUser.value?.name))
    val state: StateFlow<HomeState> = _state

    init { load() }

    fun load() {
        _state.value = _state.value.copy(loading = true)
        viewModelScope.launch {
            val me = async { c.authRepository.refreshMe() }
            val featured = async { c.catalogRepository.materials(null, null, null, 1, featured = true) }
            val sub = async { c.commerceRepository.currentSubscription() }
            val bookings = async { c.consultationRepository.myBookings("upcoming") }
            val sessions = async { c.learningRepository.sessions() }
            val unread = async { c.notificationRepository.unreadCount() }
            val results = listOf(me.await(), featured.await(), sub.await(), bookings.await(), sessions.await(), unread.await())
            _state.value = HomeState(
                loading = false,
                offline = results.any { it.exceptionOrNull() is AppError.Offline },
                userName = me.await().getOrNull()?.name ?: c.authRepository.currentUser.value?.name,
                featured = featured.await().getOrNull()?.items.orEmpty(),
                subscription = sub.await().getOrNull(),
                upcoming = bookings.await().getOrNull().orEmpty().take(2),
                // Hero + up to three earlier sessions (see heroSession / previousSessions).
                sessions = sessions.await().getOrNull().orEmpty().take(6),
                unread = unread.await().getOrDefault(0),
                failedSections = results.count { it.isFailure },
                subscriptionFailed = sub.await().isFailure,
                sessionsFailed = sessions.await().isFailure,
            )
        }
    }
}

/** Headline of the "continue learning" area; never claims a first session when the history did not load (pure). */
fun continueLearningTitle(hasLastSession: Boolean, sessionsFailed: Boolean): String = when {
    hasLastSession -> "Lanjutkan belajar"
    sessionsFailed -> "Ayo belajar bersama si kecil"
    else -> "Ayo mulai belajar pertama bersama si kecil"
}

/** Supporting line of the Langganan row when there is no active subscription to show (pure). */
fun homeSubscriptionText(failed: Boolean): String =
    if (failed) "Status langganan belum bisa dimuat. Ketuk untuk membukanya."
    else "Belum berlangganan. Kegiatan belajar di aplikasi tetap gratis."

/** First name for the greeting, or the friendly fallback (pure, unit-tested). */
fun greetingName(name: String?): String = name?.trim()?.split(' ')?.firstOrNull()?.takeIf { it.isNotBlank() } ?: "Ayah/Bunda"

/** Container colours for learning tiles (yellow, green, terracotta, blue), all AA with onSurface text. Used by the Learning hub. */
@Composable
fun learningTileColor(index: Int): Color = listOf(
    MaterialTheme.colorScheme.tertiaryContainer,
    MaterialTheme.colorScheme.primaryContainer,
    TtTheme.colors.accentContainer,
    TtTheme.colors.infoContainer,
)[Math.floorMod(index, 4)]

@Composable
fun HomeScreen(container: AppContainer, navigate: (String) -> Unit) {
    val vm = viewModel { HomeViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    // "Now" for the greeting and relative times; refreshed on every (re)load.
    val now = remember(s.loading) { ZonedDateTime.now(JAKARTA) }
    val listState = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        HomeHeader(s.userName, s.unread, now, scrolled = !s.loading && listState.canScrollBackward) { navigate(Routes.NOTIFICATIONS) }
        when {
            s.loading -> HomeSkeleton()
            s.allFailed -> ErrorView("Beranda belum bisa dimuat.", s.offline, vm::load)
            else -> {
                if (s.offline) OfflineBanner()
                HomeContent(s, vm, now, listState, navigate)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------------------------

/**
 * Personal header: today's date, a time-of-day greeting with the parent's first name, and the
 * notification bell. It stays in place (the bell is always reachable) and gets a hairline once the
 * content scrolls under it. It is the screen's heading ("Beranda" is already the selected nav tab).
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
            .padding(start = TtSpacing.screen, end = TtSpacing.screen, top = TtSpacing.s3, bottom = TtSpacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = TtSpacing.s2)) {
            if (showDate) {
                Text(homeDateLine(now.toLocalDate()), style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText)
            }
            Text(
                "${timeGreeting(now.hour)}, ${greetingName(name)}",
                style = if (showDate) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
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
        BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 99) "99+" else unread.toString(), textAlign = TextAlign.Center) } }) {
            Icon(
                Icons.Filled.Notifications,
                contentDescription = if (unread > 0) "Notifikasi, $unread belum dibaca" else "Notifikasi",
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Content
// ---------------------------------------------------------------------------------------------

@Composable
private fun HomeContent(s: HomeState, vm: HomeViewModel, now: ZonedDateTime, listState: LazyListState, navigate: (String) -> Unit) {
    val hero = heroSession(s.sessions)
    val earlier = previousSessions(s.sessions, hero)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            // Max readable width on tablets / landscape; full width on phones.
            modifier = Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxSize(),
            contentPadding = PaddingValues(start = TtSpacing.screen, end = TtSpacing.screen, top = TtSpacing.s1, bottom = TtSpacing.s8),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s6),
        ) {
            if (s.failedSections > 0) {
                item(key = "partial") { TtBanner("Sebagian informasi belum termuat.", BadgeTone.WARNING, actionLabel = "Coba Lagi", onAction = vm::load, live = true) }
            }
            item(key = "hero") {
                ContinueLearning(hero, s.sessionsFailed, showHistoryLink = hero != null && earlier.isEmpty(), now = now, navigate = navigate)
            }
            item(key = "categories") {
                Column {
                    SectionHeader("Kegiatan belajar", subtitle = "Pilih satu, lalu temani si kecil mengikutinya.")
                    CategoryGrid(navigate)
                }
            }
            if (s.upcoming.isNotEmpty()) {
                item(key = "bookings") {
                    Column {
                        SectionHeader("Konsultasi mendatang", action = "Semua") { navigate(Routes.BOOKINGS) }
                        RowGroup {
                            s.upcoming.forEachIndexed { i, b ->
                                if (i > 0) TtListDivider()
                                BookingRow(b) { navigate(Routes.booking(b.id)) }
                            }
                        }
                    }
                }
            }
            if (earlier.isNotEmpty()) {
                item(key = "sessions") {
                    Column {
                        SectionHeader("Sesi sebelumnya", action = "Semua") { navigate(Routes.HISTORY) }
                        RowGroup {
                            earlier.forEachIndexed { i, ses ->
                                if (i > 0) TtListDivider()
                                SessionRow(ses, now) { navigate(Routes.summary(ses.id)) }
                            }
                        }
                    }
                }
            }
            item(key = "materials") {
                Column {
                    SectionHeader("Materi dan langganan")
                    MaterialsGroup(s.subscription, s.subscriptionFailed, navigate)
                }
            }
            if (s.featured.isNotEmpty()) {
                item(key = "featured") {
                    Column {
                        SectionHeader("Rekomendasi dari guru", action = "Lihat semua") { navigate(Routes.MARKETPLACE) }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                            items(s.featured, key = { it.id }) { m ->
                                // Adaptive width: a share of the row, capped, so the next card peeks in at every width.
                                MaterialCard(
                                    m,
                                    Modifier.fillParentMaxWidth(TtSize.featuredCardFraction).widthIn(max = TtSize.featuredCardMaxWidth),
                                ) { navigate(Routes.material(m.id)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Section title, optional one-line subtitle, optional trailing text link (wraps below at large font scales). */
@Composable
private fun SectionHeader(title: String, subtitle: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(Modifier.padding(bottom = TtSpacing.s2)) {
        TtTitleRow {
            Text(
                title, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.CenterVertically).padding(end = TtSpacing.s2).semantics { heading() },
            )
            if (action != null && onAction != null) {
                TtTextButton(action, onClick = onAction, modifier = Modifier.align(Alignment.CenterVertically))
            }
        }
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
    }
}

/** One surface with hairline border holding compact rows (no stacked cards). */
@Composable
private fun RowGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) { Column(content = content) }
}

// ---------------------------------------------------------------------------------------------
// Lanjutkan belajar
// ---------------------------------------------------------------------------------------------

/**
 * The newest learning session with its real numbers (time, completed / attempted activities,
 * duration) and one strong action. Without any session it is the first-session invitation; when the
 * history failed to load it never claims a first session.
 */
@Composable
private fun ContinueLearning(hero: LearningSession?, sessionsFailed: Boolean, showHistoryLink: Boolean, now: ZonedDateTime, navigate: (String) -> Unit) {
    val decor = MaterialTheme.colorScheme.secondaryContainer
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(
            Modifier
                // Warm Nature detail: a sage "sun" in the top-left corner, behind the illustration (decorative).
                // Its radius stays inside padding + art, so it never sits under text in either layout
                // (review M1: primary text on sage is below AA).
                .drawBehind { drawCircle(decor, HomeArtSize.heroArtHeight.toPx(), Offset.Zero) }
                .padding(TtSpacing.s4),
        ) {
            // Art beside the text while the text column keeps >= 128dp (scaled by font size); otherwise stacked.
            // 128 keeps a 320dp phone at font scale 1 side by side (device check 2026-11-25).
            val textWidth = maxWidth - HomeArtSize.heroArtWidth - TtSpacing.s4
            val stacked = textWidth.value < 128f * LocalDensity.current.fontScale.coerceAtLeast(1f)
            Column {
                if (hero != null) HeroSession(hero, stacked, now, navigate) else HeroFirstTime(sessionsFailed, stacked, navigate)
                if (showHistoryLink) {
                    TtTextButton("Lihat riwayat belajar", onClick = { navigate(Routes.HISTORY) }, modifier = Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
    }
}

@Composable
private fun HeroLayout(stacked: Boolean, art: @Composable (Modifier) -> Unit, text: @Composable ColumnScope.() -> Unit) {
    if (stacked) {
        Column {
            art(Modifier.width(HomeArtSize.heroArtWidth).height(HomeArtSize.heroArtHeight))
            Spacer(Modifier.height(TtSpacing.s3))
            Column(content = text)
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            art(Modifier.width(HomeArtSize.heroArtWidth).height(HomeArtSize.heroArtHeight))
            Spacer(Modifier.width(TtSpacing.s4))
            Column(Modifier.weight(1f), content = text)
        }
    }
}

@Composable
private fun HeroSession(hero: LearningSession, stacked: Boolean, now: ZonedDateTime, navigate: (String) -> Unit) {
    val code = hero.categoryCodes.first()
    val label = homeCategoryLabel(code)
    val progress = sessionProgress(hero)
    HeroLayout(stacked, art = { CategoryArt(code, it) }) {
        Text(continueLearningTitle(hasLastSession = true, sessionsFailed = false), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        val meta = listOfNotNull(relativeSessionTime(hero.startedAt, now)?.let { "Terakhir $it" }, shortDuration(hero.durationSeconds)).joinToString(" · ")
        if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
    }
    if (progress != null) {
        Spacer(Modifier.height(TtSpacing.s4))
        Text(progress.text, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(TtSpacing.s1))
        LinearProgressIndicator(
            progress = { progress.fraction },
            modifier = Modifier.fillMaxWidth().height(TtSpacing.s2).clip(TtPillShape),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outlineVariant, // visible at 0 progress (review L4)
            drawStopIndicator = {},
        )
    }
    Spacer(Modifier.height(TtSpacing.s3))
    Text(parentHint(code), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(TtSpacing.s4))
    TtPrimaryButton("Lanjutkan $label", onClick = { navigate(Routes.learning(code)) }, modifier = Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow)
}

@Composable
private fun HeroFirstTime(sessionsFailed: Boolean, stacked: Boolean, navigate: (String) -> Unit) {
    HeroLayout(stacked, art = { SproutArt(it) }) {
        Text(
            continueLearningTitle(hasLastSession = false, sessionsFailed = sessionsFailed),
            style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(TtSpacing.s1))
        Text(
            if (sessionsFailed) "Riwayat belajar belum termuat. Ayah/Bunda tetap bisa memilih kegiatan di bawah."
            else "Mulai dari Angka: putar suaranya, lalu ajak si kecil menghitung bersama.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(TtSpacing.s4))
    TtPrimaryButton(
        if (sessionsFailed) "Mulai Belajar" else "Mulai dari Angka",
        onClick = { navigate(Routes.learning("NUMBER")) }, modifier = Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow,
    )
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
private fun CategoryGrid(navigate: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = homeCategoryColumns(maxWidth.value, TtSpacing.cardGap.value, LocalDensity.current.fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
            HOME_CATEGORIES.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                    row.forEach { cat ->
                        CategoryTile(cat, wide = columns == 1, Modifier.weight(1f).fillMaxHeight()) { navigate(Routes.learning(cat.code)) }
                    }
                }
            }
        }
    }
}

/** Learning-category tile: drawn illustration, name, one-line hint and a small "go" mark. One touch target. */
@Composable
private fun CategoryTile(cat: HomeCategory, wide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = categoryPalette(cat.code)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(if (pressed && !reduced) 0.97f else 1f, tween(TtMotion.fast), label = "tilePress")
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale },
    ) {
        if (wide) {
            Row(Modifier.padding(TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
                CategoryArt(cat.code, Modifier.width(HomeArtSize.wideTileArtWidth).height(HomeArtSize.wideTileArtHeight))
                Spacer(Modifier.width(TtSpacing.s3))
                CategoryText(cat, Modifier.weight(1f))
                GoMark(palette)
                Spacer(Modifier.width(TtSpacing.s2))
            }
        } else {
            Column(Modifier.padding(TtSpacing.s2)) {
                CategoryArt(cat.code, Modifier.fillMaxWidth().height(HomeArtSize.tileArtHeight))
                Row(
                    Modifier.padding(start = TtSpacing.s2, end = TtSpacing.s1, top = TtSpacing.s3, bottom = TtSpacing.s1),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CategoryText(cat, Modifier.weight(1f))
                    GoMark(palette)
                }
            }
        }
    }
}

@Composable
private fun CategoryText(cat: HomeCategory, modifier: Modifier) {
    Column(modifier.padding(end = TtSpacing.s2)) {
        Text(cat.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold))
        Text(cat.hint, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
    }
}

/** Small round arrow in the category colour: shows the tile opens something. Decorative (the tile is the button). */
@Composable
private fun GoMark(palette: CategoryPalette) {
    Box(
        Modifier.size(HomeArtSize.arrowDot).background(palette.container, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = palette.ink, modifier = Modifier.size(TtIconSize.sm))
    }
}

// ---------------------------------------------------------------------------------------------
// Rows: consultations, sessions, materials and subscription
// ---------------------------------------------------------------------------------------------

@Composable
private fun CompactRow(
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    title: String,
    meta: String?,
    status: String? = null,
    clickLabel: String? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = TtSize.listItemLarge)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(TtSpacing.s3))
        Column(Modifier.weight(1f).padding(end = TtSpacing.s2)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (meta != null) Text(meta, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        }
        if (status != null) Box(Modifier.padding(end = TtSpacing.s1)) { StatusBadge(status) }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TtTheme.colors.mutedText)
    }
}

@Composable
private fun BookingRow(b: Booking, onClick: () -> Unit) {
    CompactRow(
        onClick = onClick,
        leading = { IconMark(R.drawable.ic_tt_forum, TtTheme.colors.infoContainer, TtTheme.colors.info) },
        title = b.service?.title ?: "Konsultasi",
        meta = listOfNotNull(b.teacher?.name, formatDateTime(b.startAt)).joinToString(" · "),
        status = b.status,
    )
}

@Composable
private fun SessionRow(ses: LearningSession, now: ZonedDateTime, onClick: () -> Unit) {
    CompactRow(
        onClick = onClick,
        leading = { CategoryMark(ses.categoryCodes.firstOrNull(), Modifier.size(HomeArtSize.mark)) },
        title = sessionTitle(ses),
        meta = sessionMeta(ses, now),
        clickLabel = "Lihat ringkasan sesi",
    )
}

/** Round icon mark in a tinted circle (40dp), for rows without a category. */
@Composable
private fun IconMark(icon: Int, container: Color, tint: Color, size: Dp = HomeArtSize.mark) {
    Box(Modifier.size(size).background(container, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(TtIconSize.md))
    }
}

/**
 * Materi Saya, Toko and the subscription status as one quiet group: the subscription reads as an
 * account status (plan and end date, or "Belum berlangganan" with a reassurance), never a banner.
 */
@Composable
private fun MaterialsGroup(sub: Subscription?, subscriptionFailed: Boolean, navigate: (String) -> Unit) {
    val c = TtTheme.colors
    val cs = MaterialTheme.colorScheme
    RowGroup {
        CompactRow(
            onClick = { navigate(Routes.LIBRARY) },
            leading = { IconMark(R.drawable.ic_tt_library, cs.primaryContainer, cs.primary) },
            title = "Materi Saya",
            meta = "Materi dari guru yang sudah dimiliki",
        )
        TtListDivider()
        CompactRow(
            onClick = { navigate(Routes.MARKETPLACE) },
            leading = { IconMark(R.drawable.ic_tt_store, cs.tertiaryContainer, cs.tertiary) },
            title = "Toko",
            meta = "Temukan materi dari para guru",
        )
        TtListDivider()
        CompactRow(
            onClick = { navigate(Routes.SUBSCRIPTION) },
            leading = { IconMark(R.drawable.ic_tt_star_outline, c.accentContainer, c.accent) },
            title = "Langganan",
            meta = if (sub != null) "${sub.plan.name} · s.d. ${formatDate(sub.endsAt)}" else homeSubscriptionText(subscriptionFailed),
            status = sub?.status,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Loading
// ---------------------------------------------------------------------------------------------

/** Skeleton in the shape of the real page (hero, then the category tiles); announced once as "Memuat". */
@Composable
private fun HomeSkeleton() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s1)
            .semantics(mergeDescendants = true) { contentDescription = "Memuat" },
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
    ) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(TtSpacing.s4)) {
                Row {
                    SkeletonBlock(Modifier.width(HomeArtSize.heroArtWidth), height = HomeArtSize.heroArtHeight)
                    Spacer(Modifier.width(TtSpacing.s4))
                    Column(Modifier.weight(1f)) {
                        SkeletonBlock(Modifier.fillMaxWidth(0.5f))
                        Spacer(Modifier.height(TtSpacing.s2))
                        SkeletonBlock(Modifier.fillMaxWidth(0.7f), height = TtSpacing.s6)
                    }
                }
                Spacer(Modifier.height(TtSpacing.s4))
                SkeletonBlock(height = TtSize.buttonHeight)
            }
        }
        Spacer(Modifier.height(TtSpacing.s2))
        SkeletonBlock(Modifier.fillMaxWidth(0.45f), height = TtSpacing.s5)
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                repeat(2) { SkeletonBlock(Modifier.weight(1f), height = HomeArtSize.tileArtHeight + TtSpacing.s12) }
            }
        }
    }
}
