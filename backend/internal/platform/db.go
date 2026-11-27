// Package platform holds infrastructure adapters: PostgreSQL, Redis, MongoDB, storage.
package platform

import (
	"context"
	"errors"
	"fmt"
	"io/fs"
	"sort"
	"strings"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgxpool"
)

// Querier is satisfied by *pgxpool.Pool and pgx.Tx.
type Querier interface {
	Exec(ctx context.Context, sql string, args ...any) (pgconn.CommandTag, error)
	Query(ctx context.Context, sql string, args ...any) (pgx.Rows, error)
	QueryRow(ctx context.Context, sql string, args ...any) pgx.Row
}

type DB struct{ Pool *pgxpool.Pool }

func OpenDB(ctx context.Context, url string) (*DB, error) {
	cfg, err := pgxpool.ParseConfig(url)
	if err != nil {
		return nil, fmt.Errorf("parse DATABASE_URL: %w", err)
	}
	pool, err := pgxpool.NewWithConfig(ctx, cfg)
	if err != nil {
		return nil, err
	}
	if err := pool.Ping(ctx); err != nil {
		pool.Close()
		return nil, fmt.Errorf("postgres ping: %w", err)
	}
	return &DB{Pool: pool}, nil
}

func (d *DB) Close() { d.Pool.Close() }

// Tx runs fn in a transaction; it commits when fn returns nil.
func (d *DB) Tx(ctx context.Context, fn func(tx pgx.Tx) error) error {
	tx, err := d.Pool.Begin(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback(ctx) }()
	if err := fn(tx); err != nil {
		return err
	}
	return tx.Commit(ctx)
}

// migrationLockKey is the PostgreSQL advisory-lock key reserved for schema migrations
// ("TTMIGR" in ASCII). It must differ from every other advisory key in the code (e.g. 4242 in admin.go).
const migrationLockKey int64 = 0x5454_4D49_4752

// MigrationLockWait is how long Migrate waits for another process's migration to finish.
var MigrationLockWait = 60 * time.Second

// ErrMigrationLocked is returned when another process holds the migration lock past MigrationLockWait.
var ErrMigrationLocked = errors.New("another migration is already running on this database")

// ErrSchemaMismatch is returned when the ledger holds versions that are unknown or out of order.
var ErrSchemaMismatch = errors.New("schema_migrations does not match the embedded migrations")

