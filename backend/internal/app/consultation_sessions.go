package app

// In-app consultation chat sessions (TT-031, ADR 0019). A consultation happens only inside the app as a
// text chat session that belongs to one CONFIRMED booking. Every rule is enforced here, server-side:
//   - start only within [start_at - sessionEarlyWindow, end_at] of a CONFIRMED booking;
//   - at most one ACTIVE session per booking (booking row lock + partial unique index);
//   - lazy expiry on every request touching a session, inside the request transaction with the session
//     row locked: booking over / no longer CONFIRMED -> BOOKING_ENDED, a joined role silent for longer
//     than sessionHeartbeatTimeout -> HEARTBEAT_TIMEOUT. No background worker is needed;
//   - an ENDED session never becomes ACTIVE again; continuing needs an explicit new start;
//   - only the booking's Parent and Teacher can see a session (everyone else gets 404).
// Sessions and messages are PostgreSQL business data and are never cached in Redis.

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/platform"
)

// Package variables (not constants) so tests can shorten them.
var (
	sessionHeartbeatTimeout = 30 * time.Second // a joined role silent for longer than this ends the session
	sessionEarlyWindow      = 10 * time.Minute // a session can start this long before the booking start
	sessionNotifyQuiet      = 10 * time.Minute // at most one "session started" notification per booking and recipient in this period
)

const (
	sessionMessageMaxChars = 2000
	sessionMessagesDefault = 100
	sessionMessagesMax     = 200
	sessionHistoryMax      = 100 // GET .../sessions returns at most this many, newest first
)

const (
	sessionActive = "ACTIVE"
	sessionEnded  = "ENDED"
)

type ConsultationSessionDTO struct {
	ID              uuid.UUID  `json:"id"`
	BookingID       uuid.UUID  `json:"booking_id"`
	Status          string     `json:"status"`
	StartedBy       string     `json:"started_by"`
	StartedAt       time.Time  `json:"started_at"`
	EndedAt         *time.Time `json:"ended_at"`
	EndReason       *string    `json:"end_reason"`
	ParentJoinedAt  *time.Time `json:"parent_joined_at"`
	TeacherJoinedAt *time.Time `json:"teacher_joined_at"`
	ClosesAt        time.Time  `json:"closes_at"`
}

type ConsultationMessageDTO struct {
	ID         uuid.UUID `json:"id"`
	SessionID  uuid.UUID `json:"session_id"`
	Seq        int64     `json:"seq"`
	SenderRole string    `json:"sender_role"`
	Body       string    `json:"body"`
	CreatedAt  time.Time `json:"created_at"`
}

// sessionRow is a session plus the booking fields the rules need. Only dto is ever returned.
type sessionRow struct {
	dto                             ConsultationSessionDTO
	parentLastSeen, teacherLastSeen *time.Time
	parentID, teacherID             uuid.UUID
	bookingStatus                   string
	bookingStart, bookingEnd        time.Time
}

const sessionSelect = `SELECT s.id, s.booking_id, s.status, s.started_by, s.started_at, s.ended_at, s.end_reason,
	s.parent_joined_at, s.teacher_joined_at, s.closes_at, s.parent_last_seen_at, s.teacher_last_seen_at,
	b.parent_id, b.teacher_id, b.status, b.start_at, b.end_at
	FROM consultation_sessions s JOIN consultation_bookings b ON b.id = s.booking_id`

func scanSessionRow(r pgx.Row) (*sessionRow, error) {
	x := &sessionRow{}
	d := &x.dto
	err := r.Scan(&d.ID, &d.BookingID, &d.Status, &d.StartedBy, &d.StartedAt, &d.EndedAt, &d.EndReason,
		&d.ParentJoinedAt, &d.TeacherJoinedAt, &d.ClosesAt, &x.parentLastSeen, &x.teacherLastSeen,
		&x.parentID, &x.teacherID, &x.bookingStatus, &x.bookingStart, &x.bookingEnd)
	return x, err
}

func errSessionEnded() error {
	return httpx.Conflict("SESSION_ENDED", "Sesi konsultasi sudah berakhir. Mulai sesi baru bila jadwal masih berlangsung.")
}

func sessionNotFound() error { return httpx.NotFound("Sesi konsultasi") }

