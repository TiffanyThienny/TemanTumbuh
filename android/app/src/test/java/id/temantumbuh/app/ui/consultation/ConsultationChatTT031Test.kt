package id.temantumbuh.app.ui.consultation

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.repository.StartedSession
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.ConsultationMessage
import id.temantumbuh.app.domain.model.ConsultationSession
import id.temantumbuh.app.domain.model.PartyRef
import id.temantumbuh.app.inEn
import id.temantumbuh.app.inId
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.Instant

/** TT-031 (ADR 0019): in-app consultation chat state, lifecycle end, no auto-resume. */
@OptIn(ExperimentalCoroutinesApi::class)
class ConsultationChatTT031Test {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    /** 1 Dec 2026 10:25 WIB; booking 10:30–11:00 WIB. */
    private val now = Instant.parse("2026-12-01T03:25:00Z").toEpochMilli()
    private val booking = Booking(
        id = "b1", teacher = PartyRef("t1", "Bu Ani"),
        startAt = "2026-12-01T03:30:00Z", endAt = "2026-12-01T04:00:00Z", status = "CONFIRMED",
    )

    private fun session(id: String = "s1", status: String = "ACTIVE", reason: String? = null) =
        ConsultationSession(id = id, bookingId = "b1", status = status, startedBy = "PARENT", startedAt = "2026-12-01T03:25:00Z", endReason = reason, closesAt = booking.endAt)

    private fun msg(id: String, seq: Long, role: String = "TEACHER", body: String = "Halo") =
        ConsultationMessage(id = id, sessionId = "s1", seq = seq, senderRole = role, body = body)

    private fun conflict(code: String) = AppError.Api(409, code, "x")

    private class FakeSource(var booking: Booking) : ChatSessionSource {
        val calls = mutableListOf<String>()
        var history: List<ConsultationSession> = emptyList()
        var startResult: Result<StartedSession>? = null
        var heartbeatResult: Result<ConsultationSession>? = null
        var sendResult: Result<ConsultationMessage>? = null
        var sessionResult: Result<ConsultationSession>? = null
        val pending = ArrayDeque<List<ConsultationMessage>>()
        val afterSeqs = mutableListOf<Long>()
        val ends = mutableListOf<Pair<String, String>>()

        fun count(prefix: String) = calls.count { it.startsWith(prefix) }

        override suspend fun booking(id: String): Result<Booking> { calls += "booking"; return Result.success(booking) }
        override suspend fun sessions(bookingId: String): Result<List<ConsultationSession>> { calls += "sessions"; return Result.success(history) }
        override suspend fun start(bookingId: String): Result<StartedSession> { calls += "start"; return startResult!! }
        override suspend fun session(id: String): Result<ConsultationSession> { calls += "session"; return sessionResult!! }
        override suspend fun heartbeat(id: String): Result<ConsultationSession> { calls += "heartbeat"; return heartbeatResult!! }
        /** "ok", "fail" (offline) or "throw" (an unexpected exception). */
        var endMode = "ok"
        override suspend fun end(id: String, reason: String): Result<ConsultationSession> {
            calls += "end"; ends += id to reason
            if (endMode == "fail") return Result.failure(AppError.Offline(IOException()))
            if (endMode == "throw") throw IllegalStateException("boom")
            return Result.success(ConsultationSession(id, "b1", "ENDED", startedAt = "x", endReason = if (reason == END_LEFT_APP) "LEFT_APP" else "ENDED_BY_PARENT"))
        }
        override suspend fun messages(id: String, afterSeq: Long): Result<List<ConsultationMessage>> {
            calls += "messages"; afterSeqs += afterSeq
            return Result.success(pending.removeFirstOrNull().orEmpty())
        }
        override suspend fun transcript(id: String): Result<List<ConsultationMessage>> { calls += "transcript"; return Result.success(emptyList()) }
        override suspend fun send(id: String, body: String): Result<ConsultationMessage> { calls += "send:$body"; return sendResult!! }
    }

