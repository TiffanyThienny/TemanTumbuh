package app

import (
	"context"
	"fmt"
	"testing"

	"github.com/temantumbuh/backend/internal/auth"
)

// TT-022: GET /teacher/payouts, /admin/refunds and /admin/payouts follow the list convention.

func pageMeta(t *testing.T, r resp) (page, size, total int) {
	t.Helper()
	m, ok := r.Body["meta"].(map[string]any)
	if !ok {
		t.Fatalf("meta missing: %s", string(r.Raw))
	}
	return int(m["page"].(float64)), int(m["page_size"].(float64)), int(m["total"].(float64))
}

// pageIDs returns the ids of a list response and fails when data is not a JSON array (e.g. null).
func pageIDs(t *testing.T, r resp) []string {
	t.Helper()
	d, ok := r.Body["data"].([]any)
	if !ok {
		t.Fatalf("data is not an array: %s", string(r.Raw))
	}
	ids := make([]string, 0, len(d))
	for _, x := range d {
		ids = append(ids, x.(map[string]any)["id"].(string))
	}
	return ids
}

func assertDisjoint(t *testing.T, a, b []string) {
	t.Helper()
	seen := map[string]bool{}
	for _, x := range a {
		seen[x] = true
	}
	for _, x := range b {
		if seen[x] {
			t.Fatalf("pages overlap on %s", x)
		}
	}
}

func execSQL(t *testing.T, sql string, args ...any) {
	t.Helper()
	if _, err := testDB.Pool.Exec(context.Background(), sql, args...); err != nil {
		t.Fatal(err)
	}
}

// cleanupSQL runs sql after the test so the future-dated rows do not stay in the shared test DB
// and push other tests' rows off page 1 (TT-022 review L-4).
func cleanupSQL(t *testing.T, sql string, args ...any) {
	t.Helper()
	t.Cleanup(func() {
		if _, err := testDB.Pool.Exec(context.Background(), sql, args...); err != nil {
			t.Errorf("cleanup: %v", err)
		}
	})
}

// insertPayouts inserts n payouts for teacher, dated far in the future (newest first in any list),
// and deletes them again when the test ends.
func insertPayouts(t *testing.T, teacher, admin string, n, year int, status string) {
	t.Helper()
	cleanupSQL(t, `DELETE FROM payouts WHERE teacher_id = $1 AND created_at >= make_timestamptz($2, 1, 1, 0, 0, 0, 'UTC')`, teacher, year)
	for i := 0; i < n; i++ {
		execSQL(t, `INSERT INTO payouts (teacher_id, amount, created_by, status, created_at)
			VALUES ($1, 10000, $2, $3, make_timestamptz($4, 1, 1, 0, $5, 0, 'UTC'))`, teacher, admin, status, year, i)
	}
}

func TestTeacherPayoutsPagination(t *testing.T) {
	e := newEnv(t)
	adm := e.admin()
	a, b := e.verifiedTeacher(), e.verifiedTeacher()
	insertPayouts(t, a.ID, adm.ID, 3, 2101, "PENDING")
	insertPayouts(t, b.ID, adm.ID, 2, 2101, "PENDING")

	// Default page: meta present, only the caller's payouts counted.
	r := e.must(e.do("GET", "/teacher/payouts", a.Token, nil), 200)
	page, size, total := pageMeta(t, r)
	if page != 1 || size != 20 || total != 3 {
		t.Fatalf("meta = %d/%d/%d, want 1/20/3", page, size, total)
	}
	for _, x := range r.list() {
		if x.(map[string]any)["teacher_id"] != a.ID {
			t.Fatalf("foreign payout in teacher list: %v", x)
		}
	}

	p1 := pageIDs(t, e.must(e.do("GET", "/teacher/payouts?page=1&page_size=2", a.Token, nil), 200))
	p2r := e.must(e.do("GET", "/teacher/payouts?page=2&page_size=2", a.Token, nil), 200)
	p2 := pageIDs(t, p2r)
	if len(p1) != 2 || len(p2) != 1 {
		t.Fatalf("page sizes %d/%d, want 2/1", len(p1), len(p2))
	}
	assertDisjoint(t, p1, p2)
	if _, _, tot := pageMeta(t, p2r); tot != 3 {
		t.Fatalf("page 2 total = %d", tot)
	}

	// Beyond the last page: empty array, real total.
	r = e.must(e.do("GET", "/teacher/payouts?page=5&page_size=2", a.Token, nil), 200)
	if ids := pageIDs(t, r); len(ids) != 0 {
		t.Fatalf("page beyond end returned %d items", len(ids))
	}
	if _, _, tot := pageMeta(t, r); tot != 3 {
		t.Fatalf("beyond-end total = %d", tot)
	}

	// Other teacher sees only their own two.
	if _, _, tot := pageMeta(t, e.must(e.do("GET", "/teacher/payouts", b.Token, nil), 200)); tot != 2 {
		t.Fatalf("teacher B total = %d, want 2", tot)
	}

	// Role enforcement unchanged.
	parent := e.register(auth.RoleParent)
	e.must(e.do("GET", "/teacher/payouts", parent.Token, nil), 403)
}

