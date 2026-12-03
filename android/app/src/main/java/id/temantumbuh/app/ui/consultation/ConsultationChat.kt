package id.temantumbuh.app.ui.consultation

import androidx.annotation.StringRes
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.demo.parseInstant
import id.temantumbuh.app.data.repository.StartedSession
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.ConsultationMessage
import id.temantumbuh.app.domain.model.ConsultationSession
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.toErrorState
import id.temantumbuh.app.ui.common.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/*
 * In-app consultation chat (TT-031, ADR 0019). A consultation happens only inside TemanTumbuh: no meeting link,
 * browser or other app is ever opened. A session is active only while the parent is in the app:
 * - leaving the app (Home, app switch, screen lock) ends it with LEFT_APP ([LeaveAppObserver]);
 * - Back asks "Akhiri sesi?" and ends it with USER_ENDED;
 * - a killed process stops the heartbeat and the server ends it after 30 s.
 * The session id lives only in [ConsultationChatViewModel] memory: it is never written to DataStore, Room or a
 * SavedStateHandle, and nothing reconnects on its own. Continuing always needs an explicit tap that starts (or
 * joins) a session on the server, which decides every rule.
 */

const val CHAT_MESSAGE_MAX = 2000
const val CHAT_POLL_MS = 2_500L
const val CHAT_HEARTBEAT_MS = 10_000L
/** The server opens the session window 10 minutes before the booking start (UX hint only). */
const val CHAT_OPEN_BEFORE_MS = 10 * 60_000L

const val END_LEFT_APP = "LEFT_APP"
const val END_USER_ENDED = "USER_ENDED"

enum class ChatPhase {
    /** Demo mode: the chat is not available, nothing is sent to the server. */
    DEMO,
    /** No session on this screen yet. */
    IDLE,
    STARTING,
    ACTIVE,
    /** The session on this screen ended (or the screen was recreated after process death). */
    ENDED,
}

/** Label of the start button (the action is always an explicit tap). */
enum class StartAction(@StringRes val label: Int) {
    START(R.string.chat_start),
    JOIN(R.string.chat_join),
    NEW(R.string.chat_start_new),
}

/** Where the "Akhiri sesi?" dialog came from: Back leaves the screen, the in-screen button stays. */
enum class EndOrigin { BACK, BUTTON }

/** Pure rules of the chat screen (unit-tested on the JVM). The backend enforces all of them again. */
object ChatRules {
    /** UX only: the booking is CONFIRMED and now is within `[start_at − 10 min, end_at]`. */
    fun windowOpen(b: Booking, nowMillis: Long): Boolean {
        if (b.status != "CONFIRMED") return false
        val start = parseInstant(b.startAt)?.toEpochMilli() ?: return false
        val end = parseInstant(b.endAt)?.toEpochMilli() ?: return false
        return nowMillis in (start - CHAT_OPEN_BEFORE_MS)..end
    }

    /**
     * Whether the screen offers a start button at all: CONFIRMED (enabled only in the window) and the statuses
     * that can still become CONFIRMED (disabled, with a hint). A finished booking (COMPLETED, NO_SHOW,
     * CANCELLED, ...) only shows its read-only chat history (review M2).
     */
    fun showsStart(status: String): Boolean = status in STARTABLE_STATUSES

    private val STARTABLE_STATUSES = setOf("CONFIRMED", "WAITING_CONFIRMATION", "PENDING_PAYMENT")

    /** Why the start button is disabled; null when the window is open. */
    fun windowHint(b: Booking, nowMillis: Long): UiText? {
        if (!showsStart(b.status)) return UiText.res(R.string.chat_hint_history_only)
        if (b.status != "CONFIRMED") return UiText.res(R.string.chat_hint_not_confirmed)
        val start = parseInstant(b.startAt)?.toEpochMilli() ?: return UiText.res(R.string.chat_hint_closed)
        val end = parseInstant(b.endAt)?.toEpochMilli() ?: return UiText.res(R.string.chat_hint_closed)
        return when {
            nowMillis < start - CHAT_OPEN_BEFORE_MS -> UiText.res(R.string.chat_hint_opens_at, clockTime(b.startAt))
            nowMillis > end -> UiText.res(R.string.chat_hint_closed)
            else -> null
        }
    }