// Migrate applies every *.up.sql file in order that has not been applied yet. Order (F-07/F-08):
//  1. the request's inputs are checked (CheckGateInput) before anything else;
//  2. a session-level advisory lock is taken on one dedicated connection for the whole run;
//  3. under the lock, the status is read again (read-only, on that connection) and the full gate
//     (CheckMigrationGate: target, local server, UTF8, state, existing data + confirmation) is applied;
//     if req.Preflight is set, any difference from it refuses with ErrStateChanged;
//  4. only then is public.schema_migrations created (if absent) and are the pending files applied.
//
// A refusal creates nothing (no ledger, no object) and returns a *GateError. An up-to-date database
// returns no versions. Only `seed migrate` and tests call it; the API never does (ADR 0015).
func (d *DB) Migrate(ctx context.Context, files fs.FS, req MigrateRequest) ([]string, error) {
	if err := CheckGateInput(req.Input); err != nil {
		return nil, err
	}
	conn, err := d.Pool.Acquire(ctx)
	if err != nil {
		return nil, err
	}
	defer conn.Release()
	if err := acquireMigrationLock(ctx, conn.Conn(), MigrationLockWait); err != nil {
		return nil, err
	}
	defer func() {
		var released bool
		err := conn.QueryRow(context.Background(), `SELECT pg_advisory_unlock($1)`, migrationLockKey).Scan(&released)
		if err != nil || !released {
			// Never hand a connection that may still hold the lock back to the pool.
			_ = conn.Conn().Close(context.Background())
		}
	}()

	// The gate, evaluated again with the lock held: no other migrator can change the ledger now.
	st, err := migrationStatus(ctx, conn, files)
	if err != nil {
		return nil, err
	}
	decision, err := CheckMigrationGate(st, req.Input, req.Confirm)
	if err != nil {
		return nil, err
	}
	if decision.UpToDate {
		return nil, nil // nothing to apply (e.g. another process migrated while this one waited)
	}
	if req.Preflight != nil && !sameDecisionState(req.Preflight, st) {
		return nil, &GateError{Reason: fmt.Sprintf("%v (%s); nothing was applied; run the preflight again", ErrStateChanged, describeChange(req.Preflight, st)), Err: ErrStateChanged}
	}

	if _, err := conn.Exec(ctx, `CREATE TABLE IF NOT EXISTS public.schema_migrations (version text PRIMARY KEY, applied_at timestamptz NOT NULL DEFAULT now())`); err != nil {
		return nil, err
	}
	names, err := fs.Glob(files, "*.up.sql")
	if err != nil {
		return nil, err
	}
	sort.Strings(names)
	// Defence in depth (A5): refuse unknown or gapped ledgers even if a caller skipped the gate.
	rows, err := conn.Query(ctx, `SELECT version FROM public.schema_migrations ORDER BY version`)
	if err != nil {
		return nil, err
	}
	ledger, err := pgx.CollectRows(rows, pgx.RowTo[string])
	if err != nil {
		return nil, err
	}
	for i, v := range ledger {
		if i >= len(names) || strings.TrimSuffix(names[i], ".up.sql") != v {
			return nil, fmt.Errorf("%w: applied [%s] is not a prefix of the embedded migrations", ErrSchemaMismatch, strings.Join(ledger, ", "))
		}
	}
	var applied []string
	for _, n := range names[len(ledger):] {
		version := strings.TrimSuffix(n, ".up.sql")
		sqlBytes, err := fs.ReadFile(files, n)
		if err != nil {
			return applied, err
		}
		if err := applyMigration(ctx, conn.Conn(), n, version, string(sqlBytes)); err != nil {
			return applied, err
		}
		applied = append(applied, version)
	}
	return applied, nil
}

// applyMigration runs one migration file and records it in one transaction on the locked connection.
func applyMigration(ctx context.Context, conn *pgx.Conn, name, version, sql string) error {
	tx, err := conn.Begin(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback(ctx) }()
	// Unqualified objects in a migration always land in public, whatever the role's search_path (A3).
	if _, err := tx.Exec(ctx, `SET LOCAL search_path TO public`); err != nil {
		return err
	}
	if _, err := tx.Exec(ctx, sql); err != nil {
		return fmt.Errorf("migration %s: %w", name, err)
	}
	if _, err := tx.Exec(ctx, `INSERT INTO public.schema_migrations(version) VALUES ($1)`, version); err != nil {
		return err
	}
	return tx.Commit(ctx)
}

// acquireMigrationLock polls pg_try_advisory_lock until it succeeds, the wait expires or ctx ends.
func acquireMigrationLock(ctx context.Context, conn *pgx.Conn, wait time.Duration) error {
	deadline := time.Now().Add(wait)
	for {
		var ok bool
		if err := conn.QueryRow(ctx, `SELECT pg_try_advisory_lock($1)`, migrationLockKey).Scan(&ok); err != nil {
			return err
		}
		if ok {
			return nil
		}
		if time.Now().After(deadline) {
			return ErrMigrationLocked
		}
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(200 * time.Millisecond):
		}
	}
}

// PG error helpers.

func pgCode(err error) (string, string) {
	var pe *pgconn.PgError
	if errors.As(err, &pe) {
		return pe.Code, pe.ConstraintName
	}
	return "", ""
}

// IsUniqueViolation reports a unique_violation, optionally for a named constraint.
func IsUniqueViolation(err error, constraint string) bool {
	code, name := pgCode(err)
	return code == "23505" && (constraint == "" || name == constraint)
}

// IsExclusionViolation reports an exclusion_violation (e.g. overlapping bookings).
func IsExclusionViolation(err error) bool {
	code, _ := pgCode(err)
	return code == "23P01"
}

// IsForeignKeyViolation reports a foreign_key_violation.
func IsForeignKeyViolation(err error) bool {
	code, _ := pgCode(err)
	return code == "23503"
}

func IsNoRows(err error) bool { return errors.Is(err, pgx.ErrNoRows) }
