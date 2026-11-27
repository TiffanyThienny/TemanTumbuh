package platform

import (
	"context"
	"fmt"
	"io/fs"
	"sort"
	"strings"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
)

// SchemaState classifies a database against the embedded migrations (TT-018 §12, ADR 0015).
type SchemaState string

const (
	// StateNew: no application object at all; schema_migrations absent, or present and empty.
	StateNew SchemaState = "NEW"
	// StateManaged: every embedded migration is applied and nothing else.
	StateManaged SchemaState = "MANAGED"
	// StateManagedPending: the applied versions are a prefix of the embedded list; the rest is pending.
	StateManagedPending SchemaState = "MANAGED_PENDING"
	// StateMismatch: an applied version the binary does not know, or a gap in the applied versions.
	StateMismatch SchemaState = "MISMATCH"
	// StateForeign: application objects exist but schema_migrations is absent or empty.
	StateForeign SchemaState = "FOREIGN"
)

// DataState reports whether any data-bearing application relation holds a row.
type DataState string

const (
	DataEmpty   DataState = "EMPTY"
	DataHasData DataState = "HAS_DATA"
	// DataUnknown: the check could not complete (permission, unpopulated materialized view, foreign
	// table, ...); callers treat it as a refusal.
	DataUnknown DataState = "UNKNOWN"
)

// AllowedExtensions are the only extensions that do not count as application objects (K4):
// plpgsql is installed in every database, btree_gist is installed by migration 0001.
var AllowedExtensions = []string{"plpgsql", "btree_gist"}

// ServerInfo is reported by the server itself, never parsed from the connection URL.
type ServerInfo struct {
	Database string
	Port     string
	Address  string // inet_server_addr(); empty for a Unix socket
	Version  string
	Encoding string
}

// MigrationStatus is the read-only view of a database's schema state.
type MigrationStatus struct {
	State      SchemaState
	Server     ServerInfo
	Embedded   []string // embedded migration versions, sorted
	Applied    []string // versions recorded in public.schema_migrations, sorted
	Pending    []string // embedded versions not applied (only for NEW and MANAGED_PENDING)
	Unknown    []string // applied versions the binary does not embed
	Gap        bool     // applied versions are not a prefix of the embedded list
	Reason     string   // short explanation for MISMATCH and FOREIGN
	HasLedger  bool     // public.schema_migrations exists
	AppTables  []string // data-bearing relations (tables, partitions, materialized views, foreign tables)
	Objects    []string // other application objects (schemas, views, sequences, routines, types, ...)
	Data       DataState
	DataTables []string // relations holding at least one row (names only, never contents)
	DataError  string   // set when Data is UNKNOWN
}

// UTF8 reports whether the database encoding is UTF8.
func (s *MigrationStatus) UTF8() bool { return s.Server.Encoding == "UTF8" }

// EmbeddedVersions lists the *.up.sql versions in files, sorted.
func EmbeddedVersions(files fs.FS) ([]string, error) {
	names, err := fs.Glob(files, "*.up.sql")
	if err != nil {
		return nil, err
	}
	sort.Strings(names)
	out := make([]string, 0, len(names))
	for _, n := range names {
		out = append(out, strings.TrimSuffix(n, ".up.sql"))
	}
	return out, nil
}

// TxStarter is a pool or a single (locked) connection.
type TxStarter interface {
	BeginTx(ctx context.Context, opts pgx.TxOptions) (pgx.Tx, error)
}

var (
	_ TxStarter = (*pgxpool.Pool)(nil)
	_ TxStarter = (*pgxpool.Conn)(nil)
)

// BeginReadOnly opens a READ ONLY transaction with a short statement timeout. PostgreSQL rejects
// every write inside it (SQLSTATE 25006). The caller must roll it back.
func BeginReadOnly(ctx context.Context, pool TxStarter) (pgx.Tx, error) {
	tx, err := pool.BeginTx(ctx, pgx.TxOptions{AccessMode: pgx.ReadOnly})
	if err != nil {
		return nil, err
	}
	if _, err := tx.Exec(ctx, `SET LOCAL statement_timeout = '15s'`); err != nil {
		_ = tx.Rollback(ctx)
		return nil, err
	}
	return tx, nil
}

// nonSystemNamespace is a SQL predicate on a pg_namespace alias n.
const nonSystemNamespace = `n.nspname NOT IN ('pg_catalog','information_schema') AND n.nspname NOT LIKE 'pg\_toast%' AND n.nspname NOT LIKE 'pg\_temp%'`

// notExtensionMember is a SQL predicate: the object (catalog, oid) is not owned by an extension.
func notExtensionMember(catalog, oid string) string {
	return `NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid = '` + catalog + `'::regclass AND d.objid = ` + oid + ` AND d.deptype = 'e')`
}

// MigrationStatus inspects the database without changing it: everything runs in one READ ONLY
// transaction that is rolled back, and no CREATE ... IF NOT EXISTS is ever issued.
func (d *DB) MigrationStatus(ctx context.Context, files fs.FS) (*MigrationStatus, error) {
	return migrationStatus(ctx, d.Pool, files)
}

