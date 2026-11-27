package app

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/learning"
	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/seed"
	"github.com/temantumbuh/backend/internal/seedcmd"
	"github.com/temantumbuh/backend/migrations"
)

// TT-025: `seed demo-data` and `seed create-demo-db`. The database named temantumbuh_demo is created
// inside the embedded PostgreSQL (port 55432) by newDemoDB and dropped afterwards; MongoDB is replaced
// by an in-memory LearningWriter injected through seedcmd.Options; storage is a test temp folder named
// devstorage-demo. No local database, Mongo or storage folder is touched.

// fakeLearning is an in-memory LearningWriter with the same insert-if-missing semantics.
type fakeLearning struct {
	mu       sync.Mutex
	sessions map[string]learning.Session
	events   map[string]learning.Event
	opened   int
	gotDB    string
}

func newFakeLearning() *fakeLearning {
	return &fakeLearning{sessions: map[string]learning.Session{}, events: map[string]learning.Event{}}
}

func (f *fakeLearning) InsertSessionIfMissing(_ context.Context, s *learning.Session) (bool, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	if _, ok := f.sessions[s.ID]; ok {
		return false, nil
	}
	f.sessions[s.ID] = *s
	return true, nil
}

func (f *fakeLearning) InsertEventIfMissing(_ context.Context, e *learning.Event) (bool, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	if _, ok := f.events[e.ID]; ok {
		return false, nil
	}
	f.events[e.ID] = *e
	return true, nil
}

// demoRepo creates a temp repository layout (backend/go.mod of the module, .tools) and returns its root
// and the only accepted demo storage folder <root>/.tools/devstorage-demo (not created).
func demoRepo(t *testing.T) (string, string) {
	t.Helper()
	root := t.TempDir()
	if err := os.MkdirAll(filepath.Join(root, "backend"), 0o750); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(root, "backend", "go.mod"), []byte("module github.com/temantumbuh/backend\n\ngo 1.26.0\n"), 0o640); err != nil {
		t.Fatal(err)
	}
	if err := os.MkdirAll(filepath.Join(root, ".tools"), 0o750); err != nil {
		t.Fatal(err)
	}
	return root, filepath.Join(root, ".tools", "devstorage-demo")
}

func runDemoData(t *testing.T, root string, env map[string]string, lw *fakeLearning, args ...string) seedRun {
	t.Helper()
	return runDemoDataAt(t, root, time.Time{}, env, lw, args...)
}

// runDemoDataAt runs `seed demo-data` with the repository root injected and, when now is not zero,
// Options.Now fixed to it.
func runDemoDataAt(t *testing.T, root string, now time.Time, env map[string]string, lw *fakeLearning, args ...string) seedRun {
	t.Helper()
	if root == "" {
		t.Fatal("tests must inject the repository root")
	}
	if u := env["DATABASE_URL"]; u != "" {
		if err := checkEmbeddedURL(u); err != nil {
			t.Fatal(err)
		}
	}
	var out, errb bytes.Buffer
	o := seedcmd.Options{
		Getenv: func(k string) string { return env[k] }, Stdout: &out, Stderr: &errb, Migrations: migrations.FS, RepoRoot: root,
		OpenLearning: func(_ context.Context, uri, db string) (seed.LearningWriter, func(), error) {
			lw.opened++
			lw.gotDB = db
			return lw, func() {}, nil
		},
	}
	if !now.IsZero() {
		o.Now = func() time.Time { return now }
	}
	code := seedcmd.Run(context.Background(), args, o)
	return seedRun{code, out.String(), errb.String()}
}

func demoDataEnv(url string) map[string]string {
	return map[string]string{"DATABASE_URL": url, "APP_ENV": "development", "SEED_PASSWORD": seedTestPassword,
		"MONGO_URI": "mongodb://mongo.test.invalid:27017", "MONGO_DB": platform.DemoDatabase, "STORAGE_DIR": ""}
}

func demoDataArgs(storage string, extra ...string) []string {
	return append([]string{"demo-data", "-expect-db", platform.DemoDatabase, "-expect-port", port(), "-storage-dir", storage}, extra...)
}

// newDemoDataDB is newDemoDB plus the reference data `seed reference` writes.
func newDemoDataDB(t *testing.T) (*platform.DB, string, uuid.UUID) {
	t.Helper()
	db, url, admin := newDemoDB(t)
	if err := seed.Reference(context.Background(), db); err != nil {
		t.Fatal(err)
	}
	return db, url, admin
}

// tableCounts returns the row count of every application table.
func tableCounts(t *testing.T, db *platform.DB) map[string]int {
	t.Helper()
	ctx := context.Background()
	rows, err := db.Pool.Query(ctx, `SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY 1`)
	if err != nil {
		t.Fatal(err)
	}
	names, err := pgx.CollectRows(rows, pgx.RowTo[string])
	if err != nil {
		t.Fatal(err)
	}
	out := map[string]int{}
	for _, n := range names {
		var c int
		if err := db.Pool.QueryRow(ctx, `SELECT count(*) FROM `+pgx.Identifier{n}.Sanitize()).Scan(&c); err != nil {
			t.Fatal(err)
		}
		out[n] = c
	}
	return out
}

func sameCounts(a, b map[string]int) bool {
	if len(a) != len(b) {
		return false
	}
	for k, v := range a {
		if b[k] != v {
			return false
		}
	}
	return true
}

func countFiles(t *testing.T, dir string) int {
	t.Helper()
	n := 0
	_ = filepath.WalkDir(dir, func(_ string, d os.DirEntry, err error) error {
		if err == nil && !d.IsDir() {
			n++
		}
		return nil
	})
	return n
}

func qInt(t *testing.T, db *platform.DB, sql string, args ...any) int {
	t.Helper()
	var n int
	if err := db.Pool.QueryRow(context.Background(), sql, args...).Scan(&n); err != nil {
		t.Fatalf("%s: %v", sql, err)
	}
	return n
}