    /**
     * [endedHere] are sessions this app ended itself (memory only): one of them still ACTIVE in the history is a
     * failed end, never something to join (review L2).
     */
    fun startAction(
        phase: ChatPhase,
        restored: Boolean,
        history: List<ConsultationSession>,
        endedHere: Set<String> = emptySet(),
    ): StartAction = when {
        history.any { it.isActive && it.id !in endedHere } -> StartAction.JOIN
        phase == ChatPhase.ENDED || restored -> StartAction.NEW
        else -> StartAction.START
    }

    /** Input limit: at most [CHAT_MESSAGE_MAX] characters are kept. */
    fun clampDraft(text: String): String = if (text.length <= CHAT_MESSAGE_MAX) text else text.take(CHAT_MESSAGE_MAX)

    /** The server trims and accepts 1–2000 characters. */
    fun draftValid(text: String): Boolean = text.trim().length in 1..CHAT_MESSAGE_MAX

    /** Adds [incoming] to [current]: no duplicates (by id), ascending `seq`. */
    fun merge(current: List<ConsultationMessage>, incoming: List<ConsultationMessage>): List<ConsultationMessage> =
        if (incoming.isEmpty()) current else (current + incoming).distinctBy { it.id }.sortedBy { it.seq }

    /** Polling cursor: the last `seq` seen (0 = from the beginning). */
    fun lastSeq(messages: List<ConsultationMessage>): Long = messages.maxOfOrNull { it.seq } ?: 0L

    /** The session is over on the server: 409 SESSION_ENDED, or 404 (no longer visible). */
    fun isSessionGone(e: Throwable?): Boolean {
        val api = e as? AppError.Api ?: return false
        return api.code == "SESSION_ENDED" || api.httpStatus == 404
    }

    /** Text for a refused start or send. */
    fun errorText(e: Throwable): UiText = when ((e as? AppError.Api)?.code) {
        "BOOKING_NOT_CONFIRMED" -> UiText.res(R.string.chat_error_not_confirmed)
        "SESSION_WINDOW_CLOSED" -> UiText.res(R.string.chat_error_window_closed)
        "SESSION_ENDED" -> UiText.res(R.string.chat_error_session_ended)
        else -> e.userMessage
    }

    /**
     * "Sesi berakhir ..." with the server's `end_reason`. The server stores LEFT_APP for whichever participant
     * left, so "you left the app" is used only when [leftHere] (this screen ended it with LEFT_APP itself);
     * otherwise the wording is neutral (review M1).
     */
    fun endReasonText(reason: String?, leftHere: Boolean = false): UiText = UiText.res(
        when (reason) {
            "LEFT_APP" -> if (leftHere) R.string.chat_end_left_app else R.string.chat_end_left_app_other
            "ENDED_BY_PARENT" -> R.string.chat_end_by_parent
            "ENDED_BY_TEACHER" -> R.string.chat_end_by_teacher
            "HEARTBEAT_TIMEOUT" -> R.string.chat_end_timeout
            "BOOKING_ENDED" -> R.string.chat_end_booking_ended
            else -> R.string.chat_end_generic
        },
    )

    /** Who wrote a message, as shown and read aloud. */
    fun senderText(role: String): UiText = UiText.res(if (role == "PARENT") R.string.chat_sender_you else R.string.chat_sender_teacher)
}

/**
 * Ends the chat when the app goes to the background: `ON_STOP` of the process lifecycle (Home, app switch,
 * screen lock). Configuration changes do not stop the process lifecycle.
 */