    private fun TestScope.vm(
        source: FakeSource,
        demo: Boolean = false,
        restored: Boolean = false,
        onStarted: () -> Unit = {},
        clockMillis: Long = now,
        memory: EndedSessionMemory = EndedSessionMemory(),
    ) = ConsultationChatViewModel(
        source, "b1", demo, appScope = this, restoredAfterRecreation = restored, onSessionStarted = onStarted,
        clock = ConsultationClock { clockMillis }, ended = memory,
    )

    private fun TestScope.started(source: FakeSource, memory: EndedSessionMemory = EndedSessionMemory()): ConsultationChatViewModel {
        source.startResult = Result.success(StartedSession(session(), created = true))
        source.heartbeatResult = Result.success(session())
        val vm = vm(source, memory = memory)
        runCurrent()
        vm.start()
        runCurrent()
        return vm
    }

    // ---------------------------------------------------------------- pure rules

    @Test fun `window opens 10 minutes before the start and closes at the end`() {
        val start = Instant.parse(booking.startAt).toEpochMilli()
        val end = Instant.parse(booking.endAt).toEpochMilli()
        assertFalse(ChatRules.windowOpen(booking, start - CHAT_OPEN_BEFORE_MS - 1))
        assertTrue(ChatRules.windowOpen(booking, start - CHAT_OPEN_BEFORE_MS))
        assertTrue(ChatRules.windowOpen(booking, end))
        assertFalse(ChatRules.windowOpen(booking, end + 1))
        assertFalse(ChatRules.windowOpen(booking.copy(status = "WAITING_CONFIRMATION"), start))
        assertEquals(UiText.res(R.string.chat_hint_not_confirmed), ChatRules.windowHint(booking.copy(status = "PENDING_PAYMENT"), start))
        assertEquals(UiText.res(R.string.chat_hint_opens_at, "10:30"), ChatRules.windowHint(booking, start - CHAT_OPEN_BEFORE_MS - 1))
        assertEquals(UiText.res(R.string.chat_hint_closed), ChatRules.windowHint(booking, end + 1))
        assertNull(ChatRules.windowHint(booking, start))
    }

    @Test fun `draft is limited to 2000 characters and must not be blank`() {
        assertEquals(CHAT_MESSAGE_MAX, ChatRules.clampDraft("a".repeat(2500)).length)
        assertFalse(ChatRules.draftValid("   "))
        assertTrue(ChatRules.draftValid("  hai "))
        assertTrue(ChatRules.draftValid("a".repeat(2000)))
        assertFalse(ChatRules.draftValid("a".repeat(2001)))
    }

    @Test fun `messages merge without duplicates in seq order`() {
        val merged = ChatRules.merge(listOf(msg("a", 5), msg("b", 9)), listOf(msg("b", 9), msg("c", 7)))
        assertEquals(listOf("a", "c", "b"), merged.map { it.id })
        assertEquals(9L, ChatRules.lastSeq(merged))
        assertEquals(0L, ChatRules.lastSeq(emptyList()))
    }

    @Test fun `start label is start, join for an active history session, new after an end`() {
        assertEquals(StartAction.START, ChatRules.startAction(ChatPhase.IDLE, false, emptyList()))
        assertEquals(StartAction.JOIN, ChatRules.startAction(ChatPhase.IDLE, false, listOf(session())))
        assertEquals(StartAction.NEW, ChatRules.startAction(ChatPhase.ENDED, false, listOf(session(status = "ENDED"))))
        assertEquals(StartAction.NEW, ChatRules.startAction(ChatPhase.IDLE, true, emptyList()))
        assertEquals("Mulai konsultasi", UiText.res(StartAction.START.label).inId)
        assertEquals("Gabung sesi", UiText.res(StartAction.JOIN.label).inId)
        assertEquals("Mulai sesi baru", UiText.res(StartAction.NEW.label).inId)
    }