// Every gate refuses before anything is written: no rows, no Mongo documents, no storage folder.
func TestDemoDataRefusals(t *testing.T) {
	db, url, admin := newDemoDataDB(t)
	root, storage := demoRepo(t)
	before := tableCounts(t, db)
	_, otherURL, _ := managedTestDatabase(t)

	cases := []struct {
		label string
		env   func(map[string]string)
		args  []string
		want  int
	}{
		{"other expect-db", nil, []string{"demo-data", "-expect-db", "temantumbuh_utf8", "-expect-port", port(), "-storage-dir", storage}, seedcmd.ExitRefused},
		{"missing expect-db", nil, []string{"demo-data", "-expect-port", port(), "-storage-dir", storage}, seedcmd.ExitUsage},
		{"wrong port", nil, []string{"demo-data", "-expect-db", platform.DemoDatabase, "-expect-port", "5432", "-storage-dir", storage}, seedcmd.ExitRefused},
		{"connected to another database", func(e map[string]string) { e["DATABASE_URL"] = otherURL }, demoDataArgs(storage), seedcmd.ExitRefused},
		{"APP_ENV test", func(e map[string]string) { e["APP_ENV"] = "test" }, demoDataArgs(storage), seedcmd.ExitRefused},
		{"APP_ENV production", func(e map[string]string) { e["APP_ENV"] = "production" }, demoDataArgs(storage), seedcmd.ExitRefused},
		{"APP_ENV missing", func(e map[string]string) { e["APP_ENV"] = "" }, demoDataArgs(storage), seedcmd.ExitUsage},
		{"MONGO_DB main", func(e map[string]string) { e["MONGO_DB"] = "temantumbuh" }, demoDataArgs(storage), seedcmd.ExitRefused},
		{"MONGO_DB missing", func(e map[string]string) { e["MONGO_DB"] = "" }, demoDataArgs(storage), seedcmd.ExitRefused},
		{"MONGO_URI missing", func(e map[string]string) { e["MONGO_URI"] = "" }, demoDataArgs(storage), seedcmd.ExitUsage},
		{"storage flag missing", nil, []string{"demo-data", "-expect-db", platform.DemoDatabase, "-expect-port", port()}, seedcmd.ExitUsage},
		{"storage not a demo folder", nil, demoDataArgs(filepath.Join(root, ".tools", "devstorage")), seedcmd.ExitRefused},
		{"storage equals STORAGE_DIR", func(e map[string]string) { e["STORAGE_DIR"] = storage }, demoDataArgs(storage), seedcmd.ExitRefused},
		{"storage inside STORAGE_DIR", func(e map[string]string) { e["STORAGE_DIR"] = root }, demoDataArgs(storage), seedcmd.ExitRefused},
		{"SEED_PASSWORD missing", func(e map[string]string) { e["SEED_PASSWORD"] = "" }, demoDataArgs(storage), seedcmd.ExitUsage},
		{"SEED_PASSWORD weak", func(e map[string]string) { e["SEED_PASSWORD"] = "short" }, demoDataArgs(storage), seedcmd.ExitUsage},
		{"-password flag", nil, demoDataArgs(storage, "-password", seedTestPassword), seedcmd.ExitUsage},
	}
	for _, c := range cases {
		t.Run(c.label, func(t *testing.T) {
			env := demoDataEnv(url)
			if c.env != nil {
				c.env(env)
			}
			lw := newFakeLearning()
			r := runDemoData(t, root, env, lw, c.args...)
			if r.code != c.want {
				t.Fatalf("code %d want %d: %+v", r.code, c.want, r)
			}
			if lw.opened != 0 || len(lw.sessions)+len(lw.events) != 0 {
				t.Fatal("MongoDB was opened or written by a refused run")
			}
			if strings.Contains(r.stdout+r.stderr, seedTestPassword) {
				t.Fatal("password printed")
			}
		})
	}

	t.Run("no ACTIVE Admin", func(t *testing.T) {
		mustExec(t, db, `UPDATE users SET status = 'SUSPENDED' WHERE id = $1`, admin)
		defer mustExec(t, db, `UPDATE users SET status = 'ACTIVE' WHERE id = $1`, admin)
		lw := newFakeLearning()
		r := runDemoData(t, root, demoDataEnv(url), lw, demoDataArgs(storage)...)
		if r.code != seedcmd.ExitRefused || !strings.Contains(r.stderr, "ACTIVE Admin") {
			t.Fatalf("%+v", r)
		}
		if len(lw.sessions)+len(lw.events) != 0 {
			t.Fatal("Mongo written")
		}
	})
	if !sameCounts(before, tableCounts(t, db)) {
		t.Fatal("a refused run wrote rows")
	}
	// Last: newDemoDB recreates temantumbuh_demo without the reference seed.
	t.Run("no reference data", func(t *testing.T) {
		bare, bareURL, _ := newDemoDB(t) // replaces the demo database: migrated + Admin, no reference seed
		bareBefore := tableCounts(t, bare)
		lw := newFakeLearning()
		r := runDemoData(t, root, demoDataEnv(bareURL), lw, demoDataArgs(storage)...)
		if r.code != seedcmd.ExitRefused || !strings.Contains(r.stderr, "seed reference") {
			t.Fatalf("%+v", r)
		}
		if !sameCounts(bareBefore, tableCounts(t, bare)) || len(lw.sessions) != 0 {
			t.Fatal("rows or documents written")
		}
	})
	if _, err := os.Stat(storage); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("a refused run created the storage folder (%v)", err)
	}
}

// The in-transaction gate: seed.DemoData itself refuses any database not named temantumbuh_demo.
func TestDemoDataInTransactionDatabaseGate(t *testing.T) {
	_, _, db := managedTestDatabase(t)
	if err := seed.Reference(context.Background(), db); err != nil {
		t.Fatal(err)
	}
	if _, err := seed.CreateAdmin(context.Background(), db, "Admin Uji", "admin.gate@test.local", "Adminpass123"); err != nil {
		t.Fatal(err)
	}
	before := tableCounts(t, db)
	opened := false
	err := db.Tx(context.Background(), func(tx pgx.Tx) error {
		_, err := seed.DemoData(context.Background(), tx, seed.DemoDataInput{Now: time.Now(), PasswordHash: "x",
			OpenStorage: func() (platform.Storage, error) { opened = true; return nil, errors.New("must not open") }})
		return err
	})
	var ge *platform.GateError
	if !errors.As(err, &ge) || !strings.Contains(err.Error(), platform.DemoDatabase) {
		t.Fatalf("want a refusal naming %s, got %v", platform.DemoDatabase, err)
	}
	if opened || !sameCounts(before, tableCounts(t, db)) {
		t.Fatal("refused run opened storage or wrote rows")
	}
}

