package app

import (
	"context"
	"errors"
	"fmt"
	"io/fs"
	"reflect"
	"strings"
	"testing"
	"testing/fstest"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5/pgconn"

	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/migrations"
)

// F1-15 (A4, K4): any user-created object makes a database not NEW; extension members do not.
func TestMigrationStatusObjectInventory(t *testing.T) {
	ctx := context.Background()
	foreign := []struct {
		label string
		sql   []string
		want  string // substring of an Objects entry
	}{
		{"empty schema", []string{`CREATE SCHEMA empty_one`}, "schema empty_one"},
		{"view", []string{`CREATE VIEW v1 AS SELECT 1 AS x`}, "view public.v1"},
		{"sequence", []string{`CREATE SEQUENCE s1`}, "sequence public.s1"},
		{"function", []string{`CREATE FUNCTION f1() RETURNS int LANGUAGE sql AS 'SELECT 1'`}, "routine public.f1"},
		{"procedure", []string{`CREATE PROCEDURE p1() LANGUAGE sql AS 'SELECT 1'`}, "routine public.p1"},
		{"enum", []string{`CREATE TYPE mood AS ENUM ('a')`}, "type public.mood"},
		{"domain", []string{`CREATE DOMAIN posint AS int CHECK (VALUE > 0)`}, "type public.posint"},
		{"composite type", []string{`CREATE TYPE pair AS (a int, b int)`}, "composite type public.pair"},
		{"event trigger", []string{`CREATE FUNCTION evt() RETURNS event_trigger LANGUAGE plpgsql AS $$BEGIN END$$`,
			`CREATE EVENT TRIGGER et1 ON ddl_command_start EXECUTE FUNCTION evt()`}, "event trigger et1"},
	}
	for _, c := range foreign {
		_, url := newTestDatabase(t, "UTF8")
		db := openTestDatabase(t, url)
		for _, s := range c.sql {
			mustExec(t, db, s)
		}
		st := mustStatus(t, db, migrations.FS)
		if st.State != platform.StateForeign || !strings.Contains(strings.Join(st.Objects, "|"), c.want) {
			t.Fatalf("%s: %+v", c.label, st)
		}
	}

	// Only an allowed extension: still NEW (its members are excluded).
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	mustExec(t, db, `CREATE EXTENSION btree_gist`)
	if st := mustStatus(t, db, migrations.FS); st.State != platform.StateNew || len(st.Objects) != 0 {
		t.Fatalf("btree_gist only: %+v", st)
	}

	// A foreign extension (strict, K4), if the embedded binaries ship one.
	_, url = newTestDatabase(t, "UTF8")
	db = openTestDatabase(t, url)
	if _, err := db.Pool.Exec(ctx, `CREATE EXTENSION pg_trgm`); err != nil {
		t.Logf("NOT VERIFIED: pg_trgm unavailable in the embedded binaries (%v)", err)
	} else if st := mustStatus(t, db, migrations.FS); st.State != platform.StateForeign || !strings.Contains(strings.Join(st.Objects, "|"), "extension pg_trgm") {
		t.Fatalf("pg_trgm: %+v", st)
	}

	// Materialized views: populated => HAS_DATA, unpopulated => UNKNOWN.
	_, url = newTestDatabase(t, "UTF8")
	db = openTestDatabase(t, url)
	mustExec(t, db, `CREATE MATERIALIZED VIEW mv1 AS SELECT 1 AS x`)
	if st := mustStatus(t, db, migrations.FS); st.Data != platform.DataHasData || !reflect.DeepEqual(st.DataTables, []string{"public.mv1"}) || st.State != platform.StateForeign {
		t.Fatalf("populated matview: %+v", st)
	}
	mustExec(t, db, `CREATE MATERIALIZED VIEW mv2 AS SELECT 1 AS x WITH NO DATA`)
	if st := mustStatus(t, db, migrations.FS); st.Data != platform.DataUnknown {
		t.Fatalf("unpopulated matview: %+v", st)
	}

	// Foreign table: never queried, UNKNOWN.
	_, url = newTestDatabase(t, "UTF8")
	db = openTestDatabase(t, url)
	if _, err := db.Pool.Exec(ctx, `CREATE EXTENSION postgres_fdw`); err != nil {
		t.Logf("NOT VERIFIED: postgres_fdw unavailable in the embedded binaries (%v)", err)
		return
	}
	mustExec(t, db, `CREATE SERVER tt_remote FOREIGN DATA WRAPPER postgres_fdw OPTIONS (host '127.0.0.1', port '1', dbname 'none')`)
	mustExec(t, db, `CREATE FOREIGN TABLE ft1 (x int) SERVER tt_remote`)
	if st := mustStatus(t, db, migrations.FS); st.Data != platform.DataUnknown || !strings.Contains(st.DataError, "foreign table public.ft1") {
		t.Fatalf("foreign table: %+v", st)
	}
}

