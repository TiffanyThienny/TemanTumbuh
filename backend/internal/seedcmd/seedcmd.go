// Package seedcmd implements the `seed` command (cmd/seed). It lives in its own package so the
// safety checks can be tested against the embedded PostgreSQL of the app test harness.
//
// Order of operations for every subcommand (TT-018 §12, ADR 0015):
//  1. parse flags and check every required input (no database connection yet);
//  2. connect and read the schema status in a READ ONLY transaction (platform.MigrationStatus);
//  3. verify the target (database, port, local server, UTF8) against the connected server;
//  4. refuse unless the status allows the subcommand (only `migrate` accepts a non-MANAGED schema);
//  5. only then migrate / seed.Reference / seed.CreateAdmin / seed.ResetAdmin / seed.Demo.
//
// Only `migrate` can change the schema. Passwords come only from SEED_PASSWORD.
package seedcmd

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"io"
	"io/fs"
	"net/mail"
	"os"
	"path/filepath"
	"runtime"
	"sort"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/seed"
	"github.com/temantumbuh/backend/migrations"
)

// Exit codes.
const (
	ExitOK      = 0
	ExitError   = 1 // runtime error (connection, SQL, failed verification, ...)
	ExitUsage   = 2 // bad usage or a missing required input; nothing was done
	ExitRefused = 3 // refused by a safety check; nothing was changed
)

// demoLockKey is the transaction-scoped advisory lock of `seed demo` ("TTDEMO"); it differs from
// the migration lock and from 4242 (admin.go).
const demoLockKey int64 = 0x5454_4445_4D4F

const usage = `usage (every subcommand needs DATABASE_URL and APP_ENV=development or test):
  seed migrate   -expect-db NAME -expect-port PORT [-confirm-existing-data NAME] [-plan]
  seed reference -expect-db NAME -expect-port PORT
  seed admin     -expect-db NAME -expect-port PORT -email EMAIL [-name NAME]
  seed admin     -expect-db NAME -expect-port PORT -email EMAIL -admin-id ID -confirm-reset-admin EMAIL
  seed demo      -expect-db temantumbuh_demo -expect-port PORT [-confirm-existing-data temantumbuh_demo]   (APP_ENV=development)
  seed create-demo-db -expect-db temantumbuh_demo -expect-port PORT [-maintenance-db postgres]   (APP_ENV=development; DATABASE_URL names temantumbuh_demo)
  seed demo-data -expect-db temantumbuh_demo -expect-port PORT -storage-dir <repo>/.tools/devstorage-demo   (APP_ENV=development, MONGO_URI, MONGO_DB=temantumbuh_demo)
  seed teacher -expect-db NAME -expect-port PORT -email EMAIL -name NAME [-bio ..] [-expertise a,b] [-qualifications ..] [-verified-by ADMIN_EMAIL]
  seed materials -expect-db NAME -expect-port PORT -manifest <out>/manifest.json -storage-dir <STORAGE_DIR>
Passwords: only SEED_PASSWORD (admin, teacher, demo, demo-data). The -password flag is not accepted.
Exit codes: 0 ok, 1 error, 2 usage/missing input, 3 refused by a safety check (also -plan when it would refuse).`

// Options are the command's dependencies; tests inject their own.
type Options struct {
	Getenv     func(string) string
	Stdout     io.Writer
	Stderr     io.Writer
	Migrations fs.FS // defaults to the embedded migrations
	// OpenLearning opens the MongoDB writer of `demo-data` (default: seed.OpenMongoLearning). It is
	// called only after every gate passed, with MONGO_URI and MONGO_DB=temantumbuh_demo.
	OpenLearning func(ctx context.Context, uri, db string) (seed.LearningWriter, func(), error)
	Now          func() time.Time // defaults to time.Now
	// RepoRoot is the repository root whose .tools/devstorage-demo is the only folder `demo-data`
	// accepts. Empty: located by walking up from the working directory (FindRepoRoot). Tests inject a
	// temp root. Either way the root must contain backend/go.mod of this module and a .tools folder.
	RepoRoot string
}

// Run executes the seed command and returns its exit code.
func Run(ctx context.Context, args []string, o Options) int {
	if o.Migrations == nil {
		o.Migrations = migrations.FS
	}
	if o.OpenLearning == nil {
		o.OpenLearning = func(ctx context.Context, uri, db string) (seed.LearningWriter, func(), error) {
			m, err := seed.OpenMongoLearning(ctx, uri, db)
			if err != nil {
				return nil, nil, err
			}
			return m, func() { _ = m.Close(context.Background()) }, nil
		}
	}
	if o.Now == nil {
		o.Now = time.Now
	}
	r := &runner{o: o}
	if len(args) < 1 {
		fmt.Fprintln(o.Stderr, usage)
		return ExitUsage
	}
	cmd, rest := args[0], args[1:]
	switch cmd {
	case "migrate":
		return r.migrate(ctx, rest)
	case "reference":
		return r.reference(ctx, rest)
	case "admin":
		return r.admin(ctx, rest)
	case "teacher":
		return r.teacher(ctx, rest)
	case "materials":
		return r.materials(ctx, rest)
	case "demo":
		return r.demo(ctx, rest)
	case "demo-data":
		return r.demoData(ctx, rest)
	case "create-demo-db":
		return r.createDemoDB(ctx, rest)
	default:
		fmt.Fprintf(o.Stderr, "unknown command %q\n%s\n", cmd, usage)
		return ExitUsage
	}
}

type runner struct{ o Options }