// An account that already uses a demo email is never taken over.
func TestDemoDataExistingEmailRefused(t *testing.T) {
	db, url, _ := newDemoDataDB(t)
	mustExec(t, db, `INSERT INTO users (name, email, password_hash, role) VALUES ('Akun Lain', $1, 'own-hash', 'PARENT')`, "parent.rina@"+seed.DemoDataEmailDomain)
	before := tableCounts(t, db)
	sum := tableSum(t, db, "users")
	root, storage := demoRepo(t)
	lw := newFakeLearning()
	r := runDemoData(t, root, demoDataEnv(url), lw, demoDataArgs(storage)...)
	if r.code != seedcmd.ExitRefused || !strings.Contains(r.stderr, "parent.rina@") {
		t.Fatalf("%+v", r)
	}
	if !sameCounts(before, tableCounts(t, db)) || tableSum(t, db, "users") != sum || len(lw.sessions) != 0 {
		t.Fatal("rows changed")
	}
	if _, err := os.Stat(storage); !errors.Is(err, os.ErrNotExist) {
		t.Fatal("storage folder created")
	}
}

// Two runs: identical counts per table, collection and file; every money, booking and marking rule holds.
func TestDemoDataIdempotentAndConsistent(t *testing.T) {
	ctx := context.Background()
	db, url, admin := newDemoDataDB(t)
	root, storage := demoRepo(t)
	lw := newFakeLearning()

	r1 := runDemoData(t, root, demoDataEnv(url), lw, demoDataArgs(storage)...)
	if r1.code != seedcmd.ExitOK {
		t.Fatalf("run 1: %+v", r1)
	}
	if strings.Contains(r1.stdout+r1.stderr, seedTestPassword) || lw.gotDB != platform.DemoDatabase {
		t.Fatalf("password printed or wrong Mongo db %q", lw.gotDB)
	}
	t.Log(r1.stdout)
	counts1, files1 := tableCounts(t, db), countFiles(t, storage)
	sess1, ev1 := len(lw.sessions), len(lw.events)
	usersSum := tableSum(t, db, "users")

	r2 := runDemoData(t, root, demoDataEnv(url), lw, demoDataArgs(storage)...)
	if r2.code != seedcmd.ExitOK {
		t.Fatalf("run 2: %+v", r2)
	}
	t.Log(r2.stdout)
	counts2 := tableCounts(t, db)
	if !sameCounts(counts1, counts2) {
		t.Fatalf("counts changed:\nrun1 %v\nrun2 %v", counts1, counts2)
	}
	if countFiles(t, storage) != files1 || len(lw.sessions) != sess1 || len(lw.events) != ev1 {
		t.Fatalf("files %d->%d sessions %d->%d events %d->%d", files1, countFiles(t, storage), sess1, len(lw.sessions), ev1, len(lw.events))
	}
	if tableSum(t, db, "users") != usersSum {
		t.Fatal("second run changed an account (e.g. its password)")
	}
	if !strings.Contains(r2.stdout, "learning_sessions 0, learning_events 0") || strings.Contains(r2.stdout, " 1,") {
		t.Fatalf("second run reports inserts: %s", r2.stdout)
	}
	if err := seed.VerifyDemoData(ctx, db.Pool, nil); err != nil {
		t.Fatal(err)
	}

	dom := "%@" + seed.DemoDataEmailDomain
	// Accounts and markings.
	if n := qInt(t, db, `SELECT count(*) FROM users WHERE email LIKE $1 AND name LIKE '%(Demo)'`, dom); n != 8 {
		t.Fatalf("demo accounts %d", n)
	}
	if n := qInt(t, db, `SELECT count(*) FROM users WHERE role <> 'ADMIN' AND email NOT LIKE $1`, dom); n != 0 {
		t.Fatal("non-demo account created")
	}
	if n := qInt(t, db, `SELECT count(*) FROM users WHERE email LIKE $1 AND status = 'SUSPENDED' AND suspended_reason <> ''`, dom); n != 1 {
		t.Fatalf("suspended %d", n)
	}
	if n := qInt(t, db, `SELECT count(*) FROM orders o JOIN users u ON u.id = o.parent_id WHERE u.email = $1`, "parent.sari@"+seed.DemoDataEmailDomain); n != 0 {
		t.Fatal("the new parent has activity")
	}
	if n := qInt(t, db, `SELECT count(*) FROM teacher_profiles WHERE verification_status = 'VERIFIED' AND verified_by = $1`, admin); n != 3 {
		t.Fatalf("verified teachers %d", n)
	}
	if n := qInt(t, db, `SELECT count(*) FROM teacher_profiles p JOIN teacher_verifications v ON v.teacher_id = p.user_id AND v.status = 'PENDING' WHERE p.verification_status = 'PENDING'`); n != 1 {
		t.Fatalf("pending teacher with verification row %d", n)
	}
	// Materials.
	for status, want := range map[string]int{"APPROVED": 11, "PENDING": 2, "DRAFT": 1, "REJECTED": 1, "UNPUBLISHED": 1} {
		if n := qInt(t, db, `SELECT count(*) FROM materials WHERE status = $1 AND title LIKE '[DEMO]%'`, status); n != want {
			t.Fatalf("%s materials %d want %d", status, n, want)
		}
	}
	if qInt(t, db, `SELECT count(*) FROM materials WHERE featured AND status = 'APPROVED'`) != 3 ||
		qInt(t, db, `SELECT count(*) FROM materials WHERE status = 'REJECTED' AND rejection_reason <> ''`) != 1 ||
		qInt(t, db, `SELECT count(*) FROM materials WHERE price = 0 AND subscription_eligible`) != 1 ||
		qInt(t, db, `SELECT count(*) FROM materials WHERE price <> 0 AND (price < 8000 OR price > 35000)`) != 0 ||
		qInt(t, db, `SELECT count(DISTINCT category_id) FROM materials`) != 4 {
		t.Fatal("material set does not match the plan")
	}
	if qInt(t, db, `SELECT count(*) FROM materials m WHERE status <> 'DRAFT' AND NOT EXISTS (SELECT 1 FROM material_files f WHERE f.material_id = m.id AND f.kind = 'MAIN')`) != 0 {
		t.Fatal("submitted material without MAIN file")
	}
	// Money, mirroring commerce.go / finance.go.
	var rate int
	if err := db.Pool.QueryRow(ctx, `SELECT (value #>> '{}')::int FROM platform_settings WHERE key = 'commission_rate_bps'`).Scan(&rate); err != nil {
		t.Fatal(err)
	}
	if qInt(t, db, `SELECT count(*) FROM commissions WHERE rate_bps <> $1 OR commission_amount <> gross_amount * $1 / 10000 OR commission_amount + net_amount <> gross_amount`, rate) != 0 {
		t.Fatal("commission formula")
	}
	if qInt(t, db, `SELECT count(*) FROM materials m WHERE sales_count <> (SELECT count(*) FROM entitlements e WHERE e.material_id = m.id AND e.revoked_at IS NULL)`) != 0 ||
		qInt(t, db, `SELECT COALESCE(sum(sales_count), 0) FROM materials`) != 9 {
		t.Fatal("sales_count")
	}
	if qInt(t, db, `SELECT count(*) FROM orders o WHERE o.status = 'REFUNDED' AND EXISTS (SELECT 1 FROM entitlements e WHERE e.order_id = o.id AND e.revoked_at IS NOT NULL)
		AND EXISTS (SELECT 1 FROM commissions c WHERE c.order_id = o.id AND c.status = 'VOID') AND EXISTS (SELECT 1 FROM refunds r WHERE r.order_id = o.id AND r.status = 'COMPLETED')`) != 1 ||
		qInt(t, db, `SELECT count(*) FROM orders WHERE status = 'REFUNDED'`) != 1 {
		t.Fatal("refunded material order")
	}
	if qInt(t, db, `SELECT count(*) FROM refunds r JOIN orders o ON o.id = r.order_id WHERE r.status = 'REQUESTED' AND o.status = 'PAID'`) != 2 {
		t.Fatal("open refund requests")
	}
	for status, want := range map[string]int{"PAID": 16, "EXPIRED": 1, "FAILED": 1, "CANCELLED": 1} {
		if n := qInt(t, db, `SELECT count(*) FROM orders WHERE status = $1`, status); n != want {
			t.Fatalf("%s orders %d want %d", status, n, want)
		}
	}
	if qInt(t, db, `SELECT count(*) FROM payouts p WHERE p.status = 'PROCESSED_SIMULATED' AND p.amount = (SELECT sum(net_amount) FROM commissions c WHERE c.payout_id = p.id AND c.status = 'PAID_OUT')`) != 1 ||
		qInt(t, db, `SELECT count(*) FROM commissions WHERE status = 'PAID_OUT' AND payout_id NOT IN (SELECT id FROM payouts WHERE status = 'PROCESSED_SIMULATED')`) != 0 ||
		qInt(t, db, `SELECT count(*) FROM payouts p WHERE p.status = 'PENDING' AND p.amount = (SELECT sum(net_amount) FROM commissions c WHERE c.payout_id = p.id AND c.status = 'EARNED')`) != 1 {
		t.Fatal("payouts")
	}
	if qInt(t, db, `SELECT count(*) FROM subscriptions WHERE status = 'ACTIVE' AND starts_at <= now() AND ends_at > now()`) != 1 ||
		qInt(t, db, `SELECT count(*) FROM subscriptions WHERE status = 'EXPIRED' AND ends_at < now()`) != 1 {
		t.Fatal("subscriptions")
	}
	// No Midtrans traces, no push/email attempts.
	if qInt(t, db, `SELECT count(*) FROM payment_events`) != 0 || qInt(t, db, `SELECT count(*) FROM notification_outbox`) != 0 ||
		qInt(t, db, `SELECT count(*) FROM payments WHERE provider <> 'DEMO_SEED'`) != 0 || qInt(t, db, `SELECT count(*) FROM orders WHERE order_code NOT LIKE 'DEMO-%'`) != 0 {
		t.Fatal("payment_events, outbox rows, non-demo provider or order code")
	}
	if qInt(t, db, `SELECT count(*) FROM notifications`) < 40 {
		t.Fatal("too few notifications")
	}
	// Bookings: statuses, overlap, availability (also in VerifyDemoData), reviews only when COMPLETED.
	for status, want := range map[string]int{"COMPLETED": 2, "CONFIRMED": 1, "WAITING_CONFIRMATION": 1, "CANCELLED": 1, "REJECTED": 1} {
		if n := qInt(t, db, `SELECT count(*) FROM consultation_bookings WHERE status = $1`, status); n != want {
			t.Fatalf("%s bookings %d want %d", status, n, want)
		}
	}
	if qInt(t, db, `SELECT count(*) FROM consultation_bookings a JOIN consultation_bookings b ON a.id < b.id AND a.teacher_id = b.teacher_id
		AND a.status IN ('PENDING_PAYMENT','WAITING_CONFIRMATION','CONFIRMED') AND b.status IN ('PENDING_PAYMENT','WAITING_CONFIRMATION','CONFIRMED')
		AND tstzrange(a.start_at, a.end_at) && tstzrange(b.start_at, b.end_at)`) != 0 {
		t.Fatal("overlapping active bookings")
	}
	if qInt(t, db, `SELECT count(*) FROM reviews r JOIN consultation_bookings b ON b.id = r.booking_id WHERE b.status = 'COMPLETED'`) != 2 || qInt(t, db, `SELECT count(*) FROM reviews`) != 2 {
		t.Fatal("reviews")
	}
	if qInt(t, db, `SELECT count(*) FROM consultation_bookings WHERE status IN ('CONFIRMED','WAITING_CONFIRMATION') AND start_at <= now()`) != 0 ||
		qInt(t, db, `SELECT count(*) FROM consultation_bookings WHERE status = 'COMPLETED' AND end_at >= now()`) != 0 ||
		qInt(t, db, `SELECT count(*) FROM consultation_bookings WHERE meeting_url IS NOT NULL AND meeting_url NOT LIKE 'https://example.invalid/demo-%'`) != 0 {
		t.Fatal("booking times or meeting URLs")
	}
	if qInt(t, db, `SELECT count(*) FROM commissions c JOIN consultation_bookings b ON b.order_id = c.order_id WHERE
		(b.status = 'COMPLETED' AND c.status NOT IN ('EARNED','PAID_OUT')) OR (b.status IN ('CONFIRMED','WAITING_CONFIRMATION') AND c.status <> 'PENDING') OR (b.status = 'REJECTED' AND c.status <> 'VOID')`) != 0 {
		t.Fatal("consultation commission statuses")
	}
	// Admin data.
	if qInt(t, db, `SELECT count(*) FROM user_reports WHERE status = 'OPEN'`) != 1 || qInt(t, db, `SELECT count(*) FROM user_reports WHERE status = 'RESOLVED'`) != 1 {
		t.Fatal("reports")
	}
	for _, a := range []string{"TEACHER_VERIFIED", "MATERIAL_ADMIN_APPROVED", "MATERIAL_ADMIN_REJECTED", "MATERIAL_ADMIN_UNPUBLISHED", "USER_SUSPENDED", "PAYOUT_PROCESSED_SIMULATED"} {
		if qInt(t, db, `SELECT count(*) FROM administrative_audit_logs WHERE action = $1 AND actor_id = $2`, a, admin) == 0 {
			t.Fatalf("no %s audit entry", a)
		}
	}

	// MongoDB documents, as internal/learning writes them.
	open := 0
	for _, s := range lw.sessions {
		if s.EndedAt == nil {
			open++
		}
		if len(s.Attempted) == 0 || len(s.Completed) > len(s.Attempted) {
			t.Fatalf("session %+v", s)
		}
		for _, cid := range s.Attempted {
			if qInt(t, db, `SELECT count(*) FROM learning_contents lc JOIN categories c ON c.id = lc.category_id WHERE lc.id = $1 AND c.code = ANY($2)`, cid, s.CategoryCodes) != 1 {
				t.Fatalf("attempted %s is not a learning content of %v", cid, s.CategoryCodes)
			}
		}
		if qInt(t, db, `SELECT count(*) FROM users WHERE id = $1 AND role = 'PARENT'`, s.ParentID) != 1 {
			t.Fatal("session parent is not a demo parent")
		}
	}
	if len(lw.sessions) != 12 || open != 1 {
		t.Fatalf("sessions %d open %d", len(lw.sessions), open)
	}
	sims := 0
	for _, e := range lw.events {
		if e.SimKind == "GESTURE" || e.CategoryCode == "GESTURE" {
			t.Fatal("GESTURE data written")
		}
		if e.Type == "SIMULATION_RESULT" {
			sims++
			if e.Mode != "SIMULATED" || e.SimKind != "OBJECT" {
				t.Fatalf("simulation event %+v", e)
			}
		}
		if _, ok := lw.sessions[e.SessionID]; !ok {
			t.Fatal("event without session")
		}
	}
	if sims == 0 {
		t.Fatal("no OBJECT simulation events")
	}

	// Files exist in the demo storage and say DEMO.
	st, err := platform.NewLocalStorage(storage)
	if err != nil {
		t.Fatal(err)
	}
	rows, err := db.Pool.Query(ctx, `SELECT storage_key, mime_type FROM material_files`)
	if err != nil {
		t.Fatal(err)
	}
	type fileRow struct{ key, mime string }
	files, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (fileRow, error) {
		var f fileRow
		return f, r.Scan(&f.key, &f.mime)
	})
	if err != nil || len(files) == 0 || len(files) != files1 {
		t.Fatalf("material_files %d, files on disk %d (%v)", len(files), files1, err)
	}
	for _, f := range files {
		rc, err := st.Open(ctx, f.key)
		if err != nil {
			t.Fatalf("file %s: %v", f.key, err)
		}
		b, _ := io.ReadAll(rc)
		rc.Close()
		switch f.mime {
		case "application/pdf":
			if !bytes.HasPrefix(b, []byte("%PDF-")) || !bytes.Contains(b, []byte("(DEMO)")) {
				t.Fatal("PDF placeholder does not say DEMO")
			}
		case "image/png":
			if !bytes.HasPrefix(b, []byte("\x89PNG")) {
				t.Fatal("cover is not a PNG")
			}
		default:
			t.Fatalf("mime %s", f.mime)
		}
	}

	// The API serves the demo data: logins with SEED_PASSWORD, the parent's pages, and the
	// single-purchase download of the unpublished material (entitlement does not depend on status).
	e := newEnvOn(t, db)
	e.srv.Storage = st
	login := func(local string, want int) string {
		r := e.must(e.do("POST", "/auth/login", "", map[string]any{"email": local + "@" + seed.DemoDataEmailDomain, "password": seedTestPassword}), want)
		if want != 200 {
			return ""
		}
		return r.data()["tokens"].(map[string]any)["access_token"].(string)
	}
	rina := login("parent.rina", 200)
	orders := e.must(e.do("GET", "/me/orders?page_size=50", rina, nil), 200)
	if n := len(orders.list()); n != 12 {
		t.Fatalf("rina orders %d", n)
	}
	if n := len(e.must(e.do("GET", "/me/library", rina, nil), 200).Body["data"].([]any)); n != 6 {
		t.Fatalf("rina library %d", n)
	}
	dl := e.do("GET", "/materials/"+seed.DemoID("material:m16").String()+"/download", rina, nil)
	if dl.Code != 200 || !bytes.HasPrefix(dl.Raw, []byte("%PDF-")) {
		t.Fatalf("download of the unpublished purchased material: %d", dl.Code)
	}
	budi := login("parent.budi", 200)
	if sub := e.must(e.do("GET", "/me/subscription", budi, nil), 200).Body["data"]; sub == nil {
		t.Fatal("subscriber has no active subscription")
	}
	if r := e.do("POST", "/auth/login", "", map[string]any{"email": "parent.dodi@" + seed.DemoDataEmailDomain, "password": seedTestPassword}); r.Code == 200 {
		t.Fatal("suspended parent could log in")
	}
	ani := login("guru.ani", 200)
	sum := e.must(e.do("GET", "/teacher/earnings/summary", ani, nil), 200).data()
	if sum["paid_out"].(float64) <= 0 || sum["available"].(float64) <= 0 || sum["pending"].(float64) <= 0 {
		t.Fatalf("teacher earnings %v", sum)
	}
}

