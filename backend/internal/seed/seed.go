// Package seed inserts development reference data and accounts. Reference is idempotent;
// CreateAdmin, ResetAdmin and Demo are explicit one-shot operations called only by internal/seedcmd
// (and CreateAdmin by the test harness), behind the safety checks of ADR 0015.
package seed

import (
	"context"
	"errors"
	"fmt"
	"strings"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/platform"
)

type cat struct{ typ, code, name, slug string }

var categories = []cat{
	{"LEARNING", "NUMBER", "Angka", "angka"},
	{"LEARNING", "LETTER", "Huruf", "huruf"},
	{"LEARNING", "VOCABULARY", "Kosakata", "kosakata"},
	{"LEARNING", "OBJECT", "Benda Sehari-hari", "benda"},
	{"MARKETPLACE", "", "Lembar Kerja", "lembar-kerja"},
	{"MARKETPLACE", "", "Cerita Bergambar", "cerita-bergambar"},
	{"MARKETPLACE", "", "Lagu & Audio", "lagu-audio"},
	{"MARKETPLACE", "", "Video Belajar", "video-belajar"},
}

type lc struct {
	cat, key, display  string
	qty                *int
	emoji, wid, wen    string
	sid, sen, aid, aen string
}

func q(n int) *int { return &n }

var numberWords = []struct{ id, en, objID, objEN, emoji string }{
	{"Satu", "One", "gajah", "elephant", "🐘"}, {"Dua", "Two", "bola", "balls", "⚽"}, {"Tiga", "Three", "apel", "apples", "🍎"},
	{"Empat", "Four", "kucing", "cats", "🐱"}, {"Lima", "Five", "mobil", "cars", "🚗"}, {"Enam", "Six", "bintang", "stars", "⭐"},
	{"Tujuh", "Seven", "bunga", "flowers", "🌸"}, {"Delapan", "Eight", "ikan", "fish", "🐟"}, {"Sembilan", "Nine", "kupu-kupu", "butterflies", "🦋"},
	{"Sepuluh", "Ten", "pisang", "bananas", "🍌"},
}

// letters: the Indonesian and English words name the same object, start with the letter and match
// the emoji. sid/sen are the words as written inside sentences (lower-case except proper nouns),
// stored explicitly so "Quran" keeps its capital.
var letters = []struct{ l, id, en, emoji, sid, sen string }{
	{"A", "Apel", "Apple", "🍎", "apel", "apple"}, {"B", "Bola", "Ball", "⚽", "bola", "ball"},
	{"C", "Ceri", "Cherry", "🍒", "ceri", "cherry"}, {"D", "Dadu", "Dice", "🎲", "dadu", "dice"},
	{"E", "Elang", "Eagle", "🦅", "elang", "eagle"}, {"F", "Flamingo", "Flamingo", "🦩", "flamingo", "flamingo"},
	{"G", "Gitar", "Guitar", "🎸", "gitar", "guitar"}, {"H", "Helikopter", "Helicopter", "🚁", "helikopter", "helicopter"},
	{"I", "Iguana", "Iguana", "🦎", "iguana", "iguana"}, {"J", "Jaket", "Jacket", "🧥", "jaket", "jacket"},
	{"K", "Kanguru", "Kangaroo", "🦘", "kanguru", "kangaroo"}, {"L", "Lemon", "Lemon", "🍋", "lemon", "lemon"},
	{"M", "Monyet", "Monkey", "🐒", "monyet", "monkey"}, {"N", "Not", "Note", "🎵", "not", "note"},
	{"O", "Orang utan", "Orangutan", "🦧", "orang utan", "orangutan"}, {"P", "Pinguin", "Penguin", "🐧", "pinguin", "penguin"},
	{"Q", "Quran", "Quran", "📖", "Quran", "Quran"}, {"R", "Robot", "Robot", "🤖", "robot", "robot"},
	{"S", "Siput", "Snail", "🐌", "siput", "snail"}, {"T", "Tomat", "Tomato", "🍅", "tomat", "tomato"},
	{"U", "Unikorn", "Unicorn", "🦄", "unikorn", "unicorn"}, {"V", "Vas", "Vase", "🏺", "vas", "vase"},
	{"W", "Wafel", "Waffle", "🧇", "wafel", "waffle"}, {"X", "Xilofon", "Xylophone", "🎼", "xilofon", "xylophone"},
	{"Y", "Yoyo", "Yo-yo", "🪀", "yoyo", "yo-yo"}, {"Z", "Zebra", "Zebra", "🦓", "zebra", "zebra"},
}