func (r *runner) fail(err error) int {
	var ge *platform.GateError
	if errors.As(err, &ge) {
		if ge.Missing {
			fmt.Fprintln(r.o.Stderr, "error:", ge.Reason)
			fmt.Fprintln(r.o.Stderr, usage)
			return ExitUsage
		}
		fmt.Fprintln(r.o.Stderr, "refused:", ge.Reason)
		return ExitRefused
	}
	fmt.Fprintln(r.o.Stderr, "error:", err)
	return ExitError
}

func (r *runner) refused(format string, a ...any) int {
	fmt.Fprintf(r.o.Stderr, "refused: "+format+"\n", a...)
	return ExitRefused
}

func (r *runner) usageErr(format string, a ...any) int {
	fmt.Fprintf(r.o.Stderr, "error: "+format+"\n%s\n", append(a, usage)...)
	return ExitUsage
}

func (r *runner) flags(name string) *flag.FlagSet {
	fs := flag.NewFlagSet(name, flag.ContinueOnError)
	fs.SetOutput(r.o.Stderr)
	return fs
}

// rejectPasswordFlag refuses the removed -password flag before parsing (B3).
func (r *runner) rejectPasswordFlag(args []string) bool {
	for _, a := range args {
		name := strings.TrimLeft(a, "-")
		if strings.HasPrefix(a, "-") && (name == "password" || strings.HasPrefix(name, "password=")) {
			r.usageErr("-password is no longer accepted (it would be visible in the process list); set SEED_PASSWORD instead")
			return true
		}
	}
	return false
}

// open connects and reads the schema status (read-only). The caller closes the DB.
func (r *runner) open(ctx context.Context) (*platform.DB, *platform.MigrationStatus, int) {
	url := r.o.Getenv("DATABASE_URL")
	if url == "" {
		return nil, nil, r.usageErr("DATABASE_URL is required")
	}
	db, err := platform.OpenDB(ctx, url)
	if err != nil {
		return nil, nil, r.fail(err)
	}
	st, err := db.MigrationStatus(ctx, r.o.Migrations)
	if err != nil {
		db.Close()
		return nil, nil, r.fail(err)
	}
	return db, st, ExitOK
}

// openChecked connects, verifies the target and requires a MANAGED UTF8 schema (A1, C1).
func (r *runner) openChecked(ctx context.Context, in platform.GateInput) (*platform.DB, int) {
	db, st, code := r.open(ctx)
	if code != ExitOK {
		return nil, code
	}
	if err := platform.CheckTarget(st, in); err != nil {
		db.Close()
		return nil, r.fail(err)
	}
	if err := platform.CheckCompat(st); err != nil {
		db.Close()
		return nil, r.refused("%v", err)
	}
	return db, ExitOK
}

func (r *runner) migrate(ctx context.Context, args []string) int {
	fs := r.flags("migrate")
	expectDB := fs.String("expect-db", "", "exact database name (must equal current_database())")
	expectPort := fs.String("expect-port", "", "exact server port (must equal current_setting('port'))")
	confirm := fs.String("confirm-existing-data", "", "repeat the database name when it already holds application data")
	plan := fs.Bool("plan", false, "print the preflight and the gate decision; apply nothing")
	if err := fs.Parse(args); err != nil {
		return ExitUsage
	}
	in := platform.GateInput{ExpectDB: *expectDB, ExpectPort: *expectPort, AppEnv: r.o.Getenv("APP_ENV")}
	// Every mode, -plan included, checks its inputs before connecting (F-03, ADR 0015).
	if err := platform.CheckGateInput(in); err != nil {
		return r.fail(err)
	}
	db, st, code := r.open(ctx)
	if code != ExitOK {
		return code
	}
	defer db.Close()
	fmt.Fprintln(r.o.Stdout, "preflight:\n"+st.Summary())
	if st.Data == platform.DataHasData {
		fmt.Fprintln(r.o.Stdout, "reminder: this database holds data; take a pg_dump backup before applying migrations (docs/setup/local-development.md)")
	}
	decision, gateErr := platform.CheckMigrationGate(st, in, *confirm)
	if *plan {
		// -plan never applies anything; a refusal still exits 3 so callers can detect it (K-F03b).
		if gateErr != nil {
			fmt.Fprintln(r.o.Stdout, "plan: would refuse:", gateErr)
			fmt.Fprintln(r.o.Stdout, "plan only: nothing applied")
			return ExitRefused
		}
		if decision.UpToDate {
			fmt.Fprintln(r.o.Stdout, "plan: up to date, nothing to apply")
		} else {
			fmt.Fprintf(r.o.Stdout, "plan: would apply [%s]\n", strings.Join(decision.Pending, ", "))
		}
		fmt.Fprintln(r.o.Stdout, "plan only: nothing applied")
		return ExitOK
	}
	if gateErr != nil {
		return r.fail(gateErr)
	}
	if decision.UpToDate {
		fmt.Fprintln(r.o.Stdout, "migrations up to date")
		return ExitOK
	}
	// Migrate re-applies the same gate under its lock and refuses if the database changed since this
	// preflight (F-07/F-08).
	applied, err := db.Migrate(ctx, r.o.Migrations, platform.MigrateRequest{Input: in, Confirm: *confirm, Preflight: st})
	if err != nil {
		if len(applied) > 0 {
			fmt.Fprintf(r.o.Stderr, "applied before the error: [%s]\n", strings.Join(applied, ", "))
		}
		return r.fail(err)
	}
	if len(applied) == 0 {
		fmt.Fprintln(r.o.Stdout, "migrations up to date (another process applied them while this one waited for the lock)")
		return ExitOK
	}
	fmt.Fprintf(r.o.Stdout, "applied [%s]\n", strings.Join(applied, ", "))
	return ExitOK
}

