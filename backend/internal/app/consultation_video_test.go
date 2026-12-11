package app

import (
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/golang-jwt/jwt/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/video"
)

// TT-048 / ADR 0025: in-app video calls on top of consultation sessions, against a fake LiveKit server.

const testLiveKitSecret = "test-livekit-secret-0123456789abcdef"

type fakeLiveKit struct {
	mu      sync.Mutex
	rooms   map[string]bool
	calls   []string
	badAuth int
	down    bool
}

func (f *fakeLiveKit) handler(t *testing.T) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		f.mu.Lock()
		defer f.mu.Unlock()
		if f.down {
			w.WriteHeader(http.StatusServiceUnavailable)
			return
		}
		// Every RoomService call carries an admin token signed with the shared secret.
		tok := strings.TrimPrefix(r.Header.Get("Authorization"), "Bearer ")
		if _, err := jwt.Parse(tok, func(*jwt.Token) (any, error) { return []byte(testLiveKitSecret), nil }); err != nil {
			f.badAuth++
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		method := strings.TrimPrefix(r.URL.Path, "/twirp/livekit.RoomService/")
		var body map[string]any
		raw, _ := io.ReadAll(r.Body)
		_ = json.Unmarshal(raw, &body)
		f.calls = append(f.calls, method)
		switch method {
		case "CreateRoom":
			if body["max_participants"] != float64(2) {
				t.Errorf("CreateRoom max_participants: %v", body["max_participants"])
			}
			f.rooms[body["name"].(string)] = true
			_, _ = w.Write([]byte(`{"name":"` + body["name"].(string) + `"}`))
		case "DeleteRoom":
			name := body["room"].(string)
			if !f.rooms[name] {
				w.WriteHeader(http.StatusNotFound)
				_, _ = w.Write([]byte(`{"code":"not_found","msg":"room not found"}`))
				return
			}
			delete(f.rooms, name)
			_, _ = w.Write([]byte(`{}`))
		case "ListRooms":
			var out []map[string]string
			for n := range f.rooms {
				out = append(out, map[string]string{"name": n})
			}
			b, _ := json.Marshal(map[string]any{"rooms": out})
			_, _ = w.Write(b)
		default:
			w.WriteHeader(http.StatusNotFound)
		}
	})
}

func (f *fakeLiveKit) has(room string) bool {
	f.mu.Lock()
	defer f.mu.Unlock()
	return f.rooms[room]
}

func (e *env) withLiveKit() *fakeLiveKit {
	e.t.Helper()
	f := &fakeLiveKit{rooms: map[string]bool{}}
	ts := httptest.NewServer(f.handler(e.t))
	e.t.Cleanup(ts.Close)
	e.srv.Video = &video.LiveKit{URL: "ws://livekit.test", APIURL: ts.URL, Key: "ttkey", Secret: testLiveKitSecret}
	return f
}

// videoBookingAt is bookingAt with the booking's service switched to the given channel.
func (e *env) videoBookingAt(startIn time.Duration, channel string) liveBooking {
	e.t.Helper()
	b := e.bookingAt(startIn, "CONFIRMED")
	e.sqlExec(`UPDATE consultation_services SET channel=$2 WHERE id=(SELECT service_id FROM consultation_bookings WHERE id=$1)`, b.booking, channel)
	return b
}

func TestVideoNotConfigured(t *testing.T) {
	e := newEnv(t)
	b := e.videoBookingAt(-5*time.Minute, "VIDEO_CALL")
	sid := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/video", b.parent.Token, nil), 503, "VIDEO_NOT_CONFIGURED")
	ready := e.do("GET", "/health/ready", "", nil)
	if ready.Body["video"] != "not_configured" {
		t.Fatalf("ready video: %v", ready.Body["video"])
	}
}