func TestAdminPayoutsPagination(t *testing.T) {
	e := newEnv(t)
	adm := e.admin()
	tch := e.verifiedTeacher()
	// Newest rows in the table: 3 REJECTED payouts dated 2102 so they lead page 1.
	insertPayouts(t, tch.ID, adm.ID, 3, 2102, "REJECTED")
	want := e.count(`SELECT count(*) FROM payouts`)
	wantRejected := e.count(`SELECT count(*) FROM payouts WHERE status='REJECTED'`)

	r := e.must(e.do("GET", "/admin/payouts?page_size=2", adm.Token, nil), 200)
	if _, size, total := pageMeta(t, r); size != 2 || total != want {
		t.Fatalf("meta size/total = %d/%d, want 2/%d", size, total, want)
	}
	p1 := pageIDs(t, r)
	for _, x := range r.list() {
		if x.(map[string]any)["teacher_id"] != tch.ID {
			t.Fatalf("page 1 not newest first: %v", x)
		}
	}
	p2 := pageIDs(t, e.must(e.do("GET", "/admin/payouts?page=2&page_size=2", adm.Token, nil), 200))
	assertDisjoint(t, p1, p2)

	// Status filter changes total.
	r = e.must(e.do("GET", "/admin/payouts?status=REJECTED", adm.Token, nil), 200)
	if _, _, total := pageMeta(t, r); total != wantRejected {
		t.Fatalf("REJECTED total = %d, want %d", total, wantRejected)
	}
	for _, x := range r.list() {
		if x.(map[string]any)["status"] != "REJECTED" {
			t.Fatalf("status filter leaked %v", x)
		}
	}
	r = e.must(e.do("GET", "/admin/payouts?status=NO_SUCH_STATUS", adm.Token, nil), 200)
	if ids := pageIDs(t, r); len(ids) != 0 {
		t.Fatal("unknown status should match nothing")
	}
	if _, _, total := pageMeta(t, r); total != 0 {
		t.Fatalf("unknown status total = %d", total)
	}

	// page_size is capped at 100.
	r = e.must(e.do("GET", "/admin/payouts?page_size=1000", adm.Token, nil), 200)
	if _, size, _ := pageMeta(t, r); size != 100 || len(r.list()) > 100 {
		t.Fatalf("page_size not capped: %d (%d items)", size, len(r.list()))
	}

	// Beyond the last page.
	r = e.must(e.do("GET", fmt.Sprintf("/admin/payouts?page=%d&page_size=100", want/100+2), adm.Token, nil), 200)
	if ids := pageIDs(t, r); len(ids) != 0 {
		t.Fatalf("beyond-end returned %d", len(ids))
	}
	if _, _, total := pageMeta(t, r); total != want {
		t.Fatalf("beyond-end total = %d, want %d", total, want)
	}

	e.must(e.do("GET", "/admin/payouts", e.register(auth.RoleParent).Token, nil), 403)
	e.must(e.do("GET", "/admin/payouts", tch.Token, nil), 403)
}

