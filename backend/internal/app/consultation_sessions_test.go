package app

import (
	"context"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/google/uuid"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/platform"
)

// TT-031 / ADR 0019: in-app consultation chat sessions, tested through the router with real IDs.

type liveBooking struct {
	teacher, parent acct
	booking         string
}

// bookingAt inserts a booking of a fresh verified Teacher and a fresh Parent with the given status and
// time [now+startIn, now+startIn+30m). The session rules only read the booking row, so the payment flow
// (covered in booking_test.go) is skipped here.
func (e *env) bookingAt(startIn time.Duration, status string) liveBooking {
	e.t.Helper()
	tc := e.verifiedTeacher()
	svc := e.must(e.do("POST", "/teacher/services", tc.Token, map[string]any{"title": "Konsultasi Sesi Chat", "duration_minutes": 30, "price": 50000}), 201)
	p := e.register(auth.RoleParent)
	start := time.Now().Add(startIn).UTC()
	var id string
	if err := testDB.Pool.QueryRow(context.Background(), `INSERT INTO consultation_bookings (service_id, teacher_id, parent_id, start_at, end_at, price, status)
		VALUES ($1,$2,$3,$4,$5,50000,$6) RETURNING id::text`, svc.data()["id"], tc.ID, p.ID, start, start.Add(30*time.Minute), status).Scan(&id); err != nil {
		e.t.Fatal(err)
	}
	return liveBooking{teacher: tc, parent: p, booking: id}
}

func (e *env) sqlExec(q string, args ...any) {
	e.t.Helper()
	if _, err := testDB.Pool.Exec(context.Background(), q, args...); err != nil {
		e.t.Fatal(err)
	}
}

func (e *env) wantErr(r resp, code int, errCode string) {
	e.t.Helper()
	e.must(r, code)
	if r.errCode() != errCode {
		e.t.Fatalf("want error %s, got %s: %s", errCode, r.errCode(), r.Raw)
	}
}

func TestSessionStartRules(t *testing.T) {
	e := newEnv(t)

	// Not CONFIRMED (inside the time window): 409 BOOKING_NOT_CONFIRMED for both participants.
	w := e.bookingAt(2*time.Minute, "WAITING_CONFIRMATION")
	e.wantErr(e.do("POST", "/bookings/"+w.booking+"/sessions", w.parent.Token, nil), 409, "BOOKING_NOT_CONFIRMED")
	e.wantErr(e.do("POST", "/teacher/bookings/"+w.booking+"/sessions", w.teacher.Token, nil), 409, "BOOKING_NOT_CONFIRMED")
	for _, st := range []string{"COMPLETED", "CANCELLED", "PENDING_PAYMENT"} {
		x := e.bookingAt(2*time.Minute, st)
		e.wantErr(e.do("POST", "/bookings/"+x.booking+"/sessions", x.parent.Token, nil), 409, "BOOKING_NOT_CONFIRMED")
	}

	// Before the 10-minute early window and after end_at: 409 SESSION_WINDOW_CLOSED.
	early := e.bookingAt(20*time.Minute, "CONFIRMED")
	e.wantErr(e.do("POST", "/bookings/"+early.booking+"/sessions", early.parent.Token, nil), 409, "SESSION_WINDOW_CLOSED")
	e.wantErr(e.do("POST", "/teacher/bookings/"+early.booking+"/sessions", early.teacher.Token, nil), 409, "SESSION_WINDOW_CLOSED")
	over := e.bookingAt(-40*time.Minute, "CONFIRMED") // ended 10 minutes ago
	e.wantErr(e.do("POST", "/bookings/"+over.booking+"/sessions", over.parent.Token, nil), 409, "SESSION_WINDOW_CLOSED")
	if e.count(`SELECT count(*) FROM consultation_sessions WHERE booking_id IN ($1,$2,$3)`, w.booking, early.booking, over.booking) != 0 {
		t.Fatal("a refused start created a session")
	}

	// Inside the early window (starts in 5 minutes): allowed.
	b := e.bookingAt(5*time.Minute, "CONFIRMED")
	foreignParent := e.register(auth.RoleParent)
	foreignTeacher := e.verifiedTeacher()
	e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", foreignParent.Token, nil), 404)
	e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/sessions", foreignTeacher.Token, nil), 404)
	e.must(e.do("GET", "/bookings/"+b.booking+"/sessions", foreignParent.Token, nil), 404)
	e.must(e.do("GET", "/teacher/bookings/"+b.booking+"/sessions", foreignTeacher.Token, nil), 404)
	// Wrong-role routes follow the group rules (403); malformed IDs are 404.
	e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.teacher.Token, nil), 403)
	e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 403)
	e.must(e.do("POST", "/bookings/not-a-uuid/sessions", b.parent.Token, nil), 404)
	if e.count(`SELECT count(*) FROM consultation_sessions WHERE booking_id=$1`, b.booking) != 0 {
		t.Fatal("a foreign start created a session")
	}

	s := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()
	sid := s["id"].(string)
	if s["status"] != "ACTIVE" || s["started_by"] != "PARENT" || s["booking_id"] != b.booking || s["parent_joined_at"] == nil ||
		s["teacher_joined_at"] != nil || s["ended_at"] != nil || s["end_reason"] != nil || s["closes_at"] == nil {
		t.Fatalf("new session: %v", s)
	}

	// Shared endpoints: only the booking's Parent and Teacher; foreign users and Admins get 404.
	admin := e.admin()
	for _, tok := range []string{foreignParent.Token, foreignTeacher.Token, admin.Token} {
		e.must(e.do("GET", "/consultation-sessions/"+sid, tok, nil), 404)
		e.must(e.do("POST", "/consultation-sessions/"+sid+"/heartbeat", tok, nil), 404)
		e.must(e.do("GET", "/consultation-sessions/"+sid+"/messages", tok, nil), 404)
		e.must(e.do("POST", "/consultation-sessions/"+sid+"/messages", tok, map[string]any{"body": "halo"}), 404)
		e.must(e.do("POST", "/consultation-sessions/"+sid+"/end", tok, map[string]any{"reason": "USER_ENDED"}), 404)
	}
	e.must(e.do("GET", "/consultation-sessions/"+sid, "", nil), 401)
	e.must(e.do("GET", "/consultation-sessions/not-a-uuid", b.parent.Token, nil), 404)
	if e.count(`SELECT count(*) FROM consultation_sessions WHERE id=$1 AND status='ACTIVE'`, sid) != 1 ||
		e.count(`SELECT count(*) FROM consultation_messages WHERE session_id=$1`, sid) != 0 {
		t.Fatal("a foreign request changed the session")
	}
}