func (r *runner) reference(ctx context.Context, args []string) int {
	fs := r.flags("reference")
	expectDB := fs.String("expect-db", "", "exact database name")
	expectPort := fs.String("expect-port", "", "exact server port")
	if err := fs.Parse(args); err != nil {
		return ExitUsage
	}
	in := platform.GateInput{ExpectDB: *expectDB, ExpectPort: *expectPort, AppEnv: r.o.Getenv("APP_ENV")}
	if err := platform.CheckGateInput(in); err != nil {
		return r.fail(err)
	}
	db, code := r.openChecked(ctx, in)
	if code != ExitOK {
		return code
	}
	defer db.Close()
	if err := seed.Reference(ctx, db); err != nil {
		return r.fail(err)
	}
	fmt.Fprintln(r.o.Stdout, "ok")
	return ExitOK
}

// validEmail accepts a plain, already normalised address (B2).
func validEmail(e string) bool {
	if e == "" || strings.ContainsAny(e, " <>\"") {
		return false
	}
	a, err := mail.ParseAddress(e)
	return err == nil && a.Name == "" && a.Address == e && strings.Contains(e[strings.LastIndex(e, "@")+1:], ".")
}

// seedPassword returns SEED_PASSWORD after the registration password rule, or a usage error.
func (r *runner) seedPassword() (string, int) {
	pw := r.o.Getenv("SEED_PASSWORD")
	if pw == "" {
		return "", r.usageErr("SEED_PASSWORD is required (the password is never accepted on the command line)")
	}
	if msg := auth.ValidatePassword(pw); msg != "" {
		return "", r.usageErr("SEED_PASSWORD: %s", msg)
	}
	return pw, ExitOK
}

func (r *runner) admin(ctx context.Context, args []string) int {
	if r.rejectPasswordFlag(args) {
		return ExitUsage
	}
	fs := r.flags("admin")
	expectDB := fs.String("expect-db", "", "exact database name")
	expectPort := fs.String("expect-port", "", "exact server port")
	emailFlag := fs.String("email", r.o.Getenv("SEED_ADMIN_EMAIL"), "admin email (or SEED_ADMIN_EMAIL)")
	name := fs.String("name", "Admin TemanTumbuh", "admin name (new Admin only)")
	confirmReset := fs.String("confirm-reset-admin", "", "repeat the email to reset an existing Admin")
	adminID := fs.String("admin-id", "", "id of the existing Admin to reset")
	if err := fs.Parse(args); err != nil {
		return ExitUsage
	}
	in := platform.GateInput{ExpectDB: *expectDB, ExpectPort: *expectPort, AppEnv: r.o.Getenv("APP_ENV")}
	if err := platform.CheckGateInput(in); err != nil {
		return r.fail(err)
	}
	email := seed.NormalizeEmail(*emailFlag)
	if !validEmail(email) {
		return r.usageErr("-email %q is not a valid email address", *emailFlag)
	}
	password, code := r.seedPassword()
	if code != ExitOK {
		return code
	}
	reset := *confirmReset != "" || *adminID != ""
	var id uuid.UUID
	if reset {
		if *adminID == "" || *confirmReset == "" {
			return r.usageErr("a reset needs both -admin-id and -confirm-reset-admin")
		}
		parsed, err := uuid.Parse(*adminID)
		if err != nil {
			return r.usageErr("-admin-id %q is not a valid id", *adminID)
		}
		if seed.NormalizeEmail(*confirmReset) != email {
			return r.refused("-confirm-reset-admin does not repeat -email; nothing was changed")
		}
		id = parsed
	}
	db, code := r.openChecked(ctx, in)
	if code != ExitOK {
		return code
	}
	defer db.Close()

	if reset {
		err := seed.ResetAdmin(ctx, db, id, email, password)
		switch {
		case errors.Is(err, seed.ErrAdminNotFound), errors.Is(err, seed.ErrNotAdmin), errors.Is(err, seed.ErrAdminMismatch), errors.Is(err, seed.ErrResetNotSingle):
			return r.refused("%v (id %s, email %s); nothing was changed", err, id, email)
		case err != nil:
			return r.fail(err)
		}
		fmt.Fprintln(r.o.Stdout, "admin reset:", id, "(password set, ACTIVE, access tokens invalid, refresh tokens revoked)")
		fmt.Fprintln(r.o.Stdout, "ok")
		return ExitOK
	}

	newID, err := seed.CreateAdmin(ctx, db, *name, email, password)
	if errors.Is(err, seed.ErrAccountExists) {
		role, existing, lerr := lookupAccount(ctx, db, email)
		if lerr != nil {
			return r.fail(lerr)
		}
		if role != "ADMIN" {
			return r.refused("%s already belongs to a non-admin account; nothing was changed", email)
		}
		return r.refused("%s is an existing Admin (id %s). Seeding never changes it silently; to reset its password, re-activate it and end its sessions, run again with -admin-id %s -confirm-reset-admin %s", email, existing, existing, email)
	}
	if err != nil {
		return r.fail(err)
	}
	fmt.Fprintln(r.o.Stdout, "admin ready:", newID)
	fmt.Fprintln(r.o.Stdout, "ok")
	return ExitOK
}

// lookupAccount returns the role and id of the account with this email, read-only.
func lookupAccount(ctx context.Context, db *platform.DB, email string) (string, uuid.UUID, error) {
	tx, err := platform.BeginReadOnly(ctx, db.Pool)
	if err != nil {
		return "", uuid.Nil, err
	}
	defer func() { _ = tx.Rollback(ctx) }()
	var role string
	var id uuid.UUID
	err = tx.QueryRow(ctx, `SELECT role, id FROM users WHERE lower(email) = lower($1)`, email).Scan(&role, &id)
	if platform.IsNoRows(err) {
		return "", uuid.Nil, nil
	}
	return role, id, err
}

