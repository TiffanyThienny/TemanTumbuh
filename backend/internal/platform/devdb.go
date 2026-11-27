package platform

import (
	"context"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strconv"
	"strings"

	"github.com/jackc/pgx/v5/pgconn"
)

// DevDatabase is the UTF8 development database that devstack prepares (E1, ADR 0015). devstack
// never touches temantumbuh, temantumbuh_utf8 or any other database.
const DevDatabase = "temantumbuh_dev_utf8"

var safeDatabaseName = regexp.MustCompile(`^[a-z_][a-z0-9_]{0,62}$`)

// DataDirState is the result of CheckDataDir.
type DataDirState string

const (
	DataDirNew   DataDirState = "NEW"   // absent or empty: the embedded server initialises a new cluster
	DataDirReuse DataDirState = "REUSE" // PG_VERSION matches: the embedded server reuses the cluster
)

// CheckDataDir decides, read-only, whether the embedded PostgreSQL may be started on pgdata (K8).
// embedded-postgres deletes the whole data directory when PG_VERSION is missing or different
// (os.RemoveAll in cleanDataDirectoryAndInit), so anything other than an absent/empty directory or a
// matching PG_VERSION is refused before Start is called. Nothing is created, changed or deleted.
//
// PG_VERSION must be exactly wantMajor or wantMajor+"\n", compared byte for byte (F-02). This is
// deliberately stricter than embedded-postgres v1.34.0 (dataDirIsValid: TrimSuffix one "\n", then
// HasPrefix of the full version), so every folder accepted here is also reused by the library; any
// other content ("16\r\n", " 16", "16\n\n", ...) would make the library wipe the folder, and is
// refused. Re-audit dataDirIsValid whenever the library version changes.
func CheckDataDir(pgdata, wantMajor string) (DataDirState, error) {
	fi, err := os.Stat(pgdata)
	if errors.Is(err, os.ErrNotExist) {
		return DataDirNew, nil
	}
	if err != nil {
		return "", fmt.Errorf("cannot inspect %s: %w; refusing to start", pgdata, err)
	}
	if !fi.IsDir() {
		return "", fmt.Errorf("%s is not a directory; refusing to start", pgdata)
	}
	entries, err := os.ReadDir(pgdata)
	if err != nil {
		return "", fmt.Errorf("cannot list %s: %w; refusing to start", pgdata, err)
	}
	if len(entries) == 0 {
		return DataDirNew, nil
	}
	b, err := os.ReadFile(filepath.Join(pgdata, "PG_VERSION"))
	if err != nil {
		return "", fmt.Errorf("%s contains files but no readable PG_VERSION (%v); refusing to start so the embedded server cannot wipe it", pgdata, err)
	}
	if got := string(b); got != wantMajor && got != wantMajor+"\n" {
		shown := got
		if len(shown) > 32 {
			shown = shown[:32] + "..."
		}
		return "", fmt.Errorf("%s: PG_VERSION contains %q, not exactly %q or %q; refusing to start so the embedded server cannot wipe it (nothing was changed; back up the folder and inspect that file)",
			pgdata, shown, wantMajor, wantMajor+"\n")
	}
	return DataDirReuse, nil
}

// ClusterIdentity is what devstack expects the connected server to be.
type ClusterIdentity struct {
	DataDir string // absolute pgdata path of the devstack cluster
	Port    string
	Major   int
}

func samePath(a, b string) bool {
	a, b = filepath.Clean(a), filepath.Clean(b)
	if runtime.GOOS == "windows" {
		return strings.EqualFold(a, b)
	}
	return a == b
}

