package app

import (
	"context"
	"fmt"
	"testing"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/notify"
)

func TestNotificationCenterAccessAndReadState(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	q := e.register(auth.RoleParent)
	ctx := context.Background()
	for i := 0; i < 3; i++ {
		if err := notify.Send(ctx, testDB.Pool, notify.Event{UserID: mustUUID(p.ID), Type: "TEST", Category: "ANNOUNCEMENT", Title: "Halo", Body: "b",
			DedupeKey: fmt.Sprintf("t:%d", i)}); err != nil {
			t.Fatal(err)
		}
	}
	// Duplicate event key is ignored.
	_ = notify.Send(ctx, testDB.Pool, notify.Event{UserID: mustUUID(p.ID), Type: "TEST", Category: "ANNOUNCEMENT", Title: "Halo", Body: "b", DedupeKey: "t:0"})
	c := e.must(e.do("GET", "/notifications/unread-count", p.Token, nil), 200)
	if c.data()["count"].(float64) != 3 {
		t.Fatalf("unread=%v", c.data()["count"])
	}
	list := e.must(e.do("GET", "/notifications?page_size=2", p.Token, nil), 200)
	if len(list.list()) != 2 || list.Body["meta"].(map[string]any)["total"].(float64) != 3 {
		t.Fatal("pagination")
	}
	nid := list.list()[0].(map[string]any)["id"].(string)
	e.must(e.do("POST", "/notifications/"+nid+"/read", q.Token, nil), 404) // not the recipient
	if e.must(e.do("GET", "/notifications", q.Token, nil), 200).Body["meta"].(map[string]any)["total"].(float64) != 0 {
		t.Fatal("other user sees notifications")
	}
	e.must(e.do("POST", "/notifications/"+nid+"/read", p.Token, nil), 204)
	if e.must(e.do("GET", "/notifications/unread-count", p.Token, nil), 200).data()["count"].(float64) != 2 {
		t.Fatal("read not applied")
	}
	e.must(e.do("POST", "/notifications/read-all", p.Token, nil), 200)
	if e.must(e.do("GET", "/notifications/unread-count", p.Token, nil), 200).data()["count"].(float64) != 0 {
		t.Fatal("read-all")
	}
}

func TestOutboxDeliveryInvalidTokensAndFallback(t *testing.T) {
	e := newEnv(t)
	ctx := context.Background()
	// Drain anything left over from other tests first.
	w := &notify.Worker{DB: testDB, Pusher: e.pusher, Log: e.srv.Log, MaxAttempts: 2}
	e.pusher.configured = false
	for i := 0; i < 50; i++ {
		if n, _ := w.RunOnce(ctx); n == 0 {
			break
		}
	}
	p := e.register(auth.RoleParent)
	e.must(e.do("POST", "/devices", p.Token, map[string]any{"token": "good-token-aaaaaaaaaaaaaaaaaaaa", "platform": "ANDROID"}), 204)
	e.must(e.do("POST", "/devices", p.Token, map[string]any{"token": "dead-token-bbbbbbbbbbbbbbbbbbbb", "platform": "ANDROID"}), 204)
	send := func(key string) string {
		if err := notify.Send(ctx, testDB.Pool, notify.Event{UserID: mustUUID(p.ID), Type: "TEST", Category: "PAYMENT", Title: "x", Body: "y", DedupeKey: key}); err != nil {
			t.Fatal(err)
		}
		var st string
		_, _ = w.RunOnce(ctx)
		_ = testDB.Pool.QueryRow(ctx, `SELECT o.status FROM notification_outbox o JOIN notifications n ON n.id=o.notification_id WHERE n.user_id=$1 AND n.dedupe_key=$2`, p.ID, key).Scan(&st)
		return st
	}
	// FCM not configured: in-app notification exists, push recorded as SKIPPED (never as SENT).
	if st := send("k1"); st != "SKIPPED" {
		t.Fatalf("unconfigured push status=%s", st)
	}
	e.pusher.configured = true
	e.pusher.invalid["dead-token-bbbbbbbbbbbbbbbbbbbb"] = true
	if st := send("k2"); st != "SENT" {
		t.Fatalf("status=%s", st)
	}
	if e.count(`SELECT count(*) FROM device_tokens WHERE user_id=$1`, p.ID) != 1 {
		t.Fatal("invalid token not removed")
	}
	// Preference off → SKIPPED.
	e.must(e.do("PUT", "/notifications/preferences", p.Token, map[string]any{"items": []map[string]any{{"category": "PAYMENT", "push_enabled": false}}}), 200)
	if st := send("k3"); st != "SKIPPED" {
		t.Fatalf("pref off status=%s", st)
	}
	e.must(e.do("PUT", "/notifications/preferences", p.Token, map[string]any{"items": []map[string]any{{"category": "PAYMENT", "push_enabled": true}}}), 200)
	// Transient failure is retried, then FAILED after max attempts.
	e.pusher.transient = true
	if st := send("k4"); st != "PENDING" {
		t.Fatalf("transient first attempt status=%s", st)
	}
	_, _ = testDB.Pool.Exec(ctx, `UPDATE notification_outbox SET next_attempt_at=now() WHERE status='PENDING'`)
	_, _ = w.RunOnce(ctx)
	if e.count(`SELECT count(*) FROM notification_outbox o JOIN notifications n ON n.id=o.notification_id WHERE n.dedupe_key='k4' AND n.user_id=$1 AND o.status='FAILED'`, p.ID) != 1 {
		t.Fatal("not FAILED after max attempts")
	}
	// Logout removes the device token.
	e.must(e.do("POST", "/auth/logout", "", map[string]any{"refresh_token": p.Refresh, "device_token": "good-token-aaaaaaaaaaaaaaaaaaaa"}), 204)
	if e.count(`SELECT count(*) FROM device_tokens WHERE user_id=$1`, p.ID) != 0 {
		t.Fatal("device token not removed on logout")
	}
}