// create-demo-db creates only temantumbuh_demo, UTF8; it is a no-op when it exists and refuses otherwise.
func TestDemoDataCreateDatabase(t *testing.T) {
	ctx := context.Background()
	dropDB(platform.DemoDatabase)
	t.Cleanup(func() { dropDB(platform.DemoDatabase) })
	url := testDatabaseURL(platform.DemoDatabase, "postgres", "postgres")
	env := map[string]string{"DATABASE_URL": url, "APP_ENV": "development"}
	args := func(db, p string) []string { return []string{"create-demo-db", "-expect-db", db, "-expect-port", p} }
	exists := func() string {
		var enc string
		err := testDB.Pool.QueryRow(ctx, `SELECT pg_encoding_to_char(encoding) FROM pg_database WHERE datname = $1`, platform.DemoDatabase).Scan(&enc)
		if err != nil {
			return ""
		}
		return enc
	}
	for _, c := range []struct {
		label string
		env   map[string]string
		args  []string
		want  int
	}{
		{"other expect-db", env, args("temantumbuh_utf8", port()), seedcmd.ExitRefused},
		{"wrong port", env, args(platform.DemoDatabase, "5432"), seedcmd.ExitRefused},
		{"APP_ENV test", map[string]string{"DATABASE_URL": url, "APP_ENV": "test"}, args(platform.DemoDatabase, port()), seedcmd.ExitRefused},
		{"URL names another database", map[string]string{"DATABASE_URL": testDatabaseURL("temantumbuh_utf8", "postgres", "postgres"), "APP_ENV": "development"}, args(platform.DemoDatabase, port()), seedcmd.ExitRefused},
		{"maintenance db is the demo db", env, append(args(platform.DemoDatabase, port()), "-maintenance-db", platform.DemoDatabase), seedcmd.ExitUsage},
	} {
		if r := runSeed(t, migrations.FS, c.env, c.args...); r.code != c.want {
			t.Fatalf("%s: %+v", c.label, r)
		}
		if exists() != "" {
			t.Fatalf("%s created the database", c.label)
		}
	}
	if r := runSeed(t, migrations.FS, env, args(platform.DemoDatabase, port())...); r.code != seedcmd.ExitOK || !strings.Contains(r.stdout, "created") {
		t.Fatalf("create: %+v", r)
	}
	if exists() != "UTF8" {
		t.Fatal("not UTF8")
	}
	if r := runSeed(t, migrations.FS, env, args(platform.DemoDatabase, port())...); r.code != seedcmd.ExitOK || !strings.Contains(r.stdout, "already exists") {
		t.Fatalf("second create: %+v", r)
	}
	dropDB(platform.DemoDatabase)
	mustExec(t, testDB, `CREATE DATABASE `+platform.DemoDatabase+` TEMPLATE template0 ENCODING 'LATIN1' LC_COLLATE 'C' LC_CTYPE 'C'`)
	if r := runSeed(t, migrations.FS, env, args(platform.DemoDatabase, port())...); r.code != seedcmd.ExitRefused || exists() != "LATIN1" {
		t.Fatalf("latin1: %+v (%s)", r, exists())
	}
}

