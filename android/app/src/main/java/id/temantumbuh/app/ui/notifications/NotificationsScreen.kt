package id.temantumbuh.app.ui.notifications

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.repository.NotificationRepository
import id.temantumbuh.app.ui.account.DemoWriteNotes
import id.temantumbuh.app.ui.account.isDemoReadOnly
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.formatDateTime
import id.temantumbuh.app.domain.model.Notification
import id.temantumbuh.app.domain.navigation.DeepLinkParser
import id.temantumbuh.app.domain.parseInstant
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

class NotificationsViewModel(private val repo: NotificationRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<Notification>>>(UiState.Loading)
    val state: StateFlow<UiState<List<Notification>>> = _state
    private val _markingAll = MutableStateFlow(false)
    val markingAll: StateFlow<Boolean> = _markingAll
    private val _message = MutableStateFlow<UiText?>(null)
    val message: StateFlow<UiText?> = _message

    init { load() }

    fun load(showLoading: Boolean = false) {
        if (showLoading) _state.value = UiState.Loading
        viewModelScope.launch { _state.value = repo.list().fold({ UiState.Success(it) }, { it.toErrorState() }) }
    }

    fun open(n: Notification) {
        if (n.readAt != null) return
        viewModelScope.launch { repo.markRead(n.id).onSuccess { replace(n.copy(readAt = Instant.now().toString())) } }
    }

    /** "Tandai semua dibaca": guarded against repeat taps. */
    fun markAll() {
        if (_markingAll.value) return
        _markingAll.value = true; _message.value = null
        viewModelScope.launch {
            // Demo mode (ADR 0017): the write guard refuses the POST; explain it instead of a raw error.
            repo.markAllRead().fold({ load() }, { _message.value = if (isDemoReadOnly(it)) DemoWriteNotes.NOTIFICATIONS_READ else it.userMessage })
            _markingAll.value = false
        }
    }

    fun dismissMessage() { _message.value = null }

    private fun replace(n: Notification) {
        val cur = (_state.value as? UiState.Success)?.data ?: return
        _state.value = UiState.Success(cur.map { if (it.id == n.id) n else it })
    }
}

fun relativeTime(iso: String, now: Instant = Instant.now()): UiText {
    val t = parseInstant(iso) ?: return UiText.raw("")
    val d = Duration.between(t, now)
    return when {
        d.toMinutes() < 1 -> UiText.res(R.string.just_now)
        d.toMinutes() < 60 -> d.toMinutes().toInt().let { UiText.plural(R.plurals.minutes_ago, it, it) }
        d.toHours() < 24 -> d.toHours().toInt().let { UiText.plural(R.plurals.hours_ago, it, it) }
        d.toDays() < 7 -> d.toDays().toInt().let { UiText.plural(R.plurals.days_ago, it, it) }
        else -> UiText.raw(formatDateTime(iso))
    }
}

/**
 * TalkBack text of one notification row: unread state is spoken, not only shown (pure, unit-tested). The title and
 * body are notification texts from the server (single language).
 */
fun notificationA11y(n: Notification, now: Instant = Instant.now()): UiText =
    listOfNotNull(
        if (n.readAt == null) UiText.res(R.string.unread) else null,
        UiText.raw(n.title),
        n.body.takeIf { it.isNotBlank() }?.let { UiText.raw(it) },
        relativeTime(n.createdAt, now).takeIf { it != UiText.raw("") },
    ).reduce { a, b -> UiText.Res(R.string.sentence_join, listOf(a, b)) }

@Composable
private fun categoryIcon(category: String): ImageVector = when (category) {
    "PAYMENT" -> Icons.Filled.ShoppingCart
    "CONSULTATION" -> Icons.Filled.DateRange
    "MATERIAL" -> ImageVector.vectorResource(R.drawable.ic_tt_library)
    "EARNINGS" -> Icons.Filled.Star
    else -> Icons.Filled.Notifications
}