// participantRole is the caller's role in the session's booking, or "" when the caller is not a participant
// (Admins included: only the booking's Parent and Teacher can read a session).
func participantRole(p *auth.Principal, parentID, teacherID uuid.UUID) string {
	switch {
	case p.Role == auth.RoleParent && p.ID == parentID:
		return auth.RoleParent
	case p.Role == auth.RoleTeacher && p.ID == teacherID:
		return auth.RoleTeacher
	}
	return ""
}

func heartbeatStale(lastSeen *time.Time, now time.Time) bool {
	return lastSeen != nil && now.Sub(*lastSeen) > sessionHeartbeatTimeout
}

// expireSessionTx applies the expiry rules to a locked ACTIVE session and persists the end.
func expireSessionTx(ctx context.Context, tx pgx.Tx, r *sessionRow, now time.Time) error {
	if r.dto.Status != sessionActive {
		return nil
	}
	reason := ""
	switch {
	case now.After(r.dto.ClosesAt), r.bookingStatus != "CONFIRMED", now.After(r.bookingEnd),
		now.Before(r.bookingStart.Add(-sessionEarlyWindow)):
		// The booking time is over, or the booking was completed, cancelled or moved meanwhile.
		reason = "BOOKING_ENDED"
	case heartbeatStale(r.parentLastSeen, now), heartbeatStale(r.teacherLastSeen, now):
		reason = "HEARTBEAT_TIMEOUT"
	}
	if reason == "" {
		return nil
	}
	return endSessionTx(ctx, tx, r, reason, now)
}

// endSessionTx moves a locked ACTIVE session to ENDED. ENDED is terminal: the WHERE clause never reopens.
// The session is also recorded in the request's ended-session collector (if any), so its video room is
// closed after the commit (TT-048, ADR 0025).
func endSessionTx(ctx context.Context, tx pgx.Tx, r *sessionRow, reason string, now time.Time) error {
	err := tx.QueryRow(ctx, `UPDATE consultation_sessions SET status='ENDED', end_reason=$2, ended_at=GREATEST($3::timestamptz, started_at), updated_at=now()
		WHERE id=$1 AND status='ACTIVE' RETURNING status, end_reason, ended_at`, r.dto.ID, reason, now).
		Scan(&r.dto.Status, &r.dto.EndReason, &r.dto.EndedAt)
	if platform.IsNoRows(err) {
		return errors.New("consultation session changed while locked") // impossible under the row lock
	}
	if err == nil {
		if col, ok := ctx.Value(endedSessionsKey{}).(*endedSessions); ok {
			col.ids = append(col.ids, r.dto.ID)
		}
	}
	return err
}

// endedSessions collects the sessions a request ended; their video rooms are closed after the commit.
type endedSessions struct{ ids []uuid.UUID }

type endedSessionsKey struct{}

func withEndedSessions(ctx context.Context) (context.Context, *endedSessions) {
	col := &endedSessions{}
	return context.WithValue(ctx, endedSessionsKey{}, col), col
}

// markPresentTx records a start, join or heartbeat of role: sets *_joined_at once and *_last_seen_at always.
func markPresentTx(ctx context.Context, tx pgx.Tx, r *sessionRow, role string, now time.Time) error {
	q := `UPDATE consultation_sessions SET parent_joined_at=COALESCE(parent_joined_at, $2), parent_last_seen_at=$2, updated_at=now()
		WHERE id=$1 RETURNING parent_joined_at, parent_last_seen_at`
	joined, seen := &r.dto.ParentJoinedAt, &r.parentLastSeen
	if role == auth.RoleTeacher {
		q = `UPDATE consultation_sessions SET teacher_joined_at=COALESCE(teacher_joined_at, $2), teacher_last_seen_at=$2, updated_at=now()
			WHERE id=$1 RETURNING teacher_joined_at, teacher_last_seen_at`
		joined, seen = &r.dto.TeacherJoinedAt, &r.teacherLastSeen
	}
	return tx.QueryRow(ctx, q, r.dto.ID, now).Scan(joined, seen)
}

