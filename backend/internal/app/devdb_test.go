package app

import (
	"context"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"testing"

	embeddedpostgres "github.com/fergusstrange/embedded-postgres"
	"github.com/google/uuid"

	"github.com/temantumbuh/backend/internal/platform"
)

// F1-22 (K8): CheckDataDir is read-only and refuses any non-empty pgdata without PG_VERSION 16.
// Only temporary folders are used; no PostgreSQL is started.
func TestCheckDataDir(t *testing.T) {
	root := t.TempDir()
	write := func(rel, content string) {
		p := filepath.Join(root, rel)
		if err := os.MkdirAll(filepath.Dir(p), 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(p, []byte(content), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	listing := func(dir string) string {
		var names []string
		_ = filepath.Walk(dir, func(p string, info os.FileInfo, err error) error {
			if err == nil {
				names = append(names, fmt.Sprintf("%s:%d", p, info.Size()))
			}
			return nil
		})
		return strings.Join(names, "|")
	}

	if st, err := platform.CheckDataDir(filepath.Join(root, "absent"), "16"); err != nil || st != platform.DataDirNew {
		t.Fatalf("absent: %s %v", st, err)
	}
	if err := os.MkdirAll(filepath.Join(root, "empty"), 0o755); err != nil {
		t.Fatal(err)
	}
	if st, err := platform.CheckDataDir(filepath.Join(root, "empty"), "16"); err != nil || st != platform.DataDirNew {
		t.Fatalf("empty: %s %v", st, err)
	}
	// F-02: only the exact bytes "16" or "16\n" are reused.
	for dir, content := range map[string]string{"v16": "16\n", "v16nonl": "16"} {
		write(dir+"/PG_VERSION", content)
		write(dir+"/base/1/data", "x")
		if st, err := platform.CheckDataDir(filepath.Join(root, dir), "16"); err != nil || st != platform.DataDirReuse {
			t.Fatalf("%s (%q): %s %v", dir, content, st, err)
		}
	}
	refused := map[string]func(){
		"v18":        func() { write("v18/PG_VERSION", "18\n"); write("v18/base/1/data", "keep") },
		"noversion":  func() { write("noversion/base/1/data", "keep") },
		"badversion": func() { write("badversion/PG_VERSION", "garbage"); write("badversion/global/x", "keep") },
		"versiondir": func() {
			if err := os.MkdirAll(filepath.Join(root, "versiondir", "PG_VERSION"), 0o755); err != nil {
				t.Fatal(err)
			}
			write("versiondir/base/1/data", "keep")
		},
	}
	for i, content := range pgVersionRefused {
		dir := fmt.Sprintf("refused%02d", i)
		content := content
		refused[dir] = func() { write(dir+"/PG_VERSION", content); write(dir+"/base/1/data", "keep") }
	}
	for dir, mk := range refused {
		mk()
		before := listing(filepath.Join(root, dir))
		if _, err := platform.CheckDataDir(filepath.Join(root, dir), "16"); err == nil {
			t.Fatalf("%s accepted", dir)
		}
		if listing(filepath.Join(root, dir)) != before {
			t.Fatalf("%s: the check changed the folder", dir)
		}
	}
	write("afile", "x")
	if _, err := platform.CheckDataDir(filepath.Join(root, "afile"), "16"); err == nil {
		t.Fatal("a file was accepted as pgdata")
	}
	// The refusal shows the raw content, so a hidden "\r" is visible.
	if _, err := platform.CheckDataDir(filepath.Join(root, "refused00"), "16"); err == nil || !strings.Contains(err.Error(), `"16\r\n"`) {
		t.Fatalf("refusal does not show the raw content: %v", err)
	}
}

// pgVersionRefused are PG_VERSION contents that CheckDataDir must refuse (F-02). The first entry is
// the CRLF case checked for its message above.
var pgVersionRefused = []string{"16\r\n", "16 \n", " 16\n", "\t16\n", "16\r", "16\n\n", "", "1\n", "16.9\n", "\xEF\xBB\xBF16\n", "17\n", "garbage"}

// libraryWouldReuse copies embedded-postgres v1.34.0 dataDirIsValid for a readable PG_VERSION.
func libraryWouldReuse(raw string) bool {
	return strings.HasPrefix(string(embeddedpostgres.V16), strings.TrimSuffix(raw, "\n"))
}

// F-02: every folder CheckDataDir reuses is also reused by the library (so Start never wipes it).
// Pure file checks; no PostgreSQL is started.
func TestCheckDataDirMatchesLibrary(t *testing.T) {
	if !strings.HasPrefix(string(embeddedpostgres.V16), "16.") {
		t.Fatalf("embeddedpostgres.V16 = %q; re-audit CheckDataDir against the library", embeddedpostgres.V16)
	}
	root := t.TempDir()
	corpus := append([]string{"16", "16\n"}, pgVersionRefused...)
	reused := 0
	for i, raw := range corpus {
		dir := filepath.Join(root, fmt.Sprintf("c%02d", i))
		if err := os.MkdirAll(dir, 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(filepath.Join(dir, "PG_VERSION"), []byte(raw), 0o644); err != nil {
			t.Fatal(err)
		}
		st, err := platform.CheckDataDir(dir, "16")
		if err == nil && st == platform.DataDirReuse {
			reused++
			if !libraryWouldReuse(raw) {
				t.Fatalf("CheckDataDir reuses %q but the library would wipe the folder", raw)
			}
		}
	}
	if reused != 2 {
		t.Fatalf("reused %d contents, want exactly 2 (\"16\" and \"16\\n\")", reused)
	}
}

// F-02: devstack checks the data directory and exits before the embedded server is created or started.
func TestDevstackChecksDataDirFirst(t *testing.T) {
	b, err := os.ReadFile("../../cmd/devstack/main.go")
	if err != nil {
		t.Fatal(err)
	}
	src := string(b)
	check := strings.Index(src, "platform.CheckDataDir(")
	exit := strings.Index(src[max(check, 0):], "os.Exit(1)")
	newDB := strings.Index(src, "embeddedpostgres.NewDatabase(")
	start := strings.Index(src, "pg.Start()")
	if check < 0 || exit < 0 || newDB < 0 || start < 0 || !(check+exit < newDB && newDB < start) {
		t.Fatalf("cmd/devstack/main.go must call CheckDataDir and exit on error before NewDatabase and Start (check %d, exit %d, new %d, start %d)", check, check+exit, newDB, start)
	}
	if strings.Count(src, "pg.Start()") != 1 {
		t.Fatal("cmd/devstack/main.go must start the embedded server exactly once")
	}
}

// clusterIdentity reads the embedded cluster's real identity (the expected values for a positive case).
func clusterIdentity(t *testing.T) platform.ClusterIdentity {
	t.Helper()
	var dir, p string
	if err := testDB.Pool.QueryRow(context.Background(), `SELECT current_setting('data_directory'), current_setting('port')`).Scan(&dir, &p); err != nil {
		t.Fatal(err)
	}
	return platform.ClusterIdentity{DataDir: dir, Port: p, Major: 16}
}

func databaseNames(t *testing.T) string {
	t.Helper()
	var s string
	if err := testDB.Pool.QueryRow(context.Background(), `SELECT string_agg(datname, ',' ORDER BY datname) FROM pg_database`).Scan(&s); err != nil {
		t.Fatal(err)
	}
	return s
}

func dropDB(name string) {
	_, _ = testDB.Pool.Exec(context.Background(), `DROP DATABASE IF EXISTS `+name+` WITH (FORCE)`)
}

// F1-19 (E1, K5): EnsureDevDatabase on the embedded cluster with random names; devstack is never run.
func TestEnsureDevDatabase(t *testing.T) {
	ctx := context.Background()
	want := clusterIdentity(t)
	name := "tt_dev_" + strings.ReplaceAll(uuid.NewString()[:8], "-", "")
	t.Cleanup(func() { dropDB(name) })

	// Identity mismatches create nothing.
	before := databaseNames(t)
	for label, bad := range map[string]platform.ClusterIdentity{
		"data_directory": {DataDir: filepath.Join(os.TempDir(), "not-the-cluster"), Port: want.Port, Major: 16},
		"port":           {DataDir: want.DataDir, Port: "5432", Major: 16},
		"version":        {DataDir: want.DataDir, Port: want.Port, Major: 17},
	} {
		if _, err := platform.EnsureDevDatabase(ctx, testDB, bad, name, true); err == nil {
			t.Fatalf("%s mismatch accepted", label)
		}
	}
	for _, bad := range []string{"Bad-Name", "x; DROP DATABASE postgres", "", strings.Repeat("a", 64)} {
		if _, err := platform.EnsureDevDatabase(ctx, testDB, want, bad, true); err == nil {
			t.Fatalf("invalid name %q accepted", bad)
		}
	}
	if databaseNames(t) != before {
		t.Fatal("a refused call created a database")
	}

	// -ensure-dev-db=false and absent: nothing created.
	if st, err := platform.EnsureDevDatabase(ctx, testDB, want, name, false); err != nil || st != platform.DevDBMissing {
		t.Fatalf("missing without create: %s %v", st, err)
	}
	if databaseNames(t) != before {
		t.Fatal("create=false created a database")
	}

	// Absent: exactly one new UTF8 database.
	if st, err := platform.EnsureDevDatabase(ctx, testDB, want, name, true); err != nil || st != platform.DevDBCreated {
		t.Fatalf("create: %s %v", st, err)
	}
	after := databaseNames(t)
	if len(strings.Split(after, ",")) != len(strings.Split(before, ","))+1 || !strings.Contains(after, name) {
		t.Fatalf("pg_database before %q after %q", before, after)
	}
	var enc string
	if err := testDB.Pool.QueryRow(ctx, `SELECT pg_encoding_to_char(encoding) FROM pg_database WHERE datname = $1`, name).Scan(&enc); err != nil || enc != "UTF8" {
		t.Fatalf("encoding %s %v", enc, err)
	}
	// Exists and UTF8: no change.
	if st, err := platform.EnsureDevDatabase(ctx, testDB, want, name, true); err != nil || st != platform.DevDBReady {
		t.Fatalf("ready: %s %v", st, err)
	}
	if databaseNames(t) != after {
		t.Fatal("ready changed pg_database")
	}

	// Exists but LATIN1: stop, untouched.
	latin := "tt_dev_latin_" + strings.ReplaceAll(uuid.NewString()[:8], "-", "")
	t.Cleanup(func() { dropDB(latin) })
	mustExec(t, testDB, `CREATE DATABASE `+latin+` TEMPLATE template0 ENCODING 'LATIN1' LC_COLLATE 'C' LC_CTYPE 'C'`)
	if _, err := platform.EnsureDevDatabase(ctx, testDB, want, latin, true); !errors.Is(err, platform.ErrDevDBNotUTF8) {
		t.Fatalf("latin1: %v", err)
	}
	if err := testDB.Pool.QueryRow(ctx, `SELECT pg_encoding_to_char(encoding) FROM pg_database WHERE datname = $1`, latin).Scan(&enc); err != nil || enc != "LATIN1" {
		t.Fatalf("latin1 changed: %s %v", enc, err)
	}

	// CREATE fails (role without CREATEDB but able to read settings): stop, no retry, nothing created.
	role := "tt_nocreate_" + strings.ReplaceAll(uuid.NewString()[:8], "-", "")
	mustExec(t, testDB, `CREATE ROLE `+role+` LOGIN NOCREATEDB PASSWORD 'nocreate123'`)
	t.Cleanup(func() { _, _ = testDB.Pool.Exec(context.Background(), `DROP ROLE IF EXISTS `+role) })
	mustExec(t, testDB, `GRANT pg_read_all_settings TO `+role)
	limited := openTestDatabase(t, testDatabaseURL("postgres", role, "nocreate123"))
	other := "tt_dev_denied_" + strings.ReplaceAll(uuid.NewString()[:8], "-", "")
	t.Cleanup(func() { dropDB(other) })
	beforeDenied := databaseNames(t)
	if _, err := platform.EnsureDevDatabase(ctx, limited, want, other, true); err == nil || !strings.Contains(err.Error(), "42501") || !strings.Contains(err.Error(), "nothing was retried") {
		t.Fatalf("permission failure: %v", err)
	}
	if databaseNames(t) != beforeDenied {
		t.Fatal("a failed create left a database")
	}
}

// F1-20 (D5): the test URL guard accepts only the embedded server.
func TestEmbeddedURLGuard(t *testing.T) {
	ok := []string{testDatabaseURL("x", "postgres", "postgres"), "postgres://u:p@127.0.0.1:55432/x?sslmode=disable&search_path=other"}
	bad := []string{"postgres://postgres:postgres@localhost:5432/temantumbuh_utf8", "postgres://postgres:postgres@localhost:5433/postgres",
		"postgres://u:p@localhost/x", "postgres://u:p@db.example.com:55432/x", "postgres://u:p@10.0.0.1:55432/x", "::bad::"}
	for _, u := range ok {
		if err := checkEmbeddedURL(u); err != nil {
			t.Fatalf("%s refused: %v", u, err)
		}
	}
	for _, u := range bad {
		if checkEmbeddedURL(u) == nil {
			t.Fatalf("%s accepted", u)
		}
	}
}
