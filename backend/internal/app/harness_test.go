package app

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"mime/multipart"
	"net/http"
	"net/http/httptest"
	neturl "net/url"
	"os"
	"path/filepath"
	"regexp"
	goruntime "runtime"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/alicebob/miniredis/v2"
	embeddedpostgres "github.com/fergusstrange/embedded-postgres"
	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/redis/go-redis/v9"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/config"
	"github.com/temantumbuh/backend/internal/learning"
	"github.com/temantumbuh/backend/internal/mail"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/payment"
	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/seed"
	"github.com/temantumbuh/backend/migrations"
)

const testServerKey = "SB-Mid-server-TESTKEY"

type notifyPushMessage = notify.PushMessage

var errInvalidTokenForTest = notify.ErrInvalidToken

var (
	testDB  *platform.DB
	testMR  *miniredis.Miniredis
	counter atomic.Int64
)

// testPGPort is the embedded PostgreSQL port. Tests never connect to any other server.
const testPGPort = 55432

// newTestDatabase creates an empty database inside the embedded PostgreSQL (never a local server)
// and drops it when the test ends. encoding is "UTF8" or another server encoding such as "LATIN1".
func newTestDatabase(t *testing.T, encoding string) (name, url string) {
	t.Helper()
	name = fmt.Sprintf("tt_t_%d_%s", counter.Add(1), strings.ReplaceAll(uuid.NewString()[:8], "-", ""))
	ctx := context.Background()
	if _, err := testDB.Pool.Exec(ctx, fmt.Sprintf(`CREATE DATABASE %s TEMPLATE template0 ENCODING '%s' LC_COLLATE 'C' LC_CTYPE 'C'`, name, encoding)); err != nil {
		t.Fatalf("create test database: %v", err)
	}
	t.Cleanup(func() { _, _ = testDB.Pool.Exec(context.Background(), `DROP DATABASE IF EXISTS `+name+` WITH (FORCE)`) })
	return name, testDatabaseURL(name, "postgres", "postgres")
}

func testDatabaseURL(name, user, password string) string {
	return fmt.Sprintf("postgres://%s:%s@localhost:%d/%s?sslmode=disable", user, password, testPGPort, name)
}

// checkEmbeddedURL refuses any database URL that does not point at the embedded test server
// (localhost or 127.0.0.1, port 55432). Every test connection and subprocess goes through it (D5).
func checkEmbeddedURL(raw string) error {
	u, err := neturl.Parse(raw)
	if err != nil {
		return fmt.Errorf("unparsable test URL: %w", err)
	}
	host := u.Hostname()
	if (host != "localhost" && host != "127.0.0.1") || u.Port() != fmt.Sprint(testPGPort) {
		return fmt.Errorf("test URL %s://%s is not the embedded PostgreSQL localhost:%d", u.Scheme, u.Host, testPGPort)
	}
	return nil
}

// newNamedTestDatabase creates a database with an exact name inside the embedded PostgreSQL
// (e.g. temantumbuh_demo for the demo seed tests) and drops it when the test ends.
func newNamedTestDatabase(t *testing.T, name string) string {
	t.Helper()
	ctx := context.Background()
	_, _ = testDB.Pool.Exec(ctx, `DROP DATABASE IF EXISTS `+name+` WITH (FORCE)`)
	if _, err := testDB.Pool.Exec(ctx, `CREATE DATABASE `+name+` TEMPLATE template0 ENCODING 'UTF8' LC_COLLATE 'C' LC_CTYPE 'C'`); err != nil {
		t.Fatalf("create %s: %v", name, err)
	}
	t.Cleanup(func() { _, _ = testDB.Pool.Exec(context.Background(), `DROP DATABASE IF EXISTS `+name+` WITH (FORCE)`) })
	return testDatabaseURL(name, "postgres", "postgres")
}

// testMigrateRequest is the gate request for a test database on the embedded server: its exact name,
// the embedded port, APP_ENV=test and the existing-data confirmation by name. Tests migrate only
// through this gate, like `seed migrate` (F-07/F-08).
func testMigrateRequest(t *testing.T, db *platform.DB) platform.MigrateRequest {
	t.Helper()
	var name string
	if err := db.Pool.QueryRow(context.Background(), `SELECT current_database()`).Scan(&name); err != nil {
		t.Fatal(err)
	}
	return platform.MigrateRequest{Input: platform.GateInput{ExpectDB: name, ExpectPort: fmt.Sprint(testPGPort), AppEnv: "test"}, Confirm: name}
}

