package app

import (
	"context"
	"fmt"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/google/uuid"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/learning"
)

// childBody is a valid create request for a child with the given estimated age.
func childBody(nick string, age int) map[string]any {
	return map[string]any{"nickname": nick, "birth_year": currentYear() - age}
}

// activateSubscription buys the monthly plan for p through a verified (mock) Midtrans webhook.
func (e *env) activateSubscription(p acct) string {
	e.t.Helper()
	plan := e.must(e.do("GET", "/subscription-plans", "", nil), 200).list()[0].(map[string]any)
	// 201 for a new order, 200 when the backend returns the Parent's existing pending order.
	r := e.do("POST", "/orders", p.Token, map[string]any{"type": "SUBSCRIPTION", "plan_id": plan["id"]})
	if r.Code != 201 && r.Code != 200 {
		e.t.Fatalf("subscription order: %d %s", r.Code, r.Raw)
	}
	oid, code := orderCode(r)
	e.must(e.notification(code, "settlement", "", fmt.Sprintf("%.0f.00", plan["price"].(float64))), 200)
	if s := e.must(e.do("GET", "/me/subscription", p.Token, nil), 200); s.data()["status"] != "ACTIVE" {
		e.t.Fatalf("subscription not active: %s", s.Raw)
	}
	return oid
}

func (e *env) endSubscriptions(p acct) {
	e.t.Helper()
	if _, err := testDB.Pool.Exec(context.Background(), `UPDATE subscriptions SET starts_at=now()-interval '40 days', ends_at=now()-interval '1 minute' WHERE parent_id=$1`, p.ID); err != nil {
		e.t.Fatal(err)
	}
}

func childList(t *testing.T, e *env, p acct) []map[string]any {
	t.Helper()
	var out []map[string]any
	for _, it := range e.must(e.do("GET", "/me/children", p.Token, nil), 200).list() {
		out = append(out, it.(map[string]any))
	}
	return out
}

// TT-033 (ADR 0018 amendment): no free profile, unlimited with an ACTIVE subscription, no locking.
func TestChildProfileRequiresSubscriptionNoLock(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	if got := childList(t, e, p); len(got) != 0 {
		t.Fatalf("new parent has profiles: %v", got)
	}

	// First profile without a subscription: 402 with limit 0, nothing inserted.
	r := e.must(e.do("POST", "/me/children", p.Token, childBody("Budi", 7)), 402)
	if r.errCode() != "CHILD_LIMIT_REACHED" {
		t.Fatalf("limit: %s", r.Raw)
	}
	det := r.Body["error"].(map[string]any)["details"].(map[string]any)
	if det["limit"].(float64) != 0 || det["requires"] != "SUBSCRIPTION" || len(det) != 2 {
		t.Fatalf("limit details: %v", det)
	}
	if n := e.count(`SELECT count(*) FROM child_profiles WHERE parent_id=$1`, p.ID); n != 0 {
		t.Fatalf("profiles after refusal: %d", n)
	}

	// A pending (unpaid) subscription order does not open the limit.
	plan := e.must(e.do("GET", "/subscription-plans", "", nil), 200).list()[0].(map[string]any)
	e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "SUBSCRIPTION", "plan_id": plan["id"]}), 201)
	e.must(e.do("POST", "/me/children", p.Token, childBody("Budi", 7)), 402)

	// With an ACTIVE subscription, several profiles are allowed; learning needs are trimmed and de-duplicated.
	e.activateSubscription(p)
	body := childBody("  Budi  ", 7)
	body["learning_needs"] = []string{"  Angka ", "Angka", "Huruf"}
	first := e.must(e.do("POST", "/me/children", p.Token, body), 201).data()
	if first["nickname"] != "Budi" || first["estimated_age"].(float64) != 7 || first["age_notice"] != false || first["locked"] != false {
		t.Fatalf("first profile: %v", first)
	}
	if needs := first["learning_needs"].([]any); len(needs) != 2 || needs[0] != "Angka" || needs[1] != "Huruf" {
		t.Fatalf("learning_needs: %v", needs)
	}
	second := e.must(e.do("POST", "/me/children", p.Token, childBody("Sari", 4)), 201).data()
	third := e.must(e.do("POST", "/me/children", p.Token, childBody("Tono", 0)), 201).data()
	list := childList(t, e, p)
	if len(list) != 3 || list[0]["id"] != first["id"] || list[1]["id"] != second["id"] || list[2]["id"] != third["id"] {
		t.Fatalf("order: %v", list)
	}

	// Subscription ends: nothing is locked or deleted; only new profiles are refused.
	e.endSubscriptions(p)
	list = childList(t, e, p)
	if len(list) != 3 {
		t.Fatalf("after expiry: %v", list)
	}
	for _, c := range list {
		if c["locked"] != false {
			t.Fatalf("locked after expiry: %v", c)
		}
	}
	for _, c := range []map[string]any{first, second, third} {
		id := c["id"].(string)
		upd := e.must(e.do("PATCH", "/me/children/"+id, p.Token, map[string]any{"nickname": "Baru", "learning_needs": []string{}}), 200).data()
		if upd["nickname"] != "Baru" || len(upd["learning_needs"].([]any)) != 0 || upd["birth_year"] != c["birth_year"] || upd["locked"] != false {
			t.Fatalf("patch after expiry: %v", upd)
		}
		s := e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "NUMBER", "child_id": id}), 201).data()
		if s["child_id"] != id {
			t.Fatalf("session after expiry: %v", s)
		}
	}
	if r := e.must(e.do("POST", "/me/children", p.Token, childBody("Empat", 3)), 402); r.errCode() != "CHILD_LIMIT_REACHED" {
		t.Fatalf("create after expiry: %s", r.Raw)
	}
	e.must(e.do("DELETE", "/me/children/"+second["id"].(string), p.Token, nil), 204)
	if list = childList(t, e, p); len(list) != 2 || list[0]["id"] != first["id"] || list[1]["id"] != third["id"] {
		t.Fatalf("after delete: %v", list)
	}

	// Renewing opens creation again.
	e.activateSubscription(p)
	e.must(e.do("POST", "/me/children", p.Token, childBody("Empat", 3)), 201)
}