func TestSessionJoinAndMessages(t *testing.T) {
	e := newEnv(t)
	b := e.bookingAt(-5*time.Minute, "CONFIRMED")

	s1 := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()
	sid := s1["id"].(string)
	// The Teacher joins the same ACTIVE session (200), which sets teacher_joined_at.
	s2 := e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/sessions", b.teacher.Token, nil), 200).data()
	if s2["id"] != sid || s2["teacher_joined_at"] == nil || s2["parent_joined_at"] != s1["parent_joined_at"] || s2["started_by"] != "PARENT" {
		t.Fatalf("join: %v", s2)
	}
	// Starting again as the Parent joins again (200) and keeps the first join time.
	s3 := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 200).data()
	if s3["id"] != sid || s3["parent_joined_at"] != s1["parent_joined_at"] {
		t.Fatalf("rejoin: %v", s3)
	}
	// The Teacher is notified once that the Parent started the session.
	if e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='CONSULTATION_SESSION_STARTED'`, b.teacher.ID) != 1 ||
		e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='CONSULTATION_SESSION_STARTED'`, b.parent.ID) != 0 {
		t.Fatal("session start notification")
	}

	m1 := e.must(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.parent.Token, map[string]any{"body": "  Halo Bu Guru  "}), 201).data()
	if m1["body"] != "Halo Bu Guru" || m1["sender_role"] != "PARENT" || m1["session_id"] != sid {
		t.Fatalf("message 1: %v", m1)
	}
	m2 := e.must(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.teacher.Token, map[string]any{"body": "Halo, ada yang bisa dibantu?"}), 201).data()
	if m2["sender_role"] != "TEACHER" || m2["seq"].(float64) <= m1["seq"].(float64) {
		t.Fatalf("message 2: %v", m2)
	}
	long := strings.Repeat("a", 2000)
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.parent.Token, map[string]any{"body": long}), 201)

	for _, tok := range []string{b.parent.Token, b.teacher.Token} {
		all := e.must(e.do("GET", "/consultation-sessions/"+sid+"/messages", tok, nil), 200).list()
		if len(all) != 3 || all[0].(map[string]any)["id"] != m1["id"] || all[1].(map[string]any)["id"] != m2["id"] {
			t.Fatalf("messages: %v", all)
		}
		seq1 := int64(m1["seq"].(float64))
		after := e.must(e.do("GET", "/consultation-sessions/"+sid+"/messages?after_seq="+itoa64(seq1), tok, nil), 200).list()
		if len(after) != 2 || after[0].(map[string]any)["id"] != m2["id"] {
			t.Fatalf("after_seq: %v", after)
		}
		one := e.must(e.do("GET", "/consultation-sessions/"+sid+"/messages?limit=1", tok, nil), 200).list()
		if len(one) != 1 || one[0].(map[string]any)["id"] != m1["id"] {
			t.Fatalf("limit: %v", one)
		}
		last := int64(all[2].(map[string]any)["seq"].(float64))
		if n := len(e.must(e.do("GET", "/consultation-sessions/"+sid+"/messages?after_seq="+itoa64(last), tok, nil), 200).list()); n != 0 {
			t.Fatalf("after last seq: %d", n)
		}
	}
	for _, q := range []string{"limit=0", "limit=201", "limit=x", "after_seq=-1", "after_seq=abc"} {
		e.must(e.do("GET", "/consultation-sessions/"+sid+"/messages?"+q, b.parent.Token, nil), 422)
	}

	// Body: 1-2000 characters after trimming; unknown fields refused.
	for _, body := range []any{map[string]any{"body": ""}, map[string]any{"body": "   \n\t "}, map[string]any{"body": long + "a"},
		map[string]any{}, map[string]any{"body": 5}, map[string]any{"body": "x", "sender_role": "TEACHER"}} {
		e.must(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.parent.Token, body), 422)
	}
	if e.count(`SELECT count(*) FROM consultation_messages WHERE session_id=$1`, sid) != 3 {
		t.Fatal("an invalid message was stored")
	}
	// A body of 2000 multi-byte characters is accepted (characters, not bytes).
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.teacher.Token, map[string]any{"body": strings.Repeat("é", 2000)}), 201)

	// History per booking for both participants.
	for _, path := range []struct{ p, tok string }{{"/bookings/" + b.booking + "/sessions", b.parent.Token}, {"/teacher/bookings/" + b.booking + "/sessions", b.teacher.Token}} {
		h := e.must(e.do("GET", path.p, path.tok, nil), 200).list()
		if len(h) != 1 || h[0].(map[string]any)["id"] != sid {
			t.Fatalf("history %s: %v", path.p, h)
		}
	}
	// Heartbeat returns the session.
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/heartbeat", b.parent.Token, map[string]any{}), 200)
	hb := e.must(e.do("POST", "/consultation-sessions/"+sid+"/heartbeat", b.teacher.Token, nil), 200).data()
	if hb["id"] != sid || hb["status"] != "ACTIVE" {
		t.Fatalf("heartbeat: %v", hb)
	}
}