func (r *runner) demo(ctx context.Context, args []string) int {
	if r.rejectPasswordFlag(args) {
		return ExitUsage
	}
	fs := r.flags("demo")
	expectDB := fs.String("expect-db", "", "must be "+platform.DemoDatabase)
	expectPort := fs.String("expect-port", "", "exact server port")
	confirm := fs.String("confirm-existing-data", "", "repeat "+platform.DemoDatabase+" when it already holds parent or teacher accounts")
	if err := fs.Parse(args); err != nil {
		return ExitUsage
	}
	in := platform.GateInput{ExpectDB: *expectDB, ExpectPort: *expectPort, AppEnv: r.o.Getenv("APP_ENV")}
	if err := platform.CheckDemoInput(in); err != nil {
		return r.fail(err)
	}
	password, code := r.seedPassword()
	if code != ExitOK {
		return code
	}
	db, code := r.openChecked(ctx, in)
	if code != ExitOK {
		return code
	}
	defer db.Close()
	hash, err := auth.HashPassword(password)
	if err != nil {
		return r.fail(err)
	}
	var ids *seed.DemoIDs
	err = db.Tx(ctx, func(tx pgx.Tx) error {
		var err error
		ids, err = demoTx(ctx, tx, hash, *confirm)
		return err
	})
	if err != nil {
		return r.fail(err)
	}
	fmt.Fprintf(r.o.Stdout, "demo ready: teacher %s, parent %s, service %s\n", ids.Teacher, ids.Parent, ids.Service)
	fmt.Fprintln(r.o.Stdout, "ok")
	return ExitOK
}

// refuseDemo is a preflight refusal inside the demo transaction (rolled back, exit 3).
func refuseDemo(format string, a ...any) error {
	return &platform.GateError{Reason: fmt.Sprintf(format, a...)}
}

type demoSnapshot struct {
	users                                        int
	usersSum, profilesSum, servicesSum, availSum string
}

func checksum(ctx context.Context, tx pgx.Tx, table, key string, exclude []uuid.UUID) (string, error) {
	if exclude == nil {
		exclude = []uuid.UUID{}
	}
	var s string
	err := tx.QueryRow(ctx, `SELECT COALESCE(md5(string_agg(t::text, '|' ORDER BY t.`+key+`::text)), '') FROM `+table+` t WHERE NOT (t.`+key+` = ANY($1))`, exclude).Scan(&s)
	return s, err
}

func takeSnapshot(ctx context.Context, tx pgx.Tx, newUsers, newServices, newAvail []uuid.UUID, teacher []uuid.UUID) (*demoSnapshot, error) {
	s := &demoSnapshot{}
	var err error
	if s.usersSum, err = checksum(ctx, tx, "users", "id", newUsers); err != nil {
		return nil, err
	}
	if s.profilesSum, err = checksum(ctx, tx, "teacher_profiles", "user_id", teacher); err != nil {
		return nil, err
	}
	if s.servicesSum, err = checksum(ctx, tx, "consultation_services", "id", newServices); err != nil {
		return nil, err
	}
	if s.availSum, err = checksum(ctx, tx, "teacher_availability", "id", newAvail); err != nil {
		return nil, err
	}
	return s, tx.QueryRow(ctx, `SELECT count(*) FROM users`).Scan(&s.users)
}

// demoTx runs the whole demo seed in the caller's read-write transaction: locks, preflight, insert,
// verification. Any error rolls everything back; the advisory lock is transaction-scoped.
func demoTx(ctx context.Context, tx pgx.Tx, hash, confirm string) (*seed.DemoIDs, error) {
	if _, err := tx.Exec(ctx, `SET LOCAL lock_timeout = '10s'`); err != nil {
		return nil, err
	}
	if _, err := tx.Exec(ctx, `SELECT pg_advisory_xact_lock($1)`, demoLockKey); err != nil {
		return nil, err
	}
	if _, err := tx.Exec(ctx, `LOCK TABLE users IN SHARE ROW EXCLUSIVE MODE`); err != nil {
		return nil, err
	}
	var dbName string
	if err := tx.QueryRow(ctx, `SELECT current_database()`).Scan(&dbName); err != nil {
		return nil, err
	}
	if dbName != platform.DemoDatabase {
		return nil, refuseDemo("connected to %s, not %s", dbName, platform.DemoDatabase)
	}

	// Preflight. Demo accounts are never recognised by email: if a reserved email exists at all,
	// the seed is refused and that account is left untouched.
	rows, err := tx.Query(ctx, `SELECT lower(email) || ' (' || role || ')' FROM users WHERE lower(email) IN ($1, $2) ORDER BY 1`, seed.DemoTeacherEmail, seed.DemoParentEmail)
	if err != nil {
		return nil, err
	}
	taken, err := pgx.CollectRows(rows, pgx.RowTo[string])
	if err != nil {
		return nil, err
	}
	if len(taken) > 0 {
		return nil, refuseDemo("reserved demo emails already in use: %s. Either the demo seed already ran or another account uses them; nothing was changed. Recreate %s to seed again", strings.Join(taken, ", "), platform.DemoDatabase)
	}
	var admin uuid.UUID
	err = tx.QueryRow(ctx, `SELECT id FROM users WHERE role = 'ADMIN' AND status = 'ACTIVE' ORDER BY created_at, id LIMIT 1`).Scan(&admin)
	if platform.IsNoRows(err) {
		return nil, refuseDemo("no ACTIVE Admin in %s; run `seed admin` first", platform.DemoDatabase)
	}
	if err != nil {
		return nil, err
	}
	var others int
	if err := tx.QueryRow(ctx, `SELECT count(*) FROM users WHERE role IN ('PARENT','TEACHER')`).Scan(&others); err != nil {
		return nil, err
	}
	if others > 0 && confirm != platform.DemoDatabase {
		return nil, refuseDemo("%s already holds %d parent/teacher account(s); repeat -confirm-existing-data %s to add the demo accounts", platform.DemoDatabase, others, platform.DemoDatabase)
	}
	before, err := takeSnapshot(ctx, tx, nil, nil, nil, nil)
	if err != nil {
		return nil, err
	}

	ids, err := seed.Demo(ctx, tx, hash, admin)
	if err != nil {
		return nil, err
	}
	if err := verifyDemo(ctx, tx, ids, admin, before); err != nil {
		return nil, fmt.Errorf("demo verification failed: %w; the transaction was rolled back", err)
	}
	return ids, nil
}