// A failure late in the transaction rolls every row back and removes the files this run wrote;
// MongoDB is not written.
func TestDemoDataRollbackRemovesFiles(t *testing.T) {
	db, url, _ := newDemoDataDB(t)
	mustExec(t, db, `CREATE FUNCTION tt_fail() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN RAISE EXCEPTION 'injected failure'; END$$`)
	mustExec(t, db, `CREATE TRIGGER tt_fail BEFORE INSERT ON user_reports FOR EACH ROW EXECUTE FUNCTION tt_fail()`)
	before := tableCounts(t, db)
	root, storage := demoRepo(t)
	lw := newFakeLearning()
	r := runDemoData(t, root, demoDataEnv(url), lw, demoDataArgs(storage)...)
	if r.code != seedcmd.ExitError || !strings.Contains(r.stderr, "rolled back") {
		t.Fatalf("%+v", r)
	}
	if !sameCounts(before, tableCounts(t, db)) {
		t.Fatal("rows left after rollback")
	}
	if n := countFiles(t, storage); n != 0 {
		t.Fatalf("%d file(s) left after rollback", n)
	}
	if len(lw.sessions)+len(lw.events) != 0 {
		t.Fatal("Mongo written after a rollback")
	}
	if advisoryLocks(t, db) != 0 {
		t.Fatal("advisory lock left")
	}
}