func itoa64(v int64) string { return strconv.FormatInt(v, 10) }

func TestSessionParallelStartsCreateOneSession(t *testing.T) {
	e := newEnv(t)
	b := e.bookingAt(-1*time.Minute, "CONFIRMED")
	const n = 12
	codes := make([]int, n)
	ids := make([]string, n)
	var wg sync.WaitGroup
	for i := 0; i < n; i++ {
		wg.Add(1)
		go func(i int) {
			defer wg.Done()
			path, tok := "/bookings/"+b.booking+"/sessions", b.parent.Token
			if i%2 == 1 {
				path, tok = "/teacher/bookings/"+b.booking+"/sessions", b.teacher.Token
			}
			r := e.do("POST", path, tok, nil)
			codes[i] = r.Code
			if d := r.data(); d != nil {
				ids[i], _ = d["id"].(string)
			}
		}(i)
	}
	wg.Wait()
	created := 0
	for i, c := range codes {
		switch c {
		case 201:
			created++
		case 200:
		default:
			t.Fatalf("start %d: HTTP %d", i, c)
		}
		if ids[i] == "" || ids[i] != ids[0] {
			t.Fatalf("different sessions: %v", ids)
		}
	}
	if created != 1 {
		t.Fatalf("created=%d codes=%v", created, codes)
	}
	if e.count(`SELECT count(*) FROM consultation_sessions WHERE booking_id=$1`, b.booking) != 1 {
		t.Fatal("more than one session row")
	}
	// The database refuses a second ACTIVE session for the booking with the partial unique index.
	_, err := testDB.Pool.Exec(context.Background(), `INSERT INTO consultation_sessions (booking_id, started_by, started_at, closes_at)
		SELECT booking_id, 'TEACHER', now(), closes_at FROM consultation_sessions WHERE booking_id=$1`, b.booking)
	if !platform.IsUniqueViolation(err, "consultation_sessions_one_active_idx") {
		t.Fatalf("second ACTIVE session: want unique violation of consultation_sessions_one_active_idx, got %v", err)
	}
}