class LeaveAppObserver(private val onLeave: () -> Unit) : LifecycleEventObserver {
    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        if (event == Lifecycle.Event.ON_STOP) onLeave()
    }
}

/**
 * Ends the chat when its screen stops for any reason other than a configuration change (rotation keeps the
 * ViewModel and the session): the activity went to the background or another screen covered the chat.
 */
class LeaveScreenObserver(private val isChangingConfigurations: () -> Boolean, private val onLeave: () -> Unit) : LifecycleEventObserver {
    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        if (event == Lifecycle.Event.ON_STOP && !isChangingConfigurations()) onLeave()
    }
}

/** Calls of the chat screen (unit-testable with a fake). */
interface ChatSessionSource {
    suspend fun booking(id: String): Result<Booking>
    suspend fun sessions(bookingId: String): Result<List<ConsultationSession>>
    suspend fun start(bookingId: String): Result<StartedSession>
    suspend fun session(id: String): Result<ConsultationSession>
    suspend fun heartbeat(id: String): Result<ConsultationSession>
    suspend fun end(id: String, reason: String): Result<ConsultationSession>
    suspend fun messages(id: String, afterSeq: Long): Result<List<ConsultationMessage>>
    suspend fun transcript(id: String): Result<List<ConsultationMessage>>
    suspend fun send(id: String, body: String): Result<ConsultationMessage>
}

class ContainerChatSource(private val c: AppContainer) : ChatSessionSource {
    private val repo get() = c.consultationSessionRepository
    override suspend fun booking(id: String) = c.consultationRepository.booking(id)
    override suspend fun sessions(bookingId: String) = repo.sessions(bookingId)
    override suspend fun start(bookingId: String) = repo.start(bookingId)
    override suspend fun session(id: String) = repo.session(id)
    override suspend fun heartbeat(id: String) = repo.heartbeat(id)
    override suspend fun end(id: String, reason: String) = repo.end(id, reason)
    override suspend fun messages(id: String, afterSeq: Long) = repo.messages(id, afterSeq)
    override suspend fun transcript(id: String) = repo.transcript(id)
    override suspend fun send(id: String, body: String) = repo.send(id, body)
}


/**
 * Session ids this app ended itself, with the reason it sent (review L2). Process memory only: never written to
 * DataStore, Room or a SavedStateHandle, and gone with the process. One instance lives in the AppContainer, so a
 * new chat screen for the same booking still knows them.
 */
class EndedSessionMemory {
    private val reasons = ConcurrentHashMap<String, String>()
    private val confirmed = ConcurrentHashMap.newKeySet<String>()
    fun record(id: String, reason: String) { reasons[id] = reason }
    fun reasonFor(id: String): String? = reasons[id]
    fun ids(): Set<String> = reasons.keys.toSet()
    /** The server answered the end call for [id]. */
    fun confirm(id: String) { confirmed += id }
    /** Ended here, but the end call has not succeeded yet: retry before a start. */
    fun needsRetry(id: String): Boolean = reasons.containsKey(id) && id !in confirmed
}