// lockSessionTx locks a session row, checks that the caller is a participant (404 otherwise) and applies
// the expiry rules. Nothing is written before the participant check.
func lockSessionTx(ctx context.Context, tx pgx.Tx, id uuid.UUID, p *auth.Principal, now time.Time) (*sessionRow, string, error) {
	r, err := scanSessionRow(tx.QueryRow(ctx, sessionSelect+` WHERE s.id=$1 FOR UPDATE OF s`, id))
	if platform.IsNoRows(err) {
		return nil, "", sessionNotFound()
	}
	if err != nil {
		return nil, "", err
	}
	role := participantRole(p, r.parentID, r.teacherID)
	if role == "" {
		return nil, "", sessionNotFound()
	}
	return r, role, expireSessionTx(ctx, tx, r, now)
}

// activeSessionTx locks and expires the booking's ACTIVE session; nil when none is active afterwards.
func activeSessionTx(ctx context.Context, tx pgx.Tx, bookingID uuid.UUID, now time.Time) (*sessionRow, error) {
	r, err := scanSessionRow(tx.QueryRow(ctx, sessionSelect+` WHERE s.booking_id=$1 AND s.status='ACTIVE' FOR UPDATE OF s`, bookingID))
	if platform.IsNoRows(err) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	if err := expireSessionTx(ctx, tx, r, now); err != nil {
		return nil, err
	}
	if r.dto.Status != sessionActive {
		return nil, nil
	}
	return r, nil
}

// sessionTx runs fn on the caller's locked session in one transaction. fn returns (fail, err): err rolls
// back (database errors), fail is answered after the commit so a lazy expiry is persisted even when the
// request itself is refused (e.g. 409 SESSION_ENDED).
func (s *Server) sessionTx(c *gin.Context, fn func(ctx context.Context, tx pgx.Tx, r *sessionRow, role string, now time.Time) (fail error, err error)) (*sessionRow, error) {
	id, err := idParam(c, "id")
	if err != nil {
		return nil, sessionNotFound()
	}
	ctx, ended := withEndedSessions(c.Request.Context())
	now := s.now()
	var out *sessionRow
	var fail error
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		r, role, err := lockSessionTx(ctx, tx, id, me(c), now)
		if err != nil {
			return err
		}
		out = r
		if fn != nil {
			f, err := fn(ctx, tx, r, role, now)
			if err != nil {
				return err
			}
			fail = f
		}
		return nil
	})
	if err != nil {
		return nil, err
	}
	s.closeVideoRooms(ended.ids)
	return out, fail
}

// ---------- strict JSON binding ----------

// bindStrict decodes one JSON object into dst and refuses unknown fields with 422 (field name in details).
// An empty body is accepted only when allowEmpty.
func bindStrict(c *gin.Context, dst any, allowEmpty bool) error {
	raw, err := c.GetRawData()
	if err != nil {
		return httpx.BadRequest("JSON tidak valid")
	}
	if len(bytes.TrimSpace(raw)) == 0 {
		if allowEmpty {
			return nil
		}
		return httpx.BadRequest("JSON tidak valid")
	}
	dec := json.NewDecoder(bytes.NewReader(raw))
	dec.DisallowUnknownFields()
	if err := dec.Decode(dst); err != nil {
		var te *json.UnmarshalTypeError
		if errors.As(err, &te) {
			f := te.Field
			if f == "" {
				f = "body"
			}
			return httpx.Field(f, "tipe data salah")
		}
		if f, ok := strings.CutPrefix(err.Error(), "json: unknown field "); ok {
			return httpx.Field(strings.Trim(f, `"`), "field tidak diizinkan")
		}
		return httpx.BadRequest("JSON tidak valid")
	}
	if dec.More() {
		return httpx.BadRequest("JSON tidak valid")
	}
	return nil
}

// ---------- start / join and history (booking scoped) ----------

func (s *Server) parentStartSession(c *gin.Context)  { s.startSession(c, auth.RoleParent) }
func (s *Server) teacherStartSession(c *gin.Context) { s.startSession(c, auth.RoleTeacher) }
func (s *Server) parentSessions(c *gin.Context)      { s.bookingSessions(c, auth.RoleParent) }
func (s *Server) teacherSessions(c *gin.Context)     { s.bookingSessions(c, auth.RoleTeacher) }