@Composable
fun NotificationsScreen(repo: NotificationRepository, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel { NotificationsViewModel(repo) }
    val state by vm.state.collectAsStateWithLifecycle()
    val markingAll by vm.markingAll.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.notifications), onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message.asString(), st.offline, { vm.load(showLoading = true) })
            is UiState.Success -> {
                val list = st.data
                if (list.isEmpty()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        EmptyView(stringResource(R.string.notifications_empty), description = stringResource(R.string.notifications_empty_body), icon = Icons.Filled.Notifications)
                    }
                    return@Column
                }
                // TT-040: unread first, in their own group, then the ones already read.
                val (fresh, seen) = list.partition { it.readAt == null }
                val unread = fresh.size
                LazyColumn(contentPadding = PaddingValues(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    // Summary + "Tandai semua dibaca" in the list (always reachable, never truncated in the top bar).
                    item(key = "summary") {
                        // Wraps the button below the count at large font scales (the weighted count used to shrink to 0dp).
                        TtTitleRow {
                            Text(
                                if (unread > 0) pluralStringResource(R.plurals.unread_count, unread, unread) else stringResource(R.string.all_read),
                                Modifier.align(Alignment.CenterVertically).padding(end = TtSpacing.s2),
                                style = MaterialTheme.typography.bodyLarge, color = TtTheme.colors.mutedText,
                            )
                            if (unread > 0) TtTextButton(stringResource(R.string.mark_all_read), onClick = vm::markAll, loading = markingAll, modifier = Modifier.align(Alignment.CenterVertically))
                        }
                    }
                    message?.let { m -> item(key = "msg") { ErrorBanner(m, onDismiss = vm::dismissMessage) } }
                    if (fresh.isNotEmpty()) {
                        item(key = "h-unread") { SectionTitle(stringResource(R.string.section_unread, fresh.size)) }
                        items(fresh, key = { it.id }) { NotificationRow(it, vm, navigate) }
                    }
                    if (seen.isNotEmpty()) {
                        item(key = "h-read") { SectionTitle(stringResource(R.string.section_read)) }
                        items(seen, key = { it.id }) { NotificationRow(it, vm, navigate) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(n: Notification, vm: NotificationsViewModel, navigate: (String) -> Unit) {
    val unread = n.readAt == null
    val a11y = notificationA11y(n).asString()
    val cs = MaterialTheme.colorScheme
    val (iconBg, iconFg) = when {
        !unread -> TtTheme.colors.neutralContainer to TtTheme.colors.mutedText
        n.category == "PAYMENT" -> TtTheme.colors.infoContainer to TtTheme.colors.onInfoContainer
        n.category == "MATERIAL" -> TtTheme.colors.accentContainer to TtTheme.colors.onAccentContainer
        n.category == "EARNINGS" -> cs.tertiaryContainer to cs.onTertiaryContainer
        else -> cs.secondaryContainer to cs.primary
    }
    // Unread: sage panel, green edge bar, bold title and a "Baru" tag. Read: plain surface, muted text.
    Surface(
        onClick = { vm.open(n); DeepLinkParser.parse(n.deepLink)?.let(navigate) },
        shape = MaterialTheme.shapes.large,
        color = if (unread) cs.secondaryContainer else cs.surface,
        border = BorderStroke(TtBorderWidth.hairline, if (unread) cs.primary.copy(alpha = 0.4f) else cs.outlineVariant),
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = a11y },
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(TtBorderWidth.indicator).fillMaxHeight().background(if (unread) cs.primary else androidx.compose.ui.graphics.Color.Transparent))
            Row(
                Modifier.padding(TtSpacing.s4).weight(1f),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3),
            ) {
                Box(Modifier.size(TtSize.avatar).background(iconBg, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(categoryIcon(n.category), contentDescription = null, tint = iconFg, modifier = Modifier.size(TtIconSize.md))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                    ) {
                        Text(
                            n.title,
                            style = TtTypeA.rowTitle,
                            fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                            color = if (unread) cs.onSecondaryContainer else TtTheme.colors.mutedText,
                            modifier = Modifier.weight(1f),
                        )
                        if (unread) TtStatusTag(stringResource(R.string.notification_new), BadgeTone.SUCCESS)
                    }
                    if (n.body.isNotBlank()) {
                        Text(
                            n.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (unread) cs.onSecondaryContainer else TtTheme.colors.mutedText,
                        )
                    }
                    Text(
                        if (unread) relativeTime(n.createdAt).asString()
                        else stringResource(R.string.notification_read_meta, relativeTime(n.createdAt).asString()),
                        style = MaterialTheme.typography.labelSmall,
                        color = TtTheme.colors.mutedText,
                    )
                }
            }
        }
    }
}