data class ChatState(
    val booking: UiState<Booking> = UiState.Loading,
    val phase: ChatPhase = ChatPhase.IDLE,
    /** The session of this screen (memory only). Kept after the end so its transcript stays visible. */
    val session: ConsultationSession? = null,
    val messages: List<ConsultationMessage> = emptyList(),
    val draft: String = "",
    val sending: Boolean = false,
    /** `end_reason` of this screen's own session (null = unknown, shown as a plain "Sesi berakhir."). */
    val endReason: String? = null,
    /** The screen came back after the process was recreated: the old session is over, never resumed. */
    val restored: Boolean = false,
    val history: UiState<List<ConsultationSession>> = UiState.Loading,
    val openTranscriptId: String? = null,
    val transcripts: Map<String, UiState<List<ConsultationMessage>>> = emptyMap(),
    /** Last refused action (start, send). */
    val error: UiText? = null,
    /** A heartbeat or poll failed (the session itself goes on; the server decides when it ends). */
    val connectionProblem: Boolean = false,
    /** Polite TalkBack announcement of the newest teacher message; [announcementKey] is that message's id. */
    val announcement: UiText? = null,
    val announcementKey: String? = null,
    val endDialog: EndOrigin? = null,
    /** Sessions this screen ended with LEFT_APP itself: only these may say "you left the app" (review M1). */
    val leftHereIds: Set<String> = emptySet(),
    /** Sessions this app ended (process memory): never offered as "Gabung" (review L2). */
    val endedHere: Set<String> = emptySet(),
    /** Increases each time this screen's session ends while the screen is shown (focus moves, review L4). */
    val endedCount: Int = 0,
) {
    val active: Boolean get() = phase == ChatPhase.ACTIVE
    val historyItems: List<ConsultationSession> get() = (history as? UiState.Success)?.data.orEmpty()
    val startAction: StartAction get() = ChatRules.startAction(phase, restored, historyItems, endedHere)
    val canSend: Boolean get() = active && !sending && ChatRules.draftValid(draft)

    /** Ended banner text of this screen's session (review M1, L3). */
    val endedText: UiText get() = ChatRules.endReasonText(endReason, leftHere = session?.id?.let { it in leftHereIds } == true)

    /** Status text of a history row (neutral LEFT_APP unless this screen left it). */
    fun historyStatus(s: ConsultationSession): UiText = ChatRules.endReasonText(s.endReason, leftHere = s.id in leftHereIds)
}

/**
 * Chat screen state (TT-031). [appScope] outlives the screen and this ViewModel: the start request and the
 * best-effort `end` calls run there, so a session created or left while the screen goes away is still ended.
 * [restoredAfterRecreation] is true when this screen had a session before the process was recreated (a boolean
 * only, never the session id); the screen then shows "Sesi berakhir" and a new session needs an explicit tap.
 * [onSessionStarted] lets the caller remember that boolean. [ended] is the process-memory list of sessions this app
 * ended.
 */