// F1-18 (D2): the status transaction is really read-only, and the status check changes no row.
func TestMigrationStatusReadOnlyProof(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	tx, err := platform.BeginReadOnly(ctx, db.Pool)
	if err != nil {
		t.Fatal(err)
	}
	_, err = tx.Exec(ctx, `INSERT INTO categories (type, name, slug) VALUES ('MARKETPLACE', 'X', 'x')`)
	_ = tx.Rollback(ctx)
	var pe *pgconn.PgError
	if !errors.As(err, &pe) || pe.Code != "25006" {
		t.Fatalf("write inside the read-only transaction: %v", err)
	}

	mustExec(t, db, `INSERT INTO users (name, email, password_hash, role) VALUES ('Uji', 'ro@test.local', 'x', 'PARENT')`)
	st := mustStatus(t, db, migrations.FS)
	before := map[string]string{}
	for _, tbl := range append(st.AppTables, "public.schema_migrations") {
		before[tbl] = tableSum(t, db, tbl)
	}
	for i := 0; i < 3; i++ {
		_ = mustStatus(t, db, migrations.FS)
		if _, err := db.CheckStartup(ctx, migrations.FS); err != nil {
			t.Fatal(err)
		}
	}
	for tbl, sum := range before {
		if tableSum(t, db, tbl) != sum {
			t.Fatalf("status check changed rows of %s", tbl)
		}
	}
}

// TT-018 §12, CP1-01: read-only migration status. Every database here lives in the embedded PostgreSQL.

func realMigration(t *testing.T, name string) []byte {
	t.Helper()
	b, err := fs.ReadFile(migrations.FS, name)
	if err != nil {
		t.Fatal(err)
	}
	return b
}

// embeddedVersions lists the real embedded migration versions (0001_init, 0002_child_profiles, ...).
func embeddedVersions(t *testing.T) []string {
	t.Helper()
	v, err := platform.EmbeddedVersions(migrations.FS)
	if err != nil || len(v) == 0 {
		t.Fatalf("embedded versions: %v %v", v, err)
	}
	return v
}

// migrationsWith returns every real embedded up migration plus extra test-only migrations.
// Test-only versions use 9001+ so they always sort after the real ones.
func migrationsWith(t *testing.T, extra map[string]string) fstest.MapFS {
	t.Helper()
	m := fstest.MapFS{}
	for _, v := range embeddedVersions(t) {
		m[v+".up.sql"] = &fstest.MapFile{Data: realMigration(t, v+".up.sql")}
	}
	for k, v := range extra {
		m[k] = &fstest.MapFile{Data: []byte(v)}
	}
	return m
}

func mustStatus(t *testing.T, db *platform.DB, files fs.FS) *platform.MigrationStatus {
	t.Helper()
	st, err := db.MigrationStatus(context.Background(), files)
	if err != nil {
		t.Fatalf("MigrationStatus: %v", err)
	}
	return st
}

// catalogSnapshot lists every relation, schema and their owner in the database; equal snapshots mean
// no object was created, dropped or renamed.
func catalogSnapshot(t *testing.T, db *platform.DB) string {
	t.Helper()
	var s string
	if err := db.Pool.QueryRow(context.Background(), `SELECT
		(SELECT COALESCE(string_agg(c.oid::text||':'||n.nspname||'.'||c.relname||':'||c.relkind::text, ',' ORDER BY c.oid), '')
		   FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace) || '|' ||
		(SELECT string_agg(nspname, ',' ORDER BY oid) FROM pg_namespace)`).Scan(&s); err != nil {
		t.Fatal(err)
	}
	return s
}

