package id.temantumbuh.app.ui.consultation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.domain.formatDateTime
import id.temantumbuh.app.domain.formatTime
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.ConsultationMessage
import id.temantumbuh.app.domain.model.ConsultationSession
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.delay

/**
 * Only a "this screen had a session" boolean is saved (so a recreated screen shows "Sesi berakhir"); the session
 * id is never saved anywhere (ADR 0019).
 */
private const val CHAT_HAD_SESSION_KEY = "chat_had_session"
private const val WINDOW_TICK_MS = 15_000L

/**
 * In-app consultation chat for one booking (TT-031, ADR 0019). Message text is plain text: never linkified,
 * never clickable. Nothing here opens a browser or another app.
 */
@Composable
fun ConsultationChatScreen(container: AppContainer, bookingId: String, onBack: () -> Unit) {
    val demo = container.demo.enabled
    val vm = viewModel(key = "chat-$bookingId") {
        val handle = createSavedStateHandle()
        ConsultationChatViewModel(
            ContainerChatSource(container), bookingId, demo, container.appScope,
            restoredAfterRecreation = handle.get<Boolean>(CHAT_HAD_SESSION_KEY) == true,
            onSessionStarted = { handle[CHAT_HAD_SESSION_KEY] = true },
            ended = container.endedConsultationSessions,
        )
    }
    val s by vm.state.collectAsStateWithLifecycle()
    ChatLifecycleEffects(vm)
    BackHandler(enabled = s.active) { vm.requestEnd(EndOrigin.BACK) }
    val back: () -> Unit = { if (!vm.requestEnd(EndOrigin.BACK)) onBack() }
    // The window check is UX only; re-evaluated now and then so the button opens without a reload.
    val now by produceState(vm.nowMillis()) {
        while (true) { delay(WINDOW_TICK_MS); value = vm.nowMillis() }
    }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.chat_title), onBack = back)
        when {
            s.phase == ChatPhase.DEMO -> EmptyView(
                stringResource(R.string.chat_demo_title),
                description = stringResource(R.string.chat_demo_body),
                actionLabel = stringResource(R.string.action_back), onAction = onBack,
            )
            s.booking is UiState.Loading -> SkeletonList(count = 3)
            s.booking is UiState.Error -> (s.booking as UiState.Error).let { ErrorView(it.message.asString(), it.offline, vm::load) }
            s.active -> {
                // TT-048: a Video Call booking shows the in-app call above the chat of the same session.
                val booking = (s.booking as? UiState.Success)?.data
                val sid = s.session?.id
                val video: (@Composable () -> Unit)? = if (sid != null && isVideoChannel(booking?.service?.channel)) {
                    { VideoCallPanel({ container.consultationSessionRepository.video(sid) }, booking?.teacher?.name.orEmpty()) }
                } else null
                ActiveChat(s, vm, video)
            }
            else -> ChatLobby(s, (s.booking as UiState.Success<Booking>).data, now, vm)
        }
    }

    s.endDialog?.let { origin ->
        TtConfirmDialog(
            title = stringResource(R.string.chat_end_title),
            body = stringResource(R.string.chat_end_body),
            confirmLabel = stringResource(R.string.chat_end_confirm),
            dismissLabel = stringResource(R.string.chat_end_stay),
            destructive = true,
            onConfirm = { vm.confirmEnd { if (origin == EndOrigin.BACK) onBack() } },
            onDismiss = vm::dismissEnd,
        )
    }
}

/**
 * Leaving the app ends the session (ADR 0019): the process lifecycle ON_STOP (Home, app switch, screen lock) and
 * the screen's own ON_STOP outside a configuration change. Coming back never restarts anything.
 */
