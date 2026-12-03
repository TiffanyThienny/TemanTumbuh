package id.temantumbuh.app.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
                val unread = list.count { it.readAt == null }
                val today = LocalDate.now(JAKARTA)
                val (todays, older) = list.partition { parseInstant(it.createdAt)?.atZone(JAKARTA)?.toLocalDate() == today }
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
                    if (todays.isNotEmpty()) { item(key = "h-today") { SectionTitle(stringResource(R.string.section_today)) }; items(todays, key = { it.id }) { NotificationRow(it, vm, navigate) } }
                    if (older.isNotEmpty()) { item(key = "h-older") { SectionTitle(stringResource(R.string.section_earlier)) }; items(older, key = { it.id }) { NotificationRow(it, vm, navigate) } }
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(n: Notification, vm: NotificationsViewModel, navigate: (String) -> Unit) {
    val unread = n.readAt == null
    val a11y = notificationA11y(n).asString()
    Card(
        onClick = { vm.open(n); DeepLinkParser.parse(n.deepLink)?.let(navigate) },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = TtElevation.level1),
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = a11y },
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            // Unread: 4dp primary bar + dot + "Baru" text + bold title (never colour alone).
            Box(Modifier.width(TtBorderWidth.indicator).fillMaxHeight().background(if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface))
            Row(Modifier.weight(1f).padding(TtSpacing.cardPadding), verticalAlignment = Alignment.Top) {
                Surface(shape = TtPillShape, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
                    Icon(categoryIcon(n.category), contentDescription = null, modifier = Modifier.padding(TtSpacing.s2).size(TtIconSize.md))
                }
                Spacer(Modifier.width(TtSpacing.s3))
                Column(Modifier.weight(1f)) {
                    if (unread) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(TtSize.unreadDot).background(MaterialTheme.colorScheme.primary, TtPillShape))
                            Spacer(Modifier.width(TtSpacing.s1))
                            Text(stringResource(R.string.badge_new), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Text(n.title, fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.titleSmall)
                    if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.bodyMedium)
                    Text(relativeTime(n.createdAt).asString(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                }
            }
        }
    }
}