func TestAdminRefundsPagination(t *testing.T) {
	e := newEnv(t)
	adm := e.admin()
	parent := e.register(auth.RoleParent)
	// 4 refunds dated 2103 (newest in the table): 3 REQUESTED, 1 REJECTED; one PAID order each.
	statuses := []string{"REQUESTED", "REQUESTED", "REQUESTED", "REJECTED"}
	var orderIDs []string
	t.Cleanup(func() {
		ctx := context.Background()
		if _, err := testDB.Pool.Exec(ctx, `DELETE FROM refunds WHERE order_id = ANY($1::uuid[])`, orderIDs); err != nil {
			t.Errorf("cleanup refunds: %v", err)
		}
		if _, err := testDB.Pool.Exec(ctx, `DELETE FROM orders WHERE id = ANY($1::uuid[])`, orderIDs); err != nil {
			t.Errorf("cleanup orders: %v", err)
		}
	})
	for i, st := range statuses {
		code := fmt.Sprintf("TT022-%d-%d", counter.Add(1), i)
		var oid string
		if err := testDB.Pool.QueryRow(context.Background(), `INSERT INTO orders (order_code, parent_id, type, status, total_amount, expires_at, paid_at)
			VALUES ($1, $2, 'MATERIAL', 'PAID', 25000, now()+interval '1 hour', now()) RETURNING id`, code, parent.ID).Scan(&oid); err != nil {
			t.Fatal(err)
		}
		orderIDs = append(orderIDs, oid)
		execSQL(t, `INSERT INTO refunds (order_id, requested_by, reason, status, amount, created_at)
			VALUES ($1, $2, 'tes', $3, 25000, make_timestamptz(2103, 1, 1, 0, $4, 0, 'UTC'))`, oid, parent.ID, st, i)
	}
	want := e.count(`SELECT count(*) FROM refunds`)
	wantRequested := e.count(`SELECT count(*) FROM refunds WHERE status='REQUESTED'`)

	r := e.must(e.do("GET", "/admin/refunds", adm.Token, nil), 200)
	if page, size, total := pageMeta(t, r); page != 1 || size != 20 || total != want {
		t.Fatalf("meta = %d/%d/%d, want 1/20/%d", page, size, total, want)
	}

	r = e.must(e.do("GET", "/admin/refunds?page=1&page_size=3", adm.Token, nil), 200)
	p1 := pageIDs(t, r)
	if len(p1) != 3 {
		t.Fatalf("page_size 3 returned %d", len(p1))
	}
	// Newest first: the REJECTED one (minute 3) leads.
	if r.list()[0].(map[string]any)["status"] != "REJECTED" {
		t.Fatalf("not newest first: %v", r.list()[0])
	}
	p2 := pageIDs(t, e.must(e.do("GET", "/admin/refunds?page=2&page_size=3", adm.Token, nil), 200))
	assertDisjoint(t, p1, p2)
	if len(p2) == 0 {
		t.Fatal("page 2 empty although 4+ refunds exist")
	}

	r = e.must(e.do("GET", "/admin/refunds?status=REQUESTED&page_size=2", adm.Token, nil), 200)
	if _, _, total := pageMeta(t, r); total != wantRequested {
		t.Fatalf("REQUESTED total = %d, want %d", total, wantRequested)
	}
	for _, x := range r.list() {
		if x.(map[string]any)["status"] != "REQUESTED" {
			t.Fatalf("status filter leaked %v", x)
		}
	}

	r = e.must(e.do("GET", "/admin/refunds?page_size=500", adm.Token, nil), 200)
	if _, size, _ := pageMeta(t, r); size != 100 {
		t.Fatalf("page_size not capped: %d", size)
	}

	r = e.must(e.do("GET", fmt.Sprintf("/admin/refunds?page=%d&page_size=100", want/100+2), adm.Token, nil), 200)
	if ids := pageIDs(t, r); len(ids) != 0 {
		t.Fatalf("beyond-end returned %d", len(ids))
	}
	if _, _, total := pageMeta(t, r); total != want {
		t.Fatalf("beyond-end total = %d, want %d", total, want)
	}

	e.must(e.do("GET", "/admin/refunds", parent.Token, nil), 403)
}
