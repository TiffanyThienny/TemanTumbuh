package seed

// Teacher accounts and their marketplace materials for a development database (human request 2026-12-10).
// Called only by `seed teacher` and `seed materials` (internal/seedcmd), which check APP_ENV, -expect-db and
// -expect-port first. Passwords come only from SEED_PASSWORD; nothing here prints or stores one in clear text.

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/platform"
)

// ErrNoAdmin: a verified teacher needs an ACTIVE Admin as verified_by (teacher_profiles CHECK).
var ErrNoAdmin = errors.New("no ACTIVE admin account to record as the verifier")

// TeacherInput describes one teacher account. The account is created only when the email is unused.
type TeacherInput struct {
	Name, Email, Password string
	Bio                   string
	Expertise             []string
	Qualifications        string
	// VerifiedBy is the email of an existing ACTIVE Admin; empty = the oldest ACTIVE Admin.
	VerifiedBy string
}

// CreateTeacher inserts an ACTIVE, email-verified TEACHER with a VERIFIED profile and a reviewed verification
// row, in one transaction. An existing account with this email is never changed (ErrAccountExists).
func CreateTeacher(ctx context.Context, db *platform.DB, in TeacherInput) (uuid.UUID, error) {
	if msg := auth.ValidatePassword(in.Password); msg != "" {
		return uuid.Nil, fmt.Errorf("password %s", msg)
	}
	hash, err := auth.HashPassword(in.Password)
	if err != nil {
		return uuid.Nil, err
	}
	var id uuid.UUID
	err = db.Tx(ctx, func(tx pgx.Tx) error {
		var admin uuid.UUID
		q := `SELECT id FROM users WHERE role='ADMIN' AND status='ACTIVE' ORDER BY created_at LIMIT 1`
		args := []any{}
		if in.VerifiedBy != "" {
			q = `SELECT id FROM users WHERE role='ADMIN' AND status='ACTIVE' AND lower(email)=lower($1)`
			args = append(args, in.VerifiedBy)
		}
		if err := tx.QueryRow(ctx, q, args...).Scan(&admin); err != nil {
			if platform.IsNoRows(err) {
				return ErrNoAdmin
			}
			return err
		}
		err := tx.QueryRow(ctx, `INSERT INTO users (name, email, password_hash, role, email_verified_at) VALUES ($1, $2, $3, 'TEACHER', now())
			ON CONFLICT (lower(email)) DO NOTHING RETURNING id`, in.Name, NormalizeEmail(in.Email), hash).Scan(&id)
		if platform.IsNoRows(err) {
			return ErrAccountExists
		}
		if err != nil {
			return err
		}
		expertise := in.Expertise
		if expertise == nil {
			expertise = []string{}
		}
		if _, err := tx.Exec(ctx, `INSERT INTO teacher_profiles (user_id, bio, expertise, languages, qualifications, verification_status, verified_at, verified_by)
			VALUES ($1, $2, $3, ARRAY['id'], $4, 'VERIFIED', now(), $5)`, id, in.Bio, expertise, in.Qualifications, admin); err != nil {
			return err
		}
		_, err = tx.Exec(ctx, `INSERT INTO teacher_verifications (teacher_id, note, status, reviewed_by, reviewed_at)
			VALUES ($1, 'Akun guru dibuat oleh seed pengembangan', 'VERIFIED', $2, now())`, id, admin)
		return err
	})
	return id, err
}

// ContentManifest is written by docs/setup/teacher-content/generate_teachers.py.
type ContentManifest struct {
	Materials []ContentMaterial `json:"materials"`
}

// ContentMaterial is one material with its three files (paths relative to the manifest folder).
type ContentMaterial struct {
	Slug                 string `json:"slug"`
	Category             string `json:"category"`
	Title                string `json:"title"`
	Description          string `json:"description"`
	Price                int64  `json:"price"`
	SubscriptionEligible bool   `json:"subscription_eligible"`
	TeacherEmail         string `json:"teacher_email"`
	MaterialType         string `json:"material_type"`
	Main                 string `json:"main"`
	MainMime             string `json:"main_mime"`
	Preview              string `json:"preview"`
	PreviewMime          string `json:"preview_mime"`
	Cover                string `json:"cover"`
}

// MaterialsResult counts what LoadMaterials did.
type MaterialsResult struct {
	Created, Skipped int
	// MissingTeachers lists teacher emails of the manifest that have no VERIFIED teacher account.
	MissingTeachers []string
	NewFileKeys     []string
}

// ReadContentManifest parses manifest.json and checks every entry before anything is written.
func ReadContentManifest(path string) (*ContentManifest, error) {
	b, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	var m ContentManifest
	if err := json.Unmarshal(b, &m); err != nil {
		return nil, fmt.Errorf("manifest: %w", err)
	}
	dir := filepath.Dir(path)
	for i, x := range m.Materials {
		if x.Title == "" || x.TeacherEmail == "" || x.Category == "" || x.Price < 0 {
			return nil, fmt.Errorf("manifest entry %d (%s): title, teacher_email, category and price are required", i, x.Slug)
		}
		for _, f := range []string{x.Main, x.Preview, x.Cover} {
			if f == "" || filepath.IsAbs(f) || strings.Contains(f, "..") {
				return nil, fmt.Errorf("manifest entry %s: file %q must be a plain name inside the manifest folder", x.Slug, f)
			}
			if _, err := os.Stat(filepath.Join(dir, f)); err != nil {
				return nil, fmt.Errorf("manifest entry %s: %w", x.Slug, err)
			}
		}
	}
	return &m, nil
}