// makeDirLink creates link -> target as a directory symlink or, on Windows when symlinks need
// privileges, as a junction. It reports false when the OS refuses both.
func makeDirLink(t *testing.T, target, link string) bool {
	t.Helper()
	if err := os.Symlink(target, link); err == nil {
		return true
	}
	if runtime.GOOS == "windows" {
		out, err := exec.Command("cmd", "/c", "mklink", "/J", link, target).CombinedOutput()
		if err == nil {
			return true
		}
		t.Logf("mklink /J: %v %s", err, out)
	}
	return false
}

// TT-025 M-01: the storage gate accepts only <repo>/.tools/devstorage-demo and refuses every other
// location, escape, nested folder, link or overlap without creating anything.
func TestDemoDataStorageGate(t *testing.T) {
	root, approved := demoRepo(t)
	local := filepath.Join(root, ".tools", "devstorage-local")
	if err := os.MkdirAll(local, 0o750); err != nil {
		t.Fatal(err)
	}
	sep := string(filepath.Separator)
	isRefusal := func(err error) bool {
		var ge *platform.GateError
		return errors.As(err, &ge) && !ge.Missing
	}

	t.Run("valid", func(t *testing.T) {
		valid := map[string]string{
			"absolute":           approved,
			"trailing separator": approved + sep,
			"redundant dot":      filepath.Join(root, ".tools") + sep + "." + sep + "devstorage-demo",
			"harmless dotdot":    approved + sep + ".." + sep + "devstorage-demo",
		}
		if wd, err := os.Getwd(); err == nil {
			if rel, err := filepath.Rel(wd, approved); err == nil && !filepath.IsAbs(rel) {
				valid["relative"] = rel
			} else {
				t.Log("relative case skipped: the temp folder has no relative path from the working directory")
			}
		}
		if runtime.GOOS == "windows" {
			valid["windows case-insensitive"] = filepath.Join(root, ".TOOLS", "DevStorage-Demo")
		}
		tools, err := filepath.EvalSymlinks(filepath.Join(root, ".tools"))
		if err != nil {
			t.Fatal(err)
		}
		want := filepath.Join(tools, "devstorage-demo")
		for label, dir := range valid {
			got, err := seedcmd.CheckDemoStorageDir(dir, "", root)
			if err != nil {
				t.Fatalf("%s (%s): %v", label, dir, err)
			}
			if !strings.EqualFold(got, want) {
				t.Fatalf("%s: resolved %s, want %s", label, got, want)
			}
		}
		if _, err := os.Stat(approved); !errors.Is(err, os.ErrNotExist) {
			t.Fatal("the gate created the demo folder")
		}
	})

	other := t.TempDir()
	invalid := map[string]string{
		"dotdot escape into devstorage-local": approved + sep + ".." + sep + "devstorage-local",
		"nested in devstorage-local":          filepath.Join(local, "devstorage-demo"),
		"nested in DEVSTORAGE-LOCAL":          filepath.Join(root, ".tools", "DEVSTORAGE-LOCAL", "x", "devstorage-demo"),
		"devstorage-demo in the repo root":    filepath.Join(root, "devstorage-demo"),
		"devstorage-demo elsewhere":           filepath.Join(other, "devstorage-demo"),
		"nested demo folder":                  filepath.Join(approved, "devstorage-demo"),
		"the .tools folder":                   filepath.Join(root, ".tools"),
		"main devstorage":                     filepath.Join(root, ".tools", "devstorage"),
		"devstorage-local itself":             local,
	}
	t.Run("invalid", func(t *testing.T) {
		for label, dir := range invalid {
			if got, err := seedcmd.CheckDemoStorageDir(dir, "", root); !isRefusal(err) {
				t.Fatalf("%s (%s): accepted as %q (%v)", label, dir, got, err)
			}
		}
		if _, err := seedcmd.CheckDemoStorageDir(approved, approved, root); !isRefusal(err) {
			t.Fatalf("STORAGE_DIR equal to the demo folder: %v", err)
		}
		if _, err := seedcmd.CheckDemoStorageDir(approved, filepath.Join(root, ".tools"), root); !isRefusal(err) {
			t.Fatalf("demo folder inside STORAGE_DIR: %v", err)
		}
		if _, err := seedcmd.CheckDemoStorageDir(filepath.Join(other, ".tools", "devstorage-demo"), "", other); !isRefusal(err) {
			t.Fatalf("a root without backend/go.mod: %v", err)
		}
		if _, err := seedcmd.CheckDemoStorageDir("", "", root); err == nil {
			t.Fatal("empty -storage-dir accepted")
		}
	})

	// The same refusals through the command: exit 3, no rows, Mongo never opened.
	t.Run("command", func(t *testing.T) {
		db, url, _ := newDemoDataDB(t)
		before := tableCounts(t, db)
		for label, dir := range invalid {
			lw := newFakeLearning()
			r := runDemoData(t, root, demoDataEnv(url), lw, demoDataArgs(dir)...)
			if r.code != seedcmd.ExitRefused || lw.opened != 0 {
				t.Fatalf("%s: %+v (mongo opened %d)", label, r, lw.opened)
			}
		}
		if !sameCounts(before, tableCounts(t, db)) {
			t.Fatal("a refused run wrote rows")
		}
	})

	// No refusal created anything: .tools holds only the (empty) devstorage-local.
	entries, err := os.ReadDir(filepath.Join(root, ".tools"))
	if err != nil || len(entries) != 1 || entries[0].Name() != "devstorage-local" {
		t.Fatalf(".tools holds %v (%v)", entries, err)
	}
	if e, _ := os.ReadDir(local); len(e) != 0 {
		t.Fatalf("devstorage-local holds %v", e)
	}
	if _, err := os.Stat(filepath.Join(other, "devstorage-demo")); !errors.Is(err, os.ErrNotExist) {
		t.Fatal("a refused folder was created")
	}

	t.Run("link named devstorage-demo into devstorage-local", func(t *testing.T) {
		root2, approved2 := demoRepo(t)
		local2 := filepath.Join(root2, ".tools", "devstorage-local")
		if err := os.MkdirAll(local2, 0o750); err != nil {
			t.Fatal(err)
		}
		if !makeDirLink(t, local2, approved2) {
			t.Skip("the OS refused to create a directory symlink or junction; link case not verified")
		}
		if got, err := seedcmd.CheckDemoStorageDir(approved2, "", root2); !isRefusal(err) {
			t.Fatalf("link accepted as %q (%v)", got, err)
		}
		db, url, _ := newDemoDataDB(t)
		before := tableCounts(t, db)
		lw := newFakeLearning()
		if r := runDemoData(t, root2, demoDataEnv(url), lw, demoDataArgs(approved2)...); r.code != seedcmd.ExitRefused || lw.opened != 0 {
			t.Fatalf("%+v", r)
		}
		if !sameCounts(before, tableCounts(t, db)) {
			t.Fatal("rows written")
		}
		if e, _ := os.ReadDir(local2); len(e) != 0 {
			t.Fatalf("devstorage-local holds %v after the refusal", e)
		}
	})

	t.Run("link as the private area", func(t *testing.T) {
		root3, approved3 := demoRepo(t)
		local3 := filepath.Join(root3, ".tools", "devstorage-local")
		if err := os.MkdirAll(local3, 0o750); err != nil {
			t.Fatal(err)
		}
		if err := os.MkdirAll(approved3, 0o750); err != nil {
			t.Fatal(err)
		}
		if !makeDirLink(t, local3, filepath.Join(approved3, "private")) {
			t.Skip("the OS refused to create a directory symlink or junction; link case not verified")
		}
		if got, err := seedcmd.CheckDemoStorageDir(approved3, "", root3); !isRefusal(err) {
			t.Fatalf("private link accepted as %q (%v)", got, err)
		}
		if e, _ := os.ReadDir(local3); len(e) != 0 {
			t.Fatalf("devstorage-local holds %v after the refusal", e)
		}
	})
}