// VerifyCluster checks, read-only, that the connected server is exactly the devstack cluster.
func VerifyCluster(ctx context.Context, db *DB, want ClusterIdentity) error {
	tx, err := BeginReadOnly(ctx, db.Pool)
	if err != nil {
		return err
	}
	defer func() { _ = tx.Rollback(ctx) }()
	var dataDir, port, versionNum string
	if err := tx.QueryRow(ctx, `SELECT current_setting('data_directory'), current_setting('port'), current_setting('server_version_num')`).
		Scan(&dataDir, &port, &versionNum); err != nil {
		return fmt.Errorf("read cluster identity: %w", err)
	}
	if !samePath(dataDir, want.DataDir) {
		return fmt.Errorf("connected server data_directory is %s, not the devstack cluster %s; nothing was created", dataDir, want.DataDir)
	}
	if port != want.Port {
		return fmt.Errorf("connected server port is %s, not %s; nothing was created", port, want.Port)
	}
	n, err := strconv.Atoi(versionNum)
	if err != nil || n/10000 != want.Major {
		return fmt.Errorf("connected server version %s is not PostgreSQL %d; nothing was created", versionNum, want.Major)
	}
	return nil
}

// DevDBStatus is the outcome of EnsureDevDatabase.
type DevDBStatus string

const (
	DevDBCreated DevDBStatus = "CREATED"
	DevDBReady   DevDBStatus = "READY"   // exists and is UTF8
	DevDBMissing DevDBStatus = "MISSING" // absent and creation was not requested
)

// ErrDevDBNotUTF8 means the development database exists with another encoding; it is left untouched.
var ErrDevDBNotUTF8 = errors.New("development database exists but is not UTF8")

func devDBEncoding(ctx context.Context, db *DB, name string) (string, bool, error) {
	tx, err := BeginReadOnly(ctx, db.Pool)
	if err != nil {
		return "", false, err
	}
	defer func() { _ = tx.Rollback(ctx) }()
	var enc string
	err = tx.QueryRow(ctx, `SELECT pg_encoding_to_char(encoding) FROM pg_database WHERE datname = $1`, name).Scan(&enc)
	if IsNoRows(err) {
		return "", false, nil
	}
	return enc, err == nil, err
}

// EnsureDevDatabase verifies the cluster identity first, then reads pg_database. If name is absent
// and create is true it issues exactly one CREATE DATABASE ... TEMPLATE template0 ENCODING 'UTF8'.
// Any error stops without retry (K5). It never alters or drops a database. db must be connected to
// the maintenance database of the cluster.
func EnsureDevDatabase(ctx context.Context, db *DB, want ClusterIdentity, name string, create bool) (DevDBStatus, error) {
	if !safeDatabaseName.MatchString(name) {
		return "", fmt.Errorf("invalid database name %q", name)
	}
	if err := VerifyCluster(ctx, db, want); err != nil {
		return "", err
	}
	enc, exists, err := devDBEncoding(ctx, db, name)
	if err != nil {
		return "", fmt.Errorf("read pg_database: %w", err)
	}
	if exists {
		if enc != "UTF8" {
			return "", fmt.Errorf("%w: %s uses %s; it was not changed. Create another UTF8 database from template0 and point DATABASE_URL to it", ErrDevDBNotUTF8, name, enc)
		}
		return DevDBReady, nil
	}
	if !create {
		return DevDBMissing, nil
	}
	if _, err := db.Pool.Exec(ctx, `CREATE DATABASE `+name+` TEMPLATE template0 ENCODING 'UTF8'`); err != nil {
		code := ""
		var pe *pgconn.PgError
		if errors.As(err, &pe) {
			code = pe.Code
		}
		return "", fmt.Errorf("CREATE DATABASE %s failed (SQLSTATE %s): %w; nothing was retried. Create it manually: CREATE DATABASE %s TEMPLATE template0 ENCODING 'UTF8'", name, code, err, name)
	}
	enc, exists, err = devDBEncoding(ctx, db, name)
	if err != nil || !exists || enc != "UTF8" {
		return "", fmt.Errorf("created %s but could not confirm it is UTF8 (exists=%v encoding=%s err=%v)", name, exists, enc, err)
	}
	return DevDBCreated, nil
}