// migrationStatus is MigrationStatus on a given pool or connection (Migrate uses its locked connection).
func migrationStatus(ctx context.Context, on TxStarter, files fs.FS) (*MigrationStatus, error) {
	embedded, err := EmbeddedVersions(files)
	if err != nil {
		return nil, err
	}
	tx, err := BeginReadOnly(ctx, on)
	if err != nil {
		return nil, err
	}
	defer func() { _ = tx.Rollback(ctx) }()

	st := &MigrationStatus{Embedded: embedded}
	if err := tx.QueryRow(ctx, `SELECT current_database(), current_setting('port'), COALESCE(host(inet_server_addr()), ''),
		current_setting('server_version'), pg_encoding_to_char(d.encoding)
		FROM pg_database d WHERE d.datname = current_database()`).
		Scan(&st.Server.Database, &st.Server.Port, &st.Server.Address, &st.Server.Version, &st.Server.Encoding); err != nil {
		return nil, fmt.Errorf("read server info: %w", err)
	}

	// Relations (tables, partitions, materialized views, foreign tables, views, sequences, composite types).
	type rel struct{ schema, name, kind string }
	rows, err := tx.Query(ctx, `SELECT n.nspname, c.relname, c.relkind::text FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
		WHERE c.relkind IN ('r','p','m','f','v','S','c') AND `+nonSystemNamespace+` AND `+notExtensionMember("pg_class", "c.oid")+`
		ORDER BY 1, 2`)
	if err != nil {
		return nil, fmt.Errorf("list relations: %w", err)
	}
	rels, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (rel, error) {
		var x rel
		return x, r.Scan(&x.schema, &x.name, &x.kind)
	})
	if err != nil {
		return nil, fmt.Errorf("list relations: %w", err)
	}
	kindName := map[string]string{"v": "view", "S": "sequence", "c": "composite type"}
	var dataRels []rel
	for _, t := range rels {
		full := t.schema + "." + t.name
		switch t.kind {
		case "r", "p", "m", "f":
			if t.schema == "public" && t.name == "schema_migrations" && t.kind == "r" {
				st.HasLedger = true
				continue
			}
			dataRels = append(dataRels, t)
			st.AppTables = append(st.AppTables, full)
		default:
			st.Objects = append(st.Objects, kindName[t.kind]+" "+full)
		}
	}

	// Other user objects, excluding extension members.
	objectQueries := []string{
		`SELECT 'schema ' || n.nspname FROM pg_namespace n WHERE ` + nonSystemNamespace + ` AND n.nspname <> 'public' AND ` + notExtensionMember("pg_namespace", "n.oid"),
		`SELECT 'routine ' || n.nspname || '.' || p.proname FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace WHERE ` + nonSystemNamespace + ` AND ` + notExtensionMember("pg_proc", "p.oid"),
		`SELECT 'type ' || n.nspname || '.' || t.typname FROM pg_type t JOIN pg_namespace n ON n.oid = t.typnamespace
			WHERE t.typtype IN ('b','d','e','r','m') AND t.typcategory <> 'A' AND ` + nonSystemNamespace + ` AND ` + notExtensionMember("pg_type", "t.oid"),
		`SELECT 'event trigger ' || e.evtname FROM pg_event_trigger e WHERE ` + notExtensionMember("pg_event_trigger", "e.oid"),
		`SELECT 'extension ' || x.extname FROM pg_extension x WHERE x.extname <> ALL($1)`,
	}
	for i, q := range objectQueries {
		var args []any
		if i == len(objectQueries)-1 {
			args = append(args, AllowedExtensions)
		}
		rows, err := tx.Query(ctx, q+` ORDER BY 1`, args...)
		if err != nil {
			return nil, fmt.Errorf("list objects: %w", err)
		}
		names, err := pgx.CollectRows(rows, pgx.RowTo[string])
		if err != nil {
			return nil, fmt.Errorf("list objects: %w", err)
		}
		st.Objects = append(st.Objects, names...)
	}

	if st.HasLedger {
		rows, err := tx.Query(ctx, `SELECT version FROM public.schema_migrations ORDER BY version`)
		if err != nil {
			return nil, fmt.Errorf("read schema_migrations: %w", err)
		}
		if st.Applied, err = pgx.CollectRows(rows, pgx.RowTo[string]); err != nil {
			return nil, fmt.Errorf("read schema_migrations: %w", err)
		}
	}
	classify(st)

	// Existing-data check: one EXISTS per local data-bearing relation. Foreign tables are never
	// queried (that would contact another server), so their presence makes the result UNKNOWN.
	st.Data = DataEmpty
	for _, t := range dataRels {
		full := t.schema + "." + t.name
		if t.kind == "f" {
			st.Data, st.DataError, st.DataTables = DataUnknown, "foreign table "+full+" not inspected", nil
			return st, nil
		}
		var has bool
		q := `SELECT EXISTS (SELECT 1 FROM ` + pgx.Identifier{t.schema, t.name}.Sanitize() + ` LIMIT 1)`
		if err := tx.QueryRow(ctx, q).Scan(&has); err != nil {
			// The failed statement aborts the transaction; the result is UNKNOWN (a refusal for callers).
			st.Data, st.DataError, st.DataTables = DataUnknown, full+": "+err.Error(), nil
			return st, nil
		}
		if has {
			st.Data = DataHasData
			st.DataTables = append(st.DataTables, full)
		}
	}
	return st, nil
}