// verifyDemo checks every created row by id and that no other row changed.
func verifyDemo(ctx context.Context, tx pgx.Tx, ids *seed.DemoIDs, admin uuid.UUID, before *demoSnapshot) error {
	account := func(id uuid.UUID, wantEmail, wantRole string) error {
		var email, role, status string
		if err := tx.QueryRow(ctx, `SELECT lower(email), role, status FROM users WHERE id = $1`, id).Scan(&email, &role, &status); err != nil {
			return fmt.Errorf("account %s: %w", id, err)
		}
		if email != wantEmail || role != wantRole || status != "ACTIVE" {
			return fmt.Errorf("account %s is %s/%s/%s, want %s/%s/ACTIVE", id, email, role, status, wantEmail, wantRole)
		}
		return nil
	}
	if err := account(ids.Teacher, seed.DemoTeacherEmail, "TEACHER"); err != nil {
		return err
	}
	if err := account(ids.Parent, seed.DemoParentEmail, "PARENT"); err != nil {
		return err
	}
	var users int
	if err := tx.QueryRow(ctx, `SELECT count(*) FROM users`).Scan(&users); err != nil {
		return err
	}
	if users != before.users+2 {
		return fmt.Errorf("users grew by %d, want exactly 2", users-before.users)
	}
	var adminRole, adminStatus string
	if err := tx.QueryRow(ctx, `SELECT role, status FROM users WHERE id = $1`, admin).Scan(&adminRole, &adminStatus); err != nil || adminRole != "ADMIN" || adminStatus != "ACTIVE" {
		return fmt.Errorf("verifying admin %s is %s/%s (%v)", admin, adminRole, adminStatus, err)
	}

	var profiles int
	var vstatus string
	var verifiedBy *uuid.UUID
	if err := tx.QueryRow(ctx, `SELECT count(*) OVER (), verification_status, verified_by FROM teacher_profiles WHERE user_id = $1`, ids.Teacher).
		Scan(&profiles, &vstatus, &verifiedBy); err != nil {
		return fmt.Errorf("teacher profile: %w", err)
	}
	if profiles != 1 || vstatus != "VERIFIED" || verifiedBy == nil || *verifiedBy != admin {
		return fmt.Errorf("teacher profile is %d row(s) %s verified_by %v, want 1 VERIFIED by %s", profiles, vstatus, verifiedBy, admin)
	}

	rows, err := tx.Query(ctx, `SELECT id, title, duration_minutes, price FROM consultation_services WHERE teacher_id = $1`, ids.Teacher)
	if err != nil {
		return err
	}
	type svc struct {
		id      uuid.UUID
		title   string
		minutes int
		price   int64
	}
	svcs, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (svc, error) {
		var s svc
		return s, r.Scan(&s.id, &s.title, &s.minutes, &s.price)
	})
	if err != nil {
		return err
	}
	if len(svcs) != 1 || svcs[0].id != ids.Service || svcs[0].title != seed.DemoServiceTitle || svcs[0].minutes != seed.DemoServiceMinutes || svcs[0].price != seed.DemoServicePrice {
		return fmt.Errorf("demo teacher has %d consultation service(s) %+v, want exactly %s", len(svcs), svcs, ids.Service)
	}

	rows, err = tx.Query(ctx, `SELECT id, weekday, start_time::text, end_time::text FROM teacher_availability WHERE teacher_id = $1 ORDER BY weekday, id`, ids.Teacher)
	if err != nil {
		return err
	}
	type slot struct {
		id         uuid.UUID
		weekday    int
		start, end string
	}
	slots, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (slot, error) {
		var s slot
		return s, r.Scan(&s.id, &s.weekday, &s.start, &s.end)
	})
	if err != nil {
		return err
	}
	want := map[uuid.UUID]bool{}
	for _, id := range ids.Availability {
		want[id] = true
	}
	if len(slots) != seed.DemoAvailLastDay-seed.DemoAvailFirstDay+1 || len(want) != len(slots) {
		return fmt.Errorf("demo teacher has %d availability slot(s), want exactly %d", len(slots), seed.DemoAvailLastDay-seed.DemoAvailFirstDay+1)
	}
	for i, s := range slots {
		if !want[s.id] || s.weekday != seed.DemoAvailFirstDay+i || s.start != seed.DemoAvailStart || s.end != seed.DemoAvailEnd {
			return fmt.Errorf("availability slot %+v does not match the demo schedule", s)
		}
	}

	after, err := takeSnapshot(ctx, tx, []uuid.UUID{ids.Teacher, ids.Parent}, []uuid.UUID{ids.Service}, ids.Availability, []uuid.UUID{ids.Teacher})
	if err != nil {
		return err
	}
	switch {
	case after.usersSum != before.usersSum:
		return errors.New("an existing account changed during the demo seed")
	case after.profilesSum != before.profilesSum:
		return errors.New("an existing teacher profile changed during the demo seed")
	case after.servicesSum != before.servicesSum:
		return errors.New("an existing consultation service changed during the demo seed")
	case after.availSum != before.availSum:
		return errors.New("an existing availability slot changed during the demo seed")
	}
	return nil
}

