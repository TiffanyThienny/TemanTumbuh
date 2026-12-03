package app

import (
	"context"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"sync"
	"testing"

	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/seedcmd"
)

// R-01 (ADR 0015): login vs `seed admin` reset. Login checks the password without a lock, then issues
// its tokens in a transaction that locks the user row (FOR SHARE) and re-checks the stored hash; the
// reset locks the same row (FOR UPDATE), and revokes refresh tokens in the same transaction. No
// session based on the old password may survive a successful reset. Only the embedded test server is
// used; the gates are test-only triggers and advisory locks in a temporary database.

const revokeGateKey int64 = 7770003

// gateRefreshRevoke pauses the next UPDATE of refresh_tokens (the reset's revocation, which runs after
// the reset has locked and updated the Admin row) until the test releases the gate.
func gateRefreshRevoke(t *testing.T, db *platform.DB) (release func()) {
	t.Helper()
	ctx := context.Background()
	conn, err := db.Pool.Acquire(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := conn.Exec(ctx, `SELECT pg_advisory_lock($1)`, revokeGateKey); err != nil {
		t.Fatal(err)
	}
	mustExec(t, db, fmt.Sprintf(`CREATE FUNCTION tt_rv_gate() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN PERFORM pg_advisory_xact_lock(%d); RETURN NEW; END$$`, revokeGateKey))
	mustExec(t, db, `CREATE TRIGGER tt_rv_gate BEFORE UPDATE ON refresh_tokens FOR EACH ROW EXECUTE FUNCTION tt_rv_gate()`)
	var once sync.Once
	release = func() {
		once.Do(func() {
			_, _ = conn.Exec(ctx, `SELECT pg_advisory_unlock($1)`, revokeGateKey)
			conn.Release()
		})
	}
	t.Cleanup(release)
	return release
}

func loginAs(e *env, email, password string) resp {
	return e.do("POST", "/auth/login", "", map[string]any{"email": email, "password": password})
}

// assertSessionDead checks that neither token of a session works any more.
func assertSessionDead(t *testing.T, e *env, label, access, refresh string) {
	t.Helper()
	if r := e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": refresh}); r.Code != 401 {
		t.Fatalf("%s: refresh token still works: HTTP %d %s", label, r.Code, r.Raw)
	}
	if r := e.do("GET", "/me", access, nil); r.Code != 401 {
		t.Fatalf("%s: access token still works: HTTP %d %s", label, r.Code, r.Raw)
	}
}

func tokensOf(r resp) (access, refresh string) {
	tok := r.data()["tokens"].(map[string]any)
	return tok["access_token"].(string), tok["refresh_token"].(string)
}

const resetPassword = "Changed12345"