// FindRepoRoot accepts only a folder holding backend/go.mod of this module and .tools.
func TestDemoDataFindRepoRoot(t *testing.T) {
	root, _ := demoRepo(t)
	deep := filepath.Join(root, "backend", "internal", "x")
	if err := os.MkdirAll(deep, 0o750); err != nil {
		t.Fatal(err)
	}
	for _, start := range []string{root, filepath.Join(root, "backend"), deep} {
		got, err := seedcmd.FindRepoRoot(start)
		if err != nil || !strings.EqualFold(filepath.Clean(got), filepath.Clean(root)) {
			t.Fatalf("from %s: %q %v", start, got, err)
		}
	}
	if got, err := seedcmd.FindRepoRoot(t.TempDir()); err == nil {
		t.Fatalf("found %q outside a repository", got)
	}
	wrong := t.TempDir()
	for _, d := range []string{"backend", ".tools"} {
		if err := os.MkdirAll(filepath.Join(wrong, d), 0o750); err != nil {
			t.Fatal(err)
		}
	}
	if err := os.WriteFile(filepath.Join(wrong, "backend", "go.mod"), []byte("module example.com/other\n"), 0o640); err != nil {
		t.Fatal(err)
	}
	if got, err := seedcmd.FindRepoRoot(wrong); err == nil {
		t.Fatalf("accepted another module at %q", got)
	}
}