func hasLedger(t *testing.T, db *platform.DB) bool {
	t.Helper()
	var ok bool
	if err := db.Pool.QueryRow(context.Background(), `SELECT to_regclass('public.schema_migrations') IS NOT NULL`).Scan(&ok); err != nil {
		t.Fatal(err)
	}
	return ok
}

func mustExec(t *testing.T, db *platform.DB, sql string, args ...any) {
	t.Helper()
	if _, err := db.Pool.Exec(context.Background(), sql, args...); err != nil {
		t.Fatalf("%s: %v", sql, err)
	}
}

// G13 + G17: a brand-new database is NEW, the check creates nothing, and the real migrations then give MANAGED.
func TestMigrationStatusNewThenManaged(t *testing.T) {
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)

	before := catalogSnapshot(t, db)
	st := mustStatus(t, db, migrations.FS)
	if st.State != platform.StateNew || st.HasLedger || st.Data != platform.DataEmpty || !st.UTF8() {
		t.Fatalf("new database: %+v", st)
	}
	if !reflect.DeepEqual(st.Pending, embeddedVersions(t)) || st.Server.Port != fmt.Sprint(testPGPort) {
		t.Fatalf("pending/port: %+v", st)
	}
	if after := catalogSnapshot(t, db); after != before {
		t.Fatal("status check changed the catalog of a NEW database")
	}
	if hasLedger(t, db) {
		t.Fatal("status check created schema_migrations")
	}

	if _, err := db.Migrate(context.Background(), migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	before = catalogSnapshot(t, db)
	st = mustStatus(t, db, migrations.FS)
	if st.State != platform.StateManaged || !reflect.DeepEqual(st.Applied, embeddedVersions(t)) || len(st.Pending) != 0 {
		t.Fatalf("after migrate: %+v", st)
	}
	if after := catalogSnapshot(t, db); after != before {
		t.Fatal("status check changed the catalog of a MANAGED database")
	}
	if err := platform.CheckServeSchema(st); err != nil {
		t.Fatalf("MANAGED must be served: %v", err)
	}
}

// G14 + FOREIGN: an empty ledger without tables is NEW; tables without a usable ledger are FOREIGN.
func TestMigrationStatusEmptyLedgerAndForeign(t *testing.T) {
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	mustExec(t, db, `CREATE TABLE schema_migrations (version text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())`)
	if st := mustStatus(t, db, migrations.FS); st.State != platform.StateNew || !st.HasLedger {
		t.Fatalf("empty ledger, no tables: %+v", st)
	}
	mustExec(t, db, `CREATE TABLE stray (x int)`)
	if st := mustStatus(t, db, migrations.FS); st.State != platform.StateForeign {
		t.Fatalf("empty ledger + table: %+v", st)
	}

	_, url2 := newTestDatabase(t, "UTF8")
	db2 := openTestDatabase(t, url2)
	mustExec(t, db2, `CREATE TABLE users (id int)`)
	st := mustStatus(t, db2, migrations.FS)
	if st.State != platform.StateForeign || st.HasLedger {
		t.Fatalf("tables without ledger: %+v", st)
	}
	if platform.CheckServeSchema(st) == nil {
		t.Fatal("FOREIGN must not be served")
	}
}

// G15: pending, unknown and gap.
func TestMigrationStatusPendingUnknownGap(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	withPending := migrationsWith(t, map[string]string{"9001_test.up.sql": `CREATE TABLE t_pending (x int)`})
	st := mustStatus(t, db, withPending)
	if st.State != platform.StateManagedPending || !reflect.DeepEqual(st.Pending, []string{"9001_test"}) {
		t.Fatalf("pending: %+v", st)
	}
	if platform.CheckServeSchema(st) == nil {
		t.Fatal("MANAGED_PENDING must not be served")
	}

	// Gap: every real migration and 9002 applied, 9001 not.
	mustExec(t, db, `INSERT INTO schema_migrations(version) VALUES ('9002_test')`)
	gapFS := migrationsWith(t, map[string]string{"9001_test.up.sql": `SELECT 1`, "9002_test.up.sql": `SELECT 1`})
	if st := mustStatus(t, db, gapFS); st.State != platform.StateMismatch || !st.Gap {
		t.Fatalf("gap: %+v", st)
	}
	// Unknown: the real embedded set does not know 9002_test.
	st = mustStatus(t, db, migrations.FS)
	if st.State != platform.StateMismatch || !reflect.DeepEqual(st.Unknown, []string{"9002_test"}) {
		t.Fatalf("unknown: %+v", st)
	}
	if platform.CheckServeSchema(st) == nil {
		t.Fatal("MISMATCH must not be served")
	}
}

