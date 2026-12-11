package seedcmd

import (
	"context"
	"errors"
	"fmt"
	"path/filepath"
	"strings"

	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/seed"
)

// teacher creates one verified TEACHER account (human request 2026-12-10). Like `admin`: the password comes
// only from SEED_PASSWORD, and an existing account is never changed.
func (r *runner) teacher(ctx context.Context, args []string) int {
	if r.rejectPasswordFlag(args) {
		return ExitUsage
	}
	fs := r.flags("teacher")
	expectDB := fs.String("expect-db", "", "exact database name")
	expectPort := fs.String("expect-port", "", "exact server port")
	emailFlag := fs.String("email", "", "teacher email")
	name := fs.String("name", "", "teacher display name, e.g. \"Bu Aulia\"")
	bio := fs.String("bio", "", "short bio shown on the teacher profile")
	expertise := fs.String("expertise", "", "comma-separated expertise tags")
	qual := fs.String("qualifications", "", "qualifications text")
	verifiedBy := fs.String("verified-by", "", "email of the ACTIVE Admin recorded as verifier (default: the oldest ACTIVE Admin)")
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
	if strings.TrimSpace(*name) == "" {
		return r.usageErr("-name is required")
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
	var tags []string
	for _, t := range strings.Split(*expertise, ",") {
		if t = strings.TrimSpace(t); t != "" {
			tags = append(tags, t)
		}
	}
	id, err := seed.CreateTeacher(ctx, db, seed.TeacherInput{
		Name: strings.TrimSpace(*name), Email: email, Password: password,
		Bio: *bio, Expertise: tags, Qualifications: *qual, VerifiedBy: *verifiedBy,
	})
	switch {
	case errors.Is(err, seed.ErrAccountExists):
		role, existing, lerr := lookupAccount(ctx, db, email)
		if lerr != nil {
			return r.fail(lerr)
		}
		return r.refused("%s already exists (role %s, id %s); seeding never changes an existing account", email, role, existing)
	case errors.Is(err, seed.ErrNoAdmin):
		return r.refused("%v; create one first with `seed admin`", err)
	case err != nil:
		return r.fail(err)
	}
	fmt.Fprintln(r.o.Stdout, "teacher ready:", id, email)
	fmt.Fprintln(r.o.Stdout, "ok")
	return ExitOK
}

// materials loads the generated teacher content (docs/setup/teacher-content) as APPROVED materials of existing
// VERIFIED teachers. Files go through the storage interface into -storage-dir (the API's STORAGE_DIR).
func (r *runner) materials(ctx context.Context, args []string) int {
	fs := r.flags("materials")
	expectDB := fs.String("expect-db", "", "exact database name")
	expectPort := fs.String("expect-port", "", "exact server port")
	manifest := fs.String("manifest", "", "manifest.json written by generate_teachers.py")
	storageDir := fs.String("storage-dir", "", "the API's STORAGE_DIR")
	if err := fs.Parse(args); err != nil {
		return ExitUsage
	}
	in := platform.GateInput{ExpectDB: *expectDB, ExpectPort: *expectPort, AppEnv: r.o.Getenv("APP_ENV")}
	if err := platform.CheckGateInput(in); err != nil {
		return r.fail(err)
	}
	if *manifest == "" || *storageDir == "" {
		return r.usageErr("-manifest and -storage-dir are required")
	}
	m, err := seed.ReadContentManifest(*manifest)
	if err != nil {
		return r.fail(err)
	}
	store, err := platform.NewLocalStorage(*storageDir)
	if err != nil {
		return r.fail(err)
	}
	db, code := r.openChecked(ctx, in)
	if code != ExitOK {
		return code
	}
	defer db.Close()
	res, err := seed.LoadMaterials(ctx, db, store, filepath.Dir(*manifest), m)
	if err != nil {
		// The transaction rolled back: remove the files it had stored.
		for _, k := range res.NewFileKeys {
			_ = store.Delete(context.Background(), k)
		}
		if errors.Is(err, seed.ErrNoAdmin) {
			return r.refused("%v; create one first with `seed admin`", err)
		}
		return r.fail(err)
	}
	fmt.Fprintf(r.o.Stdout, "materials created: %d, skipped: %d\n", res.Created, res.Skipped)
	for _, e := range res.MissingTeachers {
		fmt.Fprintln(r.o.Stdout, "no verified teacher account for", e, "(run `seed teacher` first)")
	}
	fmt.Fprintln(r.o.Stdout, "reminder: cached public lists expire on their own; clear tt:v1:* keys to see them at once")
	fmt.Fprintln(r.o.Stdout, "ok")
	return ExitOK
}