// openTestDatabase opens a pool on a test database and closes it when the test ends
// (registered after newTestDatabase, so it runs before the DROP).
func openTestDatabase(t *testing.T, url string) *platform.DB {
	t.Helper()
	if err := checkEmbeddedURL(url); err != nil {
		t.Fatal(err)
	}
	db, err := platform.OpenDB(context.Background(), url)
	if err != nil {
		t.Fatalf("open test database: %v", err)
	}
	t.Cleanup(db.Close)
	return db
}

// TestMain starts a real PostgreSQL 16 (embedded) once for the package, applies migrations and
// reference seeds. Set TT_TEST_PG_CACHE to reuse the downloaded binaries.
func TestMain(m *testing.M) {
	gin.SetMode(gin.TestMode)
	cache := os.Getenv("TT_TEST_PG_CACHE")
	if cache == "" {
		cache = filepath.Join(os.TempDir(), "tt-embedded-pg-cache")
	}
	runtime, err := os.MkdirTemp("", testRuntimePrefix)
	if err != nil {
		fmt.Fprintln(os.Stderr, "embedded postgres runtime dir:", err)
		os.Exit(1)
	}
	port := uint32(testPGPort)
	pg := embeddedpostgres.NewDatabase(embeddedpostgres.DefaultConfig().Port(port).Version(embeddedpostgres.V16).
		RuntimePath(runtime).CachePath(cache).Logger(io.Discard).StartTimeout(2 * time.Minute))
	if err := pg.Start(); err != nil {
		fmt.Fprintln(os.Stderr, "embedded postgres:", err)
		removeTestTempDir(runtime, testRuntimePrefix)
		os.Exit(1)
	}
	code := func() int {
		defer pg.Stop()
		ctx := context.Background()
		// The shared test database is a UTF8 database of its own: the cluster's "postgres" database uses
		// the OS default encoding (WIN1252 on Windows), which the migration gate refuses (ADR 0015).
		boot, err := platform.OpenDB(ctx, fmt.Sprintf("postgres://postgres:postgres@localhost:%d/postgres?sslmode=disable", port))
		if err != nil {
			fmt.Fprintln(os.Stderr, err)
			return 1
		}
		_, err = boot.Pool.Exec(ctx, `CREATE DATABASE `+harnessDatabase+` TEMPLATE template0 ENCODING 'UTF8' LC_COLLATE 'C' LC_CTYPE 'C'`)
		boot.Close()
		if err != nil {
			fmt.Fprintln(os.Stderr, "create test database:", err)
			return 1
		}
		db, err := platform.OpenDB(ctx, testDatabaseURL(harnessDatabase, "postgres", "postgres"))
		if err != nil {
			fmt.Fprintln(os.Stderr, err)
			return 1
		}
		defer db.Close()
		// The same gate as `seed migrate`: explicit target (that database, port 55432) and
		// APP_ENV=test, re-checked under the migration lock.
		req := platform.MigrateRequest{Input: platform.GateInput{ExpectDB: harnessDatabase, ExpectPort: fmt.Sprint(port), AppEnv: "test"}}
		if _, err := db.Migrate(ctx, migrations.FS, req); err != nil {
			fmt.Fprintln(os.Stderr, "migrate:", err)
			return 1
		}
		if err := seed.Reference(ctx, db); err != nil {
			fmt.Fprintln(os.Stderr, "seed:", err)
			return 1
		}
		if _, err := seed.CreateAdmin(ctx, db, "Root Admin", "root.admin@test.local", "rootpass123"); err != nil {
			fmt.Fprintln(os.Stderr, "admin:", err)
			return 1
		}
		testDB = db
		testMR, _ = miniredis.Run()
		defer testMR.Close()
		return m.Run()
	}()
	// BUG-TT-019-01: remove this run's own temporary folders after the server has stopped (the
	// deferred pg.Stop above has run). Only the folders created by this process are removed.
	removeTestTempDir(runtime, testRuntimePrefix)
	if apiBinDir != "" {
		removeTestTempDir(apiBinDir, apiBinPrefix)
	}
	os.Exit(code)
}