var vocab = []struct{ key, id, en, emoji, sid, sen string }{
	{"makan", "Makan", "Eat", "🍽️", "Aku makan nasi.", "I eat rice."},
	{"minum", "Minum", "Drink", "🥛", "Ayo minum susu.", "Let's drink milk."},
	{"tidur", "Tidur", "Sleep", "😴", "Kucing tidur di kasur.", "The cat sleeps on the bed."},
	{"main", "Bermain", "Play", "🧸", "Kita bermain bersama.", "We play together."},
	{"senang", "Senang", "Happy", "😊", "Aku senang hari ini.", "I am happy today."},
	{"besar", "Besar", "Big", "🐘", "Gajah itu besar.", "The elephant is big."},
	{"kecil", "Kecil", "Small", "🐜", "Semut itu kecil.", "The ant is small."},
	{"merah", "Merah", "Red", "🔴", "Apel berwarna merah.", "The apple is red."},
}

// objects: sid/sen are the lower-case nouns used inside sentences; art is the English article.
var objects = []struct{ key, id, en, emoji, sid, sen, art string }{
	{"apple", "Apel", "Apple", "🍎", "apel", "apple", "an"}, {"car", "Mobil", "Car", "🚗", "mobil", "car", "a"},
	{"ball", "Bola", "Ball", "⚽", "bola", "ball", "a"}, {"cat", "Kucing", "Cat", "🐱", "kucing", "cat", "a"},
	{"elephant", "Gajah", "Elephant", "🐘", "gajah", "elephant", "an"}, {"book", "Buku", "Book", "📘", "buku", "book", "a"},
}

func buildContents() []lc {
	// Zero is included so simulated finger count 0 maps to content. It comes first so numbers sort 0–10.
	out := []lc{{"NUMBER", "0", "0", q(0), "", "Nol", "Zero", "Tidak ada", "None", "Nol! Tidak ada.", "Zero! None."}}
	for i, n := range numberWords {
		k := fmt.Sprint(i + 1)
		out = append(out, lc{"NUMBER", k, k, q(i + 1), n.emoji, n.id, n.en, n.id + " " + n.objID, n.en + " " + n.objEN,
			n.id + " " + n.objID + "!", n.en + " " + n.objEN + "!"})
	}
	for _, l := range letters {
		out = append(out, lc{"LETTER", l.l, l.l, nil, l.emoji, l.id, l.en, l.l + " untuk " + l.sid, l.l + " is for " + l.sen,
			l.l + ". " + l.l + " untuk " + l.sid + ".", l.l + ". " + l.l + " is for " + l.sen + "."})
	}
	for _, v := range vocab {
		out = append(out, lc{"VOCABULARY", v.key, v.id, nil, v.emoji, v.id, v.en, v.sid, v.sen, v.id + ". " + v.sid, v.en + ". " + v.sen})
	}
	for _, o := range objects {
		sid, sen := "Ini "+o.sid, "This is "+o.art+" "+o.sen
		out = append(out, lc{"OBJECT", o.key, o.id, nil, o.emoji, o.id, o.en, sid, sen, sid + "!", sen + "!"})
	}
	return out
}