func TestChildProfileAgeAndValidation(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	year := currentYear()
	for _, age := range []int{8, 12, -1} {
		r := e.must(e.do("POST", "/me/children", p.Token, childBody("Anak", age)), 422)
		if r.errCode() != "CHILD_AGE_OUT_OF_RANGE" {
			t.Fatalf("age %d: %s", age, r.Raw)
		}
	}
	bad := []map[string]any{
		{"birth_year": year - 3},                    // nickname missing
		{"nickname": "Anak"},                        // birth_year missing
		{"nickname": "   ", "birth_year": year - 3}, // empty after trim
		{"nickname": strings.Repeat("a", 41), "birth_year": year - 3},
		{"nickname": "Anak", "birth_year": "2021"},
		{"nickname": "Anak", "birth_year": year - 3, "photo": "x.jpg"},
		{"nickname": "Anak", "birth_year": year - 3, "date_of_birth": "2021-01-01"},
		{"nickname": "Anak", "birth_year": year - 3, "learning_needs": []string{"1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11"}},
		{"nickname": "Anak", "birth_year": year - 3, "learning_needs": []string{strings.Repeat("b", 61)}},
		{"nickname": "Anak", "birth_year": year - 3, "learning_needs": []string{" "}},
	}
	for i, b := range bad {
		if r := e.do("POST", "/me/children", p.Token, b); r.Code != 422 || r.errCode() != "VALIDATION_ERROR" {
			t.Fatalf("bad body %d accepted or wrong error: %d %s", i, r.Code, r.Raw)
		}
	}
	if n := e.count(`SELECT count(*) FROM child_profiles WHERE parent_id=$1`, p.ID); n != 0 {
		t.Fatalf("invalid input inserted %d rows", n)
	}

	// 40 multi-byte characters is within the limit (characters, not bytes).
	e.activateSubscription(p)
	c := e.must(e.do("POST", "/me/children", p.Token, map[string]any{"nickname": strings.Repeat("é", 40), "birth_year": year - 7}), 201).data()
	id := c["id"].(string)

	// The profile ages past 7: kept, with a notice, and still editable while the birth year is unchanged.
	if _, err := testDB.Pool.Exec(context.Background(), `UPDATE child_profiles SET birth_year=$2 WHERE id=$1`, id, year-9); err != nil {
		t.Fatal(err)
	}
	got := childList(t, e, p)[0]
	if got["estimated_age"].(float64) != 9 || got["age_notice"] != true || got["locked"] != false {
		t.Fatalf("older profile: %v", got)
	}
	e.must(e.do("PATCH", "/me/children/"+id, p.Token, map[string]any{"nickname": "Kakak"}), 200)
	e.must(e.do("PATCH", "/me/children/"+id, p.Token, map[string]any{"birth_year": year - 9, "nickname": "Kakak Besar"}), 200)
	if r := e.must(e.do("PATCH", "/me/children/"+id, p.Token, map[string]any{"birth_year": year - 10}), 422); r.errCode() != "CHILD_AGE_OUT_OF_RANGE" {
		t.Fatalf("changed birth year out of range: %s", r.Raw)
	}
	e.must(e.do("PATCH", "/me/children/"+id, p.Token, map[string]any{"photo": "x.jpg"}), 422)
	e.must(e.do("PATCH", "/me/children/"+id, p.Token, map[string]any{"nickname": ""}), 422)
	upd := e.must(e.do("PATCH", "/me/children/"+id, p.Token, map[string]any{"birth_year": year - 2}), 200).data()
	if upd["estimated_age"].(float64) != 2 || upd["age_notice"] != false || upd["nickname"] != "Kakak Besar" {
		t.Fatalf("patched: %v", upd)
	}
}

