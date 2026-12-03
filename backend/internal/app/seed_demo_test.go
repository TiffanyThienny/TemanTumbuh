package app

import (
	"bytes"
	"context"
	"fmt"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/google/uuid"

	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/seed"
	"github.com/temantumbuh/backend/internal/seedcmd"
	"github.com/temantumbuh/backend/migrations"
)

// ADR 0015 A2/K1–K3 (F1-02..F1-08). The database named temantumbuh_demo used here is created inside
// the embedded PostgreSQL (port 55432) and dropped afterwards; failures are injected with test-only
// triggers in that database, never with hooks in production code.

var demoArgs = []string{"demo", "-expect-db", platform.DemoDatabase, "-expect-port", ""}

func demoCmd(extra ...string) []string {
	a := append([]string{}, demoArgs...)
	a[4] = port()
	return append(a, extra...)
}

func devEnv(url string) map[string]string {
	return map[string]string{"DATABASE_URL": url, "APP_ENV": "development", "SEED_PASSWORD": seedTestPassword}
}

// newDemoDB creates the embedded temantumbuh_demo database, migrated, with one ACTIVE Admin.
func newDemoDB(t *testing.T) (*platform.DB, string, uuid.UUID) {
	t.Helper()
	url := newNamedTestDatabase(t, platform.DemoDatabase)
	db := openTestDatabase(t, url)
	if _, err := db.Migrate(context.Background(), migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	admin, err := seed.CreateAdmin(context.Background(), db, "Admin Uji", "admin.uji@test.local", "Adminpass123")
	if err != nil {
		t.Fatal(err)
	}
	return db, url, admin
}

type demoSums struct{ users, profiles, services, avail string }

func readDemoSums(t *testing.T, db *platform.DB) demoSums {
	return demoSums{tableSum(t, db, "users"), tableSum(t, db, "teacher_profiles"), tableSum(t, db, "consultation_services"), tableSum(t, db, "teacher_availability")}
}

func advisoryLocks(t *testing.T, db *platform.DB) int {
	t.Helper()
	var n int
	if err := db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM pg_locks WHERE locktype = 'advisory'
		AND database = (SELECT oid FROM pg_database WHERE datname = current_database())`).Scan(&n); err != nil {
		t.Fatal(err)
	}
	return n
}

func reservedEmailRows(t *testing.T, db *platform.DB) int {
	t.Helper()
	var n int
	if err := db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM users WHERE lower(email) IN ($1, $2)`, seed.DemoTeacherEmail, seed.DemoParentEmail).Scan(&n); err != nil {
		t.Fatal(err)
	}
	return n
}

// F1-02: the demo seed refuses every database except temantumbuh_demo, and APP_ENV other than development.
func TestSeedDemoRefusesOtherDatabases(t *testing.T) {
	name, url, db := managedTestDatabase(t)
	for _, target := range []string{"temantumbuh_utf8", "temantumbuh", "temantumbuh_dev_utf8", name} {
		for _, extra := range [][]string{nil, {"-confirm-existing-data", target}} {
			args := append([]string{"demo", "-expect-db", target, "-expect-port", port()}, extra...)
			if r := runSeed(t, migrations.FS, devEnv(url), args...); r.code != seedcmd.ExitRefused || !strings.Contains(r.stderr, platform.DemoDatabase) {
				t.Fatalf("%s %v: %+v", target, extra, r)
			}
		}
	}
	testEnv := devEnv(url)
	testEnv["APP_ENV"] = "test"
	if r := runSeed(t, migrations.FS, testEnv, demoCmd()...); r.code != seedcmd.ExitRefused {
		t.Fatalf("APP_ENV=test: %+v", r)
	}
	// Right flag, wrong connected database: the server-side name check refuses.
	if r := runSeed(t, migrations.FS, devEnv(url), demoCmd()...); r.code != seedcmd.ExitRefused {
		t.Fatalf("connected to %s: %+v", name, r)
	}
	if r := runSeed(t, migrations.FS, devEnv(url), demoCmd("-password", "x")...); r.code != seedcmd.ExitUsage {
		t.Fatalf("-password: %+v", r)
	}
	if userCount(t, db) != 0 {
		t.Fatal("a refused demo seed wrote users")
	}
}