// Reference seeds categories, learning content, simulation labels, and subscription plans.
func Reference(ctx context.Context, db *platform.DB) error {
	return db.Tx(ctx, func(tx pgx.Tx) error {
		for i, c := range categories {
			var code *string
			if c.code != "" {
				code = &c.code
			}
			if _, err := tx.Exec(ctx, `INSERT INTO categories (type, code, name, slug, sort_order) VALUES ($1,$2,$3,$4,$5) ON CONFLICT (type, slug) DO NOTHING`,
				c.typ, code, c.name, c.slug, i); err != nil {
				return err
			}
		}
		for i, x := range buildContents() {
			if _, err := tx.Exec(ctx, `INSERT INTO learning_contents (category_id, key, display, quantity, emoji, word_id, word_en, sentence_id, sentence_en,
				audio_text_id, audio_text_en, sort_order)
				SELECT id,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12 FROM categories WHERE type='LEARNING' AND code=$1
				ON CONFLICT (category_id, key) DO NOTHING`, x.cat, x.key, x.display, x.qty, x.emoji, x.wid, x.wen, x.sid, x.sen, x.aid, x.aen, i); err != nil {
				return err
			}
		}
		for n := 0; n <= 5; n++ {
			if _, err := tx.Exec(ctx, `INSERT INTO simulation_labels (kind, label, learning_content_id)
				SELECT 'GESTURE', $1, lc.id FROM learning_contents lc JOIN categories c ON c.id=lc.category_id WHERE c.code='NUMBER' AND lc.key=$1
				ON CONFLICT (kind, label) DO NOTHING`, fmt.Sprint(n)); err != nil {
				return err
			}
		}
		for _, o := range objects {
			if _, err := tx.Exec(ctx, `INSERT INTO simulation_labels (kind, label, learning_content_id)
				SELECT 'OBJECT', $1, lc.id FROM learning_contents lc JOIN categories c ON c.id=lc.category_id WHERE c.code='OBJECT' AND lc.key=$1
				ON CONFLICT (kind, label) DO NOTHING`, o.key); err != nil {
				return err
			}
		}
		// TT-040 (ADR 0024): one active monthly plan per access level. The earlier default plan "Bulanan"
		// (materials only) becomes "Pustaka Ceria"; other plans an Admin made are left as they are.
		if _, err := tx.Exec(ctx, `UPDATE subscription_plans SET name='Pustaka Ceria', description=$1, benefits=$2, updated_at=now()
			WHERE name='Bulanan' AND access='MATERIALS' AND price=49000 AND duration_days=30`, referencePlans[0].description, referencePlans[0].benefits); err != nil {
			return err
		}
		// TT-042: a monthly (30 days) and a yearly (365 days) plan per access level. A plan is added only when
		// no active plan with the same access and duration exists, so plans an Admin edited are never changed.
		for _, p := range referencePlans {
			if _, err := tx.Exec(ctx, `INSERT INTO subscription_plans (name, description, price, duration_days, benefits, access)
				SELECT $1, $2, $3, $6, $4, $5 WHERE NOT EXISTS (SELECT 1 FROM subscription_plans WHERE access=$5 AND duration_days=$6 AND is_active)`,
				p.name, p.description, p.price, p.benefits, p.access, p.days); err != nil {
				return err
			}
		}
		return nil
	})
}

type referencePlan struct {
	name, description, access string
	price                     int64
	days                      int
	benefits                  []string
}