// LoadMaterials creates each manifest material for its (VERIFIED) teacher as APPROVED, with MAIN and PREVIEW in
// private storage and COVER in public storage, like the upload handler. A material whose teacher already has one
// with the same title is skipped, so a second run changes nothing. One transaction; on error the caller deletes
// res.NewFileKeys.
func LoadMaterials(ctx context.Context, db *platform.DB, store platform.Storage, dir string, m *ContentManifest) (*MaterialsResult, error) {
	res := &MaterialsResult{}
	err := db.Tx(ctx, func(tx pgx.Tx) error {
		var admin uuid.UUID
		if err := tx.QueryRow(ctx, `SELECT id FROM users WHERE role='ADMIN' AND status='ACTIVE' ORDER BY created_at LIMIT 1`).Scan(&admin); err != nil {
			if platform.IsNoRows(err) {
				return ErrNoAdmin
			}
			return err
		}
		cats := map[string]uuid.UUID{}
		rows, err := tx.Query(ctx, `SELECT name, id FROM categories WHERE type='MARKETPLACE'`)
		if err != nil {
			return err
		}
		for rows.Next() {
			var n string
			var id uuid.UUID
			if err := rows.Scan(&n, &id); err != nil {
				rows.Close()
				return err
			}
			cats[n] = id
		}
		rows.Close()
		missing := map[string]bool{}
		for i, x := range m.Materials {
			var teacher uuid.UUID
			err := tx.QueryRow(ctx, `SELECT u.id FROM users u JOIN teacher_profiles p ON p.user_id=u.id
				WHERE lower(u.email)=lower($1) AND u.role='TEACHER' AND p.verification_status='VERIFIED'`, x.TeacherEmail).Scan(&teacher)
			if platform.IsNoRows(err) {
				if !missing[x.TeacherEmail] {
					missing[x.TeacherEmail] = true
					res.MissingTeachers = append(res.MissingTeachers, x.TeacherEmail)
				}
				res.Skipped++
				continue
			}
			if err != nil {
				return err
			}
			cat, ok := cats[x.Category]
			if !ok {
				return fmt.Errorf("manifest entry %s: unknown marketplace category %q (run `seed reference` first)", x.Slug, x.Category)
			}
			var exists bool
			if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM materials WHERE teacher_id=$1 AND lower(title)=lower($2))`, teacher, x.Title).Scan(&exists); err != nil {
				return err
			}
			if exists {
				res.Skipped++
				continue
			}
			// Spread the publish times a little so "terbaru" has a stable order.
			at := time.Now().Add(-time.Duration(len(m.Materials)-i) * time.Hour)
			var id uuid.UUID
			if err := tx.QueryRow(ctx, `INSERT INTO materials (teacher_id, category_id, title, description, language, material_type, price,
				subscription_eligible, status, published_at, created_at, updated_at)
				VALUES ($1,$2,$3,$4,'id',$5,$6,$7,'APPROVED',$8,$8,$8) RETURNING id`,
				teacher, cat, x.Title, x.Description, x.MaterialType, x.Price, x.SubscriptionEligible, at).Scan(&id); err != nil {
				return fmt.Errorf("material %s: %w", x.Slug, err)
			}
			for _, f := range []struct{ kind, area, name, mime string }{
				{"MAIN", "private", x.Main, x.MainMime},
				{"PREVIEW", "private", x.Preview, x.PreviewMime},
				{"COVER", "public", x.Cover, "image/png"},
			} {
				key, size, err := putFile(ctx, store, f.area, filepath.Join(dir, f.name))
				if err != nil {
					return fmt.Errorf("material %s %s: %w", x.Slug, f.kind, err)
				}
				res.NewFileKeys = append(res.NewFileKeys, key)
				if _, err := tx.Exec(ctx, `INSERT INTO material_files (material_id, kind, storage_key, original_name, mime_type, size_bytes, created_at)
					VALUES ($1,$2,$3,$4,$5,$6,$7)`, id, f.kind, key, f.name, f.mime, size, at); err != nil {
					return err
				}
			}
			if _, err := tx.Exec(ctx, `INSERT INTO moderation_records (material_id, actor_id, action, from_status, to_status, created_at)
				VALUES ($1,$2,'SUBMITTED','DRAFT','PENDING',$4), ($1,$3,'ADMIN_APPROVED','PENDING','APPROVED',$4)`, id, teacher, admin, at); err != nil {
				return err
			}
			res.Created++
		}
		return nil
	})
	return res, err
}

func putFile(ctx context.Context, store platform.Storage, area, path string) (string, int64, error) {
	f, err := os.Open(path)
	if err != nil {
		return "", 0, err
	}
	defer f.Close()
	ext := strings.TrimPrefix(strings.ToLower(filepath.Ext(path)), ".")
	return store.Put(ctx, area, ext, f)
}
