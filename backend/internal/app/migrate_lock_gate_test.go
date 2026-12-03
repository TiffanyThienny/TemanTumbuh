package app

import (
	"context"
	"errors"
	"reflect"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/migrations"
)

// F-07/F-08 (ADR 0015): Migrate evaluates the full gate itself, after it holds the migration lock, and
// creates nothing (no ledger, no object) when the gate refuses or the database changed since the
// caller's preflight. Only temporary databases on the embedded test server are used.

const migrationLockKey int64 = 0x5454_4D49_4752

func asGateError(t *testing.T, err error) *platform.GateError {
	t.Helper()
	var ge *platform.GateError
	if !errors.As(err, &ge) {
		t.Fatalf("want a gate refusal, got %v", err)
	}
	return ge
}

// assertUnchanged checks that a refused Migrate left the catalog (and the ledger's absence) as it was.
func assertUnchanged(t *testing.T, db *platform.DB, label, before string, ledgerBefore bool) {
	t.Helper()
	if catalogSnapshot(t, db) != before {
		t.Fatalf("%s: the refused migration changed the catalog", label)
	}
	if hasLedger(t, db) != ledgerBefore {
		t.Fatalf("%s: the refused migration changed schema_migrations presence", label)
	}
}

// waitForLockPollers waits (30 s at most) until n other sessions of this database have polled the
// migration lock, i.e. Migrate calls have reached step 2 and are waiting for it (QA BUG-TT-019-02).
// pg_stat_activity.query keeps the last statement of an idle session, so a poller sleeping between
// two pg_try_advisory_lock calls is still visible.
func waitForLockPollers(t *testing.T, db *platform.DB, n int) {
	t.Helper()
	deadline := time.Now().Add(30 * time.Second)
	for time.Now().Before(deadline) {
		var got int
		_ = db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()
			AND pid <> pg_backend_pid() AND query LIKE 'SELECT pg_try_advisory_lock%'`).Scan(&got)
		if got >= n {
			return
		}
		time.Sleep(20 * time.Millisecond)
	}
	t.Fatalf("timed out waiting for %d Migrate calls to poll the migration lock", n)
}

// Direct callers cannot bypass the gate: inputs, target, APP_ENV and state are checked by Migrate itself.
func TestMigrateGateDirectCaller(t *testing.T) {
	ctx := context.Background()
	name, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	good := testMigrateRequest(t, db)
	before := catalogSnapshot(t, db)
	cases := []struct {
		label   string
		req     platform.MigrateRequest
		missing bool
	}{
		{"no inputs", platform.MigrateRequest{}, true},
		{"no APP_ENV", platform.MigrateRequest{Input: platform.GateInput{ExpectDB: name, ExpectPort: good.Input.ExpectPort}}, true},
		{"production", platform.MigrateRequest{Input: platform.GateInput{ExpectDB: name, ExpectPort: good.Input.ExpectPort, AppEnv: "production"}}, false},
		{"wrong database", platform.MigrateRequest{Input: platform.GateInput{ExpectDB: "temantumbuh_utf8", ExpectPort: good.Input.ExpectPort, AppEnv: "test"}}, false},
		{"wrong port", platform.MigrateRequest{Input: platform.GateInput{ExpectDB: name, ExpectPort: "5432", AppEnv: "test"}}, false},
	}
	for _, c := range cases {
		_, err := db.Migrate(ctx, migrations.FS, c.req)
		if ge := asGateError(t, err); ge.Missing != c.missing {
			t.Fatalf("%s: missing=%v, want %v (%v)", c.label, ge.Missing, c.missing, err)
		}
		assertUnchanged(t, db, c.label, before, false)
	}

	// Empty database: applied; then MANAGED + UTF8: nothing to do, nothing changes.
	applied, err := db.Migrate(ctx, migrations.FS, good)
	if err != nil || !reflect.DeepEqual(applied, embeddedVersions(t)) {
		t.Fatalf("NEW: %v %v", applied, err)
	}
	managed := catalogSnapshot(t, db)
	if applied, err := db.Migrate(ctx, migrations.FS, good); err != nil || len(applied) != 0 {
		t.Fatalf("MANAGED: %v %v", applied, err)
	}
	if catalogSnapshot(t, db) != managed {
		t.Fatal("an up-to-date Migrate changed the catalog")
	}
}

// Unknown schema, invalid ledger, unknown version and gap: refused under the lock, nothing created.
func TestMigrateGateRefusesUnsafeStates(t *testing.T) {
	ctx := context.Background()

	_, url := newTestDatabase(t, "UTF8")
	foreign := openTestDatabase(t, url)
	mustExec(t, foreign, `CREATE TABLE someone_elses (id int)`)
	before := catalogSnapshot(t, foreign)
	if _, err := foreign.Migrate(ctx, migrations.FS, testMigrateRequest(t, foreign)); !errors.Is(err, platform.ErrSchemaMismatch) {
		t.Fatalf("unknown schema: %v", err)
	}
	assertUnchanged(t, foreign, "unknown schema", before, false)

	_, url = newTestDatabase(t, "UTF8")
	badLedger := openTestDatabase(t, url)
	mustExec(t, badLedger, `CREATE TABLE public.schema_migrations (version int PRIMARY KEY)`)
	mustExec(t, badLedger, `INSERT INTO public.schema_migrations VALUES (1)`)
	before = catalogSnapshot(t, badLedger)
	if _, err := badLedger.Migrate(ctx, migrations.FS, testMigrateRequest(t, badLedger)); err == nil {
		t.Fatal("invalid ledger accepted")
	} else {
		t.Logf("invalid ledger refused: %v", err)
	}
	assertUnchanged(t, badLedger, "invalid ledger", before, true)

	_, url = newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	mustExec(t, db, `INSERT INTO schema_migrations(version) VALUES ('0099_unknown')`)
	before = catalogSnapshot(t, db)
	pending := migrationsWith(t, map[string]string{"9001_t.up.sql": `CREATE TABLE t_should_not_exist (x int)`})
	if _, err := db.Migrate(ctx, pending, testMigrateRequest(t, db)); !errors.Is(err, platform.ErrSchemaMismatch) {
		t.Fatalf("unknown version: %v", err)
	}
	assertUnchanged(t, db, "unknown version", before, true)
	mustExec(t, db, `DELETE FROM schema_migrations WHERE version = '0099_unknown'`)
	mustExec(t, db, `INSERT INTO schema_migrations(version) VALUES ('9002_t')`)
	gap := migrationsWith(t, map[string]string{"9001_t.up.sql": `CREATE TABLE t_should_not_exist (x int)`, "9002_t.up.sql": `SELECT 1`})
	before = catalogSnapshot(t, db)
	if _, err := db.Migrate(ctx, gap, testMigrateRequest(t, db)); !errors.Is(err, platform.ErrSchemaMismatch) {
		t.Fatalf("gap: %v", err)
	}
	assertUnchanged(t, db, "gap", before, true)
}

// F-08: the existing-data decision is taken again under the lock. A preflight that saw an empty
// database does not authorise a migration after data appeared, with or without confirmation.
func TestMigrateGateDataChangedAfterPreflight(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	mustExec(t, db, `DELETE FROM platform_settings`) // MANAGED and EMPTY
	pending := migrationsWith(t, map[string]string{"9001_t.up.sql": `CREATE TABLE t_should_not_exist (x int)`})
	preflight := mustStatus(t, db, pending)
	if preflight.State != platform.StateManagedPending || preflight.Data != platform.DataEmpty {
		t.Fatalf("preflight: %+v", preflight)
	}

	mustExec(t, db, `INSERT INTO users (name, email, password_hash, role) VALUES ('Data', 'data.after.preflight@test.local', 'x', 'PARENT')`)
	before := catalogSnapshot(t, db)

	// Without confirmation: the gate under the lock sees HAS_DATA and refuses.
	req := testMigrateRequest(t, db)
	req.Confirm, req.Preflight = "", preflight
	if _, err := db.Migrate(ctx, pending, req); err == nil || errors.Is(err, platform.ErrStateChanged) {
		t.Fatalf("unconfirmed data after preflight: %v", err)
	} else if ge := asGateError(t, err); !strings.Contains(ge.Reason, "already holds application data") {
		t.Fatalf("unconfirmed data after preflight: %v", err)
	}
	assertUnchanged(t, db, "unconfirmed", before, true)

	// With confirmation: the gate passes, but the preflight no longer matches: refused.
	req.Confirm = testMigrateRequest(t, db).Confirm
	if _, err := db.Migrate(ctx, pending, req); !errors.Is(err, platform.ErrStateChanged) {
		t.Fatalf("confirmed, stale preflight: %v", err)
	}
	assertUnchanged(t, db, "stale preflight", before, true)

	// A fresh preflight with confirmation applies the pending migration.
	req.Preflight = mustStatus(t, db, pending)
	if applied, err := db.Migrate(ctx, pending, req); err != nil || len(applied) != 1 || applied[0] != "9001_t" {
		t.Fatalf("fresh preflight: %v %v", applied, err)
	}
}

// F-07/F-08: the database changes while the caller waits for the migration lock (held by another
// session). The change is made before the lock is released, so the order is deterministic.
func TestMigrateGateChangeWhileWaitingForLock(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	preflight := mustStatus(t, db, migrations.FS) // NEW, EMPTY
	if preflight.State != platform.StateNew {
		t.Fatalf("preflight: %+v", preflight)
	}
	holder := openTestDatabase(t, url)
	conn, err := holder.Pool.Acquire(ctx)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Release()
	if _, err := conn.Exec(ctx, `SELECT pg_advisory_lock($1)`, migrationLockKey); err != nil {
		t.Fatal(err)
	}
	unlocked := false
	unlock := func() {
		if !unlocked {
			unlocked = true
			_, _ = conn.Exec(ctx, `SELECT pg_advisory_unlock($1)`, migrationLockKey)
		}
	}
	defer unlock()

	req := testMigrateRequest(t, db)
	req.Preflight = preflight
	done := make(chan error, 1)
	go func() { _, err := db.Migrate(ctx, migrations.FS, req); done <- err }()
	// Wait until Migrate is really polling for the lock, so anything it read before the lock (an
	// implementation that checked the state too early) predates the change below.
	waitForLockPollers(t, holder, 1)
	// While Migrate cannot get the lock, someone creates an object in the database.
	mustExec(t, holder, `CREATE TABLE appeared_meanwhile (id int)`)
	before := catalogSnapshot(t, holder)
	unlock()
	err = <-done
	if !errors.Is(err, platform.ErrSchemaMismatch) && !errors.Is(err, platform.ErrStateChanged) {
		t.Fatalf("a change while waiting for the lock was not refused: %v", err)
	}
	t.Logf("refused: %v", err)
	assertUnchanged(t, holder, "change while waiting", before, false)
}

// Two migrations with the same NEW preflight, started while a third session holds the lock: exactly
// one applies; the other finds the database up to date under the lock and applies nothing.
func TestMigrateGateConcurrentWithPreflight(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	a, b := openTestDatabase(t, url), openTestDatabase(t, url)
	preflight := mustStatus(t, a, migrations.FS)
	holder := openTestDatabase(t, url)
	conn, err := holder.Pool.Acquire(ctx)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Release()
	if _, err := conn.Exec(ctx, `SELECT pg_advisory_lock($1)`, migrationLockKey); err != nil {
		t.Fatal(err)
	}
	req := testMigrateRequest(t, a)
	req.Preflight = preflight
	var wg sync.WaitGroup
	results := make([][]string, 2)
	errs := make([]error, 2)
	for i, db := range []*platform.DB{a, b} {
		wg.Add(1)
		go func(i int, db *platform.DB) {
			defer wg.Done()
			results[i], errs[i] = db.Migrate(ctx, migrations.FS, req)
		}(i, db)
	}
	waitForLockPollers(t, holder, 2) // both callers are waiting for the lock before it is released
	if _, err := conn.Exec(ctx, `SELECT pg_advisory_unlock($1)`, migrationLockKey); err != nil {
		t.Fatal(err)
	}
	wg.Wait()
	appliedBy := 0
	for i := range errs {
		if errs[i] != nil {
			t.Fatalf("caller %d: %v", i, errs[i])
		}
		if len(results[i]) > 0 {
			appliedBy++
		}
	}
	if appliedBy != 1 {
		t.Fatalf("exactly one caller must apply the migrations, got %d (%v)", appliedBy, results)
	}
	if st := mustStatus(t, a, migrations.FS); st.State != platform.StateManaged {
		t.Fatalf("after: %+v", st)
	}
}