func ownsBooking(role string, p *auth.Principal, parentID, teacherID uuid.UUID) bool {
	return (role == auth.RoleParent && parentID == p.ID) || (role == auth.RoleTeacher && teacherID == p.ID)
}

// startSession starts a new session (201) or joins the booking's ACTIVE one (200). The booking row is
// locked FOR UPDATE, so parallel starts for one booking are serialized and produce one session; the partial
// unique index is the database backstop.
func (s *Server) startSession(c *gin.Context, role string) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx, ended := withEndedSessions(c.Request.Context())
	now := s.now()
	var out *sessionRow
	var fail error
	created := false
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		b, err := lockBooking(ctx, tx, id)
		if err != nil {
			return err
		}
		if !ownsBooking(role, me(c), b.ParentID, b.TeacherID) {
			return httpx.NotFound("Booking")
		}
		// An expired ACTIVE session is ended (and persisted) first; it is never joined or reopened.
		cur, err := activeSessionTx(ctx, tx, b.ID, now)
		if err != nil {
			return err
		}
		if cur == nil {
			if b.Status != "CONFIRMED" {
				fail = httpx.Conflict("BOOKING_NOT_CONFIRMED", "Sesi hanya bisa dimulai untuk booking yang sudah dikonfirmasi")
				return nil
			}
			if now.Before(b.StartAt.Add(-sessionEarlyWindow)) || now.After(b.EndAt) {
				fail = httpx.Conflict("SESSION_WINDOW_CLOSED", "Sesi hanya bisa dimulai mulai 10 menit sebelum jadwal sampai jadwal berakhir")
				return nil
			}
			if cur, created, err = createOrJoinSessionTx(ctx, tx, b, role, now); err != nil {
				return err
			}
		}
		if !created {
			if err := markPresentTx(ctx, tx, cur, role, now); err != nil {
				return err
			}
		}
		out = cur
		return nil
	})
	if err == nil {
		s.closeVideoRooms(ended.ids)
		err = fail
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if created {
		httpx.Created(c, out.dto)
		return
	}
	httpx.OK(c, out.dto)
}

// createOrJoinSessionTx inserts a new ACTIVE session for a validated booking and notifies the other
// participant. If another ACTIVE session already exists (unique violation: a writer that did not hold the
// booking lock won the race), it returns that session instead with created=false; the caller then joins it.
func createOrJoinSessionTx(ctx context.Context, tx pgx.Tx, b *bookingRow, role string, now time.Time) (*sessionRow, bool, error) {
	newID, err := insertSessionTx(ctx, tx, b, role, now)
	if err != nil {
		return nil, false, err
	}
	if newID == uuid.Nil {
		cur, err := activeSessionTx(ctx, tx, b.ID, now)
		if err != nil {
			return nil, false, err
		}
		if cur == nil {
			return nil, false, errors.New("consultation session: active session vanished after unique violation")
		}
		return cur, false, nil
	}
	cur, err := scanSessionRow(tx.QueryRow(ctx, sessionSelect+` WHERE s.id=$1`, newID))
	if err != nil {
		return nil, false, err
	}
	if err := notifySessionStarted(ctx, tx, b, cur.dto.ID, role, now); err != nil {
		return nil, false, err
	}
	return cur, true, nil
}

// insertSessionTx inserts a new ACTIVE session inside a savepoint; uuid.Nil means another ACTIVE session
// already exists (unique violation), and the outer transaction stays usable.
func insertSessionTx(ctx context.Context, tx pgx.Tx, b *bookingRow, role string, now time.Time) (uuid.UUID, error) {
	q := `INSERT INTO consultation_sessions (booking_id, started_by, started_at, closes_at, parent_joined_at, parent_last_seen_at)
		VALUES ($1,$2,$3,$4,$3,$3) RETURNING id`
	if role == auth.RoleTeacher {
		q = `INSERT INTO consultation_sessions (booking_id, started_by, started_at, closes_at, teacher_joined_at, teacher_last_seen_at)
			VALUES ($1,$2,$3,$4,$3,$3) RETURNING id`
	}
	sp, err := tx.Begin(ctx)
	if err != nil {
		return uuid.Nil, err
	}
	var id uuid.UUID
	err = sp.QueryRow(ctx, q, b.ID, role, now, b.EndAt).Scan(&id)
	if platform.IsUniqueViolation(err, "consultation_sessions_one_active_idx") {
		_ = sp.Rollback(ctx)
		return uuid.Nil, nil
	}
	if err != nil {
		_ = sp.Rollback(ctx)
		return uuid.Nil, err
	}
	return id, sp.Commit(ctx)
}