// R-01 sequential orders, a failed reset, and Parent/Teacher logins.
func TestLoginResetAdminSequential(t *testing.T) {
	const email = "r01.seq@test.local"
	db, e, run := seedAdminForSessions(t, email)

	// A failed reset (forced revocation failure) changes nothing: the old password and session still work.
	old := adminLogin(e, email, seedTestPassword)
	before := readAdminRow(t, db, email)
	mustExec(t, db, `CREATE FUNCTION tt_r01_fail() RETURNS trigger LANGUAGE plpgsql AS $$BEGIN RAISE EXCEPTION 'tt_r01 forced failure'; END$$`)
	mustExec(t, db, `CREATE TRIGGER tt_r01_fail BEFORE UPDATE ON refresh_tokens FOR EACH ROW EXECUTE FUNCTION tt_r01_fail()`)
	if r := run(resetPassword, "-admin-id", old.ID, "-confirm-reset-admin", email); r.code != seedcmd.ExitError {
		t.Fatalf("reset with a failing revocation: %+v", r)
	}
	if readAdminRow(t, db, email) != before {
		t.Fatal("a failed reset left a partial change")
	}
	e.must(loginAs(e, email, seedTestPassword), 200)
	if r := loginAs(e, email, resetPassword); r.Code != 401 {
		t.Fatalf("new password accepted after a failed reset: HTTP %d", r.Code)
	}
	e.must(e.do("GET", "/me", old.Token, nil), 200)
	mustExec(t, db, `DROP TRIGGER tt_r01_fail ON refresh_tokens`)
	mustExec(t, db, `DROP FUNCTION tt_r01_fail()`)

	// 1. A login with the old password that completed before the reset is ended by it.
	early := adminLogin(e, email, seedTestPassword)
	if r := run(resetPassword, "-admin-id", old.ID, "-confirm-reset-admin", email); r.code != seedcmd.ExitOK {
		t.Fatalf("reset: %+v", r)
	}
	assertSessionDead(t, e, "login before reset", early.Token, early.Refresh)
	assertSessionDead(t, e, "older session", old.Token, old.Refresh)
	if n := activeRefreshTokens(t, db, old.ID); n != 0 {
		t.Fatalf("active Admin refresh tokens after reset: %d", n)
	}

	// 2. After the reset, the old password is refused and the new one works (including refresh).
	if r := loginAs(e, email, seedTestPassword); r.Code != 401 || r.errCode() != "INVALID_CREDENTIALS" {
		t.Fatalf("old password after reset: HTTP %d %s", r.Code, r.Raw)
	}
	fresh := adminLogin(e, email, resetPassword)
	e.must(e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": fresh.Refresh}), 200)

	// Parent and Teacher logins and refreshes are unaffected by the new locking.
	for _, role := range []string{"PARENT", "TEACHER"} {
		a := e.register(role)
		r := e.must(loginAs(e, a.Email, testPassword), 200)
		_, refresh := tokensOf(r)
		e.must(e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": refresh}), 200)
		e.must(e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": a.Refresh}), 200)
		if r := loginAs(e, a.Email, "wrong-password"); r.Code != 401 {
			t.Fatalf("%s: wrong password accepted: HTTP %d", role, r.Code)
		}
	}
}

// R-01 concurrent orders, made deterministic with test-only gates.
func TestLoginResetAdminRace(t *testing.T) {
	// The login holds the user row (FOR SHARE) and is paused before inserting its refresh token; the
	// reset must wait for it, then revoke the token that login issued.
	t.Run("login locked first", func(t *testing.T) {
		const email = "r01.loginfirst@test.local"
		db, e, run := seedAdminForSessions(t, email)
		id := readAdminRow(t, db, email).id
		release := gateRefreshInsert(t, db, "BEFORE")

		var wg sync.WaitGroup
		var login resp
		var reset seedRun
		wg.Add(1)
		go func() { defer wg.Done(); login = loginAs(e, email, seedTestPassword) }()
		waitForSession(t, db, "login at the gate", `wait_event_type = 'Lock' AND wait_event = 'advisory'`)
		wg.Add(1)
		go func() {
			defer wg.Done()
			reset = run(resetPassword, "-admin-id", id, "-confirm-reset-admin", email)
		}()
		waitForSession(t, db, "reset blocked by the login", `wait_event_type = 'Lock' AND wait_event IN ('transactionid', 'tuple')`)
		release()
		wg.Wait()
		t.Logf("login locked first: login HTTP %d, reset exit %d %q", login.Code, reset.code, reset.stderr)

		if login.Code != 200 || reset.code != seedcmd.ExitOK {
			t.Fatalf("both must complete, in order (login %d, reset %+v)", login.Code, reset)
		}
		access, refresh := tokensOf(login)
		assertSessionDead(t, e, "login that finished before the reset committed", access, refresh)
		if n := activeRefreshTokens(t, db, id); n != 0 {
			t.Fatalf("active Admin refresh tokens after reset: %d", n)
		}
		adminLogin(e, email, resetPassword)
	})

	// The login has already checked the OLD password, but the reset (paused just before it commits,
	// holding the Admin row) commits before the login can lock the row: the login must be refused.
	t.Run("reset commits after the password check", func(t *testing.T) {
		const email = "r01.resetfirst@test.local"
		db, e, run := seedAdminForSessions(t, email)
		pre := adminLogin(e, email, seedTestPassword) // an active token, so the revocation UPDATE runs
		release := gateRefreshRevoke(t, db)

		var wg sync.WaitGroup
		var login resp
		var reset seedRun
		wg.Add(1)
		go func() {
			defer wg.Done()
			reset = run(resetPassword, "-admin-id", pre.ID, "-confirm-reset-admin", email)
		}()
		waitForSession(t, db, "reset at the gate", `wait_event_type = 'Lock' AND wait_event = 'advisory'`)
		wg.Add(1)
		go func() { defer wg.Done(); login = loginAs(e, email, seedTestPassword) }()
		// The login read the committed (old) hash, its bcrypt check passed, and it now waits for the row.
		waitForSession(t, db, "login blocked by the reset", `wait_event_type = 'Lock' AND wait_event IN ('transactionid', 'tuple')`)
		release()
		wg.Wait()
		t.Logf("reset first: reset exit %d %q, login HTTP %d %s", reset.code, reset.stderr, login.Code, login.Raw)

		if reset.code != seedcmd.ExitOK {
			t.Fatalf("reset: %+v", reset)
		}
		if login.Code != 401 || login.errCode() != "INVALID_CREDENTIALS" {
			t.Fatalf("a login checked against the old password got a session after the reset: HTTP %d %s", login.Code, login.Raw)
		}
		if n := activeRefreshTokens(t, db, pre.ID); n != 0 {
			t.Fatalf("active Admin refresh tokens after reset: %d", n)
		}
		assertSessionDead(t, e, "session from before the reset", pre.Token, pre.Refresh)
		adminLogin(e, email, resetPassword)
	})
}

// R-01 invariant: every statement that bumps token_version is accompanied, in the same file, by a
// revocation of that user's refresh tokens (password change, suspension, Admin reset). A new bump
// without a revocation would reopen R-01, because refresh does not compare token_version (P-01).
// Every non-test Go file under backend/internal and backend/cmd is scanned (review L-1).
func TestTokenVersionBumpsRevokeRefreshTokens(t *testing.T) {
	var files []string
	for _, root := range []string{"..", "../../cmd"} {
		if err := filepath.WalkDir(root, func(p string, d fs.DirEntry, err error) error {
			if err != nil {
				return err
			}
			if !d.IsDir() && strings.HasSuffix(p, ".go") && !strings.HasSuffix(p, "_test.go") {
				files = append(files, p)
			}
			return nil
		}); err != nil {
			t.Fatal(err)
		}
	}
	if len(files) < 20 {
		t.Fatalf("only %d source files found; the scan roots are wrong", len(files))
	}
	total := 0
	for _, path := range files {
		src := readSource(t, path)
		bumps := countMatches(src, `token_version\s*=\s*token_version\s*\+\s*1`)
		revokes := countMatches(src, `UPDATE refresh_tokens SET revoked_at\s*=\s*now\(\) WHERE user_id\s*=\s*\$1 AND revoked_at IS NULL`)
		total += bumps
		if bumps > revokes {
			t.Fatalf("%s: %d token_version bumps but only %d refresh-token revocations", path, bumps, revokes)
		}
	}
	if total != 3 {
		t.Fatalf("expected exactly 3 token_version bumps (password change, suspension, Admin reset), found %d: re-audit R-01", total)
	}
}

func readSource(t *testing.T, path string) string {
	t.Helper()
	b, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	return string(b)
}

func countMatches(src, pattern string) int {
	return len(regexp.MustCompile(pattern).FindAllStringIndex(src, -1))
}