// ---------- demo-data (TT-025) ----------

// demoStorageBase is the name of the dedicated demo storage folder; the only accepted location is
// <repo>/.tools/devstorage-demo (TT-025 M-01).
const demoStorageBase = "devstorage-demo"

// backendModule is the module path FindRepoRoot expects in <root>/backend/go.mod.
const backendModule = "github.com/temantumbuh/backend"

// forbiddenStorage are folders of the main setup under <repo>/.tools that the demo folder may never
// equal, be inside of or contain (checked after link resolution, as defence in depth).
var forbiddenStorage = []string{"devstorage-local", "devstorage"}

func gateErr(format string, a ...any) error {
	return &platform.GateError{Reason: fmt.Sprintf(format, a...)}
}

// samePath compares two cleaned absolute paths; Windows paths are case-insensitive.
func samePath(a, b string) bool {
	if runtime.GOOS == "windows" {
		return strings.EqualFold(a, b)
	}
	return a == b
}

// sameOrInside reports whether a equals b or lies inside b (both cleaned absolute paths).
func sameOrInside(a, b string) bool {
	if runtime.GOOS == "windows" {
		a, b = strings.ToLower(a), strings.ToLower(b)
	}
	if a == b {
		return true
	}
	rel, err := filepath.Rel(b, a)
	return err == nil && rel != "." && rel != ".." && !strings.HasPrefix(rel, ".."+string(filepath.Separator)) && !filepath.IsAbs(rel)
}

// resolvePath makes p absolute and clean, then resolves symlinks on its deepest existing ancestor
// (the folder itself may not exist yet) and appends the missing components. Note: since Go 1.23
// EvalSymlinks does not follow Windows junctions (mount points); checkPlainDirs refuses those.
func resolvePath(p string) (string, error) {
	abs, err := filepath.Abs(p)
	if err != nil {
		return "", err
	}
	abs = filepath.Clean(abs)
	cur, rest := abs, []string{}
	for {
		if _, err := os.Lstat(cur); err == nil {
			r, err := filepath.EvalSymlinks(cur)
			if err != nil {
				return "", err
			}
			for i := len(rest) - 1; i >= 0; i-- {
				r = filepath.Join(r, rest[i])
			}
			return filepath.Clean(r), nil
		} else if !errors.Is(err, fs.ErrNotExist) {
			return "", err
		}
		parent := filepath.Dir(cur)
		if parent == cur {
			return abs, nil
		}
		rest = append(rest, filepath.Base(cur))
		cur = parent
	}
}

// isRepoRoot reports whether dir contains backend/go.mod of this module and a .tools folder.
func isRepoRoot(dir string) bool {
	if fi, err := os.Stat(filepath.Join(dir, ".tools")); err != nil || !fi.IsDir() {
		return false
	}
	b, err := os.ReadFile(filepath.Join(dir, "backend", "go.mod"))
	if err != nil {
		return false
	}
	for _, line := range strings.Split(string(b), "\n") {
		if f := strings.Fields(line); len(f) == 2 && f[0] == "module" {
			return f[1] == backendModule
		}
	}
	return false
}

// FindRepoRoot walks up from start to the first folder that contains both backend/go.mod (module
// github.com/temantumbuh/backend) and .tools. It works from backend/ (the documented working
// directory) and from any folder below the repository; anywhere else it fails, so a wrong working
// directory refuses instead of picking an unexpected folder.
func FindRepoRoot(start string) (string, error) {
	dir, err := filepath.Abs(start)
	if err != nil {
		return "", err
	}
	for {
		if isRepoRoot(dir) {
			return dir, nil
		}
		parent := filepath.Dir(dir)
		if parent == dir {
			return "", fmt.Errorf("no folder containing backend/go.mod (%s) and .tools above %s; run from the repository's backend/ folder", backendModule, start)
		}
		dir = parent
	}
}

// checkPlainDirs refuses when an existing part of <root>/.tools/devstorage-demo (or its public/private
// areas) is a symlink, a junction or anything but a plain folder, so files cannot be redirected.
func checkPlainDirs(root string) error {
	approved := filepath.Join(root, ".tools", demoStorageBase)
	for _, p := range []string{filepath.Join(root, ".tools"), approved, filepath.Join(approved, "public"), filepath.Join(approved, "private")} {
		fi, err := os.Lstat(p)
		if errors.Is(err, fs.ErrNotExist) {
			continue
		}
		if err != nil {
			return gateErr("-storage-dir: cannot inspect %s: %v", p, err)
		}
		if fi.Mode().Type() != fs.ModeDir {
			return gateErr("-storage-dir: %s is a link, junction or not a plain folder (mode %s); refused", p, fi.Mode().Type())
		}
	}
	return nil
}