func TestVideoTokenRules(t *testing.T) {
	e := newEnv(t)
	lk := e.withLiveKit()

	b := e.videoBookingAt(-5*time.Minute, "VIDEO_CALL")
	sid := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	room := "tt-" + sid

	// Foreign users, Admins and anonymous callers never get a token.
	for _, tok := range []string{e.register(auth.RoleParent).Token, e.verifiedTeacher().Token, e.admin().Token} {
		e.must(e.do("POST", "/consultation-sessions/"+sid+"/video", tok, nil), 404)
	}
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/video", "", nil), 401)
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/video", b.parent.Token, map[string]any{"room": "other"}), 422)
	if lk.has(room) {
		t.Fatal("a refused request created the room")
	}

	// Parent and Teacher: one room for the session, a token scoped to it, no meeting link.
	for _, who := range []acct{b.parent, b.teacher} {
		d := e.must(e.do("POST", "/consultation-sessions/"+sid+"/video", who.Token, nil), 200).data()
		if d["room"] != room || d["url"] != "ws://livekit.test" || d["expires_at"] == nil {
			t.Fatalf("video: %v", d)
		}
		for _, k := range []string{"meeting_url", "secret", "api_key"} {
			if _, ok := d[k]; ok {
				t.Fatalf("response has %s", k)
			}
		}
		claims := jwt.MapClaims{}
		if _, err := jwt.ParseWithClaims(d["token"].(string), claims, func(*jwt.Token) (any, error) { return []byte(testLiveKitSecret), nil }); err != nil {
			t.Fatalf("token: %v", err)
		}
		g := claims["video"].(map[string]any)
		wantID := "parent-" + who.ID
		if who.ID == b.teacher.ID {
			wantID = "teacher-" + who.ID
		}
		if claims["iss"] != "ttkey" || claims["sub"] != wantID || g["room"] != room || g["roomJoin"] != true ||
			g["roomCreate"] != nil || g["roomAdmin"] != nil || g["canPublishData"] != false {
			t.Fatalf("claims: %v", claims)
		}
		exp, _ := claims.GetExpirationTime()
		if exp == nil || time.Until(exp.Time) > 11*time.Minute {
			t.Fatalf("token lives too long: %v", exp)
		}
	}
	if !lk.has(room) {
		t.Fatal("room not created")
	}
	// Asking for the call joined the Teacher (presence), like a heartbeat.
	if e.count(`SELECT count(*) FROM consultation_sessions WHERE id=$1 AND teacher_joined_at IS NOT NULL`, sid) != 1 {
		t.Fatal("teacher not marked present")
	}

	// Ending the session closes the room; the ended session gets no token.
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/end", b.teacher.Token, map[string]any{"reason": "USER_ENDED"}), 200)
	waitFor(t, "room deleted", func() bool { return !lk.has(room) })
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/video", b.parent.Token, nil), 409, "SESSION_ENDED")
	if lk.has(room) {
		t.Fatal("an ended session recreated its room")
	}

	// A Chat booking never gets video.
	chat := e.videoBookingAt(-5*time.Minute, "CHAT")
	csid := e.must(e.do("POST", "/bookings/"+chat.booking+"/sessions", chat.parent.Token, nil), 201).data()["id"].(string)
	e.wantErr(e.do("POST", "/consultation-sessions/"+csid+"/video", chat.parent.Token, nil), 409, "VIDEO_NOT_AVAILABLE")
	// BOTH allows video.
	both := e.videoBookingAt(-5*time.Minute, "BOTH")
	bsid := e.must(e.do("POST", "/bookings/"+both.booking+"/sessions", both.parent.Token, nil), 201).data()["id"].(string)
	e.must(e.do("POST", "/consultation-sessions/"+bsid+"/video", both.parent.Token, nil), 200)

	// LiveKit down: 503 VIDEO_UNAVAILABLE, never a token.
	lk.mu.Lock()
	lk.down = true
	lk.mu.Unlock()
	e.wantErr(e.do("POST", "/consultation-sessions/"+bsid+"/video", both.parent.Token, nil), 503, "VIDEO_UNAVAILABLE")
	if lk.badAuth != 0 {
		t.Fatalf("RoomService calls with a bad token: %d", lk.badAuth)
	}
}

func TestVideoRoomClosedOnLazyExpiryAndByWorker(t *testing.T) {
	e := newEnv(t)
	lk := e.withLiveKit()

	// Lazy expiry: the Parent stops heartbeating; the Teacher's next request ends the session and the room.
	b := e.videoBookingAt(-5*time.Minute, "VIDEO_CALL")
	sid := e.must(e.do("POST", "/bookings/"+b.booking+"/sessions", b.parent.Token, nil), 201).data()["id"].(string)
	e.must(e.do("POST", "/consultation-sessions/"+sid+"/video", b.teacher.Token, nil), 200)
	e.sqlExec(`UPDATE consultation_sessions SET parent_last_seen_at = now() - interval '5 minutes' WHERE id=$1`, sid)
	e.wantErr(e.do("POST", "/consultation-sessions/"+sid+"/heartbeat", b.teacher.Token, nil), 409, "SESSION_ENDED")
	waitFor(t, "room deleted after lazy expiry", func() bool { return !lk.has("tt-" + sid) })

	// Worker: nobody polls; the worker applies the expiry rules and deletes the room. An unknown tt- room
	// is deleted, a foreign room is left alone, an ACTIVE session keeps its room.
	b2 := e.videoBookingAt(-5*time.Minute, "VIDEO_CALL")
	sid2 := e.must(e.do("POST", "/bookings/"+b2.booking+"/sessions", b2.parent.Token, nil), 201).data()["id"].(string)
	e.must(e.do("POST", "/consultation-sessions/"+sid2+"/video", b2.parent.Token, nil), 200)
	b3 := e.videoBookingAt(-5*time.Minute, "VIDEO_CALL")
	sid3 := e.must(e.do("POST", "/bookings/"+b3.booking+"/sessions", b3.parent.Token, nil), 201).data()["id"].(string)
	e.must(e.do("POST", "/consultation-sessions/"+sid3+"/video", b3.parent.Token, nil), 200)
	e.sqlExec(`UPDATE consultation_sessions SET parent_last_seen_at = now() - interval '5 minutes' WHERE id=$1`, sid2)
	lk.mu.Lock()
	lk.rooms["tt-00000000-0000-0000-0000-000000000000"] = true
	lk.rooms["someone-else"] = true
	lk.mu.Unlock()

	if err := e.srv.CloseEndedVideoRooms(t.Context()); err != nil {
		t.Fatal(err)
	}
	if lk.has("tt-"+sid2) || lk.has("tt-00000000-0000-0000-0000-000000000000") {
		t.Fatal("worker left an ended or unknown room open")
	}
	if !lk.has("tt-"+sid3) || !lk.has("someone-else") {
		t.Fatal("worker closed an active or foreign room")
	}
	if e.count(`SELECT count(*) FROM consultation_sessions WHERE id=$1 AND status='ENDED' AND end_reason='HEARTBEAT_TIMEOUT'`, sid2) != 1 {
		t.Fatal("worker did not end the silent session")
	}
}