func TestChildProfileOwnershipAndRoles(t *testing.T) {
	e := newEnv(t)
	p1 := e.register(auth.RoleParent)
	p2 := e.register(auth.RoleParent)
	e.activateSubscription(p1)
	e.activateSubscription(p2)
	c1 := e.must(e.do("POST", "/me/children", p1.Token, childBody("Milik P1", 5)), 201).data()["id"].(string)
	e.must(e.do("POST", "/me/children", p2.Token, childBody("Milik P2", 5)), 201)

	if l := childList(t, e, p2); len(l) != 1 || l[0]["nickname"] != "Milik P2" {
		t.Fatalf("p2 sees: %v", l)
	}
	for _, id := range []string{c1, uuid.NewString(), "not-a-uuid"} {
		if r := e.do("PATCH", "/me/children/"+id, p2.Token, map[string]any{"nickname": "Curian"}); r.Code != 404 || r.errCode() != "NOT_FOUND" {
			t.Fatalf("PATCH %s by other parent: %d %s", id, r.Code, r.Raw)
		}
		if r := e.do("DELETE", "/me/children/"+id, p2.Token, nil); r.Code != 404 || r.errCode() != "NOT_FOUND" {
			t.Fatalf("DELETE %s by other parent: %d %s", id, r.Code, r.Raw)
		}
	}
	if n := e.count(`SELECT count(*) FROM child_profiles WHERE id=$1 AND nickname='Milik P1'`, c1); n != 1 {
		t.Fatal("other parent changed the profile")
	}
	if r := e.must(e.do("POST", "/learning/sessions", p2.Token, map[string]any{"category_code": "LETTER", "child_id": c1}), 404); r.errCode() != "CHILD_NOT_FOUND" {
		t.Fatalf("foreign child session: %s", r.Raw)
	}
	if r := e.must(e.do("POST", "/learning/sessions", p2.Token, map[string]any{"category_code": "LETTER", "child_id": uuid.NewString()}), 404); r.errCode() != "CHILD_NOT_FOUND" {
		t.Fatalf("missing child session: %s", r.Raw)
	}

	teacher := e.register(auth.RoleTeacher)
	for _, tok := range []string{teacher.Token, e.admin().Token} {
		e.must(e.do("GET", "/me/children", tok, nil), 403)
		e.must(e.do("POST", "/me/children", tok, childBody("X", 3)), 403)
		e.must(e.do("PATCH", "/me/children/"+c1, tok, map[string]any{"nickname": "X"}), 403)
		e.must(e.do("DELETE", "/me/children/"+c1, tok, nil), 403)
	}
	e.must(e.do("GET", "/me/children", "", nil), 401)
}

// Parallel creates: without a subscription every request is refused and nothing slips through; with an
// ACTIVE subscription the user-row lock serialises them without spurious failures and every one is created.
func TestChildProfileParallelCreateSubscriptionCheck(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	const n = 12
	run := func() []int {
		codes := make([]int, n)
		var wg sync.WaitGroup
		for i := range n {
			wg.Add(1)
			go func() {
				defer wg.Done()
				codes[i] = e.do("POST", "/me/children", p.Token, childBody(fmt.Sprintf("Anak %d", i), 4)).Code
			}()
		}
		wg.Wait()
		return codes
	}
	for _, c := range run() {
		if c != 402 {
			t.Fatalf("parallel create without subscription: %d", c)
		}
	}
	if got := e.count(`SELECT count(*) FROM child_profiles WHERE parent_id=$1`, p.ID); got != 0 {
		t.Fatalf("profiles without subscription: %d", got)
	}
	e.activateSubscription(p)
	for _, c := range run() {
		if c != 201 {
			t.Fatalf("parallel create with subscription: %d", c)
		}
	}
	if got := e.count(`SELECT count(*) FROM child_profiles WHERE parent_id=$1`, p.ID); got != n {
		t.Fatalf("profiles with subscription: %d", got)
	}
}

