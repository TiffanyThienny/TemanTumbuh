package app

import (
	"bytes"
	"context"
	"crypto/rand"
	"encoding/hex"
	"fmt"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"testing"
	"time"
)

// F1-17 (D1): the real cmd/api binary, started as a subprocess with an environment built from
// scratch (nothing inherited), against databases of the embedded PostgreSQL only. It must refuse
// incompatible schemas without changing them and serve /health on a MANAGED UTF8 database.

var (
	apiBinOnce sync.Once
	apiBin     string
	apiBinErr  error
	apiBinDir  string
)

func buildAPIBinary(t *testing.T) string {
	t.Helper()
	apiBinOnce.Do(func() {
		dir, err := os.MkdirTemp("", apiBinPrefix)
		if err != nil {
			apiBinErr = err
			return
		}
		apiBinDir = dir // removed by TestMain after the run (BUG-TT-019-01)
		name := "tt-api-under-test"
		if runtime.GOOS == "windows" {
			name += ".exe"
		}
		apiBin = filepath.Join(dir, name)
		cmd := exec.Command("go", "build", "-o", apiBin, "./cmd/api")
		cmd.Dir = filepath.Join("..", "..")
		cmd.Env = append(os.Environ(), "GOPROXY=off") // build only; the binary never inherits this
		if out, err := cmd.CombinedOutput(); err != nil {
			apiBinErr = fmt.Errorf("go build ./cmd/api: %v\n%s", err, out)
		}
	})
	if apiBinErr != nil {
		t.Fatal(apiBinErr)
	}
	return apiBin
}

func freeLocalPort(t *testing.T) int {
	t.Helper()
	l, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer l.Close()
	return l.Addr().(*net.TCPAddr).Port
}

// apiEnv is the complete environment of the subprocess. Only these keys exist.
func apiEnv(t *testing.T, dbURL string, httpPort int) []string {
	t.Helper()
	if err := checkEmbeddedURL(dbURL); err != nil {
		t.Fatal(err)
	}
	secret := make([]byte, 32)
	_, _ = rand.Read(secret)
	tmp := t.TempDir()
	env := []string{
		"DATABASE_URL=" + dbURL,
		"APP_ENV=test",
		"JWT_SECRET=" + hex.EncodeToString(secret),
		fmt.Sprintf("HTTP_ADDR=127.0.0.1:%d", httpPort),
		"WORKERS_ENABLED=false",
		"STORAGE_DIR=" + filepath.Join(tmp, "storage"),
		"REDIS_URL=",
		"MONGO_URI=",
		"MIDTRANS_SERVER_KEY=",
		"MIDTRANS_CLIENT_KEY=",
		"FCM_CREDENTIALS_FILE=",
		"TEMP=" + tmp,
		"TMP=" + tmp,
	}
	if runtime.GOOS == "windows" {
		env = append(env, "SYSTEMROOT="+os.Getenv("SYSTEMROOT"))
	}
	return env
}

var allowedAPIEnvKeys = map[string]bool{"DATABASE_URL": true, "APP_ENV": true, "JWT_SECRET": true, "HTTP_ADDR": true, "WORKERS_ENABLED": true,
	"STORAGE_DIR": true, "REDIS_URL": true, "MONGO_URI": true, "MIDTRANS_SERVER_KEY": true, "MIDTRANS_CLIENT_KEY": true,
	"FCM_CREDENTIALS_FILE": true, "TEMP": true, "TMP": true, "SYSTEMROOT": true}

// lockedBuffer is written by the subprocess pipes and read by the test concurrently.
type lockedBuffer struct {
	mu sync.Mutex
	b  bytes.Buffer
}

func (l *lockedBuffer) Write(p []byte) (int, error) {
	l.mu.Lock()
	defer l.mu.Unlock()
	return l.b.Write(p)
}
func (l *lockedBuffer) String() string { l.mu.Lock(); defer l.mu.Unlock(); return l.b.String() }

type apiProc struct {
	out      *lockedBuffer
	finished chan struct{} // closed after the process has been reaped
	err      error         // valid after finished is closed
}