func TestSessionEndIsIdempotentAndNeverReopens(t *testing.T) {
	e := newEnv(t)
	b := e.bookingAt(-5*time.Minute, "CONFIRMED")
	sid := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/sessions", b.teacher.Token, nil), 200)
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.parent.Token, map[string]any{"body": "Sebelum selesai"}), 201)

	for _, body := range []any{map[string]any{"reason": "BYE"}, map[string]any{"reason": ""}, map[string]any{"reason": "USER_ENDED", "x": 1}, []any{}} {
		e.must(e.do("POST", "/consultation-sessions/"+sid+"/end", b.teacher.Token, body), 422)
	}
	// A missing reason (empty body) defaults to USER_ENDED.
	ended := e.must(e.do("POST", "/consultation-sessions/"+sid+"/end", b.teacher.Token, nil), 200).data()
	if ended["status"] != "ENDED" || ended["end_reason"] != "ENDED_BY_TEACHER" || ended["ended_at"] == nil {
		t.Fatalf("end: %v", ended)
	}
	// Idempotent: a second end (any reason, any participant) returns it unchanged.
	again := e.must(e.do("POST", "/consultation-sessions/"+sid+"/end", b.parent.Token, map[string]any{"reason": "LEFT_APP"}), 200).data()
	if again["end_reason"] != "ENDED_BY_TEACHER" || again["ended_at"] != ended["ended_at"] {
		t.Fatalf("second end changed the session: %v", again)
	}
	// Ended: no messages, no heartbeat; history stays readable for both.
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.parent.Token, map[string]any{"body": "Masih di sini?"}), 409, "SESSION_ENDED")
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/heartbeat", b.parent.Token, nil), 409, "SESSION_ENDED")
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/heartbeat", b.teacher.Token, nil), 409, "SESSION_ENDED")
	for _, tok := range []string{b.parent.Token, b.teacher.Token} {
		if n := len(e.must(e.do("GET", "/consultation-sessions/"+sid+"/messages", tok, nil), 200).list()); n != 1 {
			t.Fatalf("transcript after end: %d", n)
		}
		if g := e.must(e.do("GET", "/consultation-sessions/"+sid, tok, nil), 200).data(); g["status"] != "ENDED" {
			t.Fatalf("get after end: %v", g)
		}
	}

	// A new start creates a NEW session; the old one stays ENDED.
	s2 := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()
	if s2["id"] == sid || s2["status"] != "ACTIVE" {
		t.Fatalf("restart: %v", s2)
	}
	if e.count(`SELECT count(*) FROM consultation_sessions WHERE id=$1 AND status='ENDED'`, sid) != 1 {
		t.Fatal("old session reopened")
	}
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.teacher.Token, map[string]any{"body": "x"}), 409, "SESSION_ENDED")
	// The new session holds no old messages; the Parent's USER_ENDED maps to ENDED_BY_PARENT.
	if n := len(e.must(e.do("GET", "/consultation-sessions/"+s2["id"].(string)+"/messages", b.teacher.Token, nil), 200).list()); n != 0 {
		t.Fatalf("new session messages: %d", n)
	}
	if r := e.must(e.do("POST", "/consultation-sessions/"+s2["id"].(string)+"/end", b.parent.Token, map[string]any{}), 200).data(); r["end_reason"] != "ENDED_BY_PARENT" {
		t.Fatalf("parent end: %v", r)
	}
	s3 := e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/sessions", b.teacher.Token, map[string]any{}), 201).data()
	if s3["started_by"] != "TEACHER" || s3["parent_joined_at"] != nil {
		t.Fatalf("teacher start: %v", s3)
	}
	if r := e.must(e.do("POST", "/consultation-sessions/"+s3["id"].(string)+"/end", b.teacher.Token, map[string]any{"reason": "LEFT_APP"}), 200).data(); r["end_reason"] != "LEFT_APP" {
		t.Fatalf("left app: %v", r)
	}
	h := e.must(e.do("GET", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 200).list()
	if len(h) != 3 || h[0].(map[string]any)["id"] != s3["id"] || h[2].(map[string]any)["id"] != sid {
		t.Fatalf("history newest first: %v", h)
	}
	// The Teacher started s3: the Parent is notified for it.
	if e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='CONSULTATION_SESSION_STARTED'`, b.parent.ID) != 1 {
		t.Fatal("parent not notified of the teacher-started session")
	}
	// The database never lets an ENDED row lose its end (status and end fields are checked together).
	if _, err := testDB.Pool.Exec(context.Background(), `UPDATE consultation_sessions SET status='ACTIVE' WHERE id=$1`, sid); err == nil {
		t.Fatal("ENDED session reopened without clearing its end")
	}
}

func TestSessionHeartbeatTimeout(t *testing.T) {
	e := newEnv(t)
	b := e.bookingAt(-5*time.Minute, "CONFIRMED")

	// A joined role whose last heartbeat is older than 30 s ends the session on the next touch.
	sid := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	e.sqlExec(`UPDATE consultation_sessions SET parent_last_seen_at = now() - interval '31 seconds' WHERE id=$1`, sid)
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.parent.Token, map[string]any{"body": "halo"}), 409, "SESSION_ENDED")
	if g := e.must(e.do("GET", "/consultation-sessions/"+sid, b.teacher.Token, nil), 200).data(); g["status"] != "ENDED" || g["end_reason"] != "HEARTBEAT_TIMEOUT" {
		t.Fatalf("stale parent: %v", g)
	}
	// The expiry was persisted although the request itself was refused.
	if e.count(`SELECT count(*) FROM consultation_sessions WHERE id=$1 AND status='ENDED' AND end_reason='HEARTBEAT_TIMEOUT'`, sid) != 1 {
		t.Fatal("expiry not persisted")
	}

	// A stale session is never joined: the Teacher's start ends it and creates a new one.
	s2 := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	e.sqlExec(`UPDATE consultation_sessions SET parent_last_seen_at = now() - interval '1 minute' WHERE id=$1`, s2)
	s3 := e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/sessions", b.teacher.Token, nil), 201).data()
	if s3["id"] == s2 || e.count(`SELECT count(*) FROM consultation_sessions WHERE id=$1 AND end_reason='HEARTBEAT_TIMEOUT'`, s2) != 1 {
		t.Fatalf("stale session joined: %v", s3)
	}
	// A role that never joined does not time out: only the Teacher has joined s3.
	e.sqlExec(`UPDATE consultation_sessions SET teacher_last_seen_at = now() - interval '5 seconds' WHERE id=$1`, s3["id"])
	if r := e.must(e.do("POST", "/consultation-sessions/"+s3["id"].(string)+"/end", b.teacher.Token, map[string]any{"reason": "LEFT_APP"}), 200).data(); r["end_reason"] != "LEFT_APP" {
		t.Fatalf("fresh teacher-only session ended early: %v", r)
	}

	// Driven by the server clock (deterministic, no sleeps): heartbeats within 30 s keep the session
	// alive; more than 30 s of silence from a joined role ends it.
	clock := time.Now().Truncate(time.Microsecond) // PostgreSQL stores microseconds
	e.srv.Now = func() time.Time { return clock }
	t.Cleanup(func() { e.srv.Now = nil })
	s4 := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/sessions", b.teacher.Token, nil), 200)
	for range 3 {
		clock = clock.Add(25 * time.Second)
		e.must(e.do("POST", "/consultation-sessions/"+s4+"/heartbeat", b.parent.Token, nil), 200)
		e.must(e.do("POST", "/consultation-sessions/"+s4+"/heartbeat", b.teacher.Token, nil), 200)
	}
	// Exactly 30 s of silence is still alive: the rule is "older than 30 s".
	clock = clock.Add(30 * time.Second)
	e.must(e.do("POST", "/consultation-sessions/"+s4+"/heartbeat", b.parent.Token, nil), 200)
	clock = clock.Add(time.Second) // the Teacher is now 31 s silent
	e.wantErr(e.do("POST", "/consultation-sessions/"+s4+"/heartbeat", b.parent.Token, nil), 409, "SESSION_ENDED")
	if g := e.must(e.do("GET", "/consultation-sessions/"+s4, b.parent.Token, nil), 200).data(); g["end_reason"] != "HEARTBEAT_TIMEOUT" {
		t.Fatalf("server-clock timeout: %v", g)
	}

	// The package variable shortens the timeout.
	old := sessionHeartbeatTimeout
	sessionHeartbeatTimeout = 5 * time.Second
	t.Cleanup(func() { sessionHeartbeatTimeout = old })
	s5 := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	clock = clock.Add(6 * time.Second)
	e.wantErr(e.do("POST", "/consultation-sessions/"+s5+"/heartbeat", b.parent.Token, nil), 409, "SESSION_ENDED")
}

// Review M1: sending a message counts as presence, so a role that only posts (never starts, joins or sends
// a heartbeat) becomes subject to the heartbeat timeout. Reading does not count as presence.
func TestSessionMessageMarksPresence(t *testing.T) {
	e := newEnv(t)
	b := e.bookingAt(-5*time.Minute, "CONFIRMED")
	clock := time.Now().Truncate(time.Microsecond) // PostgreSQL stores microseconds
	e.srv.Now = func() time.Time { return clock }
	t.Cleanup(func() { e.srv.Now = nil })
	sid := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)

	// Reading by the Teacher (never joined) does not join.
	e.must(e.do("GET", "/consultation-sessions/"+sid+"/messages", b.teacher.Token, nil), 200)
	e.must(e.do("GET", "/consultation-sessions/"+sid, b.teacher.Token, nil), 200)
	if g := e.must(e.do("GET", "/consultation-sessions/"+sid, b.parent.Token, nil), 200).data(); g["teacher_joined_at"] != nil {
		t.Fatalf("reading joined the Teacher: %v", g)
	}
	// Sending joins the Teacher and sets its last heartbeat.
	clock = clock.Add(5 * time.Second)
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.teacher.Token, map[string]any{"body": "Halo"}), 201)
	if g := e.must(e.do("GET", "/consultation-sessions/"+sid, b.parent.Token, nil), 200).data(); g["teacher_joined_at"] == nil || g["status"] != "ACTIVE" {
		t.Fatalf("sending did not join the Teacher: %v", g)
	}
	if e.count(`SELECT count(*) FROM consultation_sessions WHERE id=$1 AND teacher_last_seen_at = teacher_joined_at`, sid) != 1 {
		t.Fatal("teacher last seen not set by the message")
	}
	// The Parent keeps sending heartbeats; the Teacher only reads. After more than 30 s the Teacher times out.
	clock = clock.Add(20 * time.Second)
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/heartbeat", b.parent.Token, nil), 200)
	e.must(e.do("GET", "/consultation-sessions/"+sid+"/messages", b.teacher.Token, nil), 200)
	clock = clock.Add(11 * time.Second) // Teacher silent for 31 s, Parent for 11 s
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.teacher.Token, map[string]any{"body": "Masih di sini"}), 409, "SESSION_ENDED")
	if g := e.must(e.do("GET", "/consultation-sessions/"+sid, b.parent.Token, nil), 200).data(); g["end_reason"] != "HEARTBEAT_TIMEOUT" {
		t.Fatalf("posting-only role did not time out: %v", g)
	}
	// Messages within the timeout keep the sender alive (each refreshes its last heartbeat).
	s2 := e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/sessions", b.teacher.Token, nil), 201).data()["id"].(string)
	for range 3 {
		clock = clock.Add(20 * time.Second)
		e.must(e.do("POST", "/consultation-sessions/"+s2+"/messages", b.teacher.Token, map[string]any{"body": "pesan"}), 201)
	}
}

// Review L1: the backstop path. An ACTIVE session written by a path that did not hold the booking lock
// makes the insert hit the partial unique index; the savepoint keeps the transaction usable and the
// existing session is joined instead of failing.
func TestSessionCreateFallsBackToExistingActive(t *testing.T) {
	e := newEnv(t)
	b := e.bookingAt(-5*time.Minute, "CONFIRMED")
	ctx := context.Background()
	now := time.Now()
	tx, err := testDB.Pool.Begin(ctx)
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = tx.Rollback(ctx) }()
	br, err := lockBooking(ctx, tx, mustUUID(b.booking))
	if err != nil {
		t.Fatal(err)
	}
	// The "winner", inserted without going through the API.
	var winner string
	if err := tx.QueryRow(ctx, `INSERT INTO consultation_sessions (booking_id, started_by, started_at, closes_at, parent_joined_at, parent_last_seen_at)
		VALUES ($1,'PARENT',$2,$3,$2,$2) RETURNING id::text`, b.booking, now, br.EndAt).Scan(&winner); err != nil {
		t.Fatal(err)
	}
	if id, err := insertSessionTx(ctx, tx, br, auth.RoleTeacher, now); err != nil || id != uuid.Nil {
		t.Fatalf("insert over an ACTIVE session: id=%v err=%v", id, err)
	}
	cur, created, err := createOrJoinSessionTx(ctx, tx, br, auth.RoleTeacher, now)
	if err != nil || created || cur == nil || cur.dto.ID.String() != winner {
		t.Fatalf("fallback: cur=%v created=%v err=%v", cur, created, err)
	}
	// The transaction is still usable after the rolled-back savepoint, and nothing extra was written.
	var n int
	if err := tx.QueryRow(ctx, `SELECT count(*) FROM consultation_sessions WHERE booking_id=$1`, b.booking).Scan(&n); err != nil || n != 1 {
		t.Fatalf("after fallback: n=%d err=%v", n, err)
	}
	if err := tx.QueryRow(ctx, `SELECT count(*) FROM notifications WHERE type='CONSULTATION_SESSION_STARTED' AND data->>'booking_id'=$1`, b.booking).Scan(&n); err != nil || n != 0 {
		t.Fatalf("fallback notified: n=%d err=%v", n, err)
	}
}

// Review L3 + L4: the Teacher link opens the session page, and restarting within 10 minutes does not
// notify the same recipient again.
func TestSessionStartNotificationQuietPeriod(t *testing.T) {
	e := newEnv(t)
	b := e.bookingAt(-5*time.Minute, "CONFIRMED")
	notified := func(userID string) int {
		return e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='CONSULTATION_SESSION_STARTED' AND data->>'booking_id'=$2`, userID, b.booking)
	}
	withLink := func(userID, link string) int {
		return e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='CONSULTATION_SESSION_STARTED' AND deep_link=$2`, userID, link)
	}
	sid := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	if notified(b.teacher.ID) != 1 || withLink(b.teacher.ID, "/teacher/consultations/"+b.booking+"/session") != 1 {
		t.Fatal("teacher notification or deep link")
	}
	// End and restart several times within 10 minutes: no further notification to the Teacher.
	for range 3 {
		e.must(e.do("POST", "/consultation-sessions/"+sid+"/end", b.parent.Token, map[string]any{"reason": "LEFT_APP"}), 200)
		sid = e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	}
	if n := notified(b.teacher.ID); n != 1 {
		t.Fatalf("teacher notified %d times within the quiet period", n)
	}
	// The quiet period is per recipient: a Teacher start still notifies the Parent once, with the Android link.
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/end", b.parent.Token, nil), 200)
	sid = e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/sessions", b.teacher.Token, nil), 201).data()["id"].(string)
	if notified(b.parent.ID) != 1 || withLink(b.parent.ID, "bookings/"+b.booking) != 1 {
		t.Fatal("parent notification or deep link")
	}
	// After the quiet period, a new start notifies again.
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/end", b.teacher.Token, nil), 200)
	e.srv.Now = func() time.Time { return time.Now().Add(sessionNotifyQuiet + time.Minute) }
	t.Cleanup(func() { e.srv.Now = nil })
	e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201)
	if n := notified(b.teacher.ID); n != 2 {
		t.Fatalf("teacher after the quiet period: %d", n)
	}
}

func TestSessionEndsWithBooking(t *testing.T) {
	e := newEnv(t)
	b := e.bookingAt(-5*time.Minute, "CONFIRMED")
	sid := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)

	// closes_at (= booking end_at) passes: the session ends with BOOKING_ENDED and no new one can start.
	e.srv.Now = func() time.Time { return time.Now().Add(26 * time.Minute) }
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/messages", b.teacher.Token, map[string]any{"body": "halo"}), 409, "SESSION_ENDED")
	g := e.must(e.do("GET", "/consultation-sessions/"+sid, b.parent.Token, nil), 200).data()
	if g["status"] != "ENDED" || g["end_reason"] != "BOOKING_ENDED" {
		t.Fatalf("closes_at: %v", g)
	}
	e.wantErr(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 409, "SESSION_WINDOW_CLOSED")
	e.srv.Now = nil

	// The booking leaves CONFIRMED (Teacher completes it): the ACTIVE session ends with BOOKING_ENDED,
	// detected by the history read without any worker.
	c := e.bookingAt(-5*time.Minute, "CONFIRMED")
	cid := e.must(e.do("POST", "/teacher/bookings/"+c.booking+"/sessions", c.teacher.Token, nil), 201).data()["id"].(string)
	e.must(e.do("POST", "/teacher/bookings/"+c.booking+"/complete", c.teacher.Token, nil), 200)
	h := e.must(e.do("GET", "/bookings/"+c.booking+"/sessions", c.parent.Token, nil), 200).list()
	if len(h) != 1 || h[0].(map[string]any)["id"] != cid || h[0].(map[string]any)["end_reason"] != "BOOKING_ENDED" {
		t.Fatalf("completed booking: %v", h)
	}
	e.wantErr(e.do("POST", "/bookings/"+c.booking+"/sessions", c.parent.Token, nil), 409, "BOOKING_NOT_CONFIRMED")
}

func TestBookingMeetingURLRemoved(t *testing.T) {
	e := newEnv(t)
	b := e.bookingAt(48*time.Hour, "WAITING_CONFIRMATION")
	// A legacy link stored before TT-031 is never returned and never overwritten.
	e.sqlExec(`UPDATE consultation_bookings SET meeting_url='https://old.example/legacy' WHERE id=$1`, b.booking)

	e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/accept", b.teacher.Token, map[string]any{"meeting_url": "https://meet.example/abc"}), 422)
	e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/accept", b.teacher.Token, map[string]any{"meeting_url": nil}), 422)
	if e.count(`SELECT count(*) FROM consultation_bookings WHERE id=$1 AND status='WAITING_CONFIRMATION'`, b.booking) != 1 {
		t.Fatal("refused accept changed the booking")
	}
	acc := e.must(e.do("POST", "/teacher/bookings/"+b.booking+"/accept", b.teacher.Token, map[string]any{}), 200).data()
	if acc["status"] != "CONFIRMED" {
		t.Fatalf("accept: %v", acc)
	}
	e.must(e.do("PATCH", "/teacher/bookings/"+b.booking, b.teacher.Token, map[string]any{"meeting_url": "https://meet.example/x"}), 422)
	e.must(e.do("PATCH", "/teacher/bookings/"+b.booking, b.teacher.Token, map[string]any{"teacher_notes": strings.Repeat("n", 2001)}), 422)
	p := e.must(e.do("PATCH", "/teacher/bookings/"+b.booking, b.teacher.Token, map[string]any{"teacher_notes": "Siapkan buku cerita"}), 200).data()
	if p["teacher_notes"] != "Siapkan buku cerita" {
		t.Fatalf("patch: %v", p)
	}
	if e.count(`SELECT count(*) FROM consultation_bookings WHERE id=$1 AND meeting_url='https://old.example/legacy'`, b.booking) != 1 {
		t.Fatal("meeting_url column was written")
	}

	admin := e.admin()
	single := []resp{wrapData(acc), wrapData(p),
		e.must(e.do("GET", "/bookings/"+b.booking, b.parent.Token, nil), 200),
		e.must(e.do("GET", "/bookings/"+b.booking, b.teacher.Token, nil), 200),
		e.must(e.do("GET", "/bookings/"+b.booking, admin.Token, nil), 200),
		e.must(e.do("GET", "/teacher/bookings/"+b.booking, b.teacher.Token, nil), 200),
	}
	for i, r := range single {
		d := r.data()
		if _, present := d["meeting_url"]; present || d["id"] != b.booking {
			t.Fatalf("response %d: meeting_url present or wrong booking: %v", i, d)
		}
	}
	lists := []resp{
		e.must(e.do("GET", "/me/bookings", b.parent.Token, nil), 200),
		e.must(e.do("GET", "/teacher/bookings", b.teacher.Token, nil), 200),
		e.must(e.do("GET", "/admin/bookings?teacher_id="+b.teacher.ID, admin.Token, nil), 200),
	}
	for i, r := range lists {
		if len(r.list()) == 0 {
			t.Fatalf("list %d empty", i)
		}
		for _, it := range r.list() {
			if _, present := it.(map[string]any)["meeting_url"]; present {
				t.Fatalf("list %d returned meeting_url", i)
			}
		}
		if strings.Contains(string(r.Raw), "old.example") || strings.Contains(string(r.Raw), "meeting_url") {
			t.Fatalf("list %d leaked the legacy link", i)
		}
	}
}

func wrapData(d map[string]any) resp { return resp{Body: map[string]any{"data": d}} }