func TestChildLearningSessionLinkAndDelete(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	e.activateSubscription(p)
	a := e.must(e.do("POST", "/me/children", p.Token, childBody("Ani", 4)), 201).data()["id"].(string)
	b := e.must(e.do("POST", "/me/children", p.Token, childBody("Bima", 5)), 201).data()["id"].(string)

	// Absent child_id keeps working and is null in the response.
	plain := e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "NUMBER"}), 201).data()
	if v, ok := plain["child_id"]; !ok || v != nil {
		t.Fatalf("plain session child_id: %v", plain)
	}
	e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "NUMBER", "child_id": "nope"}), 422)

	sa := e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "LETTER", "child_id": a}), 201).data()
	if sa["child_id"] != a {
		t.Fatalf("linked session: %v", sa)
	}
	sb := e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "LETTER", "child_id": b}), 201).data()
	saID, sbID, plainID := sa["id"].(string), sb["id"].(string), plain["id"].(string)
	e.must(e.do("POST", "/learning/sessions/"+saID+"/events", p.Token, map[string]any{"type": "ITEM_VIEWED", "content_id": uuid.NewString()}), 204)
	e.must(e.do("POST", "/learning/sessions/"+sbID+"/events", p.Token, map[string]any{"type": "ITEM_VIEWED", "content_id": uuid.NewString()}), 204)

	if g := e.must(e.do("GET", "/learning/sessions/"+saID, p.Token, nil), 200).data(); g["child_id"] != a {
		t.Fatalf("GET session: %v", g)
	}
	byID := map[string]any{}
	for _, it := range e.must(e.do("GET", "/learning/sessions", p.Token, nil), 200).list() {
		m := it.(map[string]any)
		byID[m["id"].(string)] = m["child_id"]
	}
	if byID[saID] != a || byID[sbID] != b || byID[plainID] != nil || len(byID) != 3 {
		t.Fatalf("list child_id: %v", byID)
	}

	// Learning store down: DELETE is refused with 503 and the profile is kept.
	e.store.Down = true
	if r := e.must(e.do("DELETE", "/me/children/"+a, p.Token, nil), 503); r.errCode() != "SERVICE_UNAVAILABLE" {
		t.Fatalf("store down: %s", r.Raw)
	}
	e.store.Down = false
	if n := e.count(`SELECT count(*) FROM child_profiles WHERE id=$1`, a); n != 1 {
		t.Fatal("profile deleted although the learning store was down")
	}

	// DELETE removes the child's sessions and their events, and nothing else.
	e.must(e.do("DELETE", "/me/children/"+a, p.Token, nil), 204)
	e.must(e.do("GET", "/learning/sessions/"+saID, p.Token, nil), 404)
	e.must(e.do("GET", "/learning/sessions/"+sbID, p.Token, nil), 200)
	e.must(e.do("GET", "/learning/sessions/"+plainID, p.Token, nil), 200)
	for _, ev := range e.store.Events {
		if ev.SessionID == saID {
			t.Fatalf("event of a deleted child's session kept: %+v", ev)
		}
	}
	found := false
	for _, ev := range e.store.Events {
		found = found || ev.SessionID == sbID
	}
	if !found {
		t.Fatal("another child's events were deleted")
	}
	if n := e.count(`SELECT count(*) FROM child_profiles WHERE id=$1`, a); n != 0 {
		t.Fatal("profile row kept")
	}
	e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "LETTER", "child_id": a}), 404)
	e.must(e.do("DELETE", "/me/children/"+a, p.Token, nil), 404)
}

