package app

import (
	"context"
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/temantumbuh/backend/internal/seedcmd"
	"github.com/temantumbuh/backend/migrations"
)

// Human request 2026-12-10: `seed teacher` and `seed materials` for development databases.
func TestSeedTeacherAndMaterials(t *testing.T) {
	name, url, db := managedTestDatabase(t)
	ctx := context.Background()
	env := map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": seedTestPassword}
	target := []string{"-expect-db", name, "-expect-port", port()}
	cmd := func(c string, extra ...string) []string { return append(append([]string{c}, target...), extra...) }
	const email = "guru.satu@test.local"

	if r := runSeed(t, migrations.FS, env, cmd("reference")...); r.code != seedcmd.ExitOK {
		t.Fatalf("reference: %+v", r)
	}
	// The -password flag and a missing SEED_PASSWORD are refused before connecting.
	if r := runSeed(t, migrations.FS, env, cmd("teacher", "-email", email, "-name", "Bu Satu", "-password=Secret123")...); r.code != seedcmd.ExitUsage || strings.Contains(r.stdout+r.stderr, "Secret123") {
		t.Fatalf("-password: %+v", r)
	}
	if r := runSeed(t, migrations.FS, map[string]string{"DATABASE_URL": url, "APP_ENV": "test"}, cmd("teacher", "-email", email, "-name", "Bu Satu")...); r.code != seedcmd.ExitUsage {
		t.Fatalf("no SEED_PASSWORD: %+v", r)
	}
	// No Admin yet: a verified teacher has nobody to record as verifier.
	if r := runSeed(t, migrations.FS, env, cmd("teacher", "-email", email, "-name", "Bu Satu")...); r.code != seedcmd.ExitRefused {
		t.Fatalf("no admin: %+v", r)
	}
	if userCount(t, db) != 0 {
		t.Fatal("a refused teacher command wrote a user")
	}
	if r := runSeed(t, migrations.FS, env, cmd("admin", "-email", "admin.satu@test.local")...); r.code != seedcmd.ExitOK {
		t.Fatalf("admin: %+v", r)
	}

	r := runSeed(t, migrations.FS, env, cmd("teacher", "-email", " Guru.Satu@Test.Local ", "-name", "Bu Satu", "-expertise", "Literasi, Angka")...)
	if r.code != seedcmd.ExitOK || !strings.Contains(r.stdout, "teacher ready:") || strings.Contains(r.stdout+r.stderr, seedTestPassword) {
		t.Fatalf("new teacher: %+v", r)
	}
	var role, status, vstatus, hash string
	var verifiedEmail bool
	var expertise []string
	if err := db.Pool.QueryRow(ctx, `SELECT u.role, u.status, u.email_verified_at IS NOT NULL, u.password_hash, p.verification_status, p.expertise
		FROM users u JOIN teacher_profiles p ON p.user_id=u.id WHERE u.email=$1`, email).Scan(&role, &status, &verifiedEmail, &hash, &vstatus, &expertise); err != nil {
		t.Fatal(err)
	}
	if role != "TEACHER" || status != "ACTIVE" || !verifiedEmail || vstatus != "VERIFIED" || hash == seedTestPassword || len(expertise) != 2 {
		t.Fatalf("teacher row: %s %s %v %s %v", role, status, verifiedEmail, vstatus, expertise)
	}
	// An existing account is never changed.
	sum := tableSum(t, db, "users")
	env2 := map[string]string{"DATABASE_URL": url, "APP_ENV": "test", "SEED_PASSWORD": "Changed12345"}
	if r := runSeed(t, migrations.FS, env2, cmd("teacher", "-email", email, "-name", "Lain")...); r.code != seedcmd.ExitRefused {
		t.Fatalf("existing teacher: %+v", r)
	}
	if tableSum(t, db, "users") != sum {
		t.Fatal("teacher seed changed an existing account")
	}

	// Materials: one for the seeded teacher, one for an unknown teacher (reported, skipped).
	dir := t.TempDir()
	for _, f := range []string{"a.pdf", "a-contoh.pdf", "a-cover.png", "b.pdf", "b-contoh.pdf", "b-cover.png"} {
		if err := os.WriteFile(filepath.Join(dir, f), []byte("content of "+f), 0o600); err != nil {
			t.Fatal(err)
		}
	}
	entry := func(slug, title, teacher string) map[string]any {
		return map[string]any{"slug": slug, "category": "Lembar Kerja", "title": title, "description": "d", "price": 15000, "subscription_eligible": true,
			"teacher_email": teacher, "material_type": "WORKSHEET", "main": slug + ".pdf", "main_mime": "application/pdf",
			"preview": slug + "-contoh.pdf", "preview_mime": "application/pdf", "cover": slug + "-cover.png"}
	}
	manifest := filepath.Join(dir, "manifest.json")
	b, _ := json.Marshal(map[string]any{"materials": []any{entry("a", "Lembar Satu", email), entry("b", "Lembar Dua", "nobody@test.local")}})
	if err := os.WriteFile(manifest, b, 0o600); err != nil {
		t.Fatal(err)
	}
	storage := filepath.Join(t.TempDir(), "storage")
	r = runSeed(t, migrations.FS, env, cmd("materials", "-manifest", manifest, "-storage-dir", storage)...)
	if r.code != seedcmd.ExitOK || !strings.Contains(r.stdout, "materials created: 1, skipped: 1") || !strings.Contains(r.stdout, "nobody@test.local") {
		t.Fatalf("materials: %+v", r)
	}
	var mstatus string
	var published bool
	if err := db.Pool.QueryRow(ctx, `SELECT status, published_at IS NOT NULL FROM materials WHERE title='Lembar Satu'`).Scan(&mstatus, &published); err != nil {
		t.Fatal(err)
	}
	if mstatus != "APPROVED" || !published {
		t.Fatalf("material %s published=%v", mstatus, published)
	}
	rows, err := db.Pool.Query(ctx, `SELECT f.kind, f.storage_key FROM material_files f JOIN materials m ON m.id=f.material_id WHERE m.title='Lembar Satu'`)
	if err != nil {
		t.Fatal(err)
	}
	keys := map[string]string{}
	for rows.Next() {
		var k, key string
		if err := rows.Scan(&k, &key); err != nil {
			t.Fatal(err)
		}
		keys[k] = key
	}
	rows.Close()
	// Preview and main are different files; only the cover is public (like the upload handler).
	if !strings.HasPrefix(keys["MAIN"], "private/") || !strings.HasPrefix(keys["PREVIEW"], "private/") || !strings.HasPrefix(keys["COVER"], "public/") || keys["MAIN"] == keys["PREVIEW"] {
		t.Fatalf("file keys: %v", keys)
	}
	main, _ := os.ReadFile(filepath.Join(storage, filepath.FromSlash(keys["MAIN"])))
	prev, _ := os.ReadFile(filepath.Join(storage, filepath.FromSlash(keys["PREVIEW"])))
	if string(main) != "content of a.pdf" || string(prev) != "content of a-contoh.pdf" {
		t.Fatalf("stored files: %q %q", main, prev)
	}
	// A second run changes nothing.
	r = runSeed(t, migrations.FS, env, cmd("materials", "-manifest", manifest, "-storage-dir", storage)...)
	if r.code != seedcmd.ExitOK || !strings.Contains(r.stdout, "materials created: 0, skipped: 2") {
		t.Fatalf("second run: %+v", r)
	}
	// A manifest file outside its folder is refused before anything is written.
	bad := filepath.Join(dir, "bad.json")
	e := entry("a", "Lembar Tiga", email)
	e["main"] = "../a.pdf"
	b, _ = json.Marshal(map[string]any{"materials": []any{e}})
	_ = os.WriteFile(bad, b, 0o600)
	if r := runSeed(t, migrations.FS, env, cmd("materials", "-manifest", bad, "-storage-dir", storage)...); r.code == seedcmd.ExitOK {
		t.Fatalf("escaping path accepted: %+v", r)
	}
}