// notifySessionStarted tells the other participant, in the same transaction. It is sent once per session
// (dedupe key) and skipped when that recipient already got one for this booking within sessionNotifyQuiet,
// so ending and restarting (e.g. a hidden browser tab) does not send a push each time. The caller holds
// the booking row lock, so this check is serialized per booking.
func notifySessionStarted(ctx context.Context, tx pgx.Tx, b *bookingRow, sessionID uuid.UUID, startedBy string, now time.Time) error {
	target, link, who := b.TeacherID, "/teacher/consultations/"+b.ID.String()+"/session", "Orang tua"
	if startedBy == auth.RoleTeacher {
		target, link, who = b.ParentID, "bookings/"+b.ID.String(), "Guru"
	}
	var recent bool
	if err := tx.QueryRow(ctx, `SELECT EXISTS (SELECT 1 FROM notifications WHERE user_id=$1 AND type='CONSULTATION_SESSION_STARTED'
		AND data->>'booking_id'=$2 AND created_at > $3)`, target, b.ID.String(), now.Add(-sessionNotifyQuiet)).Scan(&recent); err != nil {
		return err
	}
	if recent {
		return nil
	}
	return notify.Send(ctx, tx, notify.Event{UserID: target, Type: "CONSULTATION_SESSION_STARTED", Category: "CONSULTATION",
		Title: "Sesi konsultasi dimulai", Body: who + " memulai sesi chat konsultasi " + fmtWIB(b.StartAt) + ". Buka aplikasi untuk bergabung.",
		DeepLink: link, Data: map[string]any{"booking_id": b.ID.String(), "session_id": sessionID.String()},
		DedupeKey: "consultation-session-started:" + sessionID.String()})
}

// bookingSessions lists a booking's sessions, newest first, after expiring its ACTIVE one if due.
func (s *Server) bookingSessions(c *gin.Context, role string) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx, ended := withEndedSessions(c.Request.Context())
	now := s.now()
	out := []ConsultationSessionDTO{}
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var parentID, teacherID uuid.UUID
		err := tx.QueryRow(ctx, `SELECT parent_id, teacher_id FROM consultation_bookings WHERE id=$1`, id).Scan(&parentID, &teacherID)
		if platform.IsNoRows(err) || (err == nil && !ownsBooking(role, me(c), parentID, teacherID)) {
			return httpx.NotFound("Booking")
		}
		if err != nil {
			return err
		}
		if _, err := activeSessionTx(ctx, tx, id, now); err != nil {
			return err
		}
		rows, err := tx.Query(ctx, sessionSelect+` WHERE s.booking_id=$1 ORDER BY s.started_at DESC, s.id DESC LIMIT $2`, id, sessionHistoryMax)
		if err != nil {
			return err
		}
		defer rows.Close()
		for rows.Next() {
			r, err := scanSessionRow(rows)
			if err != nil {
				return err
			}
			out = append(out, r.dto)
		}
		return rows.Err()
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.closeVideoRooms(ended.ids)
	httpx.OK(c, out)
}

// ---------- shared session endpoints (participants only) ----------

func (s *Server) getConsultationSession(c *gin.Context) {
	r, err := s.sessionTx(c, nil)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, r.dto)
}