// Review M-1/L-1/L-4: a learning-store failure at any step of DeleteByChild keeps the profile, and a
// retry still removes every session and event of the child (including an event that raced in).
func TestChildDeleteRetryAfterPartialStoreFailure(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	e.activateSubscription(p)
	a := e.must(e.do("POST", "/me/children", p.Token, childBody("Ani", 4)), 201).data()["id"].(string)
	b := e.must(e.do("POST", "/me/children", p.Token, childBody("Bima", 5)), 201).data()["id"].(string)
	saID := e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "LETTER", "child_id": a}), 201).data()["id"].(string)
	sbID := e.must(e.do("POST", "/learning/sessions", p.Token, map[string]any{"category_code": "LETTER", "child_id": b}), 201).data()["id"].(string)
	for _, sid := range []string{saID, sbID} {
		e.must(e.do("POST", "/learning/sessions/"+sid+"/events", p.Token, map[string]any{"type": "ITEM_VIEWED", "content_id": uuid.NewString()}), 204)
		e.must(e.do("POST", "/learning/sessions/"+sid+"/events", p.Token, map[string]any{"type": "AUDIO_PLAYED"}), 204)
	}
	childEvents := func(child, sid string) int {
		n := 0
		for _, ev := range e.store.Events {
			if ev.ChildID == child || ev.SessionID == sid {
				n++
			}
		}
		return n
	}
	for _, ev := range e.store.Events {
		if ev.SessionID == saID && ev.ChildID != a {
			t.Fatalf("event not stamped with the session's child_id: %+v", ev)
		}
	}
	if childEvents(a, saID) != 2 {
		t.Fatalf("setup events: %d", childEvents(a, saID))
	}
	profileRows := func() int { return e.count(`SELECT count(*) FROM child_profiles WHERE id=$1`, a) }
	failAt := func(step string) {
		e.store.DeleteFault = func(s string) error {
			if s == step {
				return fmt.Errorf("injected failure at %s", s)
			}
			return nil
		}
	}

	// Fails after the events step: events gone, session kept, profile kept.
	failAt("sessions")
	e.must(e.do("DELETE", "/me/children/"+a, p.Token, nil), 503)
	if profileRows() != 1 || childEvents(a, saID) != 0 {
		t.Fatalf("after failure at sessions: rows=%d events=%d", profileRows(), childEvents(a, saID))
	}
	e.must(e.do("GET", "/learning/sessions/"+saID, p.Token, nil), 200)

	// Fails at the final sweep: session gone, profile still kept.
	failAt("sweep")
	e.must(e.do("DELETE", "/me/children/"+a, p.Token, nil), 503)
	if profileRows() != 1 {
		t.Fatal("profile deleted although the store delete failed")
	}
	e.must(e.do("GET", "/learning/sessions/"+saID, p.Token, nil), 404)

	// An event that raced in after its session was deleted (L-1) is still found by child_id on retry.
	e.store.Events = append(e.store.Events, learning.Event{ID: uuid.NewString(), SessionID: saID, ParentID: p.ID, ChildID: a, Type: "ITEM_VIEWED"})

	e.store.DeleteFault = nil
	e.must(e.do("DELETE", "/me/children/"+a, p.Token, nil), 204)
	if profileRows() != 0 || childEvents(a, saID) != 0 {
		t.Fatalf("after retry: rows=%d events=%d", profileRows(), childEvents(a, saID))
	}
	if childEvents(b, sbID) != 2 {
		t.Fatalf("another child's events touched: %d", childEvents(b, sbID))
	}
	e.must(e.do("GET", "/learning/sessions/"+sbID, p.Token, nil), 200)
}

// Review L-4: a hanging learning store is cut off by learningStoreTimeout and mapped to 503.
func TestChildDeleteLearningStoreTimeout(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	e.activateSubscription(p)
	a := e.must(e.do("POST", "/me/children", p.Token, childBody("Ani", 4)), 201).data()["id"].(string)
	old := learningStoreTimeout
	learningStoreTimeout = 100 * time.Millisecond
	t.Cleanup(func() { learningStoreTimeout = old })
	e.store.DeleteDelay = 5 * time.Second
	start := time.Now()
	if r := e.must(e.do("DELETE", "/me/children/"+a, p.Token, nil), 503); r.errCode() != "SERVICE_UNAVAILABLE" {
		t.Fatalf("timeout: %s", r.Raw)
	}
	if d := time.Since(start); d > 3*time.Second {
		t.Fatalf("store call not bounded: %v", d)
	}
	if e.count(`SELECT count(*) FROM child_profiles WHERE id=$1`, a) != 1 {
		t.Fatal("profile deleted after a store timeout")
	}
	e.store.DeleteDelay = 0
	e.must(e.do("DELETE", "/me/children/"+a, p.Token, nil), 204)
}
