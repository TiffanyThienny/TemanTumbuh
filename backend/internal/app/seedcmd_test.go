package app

import (
	"bytes"
	"context"
	"fmt"
	"io/fs"
	"os"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/google/uuid"

	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/seedcmd"
	"github.com/temantumbuh/backend/migrations"
)

// ADR 0015 / TT-019: the seed command's safety checks, run only against test databases inside the
// embedded PostgreSQL. getenv is injected; the process environment is never read.

const seedTestPassword = "Seedpass123"

type seedRun struct {
	code           int
	stdout, stderr string
}

func runSeed(t *testing.T, files fs.FS, env map[string]string, args ...string) seedRun {
	t.Helper()
	if u := env["DATABASE_URL"]; u != "" {
		if err := checkEmbeddedURL(u); err != nil {
			t.Fatal(err)
		}
	}
	var out, errb bytes.Buffer
	code := seedcmd.Run(context.Background(), args, seedcmd.Options{
		Getenv: func(k string) string { return env[k] }, Stdout: &out, Stderr: &errb, Migrations: files,
	})
	return seedRun{code, out.String(), errb.String()}
}

func port() string { return fmt.Sprint(testPGPort) }

// managedTestDatabase creates a test database with the real migrations applied.
func managedTestDatabase(t *testing.T) (string, string, *platform.DB) {
	t.Helper()
	name, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	if _, err := db.Migrate(context.Background(), migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	return name, url, db
}

// G11: `seed migrate` is fail-closed.
func TestSeedMigrateGate(t *testing.T) {
	name, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	env := map[string]string{"DATABASE_URL": url, "APP_ENV": "test"}
	noLedger := func(step string) {
		t.Helper()
		if hasLedger(t, db) {
			t.Fatalf("%s: schema_migrations was created", step)
		}
	}

	cases := []struct {
		label string
		env   map[string]string
		args  []string
		code  int
	}{
		{"missing -expect-db", env, []string{"migrate", "-expect-port", port()}, seedcmd.ExitUsage},
		{"missing -expect-port", env, []string{"migrate", "-expect-db", name}, seedcmd.ExitUsage},
		{"APP_ENV unset", map[string]string{"DATABASE_URL": url}, []string{"migrate", "-expect-db", name, "-expect-port", port()}, seedcmd.ExitUsage},
		{"APP_ENV production", map[string]string{"DATABASE_URL": url, "APP_ENV": "production"}, []string{"migrate", "-expect-db", name, "-expect-port", port()}, seedcmd.ExitRefused},
		{"APP_ENV staging", map[string]string{"DATABASE_URL": url, "APP_ENV": "staging"}, []string{"migrate", "-expect-db", name, "-expect-port", port()}, seedcmd.ExitRefused},
		{"DATABASE_URL unset", map[string]string{"APP_ENV": "test"}, []string{"migrate", "-expect-db", name, "-expect-port", port()}, seedcmd.ExitUsage},
		{"wrong database", env, []string{"migrate", "-expect-db", "temantumbuh_utf8", "-expect-port", port()}, seedcmd.ExitRefused},
		{"wrong port", env, []string{"migrate", "-expect-db", name, "-expect-port", "5432"}, seedcmd.ExitRefused},
	}
	for _, c := range cases {
		if r := runSeed(t, migrations.FS, c.env, c.args...); r.code != c.code {
			t.Fatalf("%s: code %d, want %d (stderr %q)", c.label, r.code, c.code, r.stderr)
		}
		noLedger(c.label)
	}

	// F-03 (K-F03a): -plan checks its inputs before any connection. DATABASE_URL names a database that
	// does not exist on the embedded server, so any connection attempt would fail with exit 1.
	missingURL := testDatabaseURL("tt_absent_"+strings.ReplaceAll(uuid.NewString(), "-", ""), "postgres", "postgres")
	noConn := map[string]string{"DATABASE_URL": missingURL, "APP_ENV": "test"}
	planInput := []struct {
		label string
		env   map[string]string
		args  []string
		code  int
	}{
		{"plan without -expect-db", noConn, []string{"migrate", "-plan", "-expect-port", port()}, seedcmd.ExitUsage},
		{"plan without -expect-port", noConn, []string{"migrate", "-plan", "-expect-db", name}, seedcmd.ExitUsage},
		{"plan without any flag", noConn, []string{"migrate", "-plan"}, seedcmd.ExitUsage},
		{"plan with APP_ENV unset", map[string]string{"DATABASE_URL": missingURL}, []string{"migrate", "-plan", "-expect-db", name, "-expect-port", port()}, seedcmd.ExitUsage},
		{"plan with APP_ENV production", map[string]string{"DATABASE_URL": missingURL, "APP_ENV": "production"}, []string{"migrate", "-plan", "-expect-db", name, "-expect-port", port()}, seedcmd.ExitRefused},
		{"plan with APP_ENV staging", map[string]string{"DATABASE_URL": missingURL, "APP_ENV": "staging"}, []string{"migrate", "-plan", "-expect-db", name, "-expect-port", port()}, seedcmd.ExitRefused},
	}
	for _, c := range planInput {
		r := runSeed(t, migrations.FS, c.env, c.args...)
		if r.code != c.code {
			t.Fatalf("%s: code %d, want %d (stdout %q stderr %q)", c.label, r.code, c.code, r.stdout, r.stderr)
		}
		if out := r.stdout + r.stderr; strings.Contains(out, "ping") || strings.Contains(out, "does not exist") || strings.Contains(out, "preflight:") {
			t.Fatalf("%s: a connection was attempted: %q", c.label, out)
		}
	}
	// K-F03b: a plan that would refuse exits 3 and applies nothing; a valid plan exits 0.
	for _, c := range []struct {
		label string
		args  []string
	}{
		{"plan with wrong database", []string{"migrate", "-plan", "-expect-db", "temantumbuh_utf8", "-expect-port", port()}},
		{"plan with wrong port", []string{"migrate", "-plan", "-expect-db", name, "-expect-port", "5432"}},
	} {
		r := runSeed(t, migrations.FS, env, c.args...)
		if r.code != seedcmd.ExitRefused || !strings.Contains(r.stdout, "plan: would refuse:") || !strings.Contains(r.stdout, "nothing applied") {
			t.Fatalf("%s: %+v", c.label, r)
		}
		noLedger(c.label)
	}
	all := "[" + strings.Join(embeddedVersions(t), ", ") + "]"
	r := runSeed(t, migrations.FS, env, "migrate", "-plan", "-expect-db", name, "-expect-port", port())
	if r.code != seedcmd.ExitOK || !strings.Contains(r.stdout, "would apply "+all) || !strings.Contains(r.stdout, "nothing applied") {
		t.Fatalf("plan: %+v", r)
	}
	noLedger("plan")

	if r := runSeed(t, migrations.FS, env, "migrate", "-expect-db", name, "-expect-port", port()); r.code != seedcmd.ExitOK || !strings.Contains(r.stdout, "applied "+all) {
		t.Fatalf("first migrate: %+v", r)
	}
	if st := mustStatus(t, db, migrations.FS); st.State != platform.StateManaged {
		t.Fatalf("after first migrate: %+v", st)
	}
	if r := runSeed(t, migrations.FS, env, "migrate", "-expect-db", name, "-expect-port", port()); r.code != seedcmd.ExitOK || !strings.Contains(r.stdout, "up to date") {
		t.Fatalf("second migrate: %+v", r)
	}

	pending := migrationsWith(t, map[string]string{"9001_test.up.sql": `CREATE TABLE t_g11 (x int)`})
	for _, confirm := range []string{"", "wrong_name"} {
		args := []string{"migrate", "-expect-db", name, "-expect-port", port()}
		if confirm != "" {
			args = append(args, "-confirm-existing-data", confirm)
		}
		r := runSeed(t, pending, env, args...)
		if r.code != seedcmd.ExitRefused {
			t.Fatalf("confirm %q: %+v", confirm, r)
		}
		if !strings.Contains(r.stdout, "pg_dump") {
			t.Fatalf("backup reminder missing: %q", r.stdout)
		}
		if st := mustStatus(t, db, pending); st.State != platform.StateManagedPending {
			t.Fatalf("confirm %q applied something: %+v", confirm, st)
		}
	}
	if r := runSeed(t, pending, env, "migrate", "-expect-db", name, "-expect-port", port(), "-confirm-existing-data", name); r.code != seedcmd.ExitOK {
		t.Fatalf("confirmed: %+v", r)
	}
	if st := mustStatus(t, db, pending); st.State != platform.StateManaged {
		t.Fatalf("after confirmed migrate: %+v", st)
	}
}

// G11/G16: non-UTF8, MISMATCH and FOREIGN databases are never migrated.
func TestSeedMigrateRefusesUnsafeStates(t *testing.T) {
	latin, latinURL := newTestDatabase(t, "LATIN1")
	latinDB := openTestDatabase(t, latinURL)
	if r := runSeed(t, migrations.FS, map[string]string{"DATABASE_URL": latinURL, "APP_ENV": "test"}, "migrate", "-expect-db", latin, "-expect-port", port()); r.code != seedcmd.ExitRefused {
		t.Fatalf("latin1: %+v", r)
	}
	if hasLedger(t, latinDB) {
		t.Fatal("latin1 database was migrated")
	}

	foreign, foreignURL := newTestDatabase(t, "UTF8")
	foreignDB := openTestDatabase(t, foreignURL)
	mustExec(t, foreignDB, `CREATE TABLE users (id int)`)
	if r := runSeed(t, migrations.FS, map[string]string{"DATABASE_URL": foreignURL, "APP_ENV": "test"}, "migrate", "-expect-db", foreign, "-expect-port", port(), "-confirm-existing-data", foreign); r.code != seedcmd.ExitRefused {
		t.Fatalf("foreign: %+v", r)
	}
	if hasLedger(t, foreignDB) {
		t.Fatal("foreign database was migrated")
	}

	mm, mmURL, mmDB := managedTestDatabase(t)
	mustExec(t, mmDB, `INSERT INTO schema_migrations(version) VALUES ('0099_unknown')`)
	if r := runSeed(t, migrations.FS, map[string]string{"DATABASE_URL": mmURL, "APP_ENV": "test"}, "migrate", "-expect-db", mm, "-expect-port", port(), "-confirm-existing-data", mm); r.code != seedcmd.ExitRefused {
		t.Fatalf("mismatch: %+v", r)
	}
}

func userCount(t *testing.T, db *platform.DB) int {
	t.Helper()
	var n int
	if err := db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM users`).Scan(&n); err != nil {
		t.Fatal(err)
	}
	return n
}

// tableSum is a checksum of every row of a table (equal sums mean no row changed).
func tableSum(t *testing.T, db *platform.DB, table string) string {
	t.Helper()
	var s string
	if err := db.Pool.QueryRow(context.Background(), `SELECT COALESCE(md5(string_agg(x::text, '|' ORDER BY x::text)), '') FROM `+table+` x`).Scan(&s); err != nil {
		t.Fatal(err)
	}
	return s
}

// F1-01 (A1): every subcommand verifies the target and refuses without writing.
func TestSeedTargetChecksAllSubcommands(t *testing.T) {
	name, url, db := managedTestDatabase(t)
	beforeUsers, beforeCats := tableSum(t, db, "users"), tableSum(t, db, "categories")
	sub := map[string][]string{
		"reference": {"reference"},
		"admin":     {"admin", "-email", "f101.admin@test.local"},
	}
	for label, base := range sub {
		withTarget := func(dbName, p string) []string {
			return append([]string{base[0], "-expect-db", dbName, "-expect-port", p}, base[1:]...)
		}
		cases := []struct {
			why  string
			env  map[string]string
			args []string
			code int
		}{
			{"no target flags", map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": seedTestPassword}, base, seedcmd.ExitUsage},
			{"wrong database", map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": seedTestPassword}, withTarget("temantumbuh_utf8", port()), seedcmd.ExitRefused},
			{"wrong port", map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": seedTestPassword}, withTarget(name, "5433"), seedcmd.ExitRefused},
			{"APP_ENV unset", map[string]string{"DATABASE_URL": url, "SEED_PASSWORD": seedTestPassword}, withTarget(name, port()), seedcmd.ExitUsage},
			{"APP_ENV production", map[string]string{"DATABASE_URL": url, "APP_ENV": "production", "SEED_PASSWORD": seedTestPassword}, withTarget(name, port()), seedcmd.ExitRefused},
		}
		for _, c := range cases {
			if r := runSeed(t, migrations.FS, c.env, c.args...); r.code != c.code {
				t.Fatalf("%s/%s: code %d want %d (%q)", label, c.why, r.code, c.code, r.stderr)
			}
		}
	}
	if tableSum(t, db, "users") != beforeUsers || tableSum(t, db, "categories") != beforeCats {
		t.Fatal("a refused seed command wrote data")
	}
	// The matching target runs (reference is idempotent).
	if r := runSeed(t, migrations.FS, map[string]string{"DATABASE_URL": url, "APP_ENV": "test"}, "reference", "-expect-db", name, "-expect-port", port()); r.code != seedcmd.ExitOK {
		t.Fatalf("reference with matching target: %+v", r)
	}
}

// F1-16 (C1): a MANAGED but non-UTF8 database is refused by every seed subcommand and the API check.
func TestSeedAndStartupRefuseNonUTF8(t *testing.T) {
	name, url := newTestDatabase(t, "LATIN1")
	db := openTestDatabase(t, url)
	// A MANAGED-looking LATIN1 database (0001 itself contains non-LATIN1 text, so the ledger is built by hand:
	// one row per embedded version).
	mustExec(t, db, `CREATE TABLE schema_migrations (version text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())`)
	for _, v := range embeddedVersions(t) {
		mustExec(t, db, `INSERT INTO schema_migrations(version) VALUES ('`+v+`')`)
	}
	mustExec(t, db, `CREATE TABLE users (id uuid PRIMARY KEY, email text, role text)`)
	st := mustStatus(t, db, migrations.FS)
	if st.State != platform.StateManaged || st.UTF8() {
		t.Fatalf("setup: %+v", st)
	}
	if err := platform.CheckCompat(st); err == nil {
		t.Fatal("CheckCompat accepted LATIN1")
	}
	if _, err := db.CheckStartup(context.Background(), migrations.FS); err == nil {
		t.Fatal("CheckStartup accepted LATIN1")
	}
	env := map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": seedTestPassword}
	for _, args := range [][]string{
		{"reference", "-expect-db", name, "-expect-port", port()},
		{"admin", "-expect-db", name, "-expect-port", port(), "-email", "latin@test.local"},
	} {
		if r := runSeed(t, migrations.FS, env, args...); r.code != seedcmd.ExitRefused {
			t.Fatalf("%s on LATIN1: %+v", args[0], r)
		}
	}
}

// G12: reference, admin and demo never migrate and refuse unless the schema is MANAGED.
func TestSeedRunRefusesUnlessManaged(t *testing.T) {
	run := func(files fs.FS, url, name string) []seedRun {
		env := map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": seedTestPassword}
		devEnv := map[string]string{"DATABASE_URL": url, "APP_ENV": "development", "SEED_PASSWORD": seedTestPassword}
		return []seedRun{
			runSeed(t, files, env, "reference", "-expect-db", name, "-expect-port", port()),
			runSeed(t, files, env, "admin", "-expect-db", name, "-expect-port", port(), "-email", "g12.admin@test.local"),
			runSeed(t, files, devEnv, "demo", "-expect-db", platform.DemoDatabase, "-expect-port", port()),
		}
	}

	newName, newURL := newTestDatabase(t, "UTF8")
	newDB := openTestDatabase(t, newURL)
	before := catalogSnapshot(t, newDB)
	for i, r := range run(migrations.FS, newURL, newName) {
		if r.code != seedcmd.ExitRefused {
			t.Fatalf("NEW #%d: %+v", i, r)
		}
		if i < 2 && !strings.Contains(r.stderr, "never migrates") {
			t.Fatalf("NEW #%d: missing hint: %q", i, r.stderr)
		}
	}
	if catalogSnapshot(t, newDB) != before || hasLedger(t, newDB) {
		t.Fatal("a seed command changed a NEW database")
	}

	pendName, pendURL, pendDB := managedTestDatabase(t)
	pending := migrationsWith(t, map[string]string{"9001_test.up.sql": `CREATE TABLE t_g12 (x int)`})
	before = catalogSnapshot(t, pendDB)
	for i, r := range run(pending, pendURL, pendName) {
		if r.code != seedcmd.ExitRefused {
			t.Fatalf("PENDING #%d: %+v", i, r)
		}
	}
	if catalogSnapshot(t, pendDB) != before || userCount(t, pendDB) != 0 {
		t.Fatal("a seed command changed a MANAGED_PENDING database")
	}
	var cats int
	if err := pendDB.Pool.QueryRow(context.Background(), `SELECT count(*) FROM categories`).Scan(&cats); err != nil || cats != 0 {
		t.Fatalf("reference seed ran on a pending database: %d %v", cats, err)
	}
}

type adminRow struct {
	id                  string
	hash, status, email string
	tokenVersion        int
}

func readAdminRow(t *testing.T, db *platform.DB, email string) adminRow {
	t.Helper()
	var a adminRow
	if err := db.Pool.QueryRow(context.Background(), `SELECT id::text, password_hash, status, email, token_version FROM users WHERE lower(email) = lower($1)`, email).
		Scan(&a.id, &a.hash, &a.status, &a.email, &a.tokenVersion); err != nil {
		t.Fatal(err)
	}
	return a
}

// G18 + F1-09..12 (B1, B2, B3): create never changes an account; reset needs id + confirmation.
func TestSeedAdminGuard(t *testing.T) {
	name, url, db := managedTestDatabase(t)
	const email = "g18.admin@test.local"
	env := map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": seedTestPassword}
	target := []string{"-expect-db", name, "-expect-port", port()}
	admin := func(extra ...string) []string { return append(append([]string{"admin"}, target...), extra...) }

	// B3: the -password flag is refused before anything else; SEED_PASSWORD is required.
	for _, f := range []string{"-password", "--password=Secret123", "-password=Secret123"} {
		r := runSeed(t, migrations.FS, env, admin("-email", email, f)...)
		if r.code != seedcmd.ExitUsage || !strings.Contains(r.stderr, "SEED_PASSWORD") || strings.Contains(r.stdout+r.stderr, "Secret123") {
			t.Fatalf("%s: %+v", f, r)
		}
	}
	if r := runSeed(t, migrations.FS, map[string]string{"DATABASE_URL": url, "APP_ENV": "test"}, admin("-email", email)...); r.code != seedcmd.ExitUsage {
		t.Fatalf("no SEED_PASSWORD: %+v", r)
	}
	// B2: invalid emails are refused before connecting.
	for _, bad := range []string{"not-an-email", "a b@test.local", "Name <x@test.local>", "x@local"} {
		if r := runSeed(t, migrations.FS, env, admin("-email", bad)...); r.code != seedcmd.ExitUsage {
			t.Fatalf("email %q: %+v", bad, r)
		}
	}
	if userCount(t, db) != 0 {
		t.Fatal("a refused admin command wrote a user")
	}

	// Create, with normalisation; the password is never printed.
	r := runSeed(t, migrations.FS, env, admin("-email", "  G18.Admin@Test.Local ")...)
	if r.code != seedcmd.ExitOK || !strings.Contains(r.stdout, "admin ready:") || strings.Contains(r.stdout+r.stderr, seedTestPassword) {
		t.Fatalf("new admin: %+v", r)
	}
	created := readAdminRow(t, db, email)
	if created.email != email {
		t.Fatalf("email stored as %q", created.email)
	}

	// Existing Admin without reset flags: refused, row unchanged, id shown.
	env2 := map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": "Changed12345"}
	if r := runSeed(t, migrations.FS, env2, admin("-email", email)...); r.code != seedcmd.ExitRefused || !strings.Contains(r.stderr, created.id) {
		t.Fatalf("existing admin: %+v", r)
	}
	if readAdminRow(t, db, email) != created {
		t.Fatal("create changed an existing Admin")
	}

	// Reset refusals leave every user row unchanged.
	mustExec(t, db, `INSERT INTO users (name, email, password_hash, role) VALUES ('Ortu', 'g18.parent@test.local', 'hash-unchanged', 'PARENT')`)
	parent := readAdminRow(t, db, "g18.parent@test.local")
	mustExec(t, db, `INSERT INTO users (name, email, password_hash, role) VALUES ('Admin Dua', 'g18.other@test.local', 'other-hash', 'ADMIN')`)
	other := readAdminRow(t, db, "g18.other@test.local")
	sum := tableSum(t, db, "users")
	refusals := []struct {
		label string
		args  []string
		code  int
	}{
		{"confirm only", admin("-email", email, "-confirm-reset-admin", email), seedcmd.ExitUsage},
		{"id only", admin("-email", email, "-admin-id", created.id), seedcmd.ExitUsage},
		{"bad id", admin("-email", email, "-admin-id", "nope", "-confirm-reset-admin", email), seedcmd.ExitUsage},
		{"confirm differs", admin("-email", email, "-admin-id", created.id, "-confirm-reset-admin", "other@test.local"), seedcmd.ExitRefused},
		{"unknown id", admin("-email", email, "-admin-id", uuid.NewString(), "-confirm-reset-admin", email), seedcmd.ExitRefused},
		{"id of another Admin", admin("-email", email, "-admin-id", other.id, "-confirm-reset-admin", email), seedcmd.ExitRefused},
		{"id of a parent", admin("-email", "g18.parent@test.local", "-admin-id", parent.id, "-confirm-reset-admin", "g18.parent@test.local"), seedcmd.ExitRefused},
		{"create over a parent", admin("-email", "g18.parent@test.local"), seedcmd.ExitRefused},
	}
	for _, c := range refusals {
		if r := runSeed(t, migrations.FS, env2, c.args...); r.code != c.code {
			t.Fatalf("%s: code %d want %d (%q)", c.label, r.code, c.code, r.stderr)
		}
		if tableSum(t, db, "users") != sum {
			t.Fatalf("%s changed a user row", c.label)
		}
	}

	// A valid reset changes exactly that Admin (password, status, token_version).
	mustExec(t, db, `UPDATE users SET status = 'SUSPENDED' WHERE id = $1`, created.id)
	suspended := readAdminRow(t, db, email)
	othersBefore := []adminRow{readAdminRow(t, db, "g18.parent@test.local"), readAdminRow(t, db, "g18.other@test.local")}
	if r := runSeed(t, migrations.FS, env2, admin("-email", email, "-admin-id", created.id, "-confirm-reset-admin", strings.ToUpper(email))...); r.code != seedcmd.ExitOK {
		t.Fatalf("valid reset: %+v", r)
	}
	reset := readAdminRow(t, db, email)
	if reset.hash == suspended.hash || reset.status != "ACTIVE" || reset.tokenVersion != suspended.tokenVersion+1 {
		t.Fatalf("reset not applied: before %+v after %+v", suspended, reset)
	}
	if readAdminRow(t, db, "g18.parent@test.local") != othersBefore[0] || readAdminRow(t, db, "g18.other@test.local") != othersBefore[1] {
		t.Fatal("reset changed another account")
	}
}

// F1-09: two concurrent creates for the same new email produce exactly one Admin.
func TestSeedAdminConcurrentCreate(t *testing.T) {
	name, url, db := managedTestDatabase(t)
	env := map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": seedTestPassword}
	args := []string{"admin", "-expect-db", name, "-expect-port", port(), "-email", "race.admin@test.local"}
	var wg sync.WaitGroup
	codes := make([]int, 2)
	for i := range codes {
		wg.Add(1)
		go func(i int) {
			defer wg.Done()
			var out, errb bytes.Buffer
			codes[i] = seedcmd.Run(context.Background(), args, seedcmd.Options{Getenv: func(k string) string { return env[k] }, Stdout: &out, Stderr: &errb, Migrations: migrations.FS})
		}(i)
	}
	wg.Wait()
	ok, refused := 0, 0
	for _, c := range codes {
		switch c {
		case seedcmd.ExitOK:
			ok++
		case seedcmd.ExitRefused:
			refused++
		}
	}
	if ok != 1 || refused != 1 {
		t.Fatalf("codes %v, want one success and one refusal", codes)
	}
	var n int
	if err := db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM users WHERE lower(email) = 'race.admin@test.local'`).Scan(&n); err != nil || n != 1 {
		t.Fatalf("rows %d %v", n, err)
	}
}