    @Test fun `end reasons and server conflicts have texts in both languages`() {
        assertEquals("Sesi berakhir karena Anda keluar dari aplikasi.", ChatRules.endReasonText("LEFT_APP", leftHere = true).inId)
        // M1: the server stores LEFT_APP for whoever left, so without leftHere the wording is neutral.
        assertEquals("Sesi berakhir karena salah satu peserta keluar dari aplikasi.", ChatRules.endReasonText("LEFT_APP").inId)
        assertEquals("The session ended because a participant left the app.", ChatRules.endReasonText("LEFT_APP").inEn)
        assertEquals("The session ended. The teacher ended it.", ChatRules.endReasonText("ENDED_BY_TEACHER").inEn)
        assertEquals(UiText.res(R.string.chat_end_generic), ChatRules.endReasonText(null))
        assertEquals(UiText.res(R.string.chat_error_window_closed), ChatRules.errorText(conflict("SESSION_WINDOW_CLOSED")))
        assertEquals(UiText.res(R.string.chat_error_not_confirmed), ChatRules.errorText(conflict("BOOKING_NOT_CONFIRMED")))
        assertTrue(ChatRules.isSessionGone(conflict("SESSION_ENDED")))
        assertTrue(ChatRules.isSessionGone(AppError.Api(404, "NOT_FOUND", "x")))
        assertFalse(ChatRules.isSessionGone(AppError.Offline(IOException())))
    }

    // ---------------------------------------------------------------- ViewModel transitions

    @Test fun `start makes the session active, polls with the seq cursor and sends heartbeats`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        src.pending += listOf(msg("m1", 41), msg("m2", 57))
        var marked = false
        src.startResult = Result.success(StartedSession(session(), created = true))
        src.heartbeatResult = Result.success(session())
        val vm = vm(src, onStarted = { marked = true })
        runCurrent()
        assertEquals(ChatPhase.IDLE, vm.state.value.phase)
        assertEquals(StartAction.START, vm.state.value.startAction)
        assertEquals(0, src.count("start"))

        vm.start()
        runCurrent()
        assertEquals(ChatPhase.ACTIVE, vm.state.value.phase)
        assertTrue(marked)
        assertEquals(listOf("m1", "m2"), vm.state.value.messages.map { it.id })
        assertEquals(UiText.res(R.string.chat_new_message_a11y, "Halo"), vm.state.value.announcement)

        advanceTimeBy(CHAT_POLL_MS); runCurrent()
        assertEquals(listOf(0L, 57L), src.afterSeqs)
        assertEquals(0, src.count("heartbeat"))
        advanceTimeBy(CHAT_HEARTBEAT_MS); runCurrent()
        assertTrue(src.count("heartbeat") >= 1)
        assertEquals(ChatPhase.ACTIVE, vm.state.value.phase)