// referencePlans: monthly and yearly plans per access level (ADR 0024, amended by TT-042 on 2026-12-08:
// the human asked for monthly + yearly offers with prices that fit the benefits). Yearly = 10 x monthly.
var referencePlans = []referencePlan{
	{"Pustaka Ceria", "Semua materi berlabel langganan bisa dibuka selama 30 hari.", "MATERIALS", 59000, 30,
		[]string{"Buka semua materi berlabel langganan", "Lembar kerja, cerita bergambar, video dan lagu", "Materi baru dari guru ikut terbuka"}},
	{"Main Ajaib", "Semua fitur interaktif selama 30 hari: Tebak Benda, Benda Kesayanganku, Gerak & Joget dan Menggambar Ajaib. Materi tetap dibeli terpisah.", "AI", 69000, 30,
		[]string{"Tebak Benda dengan kamera", "Benda Kesayanganku", "Gerak & Joget", "Menggambar Ajaib"}},
	{"Tumbuh Lengkap", "Semua materi langganan dan semua fitur interaktif selama 30 hari.", "ALL", 99000, 30,
		[]string{"Semua isi Pustaka Ceria", "Semua isi Main Ajaib", "Hemat Rp29.000 dibanding dua paket terpisah"}},
	{"Pustaka Ceria Tahunan", "Semua materi berlabel langganan bisa dibuka selama 1 tahun.", "MATERIALS", 590000, 365,
		[]string{"Semua isi Pustaka Ceria selama 12 bulan", "Bayar 10 bulan, gratis 2 bulan"}},
	{"Main Ajaib Tahunan", "Semua fitur interaktif selama 1 tahun. Materi tetap dibeli terpisah.", "AI", 690000, 365,
		[]string{"Semua isi Main Ajaib selama 12 bulan", "Bayar 10 bulan, gratis 2 bulan"}},
	{"Tumbuh Lengkap Tahunan", "Semua materi langganan dan semua fitur interaktif selama 1 tahun.", "ALL", 990000, 365,
		[]string{"Semua isi Tumbuh Lengkap selama 12 bulan", "Bayar 10 bulan, gratis 2 bulan", "Paling hemat"}},
}

// NormalizeEmail is the single email normalisation for seeds (same rule as registration).
func NormalizeEmail(s string) string { return strings.ToLower(strings.TrimSpace(s)) }

// Admin account errors.
var (
	ErrAccountExists  = errors.New("an account with this email already exists")
	ErrAdminNotFound  = errors.New("no account with this id")
	ErrNotAdmin       = errors.New("the account is not an Admin")
	ErrAdminMismatch  = errors.New("the id and the email do not belong to the same Admin")
	ErrResetNotSingle = errors.New("reset did not change exactly one Admin")
)

// CreateAdmin creates a new Admin and never changes an existing account: one INSERT with
// ON CONFLICT DO NOTHING on users_email_lower_uq; an existing email (any role) returns ErrAccountExists.
func CreateAdmin(ctx context.Context, db *platform.DB, name, email, password string) (uuid.UUID, error) {
	if msg := auth.ValidatePassword(password); msg != "" {
		return uuid.Nil, fmt.Errorf("password %s", msg)
	}
	hash, err := auth.HashPassword(password)
	if err != nil {
		return uuid.Nil, err
	}
	var id uuid.UUID
	err = db.Pool.QueryRow(ctx, `INSERT INTO users (name, email, password_hash, role) VALUES ($1, $2, $3, 'ADMIN')
		ON CONFLICT (lower(email)) DO NOTHING RETURNING id`, name, NormalizeEmail(email), hash).Scan(&id)
	if platform.IsNoRows(err) {
		return uuid.Nil, ErrAccountExists
	}
	return id, err
}

// ResetAdmin resets the password of one explicitly identified Admin, re-activates it and ends all its
// sessions: token_version+1 makes every existing access token invalid, and every active refresh token
// of that Admin is revoked in the same transaction (K-F01 option A, like suspend and password change).
// The row is locked; id, role and email must all match; exactly one row must change, otherwise the
// transaction is rolled back. Other accounts' tokens are not touched.
func ResetAdmin(ctx context.Context, db *platform.DB, id uuid.UUID, email, password string) error {
	if msg := auth.ValidatePassword(password); msg != "" {
		return fmt.Errorf("password %s", msg)
	}
	hash, err := auth.HashPassword(password)
	if err != nil {
		return err
	}
	return db.Tx(ctx, func(tx pgx.Tx) error {
		var role, stored string
		err := tx.QueryRow(ctx, `SELECT role, lower(email) FROM users WHERE id = $1 FOR UPDATE`, id).Scan(&role, &stored)
		if platform.IsNoRows(err) {
			return ErrAdminNotFound
		}
		if err != nil {
			return err
		}
		if role != "ADMIN" {
			return ErrNotAdmin
		}
		if stored != NormalizeEmail(email) {
			return ErrAdminMismatch
		}
		tag, err := tx.Exec(ctx, `UPDATE users SET password_hash = $2, status = 'ACTIVE', token_version = token_version + 1, updated_at = now()
			WHERE id = $1 AND role = 'ADMIN'`, id, hash)
		if err != nil {
			return err
		}
		if tag.RowsAffected() != 1 {
			return ErrResetNotSingle
		}
		_, err = tx.Exec(ctx, `UPDATE refresh_tokens SET revoked_at = now() WHERE user_id = $1 AND revoked_at IS NULL`, id)
		return err
	})
}