const (
	harnessDatabase   = "tt_harness"        // shared UTF8 test database (testDB) in the embedded cluster
	testRuntimePrefix = "tt-pg-runtime"     // embedded PostgreSQL binaries and data of one test run
	apiBinPrefix      = "tt-api-under-test" // the cmd/api binary built by TestAPIStartupProcess
)

// removeTestTempDir deletes dir only if it is a direct child of the OS temp directory whose name
// starts with prefix, i.e. a folder this test process created with os.MkdirTemp("", prefix).
// Anything else is left alone and reported. Failures are reported, never fatal.
func removeTestTempDir(dir, prefix string) bool {
	if !isOwnTestTempDir(dir, prefix) {
		fmt.Fprintf(os.Stderr, "cleanup: %q is not a %s* folder directly under %q; left in place\n", dir, prefix, os.TempDir())
		return false
	}
	if err := os.RemoveAll(dir); err != nil {
		fmt.Fprintf(os.Stderr, "cleanup: could not remove %s: %v\n", dir, err)
		return false
	}
	return true
}

// BUG-TT-019-01: the cleanup removes only a folder this process created directly under the OS temp
// directory with the expected prefix. The refused cases are checked without creating anything there.
func TestRemoveTestTempDirGuard(t *testing.T) {
	own, err := os.MkdirTemp("", testRuntimePrefix)
	if err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(own, "PG_VERSION"), []byte("16\n"), 0o644); err != nil {
		t.Fatal(err)
	}
	if !removeTestTempDir(own, testRuntimePrefix) {
		t.Fatal("own temp folder not removed")
	}
	if _, err := os.Stat(own); !os.IsNotExist(err) {
		t.Fatalf("own temp folder still exists: %v", err)
	}
	nested := filepath.Join(t.TempDir(), testRuntimePrefix+"123")
	if err := os.Mkdir(nested, 0o755); err != nil {
		t.Fatal(err)
	}
	if removeTestTempDir(nested, testRuntimePrefix) {
		t.Fatal("a folder that is not directly under the temp directory was removed")
	}
	if _, err := os.Stat(nested); err != nil {
		t.Fatalf("refused folder was changed: %v", err)
	}
	tmp := os.TempDir()
	for _, p := range []string{
		"", testRuntimePrefix + "1",
		filepath.Join(tmp, testRuntimePrefix),          // the bare prefix, not a MkdirTemp name
		filepath.Join(tmp, "other-folder"),             // another program's folder
		filepath.Join(tmp, apiBinPrefix+"1"),           // the other prefix
		filepath.Join(tmp, testRuntimePrefix+"1", "x"), // a child of a runtime folder
		filepath.Join(tmp, testRuntimePrefix+"1", "..", ".."),
		tmp,
	} {
		if isOwnTestTempDir(p, testRuntimePrefix) {
			t.Fatalf("%q accepted for cleanup", p)
		}
	}
}

func isOwnTestTempDir(dir, prefix string) bool {
	if dir == "" || !filepath.IsAbs(dir) {
		return false
	}
	clean := filepath.Clean(dir)
	parent, base := filepath.Dir(clean), filepath.Base(clean)
	tmp := filepath.Clean(os.TempDir())
	sameParent := parent == tmp
	if goruntime.GOOS == "windows" {
		sameParent = strings.EqualFold(parent, tmp)
	}
	return sameParent && strings.HasPrefix(base, prefix) && len(base) > len(prefix)
}

type env struct {
	t      *testing.T
	srv    *Server
	h      http.Handler
	pay    *payment.Mock
	store  *learning.Memory
	pusher *fakePusher
	mailer *fakeMailer
}

// testPassword satisfies the TT-034 password policy (and the old one, for seeded accounts).
const testPassword = "Rahasia#2026"

// fakeMailer captures verification emails instead of sending them (TT-034).
type fakeMailer struct {
	mu   sync.Mutex
	sent []mail.Message
	fail bool
}

func (f *fakeMailer) Configured() bool { return true }
func (f *fakeMailer) Send(_ context.Context, m mail.Message) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.fail {
		return fmt.Errorf("smtp status 451")
	}
	f.sent = append(f.sent, m)
	return nil
}

var sixDigits = regexp.MustCompile(`\b\d{6}\b`)

