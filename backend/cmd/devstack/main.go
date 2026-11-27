// Command devstack starts DEVELOPMENT-ONLY stand-ins for PostgreSQL and Redis on machines without
// Docker: an embedded PostgreSQL 16 (real server binaries, data under ./.devdata) and an in-process
// Redis-compatible server (miniredis). Never use this in production; use docker-compose.yml or
// managed services instead. MongoDB is not provided: point MONGO_URI at a real instance.
//
//	go run ./cmd/devstack            # postgres on :5432 (user/pass postgres), redis on :6379
//
// Safety (ADR 0015):
//   - Before the embedded server starts, the data directory is checked read-only. embedded-postgres
//     deletes a data directory whose PG_VERSION is missing or different, so a non-empty pgdata whose
//     PG_VERSION is not exactly "16" or "16\n" is refused and the server is not started.
//   - The library always deletes and re-extracts <-data>/pgruntime on start (its binaries), so -data
//     must be a folder used only by devstack.
//   - The embedded configuration is unchanged: when the cluster is created for the first time the
//     library itself still creates the database "temantumbuh" (cluster default encoding). On an
//     existing cluster it creates nothing.
//   - After start, the cluster identity (data_directory, port, version 16) is verified, then the UTF8
//     development database temantumbuh_dev_utf8 is created once if absent (-ensure-dev-db, default
//     true). No retry, no ALTER, no DROP; no other database is touched. DATABASE_URL is printed only
//     when that database exists and is UTF8.
package main

import (
	"context"
	"flag"
	"fmt"
	"os"
	"os/signal"
	"path/filepath"
	"syscall"
	"time"

	"github.com/alicebob/miniredis/v2"
	embeddedpostgres "github.com/fergusstrange/embedded-postgres"

	"github.com/temantumbuh/backend/internal/platform"
)

func main() {
	pgPort := flag.Uint("pg-port", 5432, "PostgreSQL port")
	redisAddr := flag.String("redis-addr", "127.0.0.1:6379", "Redis listen address")
	dataDir := flag.String("data", ".devdata", "directory for PostgreSQL data and binaries cache")
	ensureDevDB := flag.Bool("ensure-dev-db", true, "create "+platform.DevDatabase+" (UTF8) if it does not exist")
	flag.Parse()

	abs, err := filepath.Abs(*dataDir)
	if err != nil {
		fmt.Fprintln(os.Stderr, "data directory:", err)
		os.Exit(1)
	}
	pgdata := filepath.Join(abs, "pgdata")
	state, err := platform.CheckDataDir(pgdata, "16")
	if err != nil {
		fmt.Fprintln(os.Stderr, "refused:", err)
		fmt.Fprintln(os.Stderr, "the embedded PostgreSQL was NOT started; nothing was changed. Point -data at a PostgreSQL 16 devstack folder or at a new, empty folder.")
		os.Exit(1)
	}
	fmt.Println("data directory:", pgdata, "("+string(state)+")")

	pg := embeddedpostgres.NewDatabase(embeddedpostgres.DefaultConfig().Version(embeddedpostgres.V16).Port(uint32(*pgPort)).
		Username("postgres").Password("postgres").Database("temantumbuh").
		DataPath(pgdata).RuntimePath(filepath.Join(abs, "pgruntime")).CachePath(filepath.Join(abs, "pgcache")).
		StartTimeout(3 * time.Minute))
	if err := pg.Start(); err != nil {
		fmt.Fprintln(os.Stderr, "postgres:", err)
		os.Exit(1)
	}
	stop := func(code int) {
		_ = pg.Stop()
		os.Exit(code)
	}

	ctx := context.Background()
	db, err := platform.OpenDB(ctx, fmt.Sprintf("postgres://postgres:postgres@127.0.0.1:%d/postgres?sslmode=disable", *pgPort))
	if err != nil {
		fmt.Fprintln(os.Stderr, "postgres connection:", err)
		stop(1)
	}
	status, err := platform.EnsureDevDatabase(ctx, db, platform.ClusterIdentity{DataDir: pgdata, Port: fmt.Sprint(*pgPort), Major: 16}, platform.DevDatabase, *ensureDevDB)
	db.Close()
	if err != nil {
		fmt.Fprintln(os.Stderr, "refused:", err)
		stop(1)
	}

	mr := miniredis.NewMiniRedis()
	if err := mr.StartAddr(*redisAddr); err != nil {
		fmt.Fprintln(os.Stderr, "redis:", err)
		stop(1)
	}
	fmt.Println("devstack ready")
	switch status {
	case platform.DevDBCreated, platform.DevDBReady:
		fmt.Printf("  %s: %s (UTF8)\n  DATABASE_URL=postgres://postgres:postgres@localhost:%d/%s?sslmode=disable\n", platform.DevDatabase, status, *pgPort, platform.DevDatabase)
	default:
		fmt.Printf("  %s does not exist and -ensure-dev-db=false: no DATABASE_URL is printed.\n  Create it with: CREATE DATABASE %s TEMPLATE template0 ENCODING 'UTF8'\n", platform.DevDatabase, platform.DevDatabase)
	}
	fmt.Printf("  REDIS_URL=redis://%s/0\n  next: with APP_ENV=development and that DATABASE_URL set:\n    go run ./cmd/seed migrate -plan -expect-db %s -expect-port %d  (see docs/setup/local-development.md)\n", *redisAddr, platform.DevDatabase, *pgPort)
	sig := make(chan os.Signal, 1)
	signal.Notify(sig, os.Interrupt, syscall.SIGTERM)
	<-sig
	mr.Close()
	_ = pg.Stop()
}