// CheckDemoStorageDir is the storage gate of `demo-data` (TT-025 M-01). dir must resolve to exactly
// <root>/.tools/devstorage-demo, where root is repoRoot (or FindRepoRoot of the working directory when
// empty). Paths are made absolute and clean, symlinks are resolved on the deepest existing ancestor,
// and Windows comparisons are case-insensitive. Refused (GateError, exit 3): any other location
// (including `..` escapes and nested devstorage-demo folders), a link or junction in the approved
// path, and anything equal to, inside or containing <root>/.tools/devstorage-local, <root>/.tools/
// devstorage or STORAGE_DIR (mainDir, default ./storage like internal/config). Nothing is created; the
// returned resolved path is the folder storage is opened on.
func CheckDemoStorageDir(dir, mainDir, repoRoot string) (string, error) {
	if strings.TrimSpace(dir) == "" {
		return "", &platform.GateError{Missing: true, Reason: "-storage-dir is required (exactly the repository's .tools\\devstorage-demo, e.g. ..\\.tools\\devstorage-demo from backend\\)"}
	}
	root := repoRoot
	if root == "" {
		wd, err := os.Getwd()
		if err != nil {
			return "", gateErr("-storage-dir: working directory: %v", err)
		}
		if root, err = FindRepoRoot(wd); err != nil {
			return "", gateErr("-storage-dir: %v", err)
		}
	} else if !isRepoRoot(root) {
		return "", gateErr("-storage-dir: %s is not the repository root (backend/go.mod of %s and .tools required)", root, backendModule)
	}
	rootRes, err := resolvePath(root)
	if err != nil {
		return "", gateErr("-storage-dir: repository root %s: %v", root, err)
	}
	approved := filepath.Join(rootRes, ".tools", demoStorageBase)
	got, err := resolvePath(dir)
	if err != nil {
		return "", gateErr("-storage-dir %q: %v", dir, err)
	}
	approvedRes, err := resolvePath(approved)
	if err != nil {
		return "", gateErr("-storage-dir: %s: %v", approved, err)
	}
	if !samePath(got, approvedRes) {
		return "", gateErr("-storage-dir %s is not the dedicated demo folder; only %s is accepted", got, approved)
	}
	if err := checkPlainDirs(rootRes); err != nil {
		return "", err
	}
	if mainDir == "" {
		mainDir = "./storage"
	}
	others := map[string]string{"STORAGE_DIR": mainDir}
	for _, f := range forbiddenStorage {
		others[filepath.Join(".tools", f)] = filepath.Join(rootRes, ".tools", f)
	}
	for label, o := range others {
		oRes, err := resolvePath(o)
		if err != nil {
			return "", gateErr("%s %q: %v", label, o, err)
		}
		if sameOrInside(got, oRes) || sameOrInside(oRes, got) {
			return "", gateErr("-storage-dir %s overlaps %s (%s) of the main setup; refused", got, label, oRes)
		}
	}
	if fi, err := os.Stat(got); err == nil && !fi.IsDir() {
		return "", gateErr("-storage-dir %s exists and is not a folder", got)
	}
	return got, nil
}