func (s *Server) heartbeatConsultationSession(c *gin.Context) {
	r, err := s.sessionTx(c, func(ctx context.Context, tx pgx.Tx, r *sessionRow, role string, now time.Time) (error, error) {
		if r.dto.Status != sessionActive {
			return errSessionEnded(), nil
		}
		return nil, markPresentTx(ctx, tx, r, role, now)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, r.dto)
}

func (s *Server) endConsultationSession(c *gin.Context) {
	var req struct {
		Reason *string `json:"reason"`
	}
	// Empty body, `{}` or a null reason default to USER_ENDED.
	if err := bindStrict(c, &req, true); err != nil {
		httpx.Fail(c, err)
		return
	}
	if req.Reason == nil {
		def := "USER_ENDED"
		req.Reason = &def
	}
	if *req.Reason != "LEFT_APP" && *req.Reason != "USER_ENDED" {
		httpx.Fail(c, httpx.Field("reason", "harus salah satu dari: LEFT_APP USER_ENDED"))
		return
	}
	r, err := s.sessionTx(c, func(ctx context.Context, tx pgx.Tx, r *sessionRow, role string, now time.Time) (error, error) {
		if r.dto.Status != sessionActive {
			return nil, nil // idempotent: an ended session is returned unchanged
		}
		reason := "LEFT_APP"
		if *req.Reason == "USER_ENDED" {
			reason = map[string]string{auth.RoleParent: "ENDED_BY_PARENT", auth.RoleTeacher: "ENDED_BY_TEACHER"}[role]
		}
		return nil, endSessionTx(ctx, tx, r, reason, now)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, r.dto)
}

func (s *Server) listConsultationMessages(c *gin.Context) {
	after, err := strconv.ParseInt(c.DefaultQuery("after_seq", "0"), 10, 64)
	if err != nil || after < 0 {
		httpx.Fail(c, httpx.Field("after_seq", "harus bilangan bulat ≥ 0"))
		return
	}
	limit, err := strconv.Atoi(c.DefaultQuery("limit", strconv.Itoa(sessionMessagesDefault)))
	if err != nil || limit < 1 || limit > sessionMessagesMax {
		httpx.Fail(c, httpx.Field("limit", "1 sampai 200"))
		return
	}
	out := []ConsultationMessageDTO{}
	_, err = s.sessionTx(c, func(ctx context.Context, tx pgx.Tx, r *sessionRow, _ string, _ time.Time) (error, error) {
		// Readable after the end. Inserts lock the session row, so a seq is never committed behind a cursor.
		rows, err := tx.Query(ctx, `SELECT id, session_id, seq, sender_role, body, created_at FROM consultation_messages
			WHERE session_id=$1 AND seq > $2 ORDER BY seq LIMIT $3`, r.dto.ID, after, limit)
		if err != nil {
			return nil, err
		}
		out, err = pgx.CollectRows(rows, scanMessage)
		if out == nil {
			out = []ConsultationMessageDTO{}
		}
		return nil, err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func scanMessage(r pgx.CollectableRow) (ConsultationMessageDTO, error) {
	var m ConsultationMessageDTO
	return m, r.Scan(&m.ID, &m.SessionID, &m.Seq, &m.SenderRole, &m.Body, &m.CreatedAt)
}

func (s *Server) sendConsultationMessage(c *gin.Context) {
	var req struct {
		Body *string `json:"body"`
	}
	if err := bindStrict(c, &req, false); err != nil {
		httpx.Fail(c, err)
		return
	}
	if req.Body == nil {
		httpx.Fail(c, httpx.Field("body", "wajib diisi"))
		return
	}
	body := strings.TrimSpace(*req.Body)
	if n := utf8.RuneCountInString(body); n < 1 || n > sessionMessageMaxChars || strings.ContainsRune(body, 0) {
		httpx.Fail(c, httpx.Field("body", "harus 1 sampai 2000 karakter"))
		return
	}
	var msg ConsultationMessageDTO
	_, err := s.sessionTx(c, func(ctx context.Context, tx pgx.Tx, r *sessionRow, role string, now time.Time) (error, error) {
		if r.dto.Status != sessionActive {
			return errSessionEnded(), nil
		}
		// Sending counts as presence (review M1): the sender's role joins if it had not, and from then on
		// it is subject to the heartbeat timeout. Reading messages does not count as presence.
		if err := markPresentTx(ctx, tx, r, role, now); err != nil {
			return nil, err
		}
		rows, err := tx.Query(ctx, `INSERT INTO consultation_messages (session_id, sender_id, sender_role, body) VALUES ($1,$2,$3,$4)
			RETURNING id, session_id, seq, sender_role, body, created_at`, r.dto.ID, me(c).ID, role, body)
		if err != nil {
			return nil, err
		}
		msg, err = pgx.CollectExactlyOneRow(rows, scanMessage)
		return nil, err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.Created(c, msg)
}