// classify sets State, Pending, Unknown, Gap and Reason from Embedded, Applied, HasLedger, AppTables and Objects.
func classify(st *MigrationStatus) {
	known := map[string]bool{}
	for _, v := range st.Embedded {
		known[v] = true
	}
	for _, v := range st.Applied {
		if !known[v] {
			st.Unknown = append(st.Unknown, v)
		}
	}
	empty := len(st.AppTables) == 0 && len(st.Objects) == 0
	switch {
	case empty && len(st.Applied) == 0:
		st.State = StateNew
		st.Pending = append([]string(nil), st.Embedded...)
		return
	case !st.HasLedger:
		st.State, st.Reason = StateForeign, "application objects exist but public.schema_migrations does not: "+firstObjects(st)
		return
	case len(st.Applied) == 0:
		st.State, st.Reason = StateForeign, "public.schema_migrations is empty but application objects exist: "+firstObjects(st)
		return
	case len(st.Unknown) > 0:
		st.State, st.Reason = StateMismatch, "applied versions unknown to this binary: "+strings.Join(st.Unknown, ", ")
		return
	}
	for i, v := range st.Applied {
		if i >= len(st.Embedded) || st.Embedded[i] != v {
			st.State, st.Gap = StateMismatch, true
			st.Reason = "applied versions are not a prefix of the embedded migrations (gap): " + strings.Join(st.Applied, ", ")
			return
		}
	}
	st.Pending = append([]string(nil), st.Embedded[len(st.Applied):]...)
	if len(st.Pending) == 0 {
		st.State = StateManaged
	} else {
		st.State = StateManagedPending
	}
}

// firstObjects names up to five application objects for an error message.
func firstObjects(st *MigrationStatus) string {
	all := append(append([]string(nil), st.AppTables...), st.Objects...)
	if len(all) > 5 {
		return strings.Join(all[:5], ", ") + fmt.Sprintf(", ... (%d total)", len(all))
	}
	return strings.Join(all, ", ")
}

// Summary is a short, secret-free description for logs and command output.
func (s *MigrationStatus) Summary() string {
	addr := s.Server.Address
	if addr == "" {
		addr = "socket"
	}
	b := &strings.Builder{}
	fmt.Fprintf(b, "database=%s port=%s address=%s server=%s encoding=%s\n", s.Server.Database, s.Server.Port, addr, s.Server.Version, s.Server.Encoding)
	fmt.Fprintf(b, "state=%s applied=[%s] pending=[%s]", s.State, strings.Join(s.Applied, ", "), strings.Join(s.Pending, ", "))
	if s.Reason != "" {
		fmt.Fprintf(b, " reason=%q", s.Reason)
	}
	fmt.Fprintf(b, "\nexisting data=%s", s.Data)
	if len(s.DataTables) > 0 {
		fmt.Fprintf(b, " tables=[%s]", strings.Join(s.DataTables, ", "))
	}
	if s.DataError != "" {
		fmt.Fprintf(b, " error=%q", s.DataError)
	}
	return b.String()
}

// CheckServeSchema accepts only a fully migrated database that matches this binary (MANAGED).
func CheckServeSchema(s *MigrationStatus) error {
	if s.State == StateManaged {
		return nil
	}
	hint := fmt.Sprintf("inspect with: go run ./cmd/seed migrate -plan -expect-db %s -expect-port %s (APP_ENV set to development or test)", s.Server.Database, s.Server.Port)
	switch s.State {
	case StateNew, StateManagedPending:
		return fmt.Errorf("database %s has pending migrations [%s]; the API never migrates: apply them explicitly with `go run ./cmd/seed migrate -expect-db %s -expect-port %s` (APP_ENV set); %s",
			s.Server.Database, strings.Join(s.Pending, ", "), s.Server.Database, s.Server.Port, hint)
	default:
		return fmt.Errorf("database %s schema state %s (%s); refusing; %s", s.Server.Database, s.State, s.Reason, hint)
	}
}

// CheckCompat is the single compatibility rule for the API and every seed command (C1):
// the schema must be MANAGED and the database encoding UTF8.
func CheckCompat(s *MigrationStatus) error {
	if err := CheckServeSchema(s); err != nil {
		return err
	}
	if !s.UTF8() {
		return fmt.Errorf("database %s uses encoding %s, not UTF8; refusing (create a UTF8 database from template0)", s.Server.Database, s.Server.Encoding)
	}
	return nil
}

// CheckStartup is the API's only database action before serving: a read-only status check and
// CheckCompat. It never migrates and never seeds.
func (d *DB) CheckStartup(ctx context.Context, files fs.FS) (*MigrationStatus, error) {
	st, err := d.MigrationStatus(ctx, files)
	if err != nil {
		return nil, err
	}
	return st, CheckCompat(st)
}