class ConsultationChatViewModel(
    private val source: ChatSessionSource,
    val bookingId: String,
    private val demoEnabled: Boolean,
    private val appScope: CoroutineScope,
    restoredAfterRecreation: Boolean = false,
    private val onSessionStarted: () -> Unit = {},
    private val clock: ConsultationClock = ConsultationClock(),
    private val ended: EndedSessionMemory = EndedSessionMemory(),
) : ViewModel() {
    private val _state = MutableStateFlow(
        when {
            demoEnabled -> ChatState(phase = ChatPhase.DEMO, booking = UiState.Loading, history = UiState.Success(emptyList()))
            restoredAfterRecreation -> ChatState(phase = ChatPhase.ENDED, restored = true, endedHere = ended.ids())
            else -> ChatState(endedHere = ended.ids())
        },
    )
    val state: StateFlow<ChatState> = _state

    private var pollJob: Job? = null
    private var heartbeatJob: Job? = null
    /** The parent left while the start request was in flight: end the session as soon as it exists. */
    private var leftWhileStarting = false
    /** The start request, run in [appScope] so its result is never lost when the screen goes away (review L1). */
    private var pendingStart: Deferred<Result<StartedSession>>? = null
    private var gone = false

    fun nowMillis(): Long = clock.nowMillis()

    init {
        if (!demoEnabled) load()
    }

    fun load() {
        _state.update { it.copy(booking = UiState.Loading, history = UiState.Loading) }
        viewModelScope.launch {
            val (b, h) = coroutineScope {
                val b = async { source.booking(bookingId) }
                val h = async { source.sessions(bookingId) }
                b.await() to h.await()
            }
            // After a recreation the old session's id is unknown, so no reason is shown for it (review L3).
            _state.update { s ->
                s.copy(
                    booking = b.fold({ UiState.Success(it) }, { it.toErrorState() }),
                    history = h.fold({ UiState.Success(it) }, { it.toErrorState() }),
                    endedHere = ended.ids(),
                )
            }
            h.getOrNull()?.let(::retryFailedEnds)
        }
    }

    private fun loadHistory() {
        if (gone) return
        viewModelScope.launch {
            source.sessions(bookingId).onSuccess { list ->
                _state.update { it.copy(history = UiState.Success(list), endedHere = ended.ids()) }
                retryFailedEnds(list)
            }
        }
    }

    fun retryHistory() {
        _state.update { it.copy(history = UiState.Loading) }
        viewModelScope.launch {
            val h = source.sessions(bookingId)
            _state.update { it.copy(history = h.fold({ l -> UiState.Success(l) }, { e -> e.toErrorState() }), endedHere = ended.ids()) }
            h.getOrNull()?.let(::retryFailedEnds)
        }
    }

    /** Sessions this app ended that the server still lists as ACTIVE: the earlier end failed (review L2). */
    private fun stillActiveEndedHere(list: List<ConsultationSession>): List<ConsultationSession> {
        val current = _state.value.let { if (it.active) it.session?.id else null }
        return list.filter { it.isActive && it.id != current && ended.needsRetry(it.id) }
    }

    private fun retryFailedEnds(list: List<ConsultationSession>) {
        val pending = stillActiveEndedHere(list)
        if (pending.isEmpty()) return
        appScope.launch {
            var anyEnded = false
            pending.forEach { s -> if (safeEnd(s.id, ended.reasonFor(s.id) ?: END_LEFT_APP) != null) anyEnded = true }
            if (anyEnded) loadHistory()
        }
    }

    /** Explicit tap on "Mulai konsultasi" / "Gabung sesi" / "Mulai sesi baru". Never called automatically. */
    fun start() {
        val s = _state.value
        if (s.phase != ChatPhase.IDLE && s.phase != ChatPhase.ENDED) return
        val previous = s.phase
        leftWhileStarting = false
        _state.update { it.copy(phase = ChatPhase.STARTING, error = null) }
        val stale = stillActiveEndedHere(s.historyItems)
        val request = appScope.async {
            // A session this app left must really be ended before a start, or the server would join it again.
            stale.forEach { safeEnd(it.id, ended.reasonFor(it.id) ?: END_LEFT_APP) }
            source.start(bookingId)
        }
        pendingStart = request
        viewModelScope.launch {
            val result = request.await()
            pendingStart = null
            // The screen went away meanwhile: screenGone() already ends the new session from appScope.
            if (gone) return@launch
            result.fold(
                { started ->
                    if (leftWhileStarting) {
                        leftWhileStarting = false
                        _state.update {
                            it.copy(
                                phase = ChatPhase.ENDED, session = started.session, endReason = "LEFT_APP",
                                leftHereIds = it.leftHereIds + started.session.id, endedCount = it.endedCount + 1,
                            )
                        }
                        endInBackground(started.session.id, END_LEFT_APP)
                    } else {
                        activate(started.session)
                    }
                },
                { e ->
                    _state.update { it.copy(phase = previous, error = ChatRules.errorText(e)) }
                    val code = (e as? AppError.Api)?.code
                    if (code == "BOOKING_NOT_CONFIRMED" || code == "SESSION_WINDOW_CLOSED") load()
                },
            )
        }
    }

    private fun activate(session: ConsultationSession) {
        if (!session.isActive) {
            _state.update { it.copy(phase = ChatPhase.ENDED, session = session, endReason = session.endReason, endedCount = it.endedCount + 1) }
            loadHistory()
            return
        }
        onSessionStarted()
        _state.update {
            it.copy(
                phase = ChatPhase.ACTIVE, session = session, messages = emptyList(), endReason = null, restored = false,
                error = null, connectionProblem = false, announcement = null, announcementKey = null, draft = "",
            )
        }
        loadHistory()
        pollJob = viewModelScope.launch {
            while (isActive) {
                poll(session.id)
                delay(CHAT_POLL_MS)
            }
        }
        heartbeatJob = viewModelScope.launch {
            while (isActive) {
                delay(CHAT_HEARTBEAT_MS)
                heartbeat(session.id)
            }
        }
    }

    private fun isCurrent(id: String) = _state.value.let { it.phase == ChatPhase.ACTIVE && it.session?.id == id }

    private suspend fun poll(id: String) {
        val after = ChatRules.lastSeq(_state.value.messages)
        val r = source.messages(id, after)
        if (!isCurrent(id)) return
        r.fold(
            { list -> received(list) },
            { e -> if (ChatRules.isSessionGone(e)) serverEnded(id, null) else _state.update { it.copy(connectionProblem = true) } },
        )
    }

    private fun received(list: List<ConsultationMessage>) {
        val known = _state.value.messages.map { it.id }.toSet()
        val newest = list.lastOrNull { it.id !in known && it.senderRole != "PARENT" }
        _state.update { s ->
            s.copy(
                messages = ChatRules.merge(s.messages, list),
                connectionProblem = false,
                announcement = newest?.let { UiText.res(R.string.chat_new_message_a11y, it.body) } ?: s.announcement,
                announcementKey = newest?.id ?: s.announcementKey,
            )
        }
    }

    private suspend fun heartbeat(id: String) {
        val r = source.heartbeat(id)
        if (!isCurrent(id)) return
        r.fold(
            { s -> if (!s.isActive) serverEnded(id, s) else _state.update { it.copy(connectionProblem = false) } },
            { e -> if (ChatRules.isSessionGone(e)) serverEnded(id, null) else _state.update { it.copy(connectionProblem = true) } },
        )
    }

    /** 409 SESSION_ENDED (or an ENDED session): stop polling and the heartbeat, then show the reason. */
    private fun serverEnded(id: String, known: ConsultationSession?) {
        stopLoops()
        _state.update { it.copy(phase = ChatPhase.ENDED, endReason = known?.endReason, sending = false, endDialog = null, endedCount = it.endedCount + 1) }
        viewModelScope.launch {
            val endedSession = known ?: source.session(id).getOrNull()
            val rest = source.messages(id, ChatRules.lastSeq(_state.value.messages)).getOrNull().orEmpty()
            _state.update { s ->
                if (s.session?.id != id || s.phase != ChatPhase.ENDED) s
                else s.copy(session = endedSession ?: s.session, endReason = endedSession?.endReason ?: s.endReason, messages = ChatRules.merge(s.messages, rest))
            }
            loadHistory()
        }
    }

    fun setDraft(text: String) = _state.update { it.copy(draft = ChatRules.clampDraft(text), error = null) }

    fun send() {
        val s = _state.value
        val id = s.session?.id ?: return
        if (!s.canSend) return
        val body = s.draft.trim()
        _state.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            val r = source.send(id, body)
            if (!isCurrent(id)) {
                _state.update { it.copy(sending = false) }
                return@launch
            }
            r.fold(
                { m -> _state.update { it.copy(sending = false, draft = "", messages = ChatRules.merge(it.messages, listOf(m))) } },
                { e ->
                    _state.update { it.copy(sending = false) }
                    if (ChatRules.isSessionGone(e)) serverEnded(id, null) else _state.update { it.copy(error = ChatRules.errorText(e)) }
                },
            )
        }
    }

    /**
     * The parent left the app (process ON_STOP) or the chat screen stopped. Ends the session with LEFT_APP (best
     * effort, in [appScope]) and shows "ended". Nothing restarts it when the parent comes back.
     */
    fun leaveApp() {
        val s = _state.value
        when (s.phase) {
            ChatPhase.STARTING -> leftWhileStarting = true
            ChatPhase.ACTIVE -> {
                val id = s.session?.id ?: return
                stopLoops()
                _state.update {
                    it.copy(
                        phase = ChatPhase.ENDED, endReason = "LEFT_APP", sending = false, endDialog = null,
                        leftHereIds = it.leftHereIds + id, endedCount = it.endedCount + 1,
                    )
                }
                endInBackground(id, END_LEFT_APP)
            }
            else -> Unit
        }
    }

    /** Back (or the end button) while active opens "Akhiri sesi?"; returns false when nothing is active. */
    fun requestEnd(origin: EndOrigin): Boolean {
        if (_state.value.phase != ChatPhase.ACTIVE) return false
        _state.update { it.copy(endDialog = origin) }
        return true
    }

    fun dismissEnd() = _state.update { it.copy(endDialog = null) }

    /** Confirmed "Akhiri sesi": USER_ENDED (stored as ENDED_BY_PARENT). [after] runs at once (e.g. navigate back). */
    fun confirmEnd(after: () -> Unit = {}) {
        val s = _state.value
        val id = s.session?.id
        _state.update { it.copy(endDialog = null) }
        if (s.phase == ChatPhase.ACTIVE && id != null) {
            stopLoops()
            _state.update { it.copy(phase = ChatPhase.ENDED, endReason = "ENDED_BY_PARENT", sending = false, endedCount = it.endedCount + 1) }
            endInBackground(id, END_USER_ENDED)
        }
        after()
    }

    /**
     * Best-effort end. Never throws and logs nothing: after a forced logout it may run without a token; the 401
     * then just fails here and the server ends the session after 30 s (review L10).
     */
    private suspend fun safeEnd(id: String, reason: String): ConsultationSession? {
        ended.record(id, reason)
        return try {
            source.end(id, reason).getOrNull()?.also { ended.confirm(id) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun endInBackground(id: String, reason: String) {
        ended.record(id, reason)
        _state.update { it.copy(endedHere = ended.ids()) }
        appScope.launch {
            val endedSession = safeEnd(id, reason)
            if (endedSession != null) {
                _state.update { s -> if (s.session?.id == id && s.phase == ChatPhase.ENDED) s.copy(session = endedSession, endReason = endedSession.endReason ?: s.endReason) else s }
            }
            loadHistory()
        }
    }

    fun toggleTranscript(id: String) {
        val s = _state.value
        if (s.openTranscriptId == id) {
            _state.update { it.copy(openTranscriptId = null) }
            return
        }
        _state.update { it.copy(openTranscriptId = id) }
        if (s.transcripts[id] is UiState.Success) return
        _state.update { it.copy(transcripts = it.transcripts + (id to UiState.Loading)) }
        viewModelScope.launch {
            val r = source.transcript(id)
            _state.update { it.copy(transcripts = it.transcripts + (id to r.fold({ l -> UiState.Success(l) }, { e -> e.toErrorState() }))) }
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    private fun stopLoops() {
        pollJob?.cancel(); pollJob = null
        heartbeatJob?.cancel(); heartbeatJob = null
    }

    /**
     * The screen left the back stack (Back after the dialog, a logout, a reset): never leave a session running.
     * An ACTIVE session is ended; a start still in flight is ended as soon as it returns (review L1).
     */
    internal fun screenGone() {
        if (gone) return
        gone = true
        val s = _state.value
        when (s.phase) {
            ChatPhase.ACTIVE -> s.session?.id?.let { id -> appScope.launch { safeEnd(id, END_LEFT_APP) } }
            ChatPhase.STARTING -> pendingStart?.let { request ->
                appScope.launch {
                    val started = request.await().getOrNull()?.session ?: return@launch
                    if (started.isActive) safeEnd(started.id, END_LEFT_APP)
                }
            }
            else -> Unit
        }
        leftWhileStarting = true
        stopLoops()
    }

    override fun onCleared() = screenGone()
}