// F1-03 (K3): an account that uses a reserved demo email is never taken over.
func TestSeedDemoReservedEmails(t *testing.T) {
	for _, c := range []struct{ email, role string }{{seed.DemoTeacherEmail, "PARENT"}, {seed.DemoParentEmail, "TEACHER"}} {
		t.Run(c.role, func(t *testing.T) {
			db, url, _ := newDemoDB(t)
			mustExec(t, db, `INSERT INTO users (name, email, password_hash, role) VALUES ('Akun Biasa', $1, 'own-hash', $2)`, c.email, c.role)
			before := readDemoSums(t, db)
			r := runSeed(t, migrations.FS, devEnv(url), demoCmd("-confirm-existing-data", platform.DemoDatabase)...)
			if r.code != seedcmd.ExitRefused || !strings.Contains(r.stderr, c.email) {
				t.Fatalf("%+v", r)
			}
			if readDemoSums(t, db) != before {
				t.Fatal("the existing account or related rows changed")
			}
			var profiles int
			_ = db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM teacher_profiles`).Scan(&profiles)
			if profiles != 0 {
				t.Fatal("a teacher profile was created")
			}
		})
	}
}

// F1-04 (K3): only an ACTIVE Admin verifies the demo teacher; the oldest ACTIVE one is chosen.
func TestSeedDemoAdminRules(t *testing.T) {
	t.Run("only suspended admin", func(t *testing.T) {
		db, url, admin := newDemoDB(t)
		mustExec(t, db, `UPDATE users SET status = 'SUSPENDED' WHERE id = $1`, admin)
		before := readDemoSums(t, db)
		if r := runSeed(t, migrations.FS, devEnv(url), demoCmd()...); r.code != seedcmd.ExitRefused || !strings.Contains(r.stderr, "ACTIVE Admin") {
			t.Fatalf("%+v", r)
		}
		if readDemoSums(t, db) != before {
			t.Fatal("rows changed")
		}
	})
	t.Run("oldest active admin", func(t *testing.T) {
		db, url, first := newDemoDB(t)
		older, _ := seed.CreateAdmin(context.Background(), db, "Admin Lama", "admin.lama@test.local", "Adminpass123")
		newer, _ := seed.CreateAdmin(context.Background(), db, "Admin Baru", "admin.baru@test.local", "Adminpass123")
		mustExec(t, db, `UPDATE users SET status = 'SUSPENDED', created_at = now() - interval '3 days' WHERE id = $1`, first)
		mustExec(t, db, `UPDATE users SET created_at = now() - interval '2 days' WHERE id = $1`, older)
		mustExec(t, db, `UPDATE users SET created_at = now() - interval '1 day' WHERE id = $1`, newer)
		if r := runSeed(t, migrations.FS, devEnv(url), demoCmd()...); r.code != seedcmd.ExitOK {
			t.Fatalf("%+v", r)
		}
		var by uuid.UUID
		if err := db.Pool.QueryRow(context.Background(), `SELECT p.verified_by FROM teacher_profiles p JOIN users u ON u.id = p.user_id WHERE u.email = $1`, seed.DemoTeacherEmail).Scan(&by); err != nil || by != older {
			t.Fatalf("verified_by %s, want %s (%v)", by, older, err)
		}
	})
}

// F1-05: existing parent/teacher accounts require the explicit confirmation.
func TestSeedDemoExistingAccountsNeedConfirmation(t *testing.T) {
	db, url, _ := newDemoDB(t)
	mustExec(t, db, `INSERT INTO users (name, email, password_hash, role) VALUES ('Ortu Lain', 'ortu.lain@test.local', 'h', 'PARENT')`)
	before := readDemoSums(t, db)
	for _, confirm := range []string{"", "temantumbuh_utf8"} {
		args := demoCmd()
		if confirm != "" {
			args = demoCmd("-confirm-existing-data", confirm)
		}
		if r := runSeed(t, migrations.FS, devEnv(url), args...); r.code != seedcmd.ExitRefused {
			t.Fatalf("confirm %q: %+v", confirm, r)
		}
		if readDemoSums(t, db) != before {
			t.Fatal("rows changed")
		}
	}
	if r := runSeed(t, migrations.FS, devEnv(url), demoCmd("-confirm-existing-data", platform.DemoDatabase)...); r.code != seedcmd.ExitOK {
		t.Fatalf("confirmed: %+v", r)
	}
}

// F1-06: a successful demo seed creates exactly the expected rows, by id; a second run is refused.
func TestSeedDemoSuccess(t *testing.T) {
	ctx := context.Background()
	db, url, admin := newDemoDB(t)
	r := runSeed(t, migrations.FS, devEnv(url), demoCmd()...)
	if r.code != seedcmd.ExitOK || strings.Contains(r.stdout+r.stderr, seedTestPassword) {
		t.Fatalf("%+v", r)
	}
	var teacher, parent uuid.UUID
	var tRole, pRole string
	if err := db.Pool.QueryRow(ctx, `SELECT id, role FROM users WHERE email = $1`, seed.DemoTeacherEmail).Scan(&teacher, &tRole); err != nil || tRole != "TEACHER" {
		t.Fatalf("teacher: %s %v", tRole, err)
	}
	if err := db.Pool.QueryRow(ctx, `SELECT id, role FROM users WHERE email = $1`, seed.DemoParentEmail).Scan(&parent, &pRole); err != nil || pRole != "PARENT" {
		t.Fatalf("parent: %s %v", pRole, err)
	}
	if !strings.Contains(r.stdout, teacher.String()) || !strings.Contains(r.stdout, parent.String()) {
		t.Fatalf("ids not reported: %q", r.stdout)
	}
	var status string
	var by uuid.UUID
	if err := db.Pool.QueryRow(ctx, `SELECT verification_status, verified_by FROM teacher_profiles WHERE user_id = $1`, teacher).Scan(&status, &by); err != nil || status != "VERIFIED" || by != admin {
		t.Fatalf("profile %s by %s: %v", status, by, err)
	}
	var services, slots, days int
	if err := db.Pool.QueryRow(ctx, `SELECT (SELECT count(*) FROM consultation_services WHERE teacher_id = $1),
		(SELECT count(*) FROM teacher_availability WHERE teacher_id = $1),
		(SELECT count(DISTINCT weekday) FROM teacher_availability WHERE teacher_id = $1 AND weekday BETWEEN 1 AND 5 AND start_time = '09:00' AND end_time = '12:00')`, teacher).
		Scan(&services, &slots, &days); err != nil || services != 1 || slots != 5 || days != 5 {
		t.Fatalf("services %d slots %d days %d %v", services, slots, days, err)
	}
	if userCount(t, db) != 3 {
		t.Fatalf("users %d, want admin + 2", userCount(t, db))
	}
	if advisoryLocks(t, db) != 0 {
		t.Fatal("advisory lock left after commit")
	}

	before := readDemoSums(t, db)
	if r := runSeed(t, migrations.FS, devEnv(url), demoCmd("-confirm-existing-data", platform.DemoDatabase)...); r.code != seedcmd.ExitRefused || !strings.Contains(r.stderr, "already in use") {
		t.Fatalf("second run: %+v", r)
	}
	if readDemoSums(t, db) != before {
		t.Fatal("second run changed rows")
	}
}

// F1-07a–e: any failure inside the demo transaction rolls everything back.
func TestSeedDemoRollback(t *testing.T) {
	cases := []struct {
		label string
		setup []string
	}{
		{"a: insert fails mid-way", []string{
			`CREATE FUNCTION tt_fail() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN IF NEW.weekday = 5 THEN RAISE EXCEPTION 'injected failure'; END IF; RETURN NEW; END$$`,
			`CREATE TRIGGER tt_fail AFTER INSERT ON teacher_availability FOR EACH ROW EXECUTE FUNCTION tt_fail()`,
		}},
		{"b: teacher role tampered", []string{
			`CREATE FUNCTION tt_role() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN IF NEW.email = 'guru.demo@temantumbuh.local' THEN NEW.role := 'PARENT'; END IF; RETURN NEW; END$$`,
			`CREATE TRIGGER tt_role BEFORE INSERT ON users FOR EACH ROW EXECUTE FUNCTION tt_role()`,
		}},
		{"c: extra consultation service", []string{
			`CREATE FUNCTION tt_extra() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN INSERT INTO consultation_services (teacher_id, title, description, duration_minutes, price) VALUES (NEW.teacher_id, 'extra', '', 30, 1000); RETURN NULL; END$$`,
			`CREATE TRIGGER tt_extra AFTER INSERT ON consultation_services FOR EACH ROW WHEN (NEW.title <> 'extra') EXECUTE FUNCTION tt_extra()`,
		}},
		{"d: verified_by tampered", []string{
			`INSERT INTO users (name, email, password_hash, role) VALUES ('Admin Lain', 'admin.lain@test.local', 'h', 'ADMIN')`,
			`CREATE FUNCTION tt_by() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN NEW.verified_by := (SELECT id FROM users WHERE email = 'admin.lain@test.local'); RETURN NEW; END$$`,
			`CREATE TRIGGER tt_by BEFORE INSERT ON teacher_profiles FOR EACH ROW EXECUTE FUNCTION tt_by()`,
		}},
		{"e: existing account changed", []string{
			`INSERT INTO users (name, email, password_hash, role) VALUES ('Admin Saksi', 'saksi@test.local', 'h', 'ADMIN')`,
			`CREATE FUNCTION tt_touch() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN UPDATE users SET name = name || ' x' WHERE email = 'saksi@test.local'; RETURN NULL; END$$`,
			`CREATE TRIGGER tt_touch AFTER INSERT ON users FOR EACH ROW WHEN (NEW.email = 'ortu.demo@temantumbuh.local') EXECUTE FUNCTION tt_touch()`,
		}},
	}
	for _, c := range cases {
		t.Run(c.label, func(t *testing.T) {
			db, url, _ := newDemoDB(t)
			for _, s := range c.setup {
				mustExec(t, db, s)
			}
			before := readDemoSums(t, db)
			r := runSeed(t, migrations.FS, devEnv(url), demoCmd()...)
			if r.code != seedcmd.ExitError {
				t.Fatalf("want a rolled-back error, got %+v", r)
			}
			if readDemoSums(t, db) != before || reservedEmailRows(t, db) != 0 {
				t.Fatal("rows were left behind after the failure")
			}
			if advisoryLocks(t, db) != 0 {
				t.Fatal("advisory lock left after rollback")
			}
		})
	}
}

func waitFor(t *testing.T, what string, cond func() bool) {
	t.Helper()
	deadline := time.Now().Add(15 * time.Second)
	for !cond() {
		if time.Now().After(deadline) {
			t.Fatalf("timed out waiting for %s", what)
		}
		time.Sleep(50 * time.Millisecond)
	}
}

func runSeedAsync(env map[string]string, args []string) (*int, *sync.WaitGroup) {
	code := new(int)
	wg := &sync.WaitGroup{}
	wg.Add(1)
	go func() {
		defer wg.Done()
		var out, errb bytes.Buffer
		*code = seedcmd.Run(context.Background(), args, seedcmd.Options{Getenv: func(k string) string { return env[k] }, Stdout: &out, Stderr: &errb, Migrations: migrations.FS})
	}()
	return code, wg
}

func usersLockHeld(t *testing.T, db *platform.DB) bool {
	var n int
	_ = db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM pg_locks l JOIN pg_class c ON c.oid = l.relation
		WHERE c.relname = 'users' AND l.mode = 'ShareRowExclusiveLock' AND l.granted`).Scan(&n)
	return n > 0
}

// lockWaiters counts sessions in this database waiting for a table (relation) lock.
func lockWaiters(t *testing.T, db *platform.DB) int {
	var n int
	_ = db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()
		AND wait_event_type = 'Lock' AND wait_event = 'relation'`).Scan(&n)
	return n
}

const demoGateKey int64 = 7770001

// gatedDemo makes the demo transaction stop at its first availability insert (test-only trigger)
// until the test releases a session advisory lock: deterministic, whatever the machine speed.
func gatedDemo(t *testing.T, db *platform.DB) (release func()) {
	t.Helper()
	ctx := context.Background()
	conn, err := db.Pool.Acquire(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := conn.Exec(ctx, `SELECT pg_advisory_lock($1)`, demoGateKey); err != nil {
		t.Fatal(err)
	}
	mustExec(t, db, fmt.Sprintf(`CREATE FUNCTION tt_gate() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN IF NEW.weekday = 1 THEN PERFORM pg_advisory_xact_lock(%d); END IF; RETURN NEW; END$$`, demoGateKey))
	mustExec(t, db, `CREATE TRIGGER tt_gate AFTER INSERT ON teacher_availability FOR EACH ROW EXECUTE FUNCTION tt_gate()`)
	var once sync.Once
	release = func() {
		once.Do(func() {
			_, _ = conn.Exec(ctx, `SELECT pg_advisory_unlock($1)`, demoGateKey)
			conn.Release()
		})
	}
	t.Cleanup(release)
	return release
}

// demoAtGate reports that a session waits on the test gate (advisory lock).
func demoAtGate(t *testing.T, db *platform.DB) bool {
	var n int
	_ = db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()
		AND wait_event_type = 'Lock' AND wait_event = 'advisory'`).Scan(&n)
	return n > 0
}

// F1-08a/b: a registration during the demo transaction waits for the lock; a normal email then
// succeeds, a reserved demo email is rejected by users_email_lower_uq. No duplicate demo account.
func TestSeedDemoRegistrationDuringSeed(t *testing.T) {
	for _, c := range []struct {
		label, email string
		want         int
	}{{"normal email", "ortu.biasa@test.local", 201}, {"reserved demo email", seed.DemoParentEmail, 409}} {
		t.Run(c.label, func(t *testing.T) {
			db, url, _ := newDemoDB(t)
			release := gatedDemo(t, db)
			e := newEnvOn(t, db)
			seedCode, seedWG := runSeedAsync(devEnv(url), demoCmd())
			waitFor(t, "demo transaction to hold the users lock and stop at the gate", func() bool { return usersLockHeld(t, db) && demoAtGate(t, db) })

			var regCode int
			var regBody string
			regWG := sync.WaitGroup{}
			regWG.Add(1)
			go func() {
				defer regWG.Done()
				req := httptest.NewRequest("POST", "/api/v1/auth/register/parent", strings.NewReader(`{"name":"Ortu Daftar","email":"`+c.email+`","password":"`+testPassword+`"}`))
				req.Header.Set("Content-Type", "application/json")
				req.RemoteAddr = "10.99.0.1:1234"
				w := httptest.NewRecorder()
				e.h.ServeHTTP(w, req)
				regCode, regBody = w.Code, w.Body.String()
			}()
			waitFor(t, "registration to wait on the users lock", func() bool { return lockWaiters(t, db) > 0 })
			release()
			seedWG.Wait()
			regWG.Wait()
			if *seedCode != seedcmd.ExitOK {
				t.Fatalf("demo seed code %d", *seedCode)
			}
			if regCode != c.want {
				t.Fatalf("registration %d (%s), want %d", regCode, regBody, c.want)
			}
			if c.want == 409 && !strings.Contains(regBody, "EMAIL_TAKEN") {
				t.Fatalf("409 without EMAIL_TAKEN: %s", regBody)
			}
			if reservedEmailRows(t, db) != 2 {
				t.Fatal("reserved demo emails are not exactly one row each")
			}
			var name, role string
			if err := db.Pool.QueryRow(context.Background(), `SELECT name, role FROM users WHERE email = $1`, seed.DemoParentEmail).Scan(&name, &role); err != nil || name != "Orang Tua Demo" || role != "PARENT" {
				t.Fatalf("demo parent row is %s/%s (%v)", name, role, err)
			}
			wantUsers := 3
			if c.want == 201 {
				wantUsers = 4
			}
			if userCount(t, db) != wantUsers {
				t.Fatalf("users %d want %d", userCount(t, db), wantUsers)
			}
		})
	}
}

// F1-08c: two concurrent demo seeds: exactly one succeeds; no advisory lock remains.
func TestSeedDemoConcurrentSeeds(t *testing.T) {
	db, url, _ := newDemoDB(t)
	release := gatedDemo(t, db)
	c1, w1 := runSeedAsync(devEnv(url), demoCmd())
	waitFor(t, "first demo seed to hold the lock and stop at the gate", func() bool { return usersLockHeld(t, db) && demoAtGate(t, db) })
	c2, w2 := runSeedAsync(devEnv(url), demoCmd())
	// The second seed must be blocked behind the first one's transaction-scoped advisory lock.
	waitFor(t, "second demo seed to wait", func() bool {
		var n int
		_ = db.Pool.QueryRow(context.Background(), `SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock'`).Scan(&n)
		return n >= 2
	})
	release()
	w1.Wait()
	w2.Wait()
	codes := []int{*c1, *c2}
	if !((codes[0] == seedcmd.ExitOK && codes[1] == seedcmd.ExitRefused) || (codes[0] == seedcmd.ExitRefused && codes[1] == seedcmd.ExitOK)) {
		t.Fatalf("codes %v, want one success and one refusal", codes)
	}
	if reservedEmailRows(t, db) != 2 || userCount(t, db) != 3 {
		t.Fatal("unexpected rows after concurrent seeds")
	}
	if advisoryLocks(t, db) != 0 {
		t.Fatal("advisory lock left")
	}
}