func TestSimulationIsLabelledAndValidated(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	cfg := e.must(e.do("GET", "/simulation/config", p.Token, nil), 200)
	if cfg.data()["mode"] != "SIMULATED" || len(cfg.data()["gesture_labels"].([]any)) != 6 {
		t.Fatalf("config: %v", cfg.data())
	}
	sess := e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "GESTURE"}), 201)
	sid := sess.data()["id"].(string)
	r := e.must(e.do("POST", "/simulation/gesture", p.Token, map[string]any{"selected_label": "3", "session_id": sid}), 200)
	d := r.data()
	if d["mode"] != "SIMULATED" || d["finger_count"].(float64) != 3 || d["disclaimer"] == "" {
		t.Fatalf("gesture result: %v", d)
	}
	if d["content"].(map[string]any)["key"] != "3" {
		t.Fatal("label not mapped to learning content")
	}
	e.must(e.do("POST", "/simulation/gesture", p.Token, map[string]any{"selected_label": "7"}), 422)
	o := e.must(e.do("POST", "/simulation/object", p.Token, map[string]any{"selected_label": "Apple"}), 200)
	if o.data()["content"].(map[string]any)["word_id"] != "Apel" || o.data()["mode"] != "SIMULATED" {
		t.Fatalf("object: %v", o.data())
	}
	e.must(e.do("POST", "/simulation/object", p.Token, map[string]any{"selected_label": "dragon"}), 422)
	// Another parent cannot write to this session.
	q := e.register(auth.RoleParent)
	e.must(e.do("POST", "/learning/sessions/"+sid+"/events", q.Token, map[string]any{"type": "ITEM_VIEWED"}), 404)
	done := e.must(e.do("POST", "/learning/sessions/"+sid+"/complete", p.Token, nil), 200)
	if done.data()["simulated_events"].(float64) != 1 || done.data()["ended_at"] == nil {
		t.Fatalf("session: %v", done.data())
	}
	// Admin disables gesture simulation → 409.
	admin := e.admin()
	e.must(e.do("PUT", "/admin/settings", admin.Token, map[string]any{"gesture_simulation_enabled": false}), 200)
	if r := e.do("POST", "/simulation/gesture", p.Token, map[string]any{"selected_label": "2"}); r.errCode() != "SIMULATION_DISABLED" {
		t.Fatalf("disabled: %s", r.Raw)
	}
	e.must(e.do("PUT", "/admin/settings", admin.Token, map[string]any{"gesture_simulation_enabled": true}), 200)
	stats := e.must(e.do("GET", "/admin/simulation/stats", admin.Token, nil), 200)
	if stats.data()["mode"] != "SIMULATED" {
		t.Fatal("stats mode")
	}
	// MongoDB unavailable → learning sessions return 503, not fake success.
	e.store.Down = true
	e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "NUMBER"}), 503)
}