// startAPI starts the binary and guarantees it is killed and reaped when the test ends.
func startAPI(t *testing.T, env []string) *apiProc {
	t.Helper()
	for _, kv := range env {
		if k := strings.SplitN(kv, "=", 2)[0]; !allowedAPIEnvKeys[k] {
			t.Fatalf("unexpected env key %s", k)
		}
	}
	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	cmd := exec.CommandContext(ctx, buildAPIBinary(t))
	cmd.Env = env
	p := &apiProc{out: &lockedBuffer{}, finished: make(chan struct{})}
	cmd.Stdout, cmd.Stderr = p.out, p.out
	if err := cmd.Start(); err != nil {
		cancel()
		t.Fatal(err)
	}
	go func() { p.err = cmd.Wait(); close(p.finished) }()
	t.Cleanup(func() {
		_ = cmd.Process.Kill()
		select {
		case <-p.finished:
		case <-time.After(10 * time.Second):
			t.Errorf("api subprocess %d still running after kill", cmd.Process.Pid)
		}
		cancel()
	})
	return p
}

func TestAPIStartupProcess(t *testing.T) {
	t.Setenv("TT_SENTINEL", "must-not-reach-the-subprocess")
	if env := apiEnv(t, testDatabaseURL("x", "postgres", "postgres"), 1); strings.Contains(strings.Join(env, "\n"), "TT_SENTINEL") {
		t.Fatal("the subprocess environment inherits from the test process")
	}
	// The URL guard refuses non-embedded targets before any process starts.
	for _, bad := range []string{"postgres://postgres:postgres@localhost:5432/temantumbuh_utf8", "postgres://postgres:postgres@127.0.0.1:5433/x", "postgres://u:p@db.example.com:55432/x"} {
		if checkEmbeddedURL(bad) == nil {
			t.Fatalf("guard accepted %s", bad)
		}
	}

	refusals := map[string]func() string{
		"NEW": func() string { _, url := newTestDatabase(t, "UTF8"); return url },
		"MISMATCH": func() string {
			_, url, db := managedTestDatabase(t)
			mustExec(t, db, `INSERT INTO schema_migrations(version) VALUES ('0099_unknown')`)
			return url
		},
		"LATIN1": func() string {
			_, url := newTestDatabase(t, "LATIN1")
			db := openTestDatabase(t, url)
			mustExec(t, db, `CREATE TABLE schema_migrations (version text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())`)
			mustExec(t, db, `INSERT INTO schema_migrations(version) VALUES ('0001_init')`)
			mustExec(t, db, `CREATE TABLE users (id uuid PRIMARY KEY)`)
			return url
		},
	}
	for label, mk := range refusals {
		url := mk()
		db := openTestDatabase(t, url)
		before := catalogSnapshot(t, db)
		p := startAPI(t, apiEnv(t, url, freeLocalPort(t)))
		select {
		case <-p.finished:
			if p.err == nil {
				t.Fatalf("%s: the API exited 0\n%s", label, p.out)
			}
		case <-time.After(45 * time.Second):
			t.Fatalf("%s: the API did not refuse in time\n%s", label, p.out)
		}
		if s := p.out.String(); !strings.Contains(s, "refusing") && !strings.Contains(s, "never migrates") && !strings.Contains(s, "not UTF8") {
			t.Fatalf("%s: unclear refusal message:\n%s", label, s)
		}
		if catalogSnapshot(t, db) != before {
			t.Fatalf("%s: the API changed the database", label)
		}
	}

	// MANAGED + UTF8: the API starts and serves /health, then is stopped.
	_, url, _ := managedTestDatabase(t)
	port := freeLocalPort(t)
	p := startAPI(t, apiEnv(t, url, port))
	client := &http.Client{Timeout: 2 * time.Second}
	deadline := time.Now().Add(45 * time.Second)
	for {
		select {
		case <-p.finished:
			t.Fatalf("the API exited early: %v\n%s", p.err, p.out)
		default:
		}
		resp, err := client.Get(fmt.Sprintf("http://127.0.0.1:%d/api/v1/health", port))
		if err == nil {
			resp.Body.Close()
			if resp.StatusCode == 200 {
				break
			}
		}
		if time.Now().After(deadline) {
			t.Fatalf("no /health answer\n%s", p.out)
		}
		time.Sleep(200 * time.Millisecond)
	}
	if !strings.Contains(p.out.String(), "schema ok") {
		t.Fatalf("startup log lacks the schema check:\n%s", p.out)
	}
}