// CP1-04 / F1-17 (static part): the API and seed entry points contain no migration or seed call.
// The end-to-end proof is TestAPIStartupProcess.
func TestAPISchemaCheck(t *testing.T) {
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	before := catalogSnapshot(t, db)
	if _, err := db.CheckStartup(ctx, migrations.FS); err == nil || !strings.Contains(err.Error(), "never migrates") {
		t.Fatalf("NEW must be refused with a hint: %v", err)
	}
	if catalogSnapshot(t, db) != before || hasLedger(t, db) {
		t.Fatal("API start check changed the database")
	}
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	if _, err := db.CheckStartup(ctx, migrations.FS); err != nil {
		t.Fatalf("MANAGED refused: %v", err)
	}
	if _, err := db.CheckStartup(ctx, migrationsWith(t, map[string]string{"9001_x.up.sql": "SELECT 1"})); err == nil {
		t.Fatal("MANAGED_PENDING served")
	}
	mustExec(t, db, `INSERT INTO schema_migrations(version) VALUES ('0099_unknown')`)
	if _, err := db.CheckStartup(ctx, migrations.FS); err == nil {
		t.Fatal("MISMATCH served")
	}

	api, err := os.ReadFile("../../cmd/api/main.go")
	if err != nil {
		t.Fatal(err)
	}
	src := string(api)
	if strings.Contains(src, ".Migrate(") || strings.Contains(src, "seed.") || !strings.Contains(src, "CheckStartup(") {
		t.Fatal("cmd/api/main.go must only run the read-only startup check (no Migrate, no seed)")
	}
	seedMain, err := os.ReadFile("../../cmd/seed/main.go")
	if err != nil {
		t.Fatal(err)
	}
	if s := string(seedMain); strings.Contains(s, ".Migrate(") || strings.Contains(s, "seed.CreateAdmin(") || strings.Contains(s, "seed.ResetAdmin(") || strings.Contains(s, "seed.Demo(") || !strings.Contains(s, "seedcmd.Run(") {
		t.Fatal("cmd/seed/main.go must only delegate to seedcmd.Run")
	}
}