        vm.leaveApp(); runCurrent()
    }

    @Test fun `409 SESSION_ENDED on heartbeat stops polling and shows the server reason`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        src.heartbeatResult = Result.failure(conflict("SESSION_ENDED"))
        src.sessionResult = Result.success(session(status = "ENDED", reason = "ENDED_BY_TEACHER"))
        advanceTimeBy(CHAT_HEARTBEAT_MS); runCurrent()
        assertEquals(ChatPhase.ENDED, vm.state.value.phase)
        assertEquals("ENDED_BY_TEACHER", vm.state.value.endReason)
        assertEquals(StartAction.NEW, vm.state.value.startAction)

        val polls = src.count("messages"); val beats = src.count("heartbeat")
        advanceTimeBy(60_000); runCurrent()
        assertEquals(polls, src.count("messages"))
        assertEquals(beats, src.count("heartbeat"))
        assertEquals(1, src.count("start")) // never restarted on its own
    }

    @Test fun `409 SESSION_ENDED on send ends the session and keeps no loop running`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        src.sendResult = Result.failure(conflict("SESSION_ENDED"))
        src.sessionResult = Result.success(session(status = "ENDED", reason = "HEARTBEAT_TIMEOUT"))
        vm.setDraft("  Halo Bu  ")
        assertTrue(vm.state.value.canSend)
        vm.send(); runCurrent()
        assertTrue("send:Halo Bu" in src.calls)
        assertEquals(ChatPhase.ENDED, vm.state.value.phase)
        assertEquals("HEARTBEAT_TIMEOUT", vm.state.value.endReason)
        val polls = src.count("messages")
        advanceTimeBy(30_000); runCurrent()
        assertEquals(polls, src.count("messages"))
    }

    @Test fun `a sent message is appended and the draft cleared, offline keeps the draft`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        src.sendResult = Result.success(msg("p1", 70, role = "PARENT", body = "Hai"))
        vm.setDraft("Hai"); vm.send(); runCurrent()
        assertEquals("", vm.state.value.draft)
        assertEquals("p1", vm.state.value.messages.last().id)

        src.sendResult = Result.failure(AppError.Offline(IOException()))
        vm.setDraft("Lagi"); vm.send(); runCurrent()
        assertEquals("Lagi", vm.state.value.draft)
        assertEquals(UiText.res(R.string.error_offline), vm.state.value.error)
        assertEquals(ChatPhase.ACTIVE, vm.state.value.phase)
        vm.leaveApp(); runCurrent()
    }

    @Test fun `start refused outside the window returns to idle with the reason`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        src.startResult = Result.failure(conflict("SESSION_WINDOW_CLOSED"))
        val vm = vm(src)
        runCurrent()
        vm.start(); runCurrent()
        assertEquals(ChatPhase.IDLE, vm.state.value.phase)
        assertEquals(UiText.res(R.string.chat_error_window_closed), vm.state.value.error)
        assertNull(vm.state.value.session)
    }

    @Test fun `leaving the app ends with LEFT_APP and nothing reconnects`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        val observer = LeaveAppObserver(vm::leaveApp)
        observer.onStateChanged(NoOwner, Lifecycle.Event.ON_PAUSE)
        assertEquals(ChatPhase.ACTIVE, vm.state.value.phase)

        observer.onStateChanged(NoOwner, Lifecycle.Event.ON_STOP)
        runCurrent()
        assertEquals(ChatPhase.ENDED, vm.state.value.phase)
        assertEquals(listOf("s1" to END_LEFT_APP), src.ends)
        assertEquals("LEFT_APP", vm.state.value.endReason)
        assertEquals(UiText.res(R.string.chat_end_left_app), vm.state.value.endedText)
        assertEquals(1, vm.state.value.endedCount)

        // Coming back (ON_START / ON_RESUME) and time passing never restart, join or poll again.
        observer.onStateChanged(NoOwner, Lifecycle.Event.ON_START)
        observer.onStateChanged(NoOwner, Lifecycle.Event.ON_RESUME)
        val polls = src.count("messages")
        advanceTimeBy(120_000); runCurrent()
        assertEquals(1, src.count("start"))
        assertEquals(polls, src.count("messages"))
        assertEquals(0, src.count("heartbeat"))
        assertEquals(StartAction.NEW, vm.state.value.startAction)
        // A second stop does not end twice.
        vm.leaveApp(); runCurrent()
        assertEquals(1, src.ends.size)
    }

    @Test fun `screen stop ends the session except during a configuration change`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        var changing = true
        val observer = LeaveScreenObserver({ changing }, vm::leaveApp)
        observer.onStateChanged(NoOwner, Lifecycle.Event.ON_STOP) // rotation
        assertEquals(ChatPhase.ACTIVE, vm.state.value.phase)
        changing = false
        observer.onStateChanged(NoOwner, Lifecycle.Event.ON_STOP)
        runCurrent()
        assertEquals(ChatPhase.ENDED, vm.state.value.phase)
        assertEquals(listOf("s1" to END_LEFT_APP), src.ends)
    }

    @Test fun `leaving while the start is in flight ends the new session at once`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        src.startResult = Result.success(StartedSession(session(), created = true))
        val vm = vm(src)
        runCurrent()
        vm.start()
        vm.leaveApp() // before the start response is processed
        runCurrent()
        assertEquals(ChatPhase.ENDED, vm.state.value.phase)
        assertEquals(listOf("s1" to END_LEFT_APP), src.ends)
        assertEquals(0, src.count("messages"))
    }

    @Test fun `back asks first, confirming ends with USER_ENDED and leaves`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        assertTrue(vm.requestEnd(EndOrigin.BACK))
        assertEquals(EndOrigin.BACK, vm.state.value.endDialog)
        vm.dismissEnd()
        assertEquals(ChatPhase.ACTIVE, vm.state.value.phase)

        vm.requestEnd(EndOrigin.BACK)
        var left = false
        vm.confirmEnd { left = true }
        runCurrent()
        assertTrue(left)
        assertEquals(ChatPhase.ENDED, vm.state.value.phase)
        assertEquals(listOf("s1" to END_USER_ENDED), src.ends)
        // Not active any more: Back just leaves.
        assertFalse(vm.requestEnd(EndOrigin.BACK))
    }

    @Test fun `a screen restored after process death shows ended and never resumes`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        src.history = listOf(session(status = "ENDED", reason = "LEFT_APP"))
        val vm = vm(src, restored = true)
        runCurrent()
        val s = vm.state.value
        assertEquals(ChatPhase.ENDED, s.phase)
        assertTrue(s.restored)
        assertNull(s.session)
        // L3: the old session is not known after a recreation, so no reason of some other session is shown.
        assertNull(s.endReason)
        assertEquals(UiText.res(R.string.chat_end_generic), s.endedText)
        assertEquals(StartAction.NEW, s.startAction)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(0, src.count("start"))
        assertEquals(0, src.count("heartbeat"))
        assertEquals(0, src.count("messages"))
    }

    @Test fun `an active session in the history is offered as join, never joined automatically`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        src.history = listOf(session(id = "s9"))
        val vm = vm(src)
        runCurrent()
        assertEquals(StartAction.JOIN, vm.state.value.startAction)
        assertEquals(0, src.count("start"))
    }

    @Test fun `demo mode makes no server call`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = vm(src, demo = true)
        runCurrent()
        vm.start(); runCurrent()
        assertEquals(ChatPhase.DEMO, vm.state.value.phase)
        assertTrue(src.calls.isEmpty())
    }

    @Test fun `loading reads the booking and the history`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = vm(src)
        runCurrent()
        assertEquals(UiState.Success(booking), vm.state.value.booking)
        assertEquals(UiState.Success(emptyList<ConsultationSession>()), vm.state.value.history)
    }

    // ---------------------------------------------------------------- review follow-ups (2026-12-02)

    @Test fun `M1 a LEFT_APP learned from the server reads neutral, in the banner and in history`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        src.heartbeatResult = Result.failure(conflict("SESSION_ENDED"))
        src.sessionResult = Result.success(session(status = "ENDED", reason = "LEFT_APP"))
        advanceTimeBy(CHAT_HEARTBEAT_MS); runCurrent()
        assertEquals("LEFT_APP", vm.state.value.endReason)
        assertEquals(UiText.res(R.string.chat_end_left_app_other), vm.state.value.endedText)
        assertEquals(UiText.res(R.string.chat_end_left_app_other), vm.state.value.historyStatus(session(status = "ENDED", reason = "LEFT_APP")))
    }

    @Test fun `M1 only the session this screen left says you left`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        vm.leaveApp(); runCurrent()
        val s = vm.state.value
        assertEquals(UiText.res(R.string.chat_end_left_app), s.historyStatus(session(status = "ENDED", reason = "LEFT_APP")))
        assertEquals(UiText.res(R.string.chat_end_left_app_other), s.historyStatus(session(id = "other", status = "ENDED", reason = "LEFT_APP")))
    }

    @Test fun `M2 finished bookings show history only, the start button only for startable statuses`() {
        assertTrue(ChatRules.showsStart("CONFIRMED"))
        assertTrue(ChatRules.showsStart("WAITING_CONFIRMATION"))
        assertFalse(ChatRules.showsStart("COMPLETED"))
        assertFalse(ChatRules.showsStart("NO_SHOW"))
        assertFalse(ChatRules.showsStart("CANCELLED"))
        assertEquals(UiText.res(R.string.chat_hint_history_only), ChatRules.windowHint(booking.copy(status = "COMPLETED"), now))
        assertEquals(ChatEntry.ROOM, chatEntry("CONFIRMED", hasSessions = false))
        assertEquals(ChatEntry.HISTORY, chatEntry("COMPLETED", hasSessions = false))
        assertEquals(ChatEntry.HISTORY, chatEntry("NO_SHOW", hasSessions = false))
        assertEquals(ChatEntry.HISTORY, chatEntry("CANCELLED", hasSessions = true))
        assertEquals(ChatEntry.NONE, chatEntry("CANCELLED", hasSessions = false))
        assertEquals(ChatEntry.NONE, chatEntry("PENDING_PAYMENT", hasSessions = false))
        assertEquals("Riwayat chat", UiText.res(R.string.chat_history_entry).inId)
        assertEquals("Chat history", UiText.res(R.string.chat_history_entry).inEn)
    }

    @Test fun `M2 a completed booking loads its history and transcripts without any start`() = runTest(dispatcher) {
        val src = FakeSource(booking.copy(status = "COMPLETED"))
        src.history = listOf(session(status = "ENDED", reason = "BOOKING_ENDED"))
        val vm = vm(src)
        runCurrent()
        vm.toggleTranscript("s1"); runCurrent()
        assertEquals(UiState.Success(emptyList<ConsultationMessage>()), vm.state.value.transcripts["s1"])
        assertEquals(0, src.count("start"))
    }

    @Test fun `L1 a start in flight when the screen goes away is ended as soon as it arrives`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        src.startResult = Result.success(StartedSession(session(), created = true))
        val vm = vm(src)
        runCurrent()
        vm.start()
        vm.screenGone() // popped before the response
        runCurrent()
        assertEquals(1, src.count("start"))
        assertEquals(listOf("s1" to END_LEFT_APP), src.ends)
        assertEquals(0, src.count("messages"))
        assertEquals(0, src.count("heartbeat"))
    }

    @Test fun `L1 popping an active screen ends with LEFT_APP`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        vm.screenGone(); runCurrent()
        assertEquals(listOf("s1" to END_LEFT_APP), src.ends)
        val polls = src.count("messages")
        advanceTimeBy(30_000); runCurrent()
        assertEquals(polls, src.count("messages"))
    }

    @Test fun `L2 a failed end is retried before a new start and never offered as join`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val memory = EndedSessionMemory()
        val vm = started(src, memory)
        src.endMode = "fail"
        src.history = listOf(session()) // the server still lists s1 as ACTIVE
        vm.leaveApp(); runCurrent()
        assertEquals(StartAction.NEW, vm.state.value.startAction)
        assertTrue(src.ends.isNotEmpty())

        src.endMode = "ok"
        src.ends.clear(); src.calls.clear()
        src.startResult = Result.success(StartedSession(session(id = "s2"), created = true))
        vm.start(); runCurrent()
        assertEquals("s1" to END_LEFT_APP, src.ends.first())
        assertTrue(src.calls.indexOf("end") < src.calls.indexOf("start"))
        vm.leaveApp(); runCurrent()
    }

    @Test fun `L2 a new screen in the same process retries the end and never offers join`() = runTest(dispatcher) {
        val memory = EndedSessionMemory()
        memory.record("s1", END_LEFT_APP)
        val src = FakeSource(booking)
        src.history = listOf(session())
        val vm = vm(src, memory = memory)
        runCurrent()
        assertEquals("s1" to END_LEFT_APP, src.ends.first())
        assertEquals(StartAction.START, vm.state.value.startAction)
        assertEquals(0, src.count("start"))
    }

    @Test fun `L10 an end that throws or fails never crashes`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        val vm = started(src)
        src.endMode = "throw"
        vm.leaveApp(); runCurrent()
        assertEquals(ChatPhase.ENDED, vm.state.value.phase)
        val src2 = FakeSource(booking).also { it.endMode = "fail" }
        val vm2 = started(src2)
        vm2.screenGone(); runCurrent()
        assertEquals(listOf("s1" to END_LEFT_APP), src2.ends)
    }

    @Test fun `L5 each new teacher message gets its own announcement key`() = runTest(dispatcher) {
        val src = FakeSource(booking)
        src.pending += listOf(msg("m1", 1, body = "Ya"))
        src.pending += listOf(msg("m2", 2, body = "Ya"))
        val vm = started(src)
        assertEquals("m1", vm.state.value.announcementKey)
        advanceTimeBy(CHAT_POLL_MS); runCurrent()
        assertEquals("m2", vm.state.value.announcementKey)
        vm.leaveApp(); runCurrent()
    }

    private object NoOwner : LifecycleOwner {
        override val lifecycle: Lifecycle get() = throw UnsupportedOperationException("not used")
    }
}