// Demo data (development only). Emails are reserved for the demo seed.
const (
	DemoTeacherEmail    = "guru.demo@temantumbuh.local"
	DemoParentEmail     = "ortu.demo@temantumbuh.local"
	DemoServiceTitle    = "Konsultasi Kesiapan Membaca"
	DemoServiceMinutes  = 30
	DemoServicePrice    = 75000
	DemoAvailStart      = "09:00:00"
	DemoAvailEnd        = "12:00:00"
	DemoAvailFirstDay   = 1
	DemoAvailLastDay    = 5
	demoServiceDescr    = "Diskusi 30 menit tentang cara menemani anak belajar membaca."
	demoTeacherName     = "Bu Sari (Demo)"
	demoParentName      = "Orang Tua Demo"
	demoTeacherBio      = "Guru PAUD berpengalaman 8 tahun."
	demoTeacherQualific = "S1 PG-PAUD"
)

// DemoIDs are the rows created by Demo.
type DemoIDs struct {
	Teacher, Parent, Service uuid.UUID
	Availability             []uuid.UUID
}

// Demo inserts the demo teacher (verified by adminID), its profile, one consultation service, five
// availability slots and the demo parent, inside the caller's transaction. Plain INSERTs only: an
// existing demo email fails on users_email_lower_uq and the caller's transaction rolls back. The
// caller owns the transaction, the locks, the preflight checks and the verification.
func Demo(ctx context.Context, tx pgx.Tx, passwordHash string, adminID uuid.UUID) (*DemoIDs, error) {
	ids := &DemoIDs{}
	if err := tx.QueryRow(ctx, `INSERT INTO users (name, email, password_hash, role) VALUES ($1, $2, $3, 'TEACHER') RETURNING id`,
		demoTeacherName, DemoTeacherEmail, passwordHash).Scan(&ids.Teacher); err != nil {
		return nil, err
	}
	if _, err := tx.Exec(ctx, `INSERT INTO teacher_profiles (user_id, bio, expertise, languages, qualifications, verification_status, verified_at, verified_by)
		VALUES ($1, $2, ARRAY['Calistung','Bahasa Inggris Anak'], ARRAY['Indonesia','Inggris'], $3, 'VERIFIED', now(), $4)`,
		ids.Teacher, demoTeacherBio, demoTeacherQualific, adminID); err != nil {
		return nil, err
	}
	if err := tx.QueryRow(ctx, `INSERT INTO users (name, email, password_hash, role) VALUES ($1, $2, $3, 'PARENT') RETURNING id`,
		demoParentName, DemoParentEmail, passwordHash).Scan(&ids.Parent); err != nil {
		return nil, err
	}
	if err := tx.QueryRow(ctx, `INSERT INTO consultation_services (teacher_id, title, description, duration_minutes, price)
		VALUES ($1, $2, $3, $4, $5) RETURNING id`, ids.Teacher, DemoServiceTitle, demoServiceDescr, DemoServiceMinutes, DemoServicePrice).Scan(&ids.Service); err != nil {
		return nil, err
	}
	for wd := DemoAvailFirstDay; wd <= DemoAvailLastDay; wd++ {
		var a uuid.UUID
		if err := tx.QueryRow(ctx, `INSERT INTO teacher_availability (teacher_id, weekday, start_time, end_time) VALUES ($1, $2, $3, $4) RETURNING id`,
			ids.Teacher, wd, DemoAvailStart, DemoAvailEnd).Scan(&a); err != nil {
			return nil, err
		}
		ids.Availability = append(ids.Availability, a)
	}
	return ids, nil
}