// G16: a non-UTF8 database is reported as such.
func TestMigrationStatusNonUTF8(t *testing.T) {
	_, url := newTestDatabase(t, "LATIN1")
	db := openTestDatabase(t, url)
	st := mustStatus(t, db, migrations.FS)
	if st.UTF8() || st.Server.Encoding != "LATIN1" || st.State != platform.StateNew {
		t.Fatalf("latin1: %+v", st)
	}
}

// G10: the existing-data check covers every non-system table, not only users.
func TestMigrationStatusExistingData(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	st := mustStatus(t, db, migrations.FS)
	if st.Data != platform.DataHasData || !reflect.DeepEqual(st.DataTables, []string{"public.platform_settings"}) {
		t.Fatalf("after 0001 (platform_settings rows): %+v", st)
	}
	mustExec(t, db, `DELETE FROM platform_settings`)
	if st := mustStatus(t, db, migrations.FS); st.Data != platform.DataEmpty {
		t.Fatalf("all tables empty: %+v", st)
	}
	mustExec(t, db, `INSERT INTO categories (type, name, slug) VALUES ('MARKETPLACE', 'X', 'x')`)
	if st := mustStatus(t, db, migrations.FS); st.Data != platform.DataHasData || !reflect.DeepEqual(st.DataTables, []string{"public.categories"}) {
		t.Fatalf("only categories: %+v", st)
	}
	mustExec(t, db, `DELETE FROM categories`)
	mustExec(t, db, `INSERT INTO users (name, email, password_hash, role) VALUES ('Uji', 'uji@test.local', 'x', 'PARENT')`)
	if st := mustStatus(t, db, migrations.FS); !reflect.DeepEqual(st.DataTables, []string{"public.users"}) {
		t.Fatalf("only users: %+v", st)
	}
	mustExec(t, db, `DELETE FROM users`)
	mustExec(t, db, `CREATE SCHEMA extra`)
	mustExec(t, db, `CREATE TABLE extra.notes (x int)`)
	mustExec(t, db, `INSERT INTO extra.notes VALUES (1)`)
	if st := mustStatus(t, db, migrations.FS); !reflect.DeepEqual(st.DataTables, []string{"extra.notes"}) {
		t.Fatalf("non-public schema: %+v", st)
	}
}

// An incomplete data check is UNKNOWN (a refusal for the gate), never EMPTY.
func TestMigrationStatusUnknownData(t *testing.T) {
	ctx := context.Background()
	name, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	role := "tt_limited_" + uuid.NewString()[:8]
	mustExec(t, testDB, `CREATE ROLE `+role+` LOGIN PASSWORD 'limited123'`)
	t.Cleanup(func() {
		_, _ = testDB.Pool.Exec(context.Background(), `DROP DATABASE IF EXISTS `+name+` WITH (FORCE)`)
		_, _ = testDB.Pool.Exec(context.Background(), `DROP ROLE IF EXISTS `+role)
	})
	mustExec(t, db, `GRANT SELECT ON schema_migrations TO `+role)
	limited := openTestDatabase(t, testDatabaseURL(name, role, "limited123"))
	st := mustStatus(t, limited, migrations.FS)
	if st.Data != platform.DataUnknown || st.DataError == "" || st.State != platform.StateManaged {
		t.Fatalf("limited role: %+v", st)
	}
	if _, err := platform.CheckMigrationGate(st, platform.GateInput{ExpectDB: name, ExpectPort: fmt.Sprint(testPGPort), AppEnv: "test"}, name); err != nil {
		t.Fatalf("MANAGED is up to date even with UNKNOWN data: %v", err)
	}
	st.State, st.Pending = platform.StateManagedPending, []string{"0002_x"}
	if _, err := platform.CheckMigrationGate(st, platform.GateInput{ExpectDB: name, ExpectPort: fmt.Sprint(testPGPort), AppEnv: "test"}, name); err == nil {
		t.Fatal("UNKNOWN data must refuse a pending migration")
	}
}