func (r *runner) demoData(ctx context.Context, args []string) int {
	if r.rejectPasswordFlag(args) {
		return ExitUsage
	}
	fs := r.flags("demo-data")
	expectDB := fs.String("expect-db", "", "must be "+platform.DemoDatabase)
	expectPort := fs.String("expect-port", "", "exact server port")
	storageDir := fs.String("storage-dir", "", "dedicated demo storage folder: exactly <repo>/.tools/"+demoStorageBase)
	if err := fs.Parse(args); err != nil {
		return ExitUsage
	}
	in := platform.GateInput{ExpectDB: *expectDB, ExpectPort: *expectPort, AppEnv: r.o.Getenv("APP_ENV")}
	if err := platform.CheckDemoInput(in); err != nil {
		return r.fail(err)
	}
	password, code := r.seedPassword()
	if code != ExitOK {
		return code
	}
	mongoURI, mongoDB := r.o.Getenv("MONGO_URI"), r.o.Getenv("MONGO_DB")
	if mongoURI == "" {
		return r.usageErr("MONGO_URI is required: demo learning sessions are written to MongoDB database %s", platform.DemoDatabase)
	}
	if mongoDB != platform.DemoDatabase {
		return r.refused("MONGO_DB is %q; demo-data writes only to MongoDB database %s; nothing was changed", mongoDB, platform.DemoDatabase)
	}
	dir, err := CheckDemoStorageDir(*storageDir, r.o.Getenv("STORAGE_DIR"), r.o.RepoRoot)
	if err != nil {
		return r.fail(err)
	}
	db, code := r.openChecked(ctx, in)
	if code != ExitOK {
		return code
	}
	defer db.Close()
	lw, closeLW, err := r.o.OpenLearning(ctx, mongoURI, mongoDB)
	if err != nil {
		return r.fail(fmt.Errorf("MongoDB: %w; nothing was changed", err))
	}
	defer closeLW()
	hash, err := auth.HashPassword(password)
	if err != nil {
		return r.fail(err)
	}
	var res *seed.DemoDataResult
	var store platform.Storage
	err = db.Tx(ctx, func(tx pgx.Tx) error {
		var err error
		res, err = seed.DemoData(ctx, tx, seed.DemoDataInput{Now: r.o.Now(), PasswordHash: hash, OpenStorage: func() (platform.Storage, error) {
			s, err := platform.NewLocalStorage(dir)
			if err != nil {
				return nil, err
			}
			store = s
			return s, nil
		}})
		return err
	})
	if err != nil {
		// The transaction was rolled back: remove the files this run wrote.
		if res != nil && store != nil {
			for _, k := range res.NewFileKeys {
				_ = store.Delete(ctx, k)
			}
		}
		var ge *platform.GateError
		if errors.As(err, &ge) {
			return r.fail(err)
		}
		return r.fail(fmt.Errorf("%w (the PostgreSQL transaction was rolled back)", err))
	}
	sessions, events, err := seed.WriteDemoLearning(ctx, lw, &res.Learning)
	if err != nil {
		return r.fail(fmt.Errorf("PostgreSQL demo data committed, MongoDB failed after %d session(s) and %d event(s): %w; run demo-data again (it is idempotent)", sessions, events, err))
	}
	fmt.Fprintf(r.o.Stdout, "demo data in %s (Admin actor %s, storage %s)\n", platform.DemoDatabase, res.Admin, dir)
	for _, a := range res.Accounts {
		fmt.Fprintf(r.o.Stdout, "  %-8s %-9s %s\n", a.Role, a.Status, a.Email)
	}
	keys := make([]string, 0, len(res.Inserted))
	for k := range res.Inserted {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	parts := []string{}
	for _, k := range keys {
		parts = append(parts, fmt.Sprintf("%s %d", k, res.Inserted[k]))
	}
	fmt.Fprintf(r.o.Stdout, "inserted (all 0 means it was already complete): %s; mongo learning_sessions %d, learning_events %d\n",
		strings.Join(parts, ", "), sessions, events)
	fmt.Fprintln(r.o.Stdout, "ok")
	return ExitOK
}

// ---------- create-demo-db (TT-025) ----------

func localAddress(a string) bool {
	return a == "" || a == "::1" || strings.HasPrefix(a, "127.")
}

// createDemoDB creates exactly temantumbuh_demo (UTF8, from template0) on the expected local server.
// It is a no-op when the database exists as UTF8 and refuses when it exists with another encoding.
func (r *runner) createDemoDB(ctx context.Context, args []string) int {
	fs := r.flags("create-demo-db")
	expectDB := fs.String("expect-db", "", "must be "+platform.DemoDatabase)
	expectPort := fs.String("expect-port", "", "exact server port")
	maintenance := fs.String("maintenance-db", "postgres", "existing database to connect to while creating "+platform.DemoDatabase)
	if err := fs.Parse(args); err != nil {
		return ExitUsage
	}
	in := platform.GateInput{ExpectDB: *expectDB, ExpectPort: *expectPort, AppEnv: r.o.Getenv("APP_ENV")}
	if err := platform.CheckDemoInput(in); err != nil {
		return r.fail(err)
	}
	url := r.o.Getenv("DATABASE_URL")
	if url == "" {
		return r.usageErr("DATABASE_URL is required (it must name %s)", platform.DemoDatabase)
	}
	cfg, err := pgxpool.ParseConfig(url)
	if err != nil {
		return r.usageErr("DATABASE_URL cannot be parsed")
	}
	if cfg.ConnConfig.Database != platform.DemoDatabase {
		return r.refused("DATABASE_URL names %q, not %s; nothing was created", cfg.ConnConfig.Database, platform.DemoDatabase)
	}
	if *maintenance == "" || *maintenance == platform.DemoDatabase {
		return r.usageErr("-maintenance-db must name another existing database (default postgres)")
	}
	cfg.ConnConfig.Database = *maintenance
	pool, err := pgxpool.NewWithConfig(ctx, cfg)
	if err != nil {
		return r.fail(err)
	}
	defer pool.Close()
	if err := pool.Ping(ctx); err != nil {
		return r.fail(fmt.Errorf("postgres ping: %w", err))
	}
	var port, addr string
	if err := pool.QueryRow(ctx, `SELECT current_setting('port'), COALESCE(host(inet_server_addr()), '')`).Scan(&port, &addr); err != nil {
		return r.fail(err)
	}
	if port != in.ExpectPort {
		return r.refused("connected server port is %s, not the expected %s; nothing was created", port, in.ExpectPort)
	}
	if !localAddress(addr) {
		return r.refused("server address %s is not local; nothing was created", addr)
	}
	encoding := func() (string, bool, error) {
		var enc string
		err := pool.QueryRow(ctx, `SELECT pg_encoding_to_char(encoding) FROM pg_database WHERE datname = $1`, platform.DemoDatabase).Scan(&enc)
		if platform.IsNoRows(err) {
			return "", false, nil
		}
		return enc, err == nil, err
	}
	enc, exists, err := encoding()
	if err != nil {
		return r.fail(err)
	}
	if exists {
		if enc != "UTF8" {
			return r.refused("%s exists with encoding %s, not UTF8; it was not changed", platform.DemoDatabase, enc)
		}
		fmt.Fprintf(r.o.Stdout, "%s already exists (UTF8); nothing changed\nok\n", platform.DemoDatabase)
		return ExitOK
	}
	// The name is the constant platform.DemoDatabase; no user input reaches this statement.
	if _, err := pool.Exec(ctx, `CREATE DATABASE `+platform.DemoDatabase+` TEMPLATE template0 ENCODING 'UTF8'`); err != nil {
		return r.fail(fmt.Errorf("CREATE DATABASE %s failed: %w; nothing was retried", platform.DemoDatabase, err))
	}
	if enc, exists, err = encoding(); err != nil || !exists || enc != "UTF8" {
		return r.fail(fmt.Errorf("created %s but could not confirm it is UTF8 (exists=%v encoding=%s err=%v)", platform.DemoDatabase, exists, enc, err))
	}
	fmt.Fprintf(r.o.Stdout, "created %s (UTF8); next: seed migrate, reference, admin, demo-data\nok\n", platform.DemoDatabase)
	return ExitOK
}
