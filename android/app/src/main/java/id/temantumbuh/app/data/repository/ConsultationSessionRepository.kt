package id.temantumbuh.app.data.repository

import id.temantumbuh.app.data.api.ConsultationSessionApi
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.api.parseApiError
import id.temantumbuh.app.domain.model.ConsultationMessage
import id.temantumbuh.app.domain.model.ConsultationSession
import id.temantumbuh.app.domain.model.ConsultationVideo
import id.temantumbuh.app.domain.model.EndSessionRequest
import id.temantumbuh.app.domain.model.SendMessageRequest

/** Result of `POST /bookings/{id}/sessions`: [created] is true for 201 (new session), false for 200 (joined). */
data class StartedSession(val session: ConsultationSession, val created: Boolean)

/**
 * In-app consultation chat (TT-031, ADR 0019). Thin wrapper over [ConsultationSessionApi]; failures are
 * [id.temantumbuh.app.data.api.AppError]. Nothing is cached or persisted: the session id lives only in the
 * caller's memory, so a session can never be restored after the app was left or the process recreated.
 */
class ConsultationSessionRepository(private val api: ConsultationSessionApi) {
    suspend fun start(bookingId: String): Result<StartedSession> = apiCall {
        val r = api.start(bookingId)
        val body = r.body()
        if (!r.isSuccessful || body == null) throw parseApiError(r.code(), r.errorBody()?.string())
        StartedSession(body.data, created = r.code() == 201)
    }

    suspend fun sessions(bookingId: String): Result<List<ConsultationSession>> = apiCall { api.sessions(bookingId).data }
    suspend fun session(sessionId: String): Result<ConsultationSession> = apiCall { api.session(sessionId).data }
    suspend fun heartbeat(sessionId: String): Result<ConsultationSession> = apiCall { api.heartbeat(sessionId).data }
    suspend fun end(sessionId: String, reason: String): Result<ConsultationSession> =
        apiCall { api.end(sessionId, EndSessionRequest(reason)).data }

    suspend fun messages(sessionId: String, afterSeq: Long = 0, limit: Int = PAGE): Result<List<ConsultationMessage>> =
        apiCall { api.messages(sessionId, afterSeq, limit).data }

    /** The whole (read-only) transcript of a session, page by page with the `seq` cursor. */
    suspend fun transcript(sessionId: String): Result<List<ConsultationMessage>> = apiCall {
        val all = mutableListOf<ConsultationMessage>()
        var after = 0L
        repeat(MAX_PAGES) {
            val page = api.messages(sessionId, after, MAX_LIMIT).data
            all += page
            if (page.size < MAX_LIMIT) return@apiCall all
            after = page.maxOf { it.seq }
        }
        all
    }

    /** TT-048: LiveKit token for the session's video room; null-free, failures are AppError. */
    suspend fun video(sessionId: String): Result<ConsultationVideo> = apiCall { api.video(sessionId).data }

    suspend fun send(sessionId: String, body: String): Result<ConsultationMessage> =
        apiCall { api.send(sessionId, SendMessageRequest(body)).data }

    companion object {
        const val PAGE = 100
        const val MAX_LIMIT = 200
        private const val MAX_PAGES = 50
    }
}
