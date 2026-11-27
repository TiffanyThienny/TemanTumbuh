package platform

import (
	"errors"
	"fmt"
	"slices"
	"strings"
)

// GateInput holds the explicit inputs every seed subcommand requires (TT-018 §12, ADR 0015).
type GateInput struct {
	ExpectDB   string // must equal current_database()
	ExpectPort string // must equal current_setting('port')
	AppEnv     string // must be set explicitly; production is always refused
}

// GateError is a refusal by a safety check. Missing reports a missing required input (exit code 2);
// otherwise it is a refusal (exit code 3). Nothing is changed when a GateError is returned.
type GateError struct {
	Missing bool
	Reason  string
	Err     error // optional sentinel (ErrSchemaMismatch, ErrStateChanged) for errors.Is
}

func (e *GateError) Error() string { return e.Reason }
func (e *GateError) Unwrap() error { return e.Err }

func missing(reason string) error { return &GateError{Missing: true, Reason: reason} }
func refuse(format string, a ...any) error {
	return &GateError{Reason: fmt.Sprintf(format, a...)}
}

// CheckGateInput validates the required inputs before any database connection is made.
func CheckGateInput(in GateInput) error {
	switch {
	case strings.TrimSpace(in.ExpectDB) == "":
		return missing("-expect-db is required (the exact database name to act on)")
	case strings.TrimSpace(in.ExpectPort) == "":
		return missing("-expect-port is required (the exact PostgreSQL port)")
	case strings.TrimSpace(in.AppEnv) == "":
		return missing("APP_ENV must be set explicitly (development or test)")
	case in.AppEnv == "production":
		return refuse("APP_ENV=production: refused; production changes need a separate, approved procedure")
	case in.AppEnv != "development" && in.AppEnv != "test":
		return refuse("APP_ENV=%q is not allowed (only development or test)", in.AppEnv)
	}
	return nil
}

// DemoDatabase is the only database `seed demo` may ever write to (A2, ADR 0015).
const DemoDatabase = "temantumbuh_demo"

// CheckDemoInput validates the demo seed's inputs before any connection: the common inputs, the
// pinned database name and APP_ENV=development. Any other database name is always refused.
func CheckDemoInput(in GateInput) error {
	if err := CheckGateInput(in); err != nil {
		return err
	}
	if in.ExpectDB != DemoDatabase {
		return refuse("seed demo writes only to %s; %q is refused (no flag overrides this)", DemoDatabase, in.ExpectDB)
	}
	if in.AppEnv != "development" {
		return refuse("seed demo requires APP_ENV=development (got %q)", in.AppEnv)
	}
	return nil
}

// isLocalAddress accepts a Unix socket (empty) or a loopback address.
func isLocalAddress(a string) bool {
	return a == "" || a == "127.0.0.1" || a == "::1" || strings.HasPrefix(a, "127.")
}

// CheckTarget verifies that the connected server is exactly the one the caller named.
func CheckTarget(s *MigrationStatus, in GateInput) error {
	if err := CheckGateInput(in); err != nil {
		return err
	}
	if s.Server.Database != in.ExpectDB {
		return refuse("connected database is %q, not the expected %q", s.Server.Database, in.ExpectDB)
	}
	if s.Server.Port != in.ExpectPort {
		return refuse("connected server port is %s, not the expected %s", s.Server.Port, in.ExpectPort)
	}
	if !isLocalAddress(s.Server.Address) {
		return refuse("server address %s is not local; APP_ENV=%s allows only a local server", s.Server.Address, in.AppEnv)
	}
	if !s.UTF8() {
		return refuse("database encoding is %s, not UTF8", s.Server.Encoding)
	}
	return nil
}

// MigrateRequest is what every Migrate call must state (F-07/F-08, ADR 0015). Migrate evaluates the
// full gate again with these inputs after it holds the migration lock; there is no ungated path.
type MigrateRequest struct {
	Input   GateInput // -expect-db, -expect-port, APP_ENV
	Confirm string    // -confirm-existing-data (the database name) when the database holds data
	// Preflight is the status the caller decided on (optional). When set, any difference from the
	// status read under the lock refuses with ErrStateChanged before anything is created.
	Preflight *MigrationStatus
}

// ErrStateChanged is returned (wrapped in a GateError) when the database changed between the
// caller's preflight and the status read under the migration lock.
var ErrStateChanged = errors.New("database changed between the preflight and the migration lock")

// sameDecisionState reports whether two statuses lead to the same gate decision inputs.
func sameDecisionState(a, b *MigrationStatus) bool {
	return a.Server.Database == b.Server.Database && a.Server.Port == b.Server.Port && a.Server.Encoding == b.Server.Encoding &&
		a.State == b.State && a.Data == b.Data && slices.Equal(a.Applied, b.Applied) && slices.Equal(a.Pending, b.Pending) &&
		slices.Equal(a.AppTables, b.AppTables) && slices.Equal(a.Objects, b.Objects) && slices.Equal(a.DataTables, b.DataTables)
}

// describeChange names what differs between two statuses, for the refusal message.
func describeChange(a, b *MigrationStatus) string {
	var d []string
	if a.State != b.State {
		d = append(d, fmt.Sprintf("state %s -> %s", a.State, b.State))
	}
	if a.Data != b.Data || !slices.Equal(a.DataTables, b.DataTables) {
		d = append(d, fmt.Sprintf("data %s [%s] -> %s [%s]", a.Data, strings.Join(a.DataTables, ", "), b.Data, strings.Join(b.DataTables, ", ")))
	}
	if !slices.Equal(a.Applied, b.Applied) {
		d = append(d, fmt.Sprintf("applied [%s] -> [%s]", strings.Join(a.Applied, ", "), strings.Join(b.Applied, ", ")))
	}
	if !slices.Equal(a.AppTables, b.AppTables) || !slices.Equal(a.Objects, b.Objects) {
		d = append(d, "application objects changed")
	}
	if len(d) == 0 {
		d = append(d, "server identity changed")
	}
	return strings.Join(d, "; ")
}

// MigrateDecision is the outcome of CheckMigrationGate when nothing refuses.
type MigrateDecision struct {
	UpToDate bool     // MANAGED: nothing to apply
	Pending  []string // versions that will be applied
}

// CheckMigrationGate is the fail-closed decision for `seed migrate`. confirm must repeat the database
// name when the database already holds application data.
func CheckMigrationGate(s *MigrationStatus, in GateInput, confirm string) (*MigrateDecision, error) {
	if err := CheckTarget(s, in); err != nil {
		return nil, err
	}
	switch s.State {
	case StateManaged:
		return &MigrateDecision{UpToDate: true}, nil
	case StateNew, StateManagedPending:
	case StateMismatch, StateForeign:
		return nil, &GateError{Reason: fmt.Sprintf("schema state %s (%s): refused", s.State, s.Reason), Err: ErrSchemaMismatch}
	default:
		return nil, refuse("unknown schema state %q: refused", s.State)
	}
	switch s.Data {
	case DataEmpty:
	case DataHasData:
		if confirm != s.Server.Database {
			return nil, refuse("database %s already holds application data in [%s]; repeat its name with -confirm-existing-data to proceed",
				s.Server.Database, strings.Join(s.DataTables, ", "))
		}
	default:
		return nil, refuse("existing-data check did not complete (%s): refused", s.DataError)
	}
	return &MigrateDecision{Pending: append([]string(nil), s.Pending...)}, nil
}
