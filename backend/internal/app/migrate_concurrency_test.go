package app

import (
	"context"
	"errors"
	"sync"
	"testing"
	"testing/fstest"
	"time"

	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/migrations"
)

// TT-018 §12, CP1-02 (C1): concurrent Migrate calls are serialised by the advisory lock.

var slowMigrations = fstest.MapFS{
	"0001_slow.up.sql": {Data: []byte(`CREATE TABLE c1_runs (step int NOT NULL); SELECT pg_sleep(0.3); INSERT INTO c1_runs VALUES (1);`)},
	"0002_slow.up.sql": {Data: []byte(`SELECT pg_sleep(0.1); INSERT INTO c1_runs VALUES (2);`)},
}

func TestMigrateConcurrent(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	const n = 5
	dbs := make([]*platform.DB, n)
	for i := range dbs {
		dbs[i] = openTestDatabase(t, url) // separate pool per caller, like separate processes
	}
	req := testMigrateRequest(t, dbs[0]) // every caller states the same gate inputs; each re-checks under the lock
	errs := make([]error, n)
	var wg sync.WaitGroup
	start := make(chan struct{})
	for i := 0; i < n; i++ {
		wg.Add(1)
		go func(i int) {
			defer wg.Done()
			<-start
			_, errs[i] = dbs[i].Migrate(ctx, slowMigrations, req)
		}(i)
	}
	close(start)
	wg.Wait()
	for i, err := range errs {
		if err != nil {
			t.Fatalf("caller %d: %v", i, err)
		}
	}
	check := dbs[0]
	var runs, ledger, locks int
	if err := check.Pool.QueryRow(ctx, `SELECT (SELECT count(*) FROM c1_runs), (SELECT count(*) FROM schema_migrations),
		(SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND database = (SELECT oid FROM pg_database WHERE datname = current_database()))`).Scan(&runs, &ledger, &locks); err != nil {
		t.Fatal(err)
	}
	if runs != 2 || ledger != 2 {
		t.Fatalf("each migration must run exactly once: runs=%d ledger=%d", runs, ledger)
	}
	if locks != 0 {
		t.Fatalf("advisory lock not released: %d", locks)
	}
}

// F1-13 (A3): migrations and the ledger always land in public, whatever the session search_path.
// The session's search_path names a schema that does not exist, so an unpinned unqualified CREATE
// would fail. (Creating that schema first would make the database FOREIGN, which the gate now
// refuses under the lock, F-07.)
func TestMigrateSearchPathPublic(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	setup := openTestDatabase(t, url)
	db := openTestDatabase(t, url+"&search_path=other")
	if _, err := db.Pool.Exec(ctx, `CREATE TABLE unpinned_probe (x int)`); err == nil {
		t.Fatal("setup: an unqualified CREATE succeeded with search_path=other; the test would not prove the pinning")
	}
	var sp string
	if err := db.Pool.QueryRow(ctx, `SHOW search_path`).Scan(&sp); err != nil || sp != "other" {
		t.Fatalf("search_path setup: %q %v", sp, err)
	}
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	var inPublic, inOther, ledgerPublic bool
	if err := setup.Pool.QueryRow(ctx, `SELECT to_regclass('public.users') IS NOT NULL, to_regclass('other.users') IS NOT NULL,
		to_regclass('public.schema_migrations') IS NOT NULL`).Scan(&inPublic, &inOther, &ledgerPublic); err != nil {
		t.Fatal(err)
	}
	if !inPublic || inOther || !ledgerPublic {
		t.Fatalf("public=%v other=%v ledger=%v", inPublic, inOther, ledgerPublic)
	}
	if st := mustStatus(t, setup, migrations.FS); st.State != platform.StateManaged {
		t.Fatalf("status: %+v", st)
	}
}

// F1-14 (A5): Migrate itself refuses unknown or gapped ledgers and applies nothing.
func TestMigrateRefusesMismatch(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	mustExec(t, db, `INSERT INTO schema_migrations(version) VALUES ('0003_test')`)
	gapFS := migrationsWith(t, map[string]string{"0002_test.up.sql": `CREATE TABLE t_gap (x int)`, "0003_test.up.sql": `SELECT 1`})
	if _, err := db.Migrate(ctx, gapFS, testMigrateRequest(t, db)); !errors.Is(err, platform.ErrSchemaMismatch) {
		t.Fatalf("gap: %v", err)
	}
	var created bool
	if err := db.Pool.QueryRow(ctx, `SELECT to_regclass('public.t_gap') IS NOT NULL`).Scan(&created); err != nil || created {
		t.Fatalf("gap migration applied a file: %v %v", created, err)
	}
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); !errors.Is(err, platform.ErrSchemaMismatch) {
		t.Fatalf("unknown version: %v", err)
	}
}

// A caller that cannot get the lock in time gives up without touching the schema.
func TestMigrateLockTimeout(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	holder := openTestDatabase(t, url)
	conn, err := holder.Pool.Acquire(ctx)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Release()
	if _, err := conn.Exec(ctx, `SELECT pg_advisory_lock($1)`, int64(0x5454_4D49_4752)); err != nil {
		t.Fatal(err)
	}
	defer func() { _, _ = conn.Exec(ctx, `SELECT pg_advisory_unlock($1)`, int64(0x5454_4D49_4752)) }()

	old := platform.MigrationLockWait
	platform.MigrationLockWait = 500 * time.Millisecond
	t.Cleanup(func() { platform.MigrationLockWait = old })

	db := openTestDatabase(t, url)
	if _, err := db.Migrate(ctx, slowMigrations, testMigrateRequest(t, db)); !errors.Is(err, platform.ErrMigrationLocked) {
		t.Fatalf("want ErrMigrationLocked, got %v", err)
	}
	if hasLedger(t, db) {
		t.Fatal("a caller without the lock created schema_migrations")
	}
}