// TT-025 M-02: a rerun on a later date (Options.Now + 9 days) inserts nothing in any table or
// collection and leaves every existing row (notifications included), document and file unchanged.
func TestDemoDataRerunOnLaterDate(t *testing.T) {
	ctx := context.Background()
	db, url, _ := newDemoDataDB(t)
	root, storage := demoRepo(t)
	lw := newFakeLearning()
	day := time.Now().UTC().Truncate(time.Second)

	r1 := runDemoDataAt(t, root, day, demoDataEnv(url), lw, demoDataArgs(storage)...)
	if r1.code != seedcmd.ExitOK {
		t.Fatalf("run 1: %+v", r1)
	}
	tables := tableCounts(t, db)
	sums := map[string]string{}
	for name := range tables {
		sums[name] = tableSum(t, db, pgx.Identifier{name}.Sanitize())
	}
	notifKeys := func() []string {
		rows, err := db.Pool.Query(ctx, `SELECT id::text || ' ' || user_id::text || ' ' || dedupe_key FROM notifications ORDER BY 1`)
		if err != nil {
			t.Fatal(err)
		}
		k, err := pgx.CollectRows(rows, pgx.RowTo[string])
		if err != nil {
			t.Fatal(err)
		}
		return k
	}
	keys1 := notifKeys()
	if len(keys1) == 0 {
		t.Fatal("no notifications")
	}
	// The BOOKING_CONFIRMED identity holds only the booking id (no slot time).
	keyed := qInt(t, db, `SELECT count(*) FROM notifications n JOIN consultation_bookings b ON n.dedupe_key = 'booking-confirmed:' || b.id::text
		WHERE n.type = 'BOOKING_CONFIRMED' AND b.status IN ('CONFIRMED','COMPLETED')`)
	if all := qInt(t, db, `SELECT count(*) FROM notifications WHERE type = 'BOOKING_CONFIRMED'`); keyed != 3 || all != 3 {
		t.Fatalf("BOOKING_CONFIRMED: %d keyed by booking id, %d in total, want 3", keyed, all)
	}
	notifSum := tableSum(t, db, "notifications")
	mongo := func() string {
		b, err := json.Marshal([]any{lw.sessions, lw.events})
		if err != nil {
			t.Fatal(err)
		}
		return string(b)
	}
	mongo1, files1 := mongo(), countFiles(t, storage)

	r2 := runDemoDataAt(t, root, day.AddDate(0, 0, 9), demoDataEnv(url), lw, demoDataArgs(storage)...)
	if r2.code != seedcmd.ExitOK {
		t.Fatalf("run 2 (+9 days): %+v", r2)
	}
	t.Log(r2.stdout)
	line := ""
	for _, l := range strings.Split(r2.stdout, "\n") {
		if strings.HasPrefix(l, "inserted ") {
			line = l
		}
	}
	if line == "" {
		t.Fatalf("no insert summary: %s", r2.stdout)
	}
	for _, m := range regexp.MustCompile(`([a-z_]+) (\d+)`).FindAllStringSubmatch(line, -1) {
		if m[2] != "0" {
			t.Fatalf("run 2 inserted %s %s: %s", m[1], m[2], line)
		}
	}
	if after := tableCounts(t, db); !sameCounts(tables, after) {
		t.Fatalf("counts changed:\nrun1 %v\nrun2 %v", tables, after)
	}
	for name, s := range sums {
		if tableSum(t, db, pgx.Identifier{name}.Sanitize()) != s {
			t.Fatalf("table %s changed on the later rerun", name)
		}
	}
	if tableSum(t, db, "notifications") != notifSum || strings.Join(keys1, "\n") != strings.Join(notifKeys(), "\n") {
		t.Fatal("notification rows, ids or dedupe keys changed on the later rerun")
	}
	if mongo() != mongo1 || countFiles(t, storage) != files1 {
		t.Fatal("Mongo documents or files changed on the later rerun")
	}
}