// F-03 / D-07: the API's refusal hint names the target flags that `seed migrate -plan` requires.
func TestServeSchemaHintHasTargetFlags(t *testing.T) {
	for _, state := range []platform.SchemaState{platform.StateNew, platform.StateManagedPending, platform.StateMismatch, platform.StateForeign} {
		st := &platform.MigrationStatus{State: state, Server: platform.ServerInfo{Database: "tt_hint_db", Port: "55999"}}
		err := platform.CheckServeSchema(st)
		if err == nil || !strings.Contains(err.Error(), "migrate -plan -expect-db tt_hint_db -expect-port 55999") || !strings.Contains(err.Error(), "APP_ENV") {
			t.Fatalf("%s: hint without target flags: %v", state, err)
		}
	}
}

// adminLogin logs in through the router and returns both tokens.
func adminLogin(e *env, email, password string) acct {
	e.t.Helper()
	d := e.must(e.do("POST", "/auth/login", "", map[string]any{"email": email, "password": password}), 200).data()
	tok := d["tokens"].(map[string]any)
	return acct{ID: d["user"].(map[string]any)["id"].(string), Token: tok["access_token"].(string), Refresh: tok["refresh_token"].(string), Email: email}
}

func activeRefreshTokens(t *testing.T, db *platform.DB, userID string) int {
	t.Helper()
	var n int
	if err := db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM refresh_tokens WHERE user_id = $1 AND revoked_at IS NULL`, userID).Scan(&n); err != nil {
		t.Fatal(err)
	}
	return n
}

// seedAdminForSessions creates an Admin with `seed admin` on a fresh MANAGED test database.
func seedAdminForSessions(t *testing.T, email string) (*platform.DB, *env, func(password string, extra ...string) seedRun) {
	t.Helper()
	name, url, db := managedTestDatabase(t)
	run := func(password string, extra ...string) seedRun {
		env := map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": password}
		return runSeed(t, migrations.FS, env, append([]string{"admin", "-expect-db", name, "-expect-port", port(), "-email", email}, extra...)...)
	}
	if r := run(seedTestPassword); r.code != seedcmd.ExitOK {
		t.Fatalf("create admin: %+v", r)
	}
	return db, newEnvOn(t, db), run
}

// F-01 (K-F01 option A): a reset revokes every refresh token of that Admin in the same transaction,
// old access tokens stop working, other accounts keep their sessions, and a failed revocation rolls
// the whole reset back.
func TestSeedAdminResetEndsSessions(t *testing.T) {
	const email = "f01.admin@test.local"
	const newPassword = "Changed12345"
	db, e, run := seedAdminForSessions(t, email)
	a1 := adminLogin(e, email, seedTestPassword) // device 1
	a2 := adminLogin(e, email, seedTestPassword) // device 2
	if n := activeRefreshTokens(t, db, a1.ID); n != 2 {
		t.Fatalf("active admin refresh tokens before reset: %d, want 2", n)
	}
	parent := e.register("PARENT")
	resetArgs := []string{"-admin-id", a1.ID, "-confirm-reset-admin", email}

	// The revocation fails (test-only trigger): the whole reset is rolled back.
	before := readAdminRow(t, db, email)
	mustExec(t, db, `CREATE FUNCTION tt_f01_fail() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN RAISE EXCEPTION 'tt_f01 forced revocation failure'; END$$`)
	mustExec(t, db, `CREATE TRIGGER tt_f01_fail BEFORE UPDATE ON refresh_tokens FOR EACH ROW EXECUTE FUNCTION tt_f01_fail()`)
	if r := run(newPassword, resetArgs...); r.code != seedcmd.ExitError || !strings.Contains(r.stderr, "tt_f01 forced revocation failure") {
		t.Fatalf("reset with failing revocation: %+v", r)
	}
	if readAdminRow(t, db, email) != before || activeRefreshTokens(t, db, a1.ID) != 2 {
		t.Fatal("a failed reset left a partial change")
	}
	e.must(e.do("GET", "/me", a1.Token, nil), 200)
	mustExec(t, db, `DROP TRIGGER tt_f01_fail ON refresh_tokens`)
	mustExec(t, db, `DROP FUNCTION tt_f01_fail()`)

	// The real reset.
	if r := run(newPassword, resetArgs...); r.code != seedcmd.ExitOK || strings.Contains(r.stdout+r.stderr, newPassword) {
		t.Fatalf("reset: %+v", r)
	}
	if n := activeRefreshTokens(t, db, a1.ID); n != 0 {
		t.Fatalf("active admin refresh tokens after reset: %d, want 0", n)
	}
	for i, a := range []acct{a1, a2} {
		if r := e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": a.Refresh}); r.Code != 401 {
			t.Fatalf("device %d: old refresh token after reset: HTTP %d %s", i+1, r.Code, r.Raw)
		}
		if r := e.do("GET", "/me", a.Token, nil); r.Code != 401 {
			t.Fatalf("device %d: old access token after reset: HTTP %d %s", i+1, r.Code, r.Raw)
		}
	}
	if r := e.do("POST", "/auth/login", "", map[string]any{"email": email, "password": seedTestPassword}); r.Code != 401 {
		t.Fatalf("old password still accepted: HTTP %d", r.Code)
	}
	adminLogin(e, email, newPassword)
	// Another account is untouched.
	e.must(e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": parent.Refresh}), 200)
}

const refreshGateKey int64 = 7770002

// gateRefreshInsert makes the next refresh-token INSERT wait inside its transaction (test-only
// trigger, BEFORE or AFTER the row is inserted) until the test releases a session advisory lock.
func gateRefreshInsert(t *testing.T, db *platform.DB, when string) (release func()) {
	t.Helper()
	ctx := context.Background()
	conn, err := db.Pool.Acquire(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := conn.Exec(ctx, `SELECT pg_advisory_lock($1)`, refreshGateKey); err != nil {
		t.Fatal(err)
	}
	mustExec(t, db, fmt.Sprintf(`CREATE FUNCTION tt_rt_gate() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN PERFORM pg_advisory_xact_lock(%d); RETURN NEW; END$$`, refreshGateKey))
	mustExec(t, db, `CREATE TRIGGER tt_rt_gate `+when+` INSERT ON refresh_tokens FOR EACH ROW EXECUTE FUNCTION tt_rt_gate()`)
	var once sync.Once
	release = func() {
		once.Do(func() {
			_, _ = conn.Exec(ctx, `SELECT pg_advisory_unlock($1)`, refreshGateKey)
			conn.Release()
		})
	}
	t.Cleanup(release)
	return release
}

// waitForSession polls pg_stat_activity of the current database until cond holds (30 s at most).
func waitForSession(t *testing.T, db *platform.DB, what, cond string) {
	t.Helper()
	deadline := time.Now().Add(30 * time.Second)
	for time.Now().Before(deadline) {
		var n int
		_ = db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND pid <> pg_backend_pid() AND `+cond).Scan(&n)
		if n > 0 {
			return
		}
		time.Sleep(50 * time.Millisecond)
	}
	t.Fatalf("timed out waiting for %s", what)
}

