// Command seed applies migrations explicitly and inserts development data.
//
// Every subcommand needs APP_ENV=development or test; passwords come only from SEED_PASSWORD.
//
//	go run ./cmd/seed migrate -expect-db NAME -expect-port PORT [-confirm-existing-data NAME] [-plan]
//	go run ./cmd/seed reference -expect-db NAME -expect-port PORT
//	go run ./cmd/seed admin -expect-db NAME -expect-port PORT -email EMAIL [-name NAME]
//	go run ./cmd/seed admin -expect-db NAME -expect-port PORT -email EMAIL -admin-id ID -confirm-reset-admin EMAIL
//	go run ./cmd/seed teacher -expect-db NAME -expect-port PORT -email EMAIL -name NAME
//	go run ./cmd/seed materials -expect-db NAME -expect-port PORT -manifest FILE -storage-dir DIR
//	go run ./cmd/seed demo -expect-db temantumbuh_demo -expect-port PORT [-confirm-existing-data temantumbuh_demo]
//
// Only `migrate` changes the schema, and only after the fail-closed gate; the other subcommands
// refuse unless the schema is fully migrated. See internal/seedcmd.
package main

import (
	"context"
	"os"

	"github.com/temantumbuh/backend/internal/seedcmd"
)

func main() {
	os.Exit(seedcmd.Run(context.Background(), os.Args[1:], seedcmd.Options{Getenv: os.Getenv, Stdout: os.Stdout, Stderr: os.Stderr}))
}