@Composable
private fun ChatLifecycleEffects(vm: ConsultationChatViewModel) {
    val context = LocalContext.current
    val screenOwner = LocalLifecycleOwner.current
    DisposableEffect(screenOwner, vm) {
        val activity = context.findActivity()
        val process = ProcessLifecycleOwner.get().lifecycle
        val processObserver = LeaveAppObserver(vm::leaveApp)
        val screenObserver = LeaveScreenObserver({ activity?.isChangingConfigurations == true }, vm::leaveApp)
        process.addObserver(processObserver)
        screenOwner.lifecycle.addObserver(screenObserver)
        onDispose {
            process.removeObserver(processObserver)
            screenOwner.lifecycle.removeObserver(screenObserver)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

// ================================================================ active session

@Composable
private fun ActiveChat(s: ChatState, vm: ConsultationChatViewModel, video: (@Composable () -> Unit)? = null) {
    val booking = (s.booking as? UiState.Success)?.data
    val listState = rememberLazyListState()
    LaunchedEffect(s.messages.size) {
        if (s.messages.isNotEmpty()) listState.animateScrollToItem(s.messages.lastIndex)
    }
    // New teacher messages are announced once each (keyed by message id, so the same text twice is read twice).
    // A view announcement instead of a tiny live-region node, which some TalkBack versions skip (review L5).
    val view = LocalView.current
    val announcement = s.announcement?.asString()
    LaunchedEffect(s.announcementKey) {
        if (s.announcementKey != null && announcement != null) view.announceForAccessibility(announcement)
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3),
        ) {
            Column(Modifier.weight(1f)) {
                Text(booking?.teacher?.name.orEmpty(), style = TtTypeA.rowTitle, modifier = Modifier.semantics { heading() })
                Text(
                    stringResource(R.string.chat_active_until, clockTime(s.session?.closesAt ?: booking?.endAt)),
                    style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                )
            }
            TtStatusTag(stringResource(R.string.chat_status_active), BadgeTone.SUCCESS)
            TtButton(stringResource(R.string.chat_end_button), onClick = { vm.requestEnd(EndOrigin.BUTTON) }, variant = TtButtonVariant.TEXT)
        }
        video?.invoke()
        Column(Modifier.padding(horizontal = TtSpacing.s5), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            TtBanner(stringResource(R.string.chat_stay_in_app), BadgeTone.INFO)
            if (s.connectionProblem) TtBanner(stringResource(R.string.chat_connection_problem), BadgeTone.WARNING, live = true)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(horizontal = TtSpacing.s5, vertical = TtSpacing.s3),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
        ) {
            if (s.messages.isEmpty()) {
                item { Text(stringResource(R.string.chat_empty), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText) }
            }
            items(s.messages, key = { it.id }) { MessageBubble(it) }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            s.error?.let { ErrorBanner(it, onDismiss = vm::clearError) }
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                TtTextField(
                    s.draft, vm::setDraft, stringResource(R.string.chat_input_label),
                    modifier = Modifier.weight(1f),
                    singleLine = false,
                    imeAction = ImeAction.Default,
                    helper = stringResource(R.string.chat_counter, s.draft.length, CHAT_MESSAGE_MAX),
                )
                TtPrimaryButton(stringResource(R.string.chat_send), onClick = vm::send, enabled = s.canSend, loading = s.sending, modifier = Modifier.padding(top = TtSpacing.s2))
            }
        }
    }
}