// F-01 / R-01 race (deterministic): a refresh with an old token runs concurrently with the reset. The
// refresh is paused by a test-only trigger either before or after inserting its new token; in both
// cases it already holds the user row (FOR SHARE) and the old token row. The reset must wait, then
// succeed and revoke the token the refresh issued. No retry is added; a deadlock fails the test.
func TestSeedAdminResetRaceWithRefresh(t *testing.T) {
	for _, when := range []string{"BEFORE", "AFTER"} {
		t.Run(strings.ToLower(when)+" insert", func(t *testing.T) {
			email := "f01.race." + strings.ToLower(when) + "@test.local"
			const newPassword = "Changed12345"
			db, e, run := seedAdminForSessions(t, email)
			a1 := adminLogin(e, email, seedTestPassword)
			a2 := adminLogin(e, email, seedTestPassword)
			before := readAdminRow(t, db, email)
			release := gateRefreshInsert(t, db, when)

			var wg sync.WaitGroup
			var refreshed resp
			wg.Add(1)
			go func() {
				defer wg.Done()
				refreshed = e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": a1.Refresh})
			}()
			waitForSession(t, db, "refresh at the gate", `wait_event_type = 'Lock' AND wait_event = 'advisory'`)

			var reset seedRun
			wg.Add(1)
			go func() {
				defer wg.Done()
				reset = run(newPassword, "-admin-id", a1.ID, "-confirm-reset-admin", email)
			}()
			// The reset must be blocked by the refresh transaction (row lock), not finish first.
			waitForSession(t, db, "reset blocked by the refresh", `wait_event_type = 'Lock' AND wait_event IN ('transactionid', 'tuple')`)
			release()
			wg.Wait()
			t.Logf("%s insert: reset exit %d (stderr %q); refresh HTTP %d", when, reset.code, strings.TrimSpace(reset.stderr), refreshed.Code)

			switch reset.code {
			case seedcmd.ExitOK:
				if n := activeRefreshTokens(t, db, a1.ID); n != 0 {
					t.Fatalf("reset succeeded but %d Admin refresh tokens are still active", n)
				}
				for _, tok := range []string{a1.Token, a2.Token} {
					if r := e.do("GET", "/me", tok, nil); r.Code != 401 {
						t.Fatalf("old access token valid after reset: HTTP %d", r.Code)
					}
				}
				if r := e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": a2.Refresh}); r.Code != 401 {
					t.Fatalf("other device's refresh token valid after reset: HTTP %d", r.Code)
				}
				if refreshed.Code == 200 {
					tok := refreshed.data()["tokens"].(map[string]any)
					if r := e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": tok["refresh_token"]}); r.Code != 401 {
						t.Fatalf("token issued by the concurrent refresh survives the reset: HTTP %d", r.Code)
					}
					if r := e.do("GET", "/me", tok["access_token"].(string), nil); r.Code != 401 {
						t.Fatalf("access token issued by the concurrent refresh valid after reset: HTTP %d", r.Code)
					}
				}
			default:
				if readAdminRow(t, db, email) != before {
					t.Fatal("a failed reset left a partial change on the Admin row")
				}
				// R-01: refresh locks the user row before the token row (the reset's order), so the
				// reset waits for the refresh instead of deadlocking; any failure is a regression.
				t.Fatalf("the reset must wait for the refresh and succeed (no deadlock, no retry), got %+v", reset)
			}
			if refreshed.Code != 200 {
				t.Fatalf("the refresh that held the lock first must complete, got HTTP %d %s", refreshed.Code, refreshed.Raw)
			}
		})
	}
}