// lastCode returns the code of the last email sent to `to` ("" when none) and how many were sent.
func (f *fakeMailer) lastCode(to string) (string, int) {
	f.mu.Lock()
	defer f.mu.Unlock()
	code, n := "", 0
	for _, m := range f.sent {
		if strings.EqualFold(m.To, to) {
			code, n = sixDigits.FindString(m.Text), n+1
		}
	}
	return code, n
}

type fakePusher struct {
	configured bool
	sent       []string
	invalid    map[string]bool
	transient  bool
}

func (f *fakePusher) Configured() bool { return f.configured }
func (f *fakePusher) Send(_ context.Context, token string, _ notifyPushMessage) error {
	if f.invalid[token] {
		return errInvalidTokenForTest
	}
	if f.transient {
		return fmt.Errorf("fcm http 503")
	}
	f.sent = append(f.sent, token)
	return nil
}

func newEnv(t *testing.T) *env {
	t.Helper()
	return newEnvOn(t, testDB)
}

// newEnvOn builds the same test server on another database of the embedded PostgreSQL.
func newEnvOn(t *testing.T, db *platform.DB) *env {
	t.Helper()
	cfg := &config.Config{Env: "test", JWTSecret: strings.Repeat("s", 40), AccessTokenTTL: 15 * time.Minute, RefreshTokenTTL: 24 * time.Hour,
		CORSOrigins: []string{"http://localhost:3000"}, PublicBaseURL: "http://api.test", PaymentExpiryMinutes: 30}
	st, err := platform.NewLocalStorage(t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	rdb := redis.NewClient(&redis.Options{Addr: testMR.Addr(), MaxRetries: -1, DialTimeout: 200 * time.Millisecond, ReadTimeout: 200 * time.Millisecond})
	t.Cleanup(func() { _ = rdb.Close() })
	log := slog.New(slog.NewTextHandler(io.Discard, nil))
	pay := payment.NewMock(testServerKey)
	store := learning.NewMemory()
	pusher := &fakePusher{invalid: map[string]bool{}}
	mailer := &fakeMailer{}
	srv := &Server{Cfg: cfg, DB: db, Cache: platform.NewCache(rdb, log), Storage: st, Learning: store, Pay: pay, Pusher: pusher,
		Mailer: mailer, Issuer: auth.NewIssuer(cfg.JWTSecret, cfg.AccessTokenTTL), Log: log}
	return &env{t: t, srv: srv, h: srv.Router(), pay: pay, store: store, pusher: pusher, mailer: mailer}
}

type resp struct {
	Code int
	Body map[string]any
	Raw  []byte
}

func (r resp) data() map[string]any {
	d, _ := r.Body["data"].(map[string]any)
	return d
}

func (r resp) list() []any {
	d, _ := r.Body["data"].([]any)
	return d
}

func (r resp) errCode() string {
	e, _ := r.Body["error"].(map[string]any)
	s, _ := e["code"].(string)
	return s
}

func (e *env) do(method, path, token string, body any) resp {
	e.t.Helper()
	var rd io.Reader
	if body != nil {
		b, _ := json.Marshal(body)
		rd = bytes.NewReader(b)
	}
	req := httptest.NewRequest(method, "/api/v1"+path, rd)
	req.RemoteAddr = fmt.Sprintf("10.0.%d.%d:1234", counter.Add(1)%250, counter.Load()%250) // avoid auth rate limiter
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	w := httptest.NewRecorder()
	e.h.ServeHTTP(w, req)
	r := resp{Code: w.Code, Raw: w.Body.Bytes()}
	_ = json.Unmarshal(r.Raw, &r.Body)
	return r
}

func (e *env) upload(path, token string, fields map[string]string, fileField, filename string, content []byte) resp {
	e.t.Helper()
	var buf bytes.Buffer
	mw := multipart.NewWriter(&buf)
	for k, v := range fields {
		_ = mw.WriteField(k, v)
	}
	fw, _ := mw.CreateFormFile(fileField, filename)
	_, _ = fw.Write(content)
	_ = mw.Close()
	req := httptest.NewRequest(http.MethodPost, "/api/v1"+path, &buf)
	req.Header.Set("Content-Type", mw.FormDataContentType())
	req.Header.Set("Authorization", "Bearer "+token)
	w := httptest.NewRecorder()
	e.h.ServeHTTP(w, req)
	r := resp{Code: w.Code, Raw: w.Body.Bytes()}
	_ = json.Unmarshal(r.Raw, &r.Body)
	return r
}

func (e *env) must(r resp, code int) resp {
	e.t.Helper()
	if r.Code != code {
		e.t.Fatalf("want HTTP %d, got %d: %s", code, r.Code, string(r.Raw))
	}
	return r
}

func mustUUID(s string) uuid.UUID { return uuid.MustParse(s) }

func uniq(prefix string) string {
	return fmt.Sprintf("%s%d_%d@test.local", prefix, time.Now().UnixNano(), counter.Add(1))
}

type acct struct {
	ID, Token, Refresh, Email string
}

func (e *env) register(role string) acct {
	e.t.Helper()
	email := uniq(strings.ToLower(role))
	path := "/auth/register/parent"
	if role == auth.RoleTeacher {
		path = "/auth/register/teacher"
	}
	r := e.must(e.do("POST", path, "", map[string]any{"name": "User " + role, "email": email, "password": testPassword}), 201)
	d := r.data()
	if role == auth.RoleParent {
		// TT-034: a Parent gets tokens only after verifying the emailed code.
		code, _ := e.mailer.lastCode(email)
		d = e.must(e.do("POST", "/auth/verify-email", "", map[string]any{"email": email, "code": code, "password": testPassword}), 200).data()
	}
	tok := d["tokens"].(map[string]any)
	return acct{ID: d["user"].(map[string]any)["id"].(string), Token: tok["access_token"].(string), Refresh: tok["refresh_token"].(string), Email: email}
}

func (e *env) admin() acct {
	e.t.Helper()
	r := e.must(e.do("POST", "/auth/login", "", map[string]any{"email": "root.admin@test.local", "password": "rootpass123"}), 200)
	d := r.data()
	return acct{ID: d["user"].(map[string]any)["id"].(string), Token: d["tokens"].(map[string]any)["access_token"].(string)}
}

// verifiedTeacher registers a teacher and has the admin approve it.
func (e *env) verifiedTeacher() acct {
	e.t.Helper()
	t := e.register(auth.RoleTeacher)
	e.must(e.do("POST", "/admin/teachers/"+t.ID+"/approve", e.admin().Token, nil), 200)
	return t
}

func (e *env) marketplaceCategory() string {
	e.t.Helper()
	r := e.must(e.do("GET", "/categories?type=MARKETPLACE", "", nil), 200)
	return r.list()[0].(map[string]any)["id"].(string)
}

var pdfBytes = []byte("%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n")

// approvedMaterial creates, uploads, submits and approves a material and returns its id.
func (e *env) approvedMaterial(t acct, price int64, subEligible bool) string {
	e.t.Helper()
	r := e.must(e.do("POST", "/teacher/materials", t.Token, map[string]any{"title": "Belajar Angka " + fmt.Sprint(counter.Add(1)), "description": "desc",
		"category_id": e.marketplaceCategory(), "language": "id", "material_type": "PDF", "price": price, "subscription_eligible": subEligible}), 201)
	id := r.data()["id"].(string)
	e.must(e.upload("/teacher/materials/"+id+"/files", t.Token, map[string]string{"kind": "MAIN"}, "file", "materi.pdf", pdfBytes), 200)
	e.must(e.do("POST", "/teacher/materials/"+id+"/submit", t.Token, nil), 200)
	e.must(e.do("POST", "/admin/materials/"+id+"/approve", e.admin().Token, nil), 200)
	return id
}

// notification sends a correctly signed Midtrans notification and mirrors it in the mock Status API.
func (e *env) notification(orderCode, txStatus, fraud, gross string) resp {
	e.t.Helper()
	n := payment.TxStatus{OrderID: orderCode, StatusCode: "200", GrossAmount: gross, TransactionStatus: txStatus, FraudStatus: fraud,
		TransactionID: "trx-" + orderCode, PaymentType: "bank_transfer"}
	n.SignatureKey = payment.Signature(n.OrderID, n.StatusCode, n.GrossAmount, testServerKey)
	e.pay.SetStatus(&n)
	return e.do("POST", "/payments/midtrans/notification", "", n)
}

func (e *env) count(sql string, args ...any) int {
	e.t.Helper()
	var n int
	if err := testDB.Pool.QueryRow(context.Background(), sql, args...).Scan(&n); err != nil {
		e.t.Fatal(err)
	}
	return n
}