/** One message as plain text (no links, no click handling); TalkBack reads sender, time and text together. */
@Composable
private fun MessageBubble(m: ConsultationMessage) {
    val mine = m.senderRole == "PARENT"
    val cs = MaterialTheme.colorScheme
    val sender = ChatRules.senderText(m.senderRole).asString()
    val time = clockTime(m.createdAt)
    val a11y = stringResource(R.string.chat_message_a11y, sender, time, m.body)
    Row(Modifier.fillMaxWidth()) {
        if (mine) Spacer(Modifier.weight(BUBBLE_GAP))
        Surface(
            shape = MaterialTheme.shapes.large,
            color = if (mine) cs.primaryContainer else cs.surface,
            contentColor = if (mine) cs.onPrimaryContainer else cs.onSurface,
            border = if (mine) null else BorderStroke(TtBorderWidth.hairline, cs.outlineVariant),
            modifier = Modifier.weight(1f - BUBBLE_GAP, fill = false).clearAndSetSemantics { contentDescription = a11y },
        ) {
            Column(Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text("$sender · $time", style = MaterialTheme.typography.labelSmall, color = if (mine) cs.onPrimaryContainer else TtTheme.colors.mutedText)
                Text(m.body, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (!mine) Spacer(Modifier.weight(BUBBLE_GAP))
    }
}

private const val BUBBLE_GAP = 0.15f

// ================================================================ lobby: start, ended, history

@Composable
private fun ChatLobby(s: ChatState, b: Booking, now: Long, vm: ConsultationChatViewModel) {
    val hint = ChatRules.windowHint(b, now)
    val showStart = ChatRules.showsStart(b.status)
    val canStart = ChatRules.windowOpen(b, now) && s.phase != ChatPhase.STARTING
    // When this screen's session ends, focus moves to the "Sesi berakhir" heading (review L4).
    val endedFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    var handledEnds by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(s.endedCount) {
        if (s.endedCount > handledEnds) {
            handledEnds = s.endedCount
            listState.scrollToItem(ENDED_ITEM_INDEX)
            runCatching { endedFocus.requestFocus() }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(horizontal = TtSpacing.s5, vertical = TtSpacing.s2),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
    ) {
        item {
            TtCard {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    Text(b.service?.title ?: stringResource(R.string.order_type_consultation), style = TtTypeA.panelTitle, modifier = Modifier.weight(1f).semantics { heading() })
                    StatusBadge(b.status)
                }
                Spacer(Modifier.height(TtSpacing.s1))
                Text(b.teacher?.name.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                Text("${formatDateTime(b.startAt)} – ${formatTime(b.endAt)}", style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
            }
        }
        // ENDED_ITEM_INDEX: keep this item second so the focus effect can scroll to it.
        item(key = "ended") {
            if (s.phase == ChatPhase.ENDED) {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    Text(
                        stringResource(R.string.chat_ended_heading),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.focusRequester(endedFocus).focusable().semantics { heading() },
                    )
                    TtBanner(s.endedText.asString(), BadgeTone.NEUTRAL, live = true)
                }
            } else {
                TtBanner(
                    stringResource(if (showStart) R.string.chat_intro else R.string.chat_history_intro),
                    BadgeTone.INFO,
                )
            }
        }
        s.error?.let { e -> item { ErrorBanner(e, onDismiss = vm::clearError) } }
        if (showStart) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    TtPrimaryButton(
                        stringResource(s.startAction.label), onClick = vm::start,
                        enabled = canStart, loading = s.phase == ChatPhase.STARTING, modifier = Modifier.fillMaxWidth(),
                    )
                    hint?.let { Text(it.asString(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
                }
            }
        } else {
            hint?.let { item { Text(it.asString(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) } }
        }
        // The session that just ended on this screen stays readable.
        if (s.phase == ChatPhase.ENDED && s.messages.isNotEmpty()) {
            item { TtSectionLabel(stringResource(R.string.chat_this_session)) }
            items(s.messages, key = { "cur-" + it.id }) { MessageBubble(it) }
        }
        item { Text(stringResource(R.string.chat_history_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() }) }
        historyItems(s, vm)
    }
}

private const val ENDED_ITEM_INDEX = 1

/** History rows; an open transcript is emitted as separate lazy items (review L8). */
private fun LazyListScope.historyItems(s: ChatState, vm: ConsultationChatViewModel) {
    when (val h = s.history) {
        UiState.Loading -> item { SkeletonBlock(Modifier.fillMaxWidth(), height = TtSize.listItemMin) }
        is UiState.Error -> item {
            TtBanner(h.message.asString(), BadgeTone.ERROR, actionLabel = stringResource(R.string.action_retry), onAction = vm::retryHistory, live = true)
        }
        is UiState.Success -> if (h.data.isEmpty()) {
            item { Text(stringResource(R.string.chat_history_empty), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText) }
        } else {
            h.data.forEach { session ->
                val open = s.openTranscriptId == session.id
                item(key = "hist-" + session.id) {
                    HistoryRow(session, s.historyStatus(session), open = open, onToggle = { vm.toggleTranscript(session.id) })
                }
                if (open) transcriptItems(session.id, s.transcripts[session.id])
            }
        }
    }
}

private fun LazyListScope.transcriptItems(sessionId: String, transcript: UiState<List<ConsultationMessage>>?) {
    item(key = "tr-note-$sessionId") {
        Text(stringResource(R.string.chat_transcript_read_only), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
    }
    when (transcript) {
        null, UiState.Loading -> item(key = "tr-load-$sessionId") { SkeletonBlock(Modifier.fillMaxWidth(), height = TtSize.listItemMin) }
        is UiState.Error -> item(key = "tr-err-$sessionId") { ErrorBanner(transcript.message) }
        is UiState.Success -> if (transcript.data.isEmpty()) {
            item(key = "tr-empty-$sessionId") {
                Text(stringResource(R.string.chat_transcript_empty), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
            }
        } else {
            items(transcript.data, key = { "tr-$sessionId-" + it.id }) { MessageBubble(it) }
        }
    }
}

@Composable
private fun HistoryRow(session: ConsultationSession, endedStatus: UiText, open: Boolean, onToggle: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val expandState = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    val status = if (session.isActive) stringResource(R.string.chat_status_active) else endedStatus.asString()
    Surface(
        shape = MaterialTheme.shapes.large, color = cs.surface,
        border = BorderStroke(if (open) TtBorderWidth.strong else TtBorderWidth.hairline, if (open) cs.primary else cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = stringResource(if (open) R.string.chat_transcript_close else R.string.chat_transcript_open), onClick = onToggle)
                .semantics { stateDescription = expandState }
                .heightIn(min = TtSize.listItemMin)
                .padding(TtSpacing.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(stringResource(R.string.chat_session_started, formatDateTime(session.startedAt)), style = TtTypeA.rowTitle)
                Text(status, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
            }
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = TtTheme.colors.mutedText)
        }
    }
}
