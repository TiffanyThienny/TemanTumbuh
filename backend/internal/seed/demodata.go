package seed

// Demo data set for the separate demo environment (TT-025): PostgreSQL temantumbuh_demo, MongoDB
// temantumbuh_demo and a dedicated storage folder. Called only by `seed demo-data` (internal/seedcmd)
// behind its safety gates. Every row is written as already-settled history that mirrors what the
// real code paths produce (internal/app commerce.go, consultations.go, finance.go, materials.go,
// teachers.go, admin.go, workers.go); no Midtrans call is made, no payment_events and no
// notification_outbox rows are written.
//
// Idempotent: every id is a UUIDv5 of a fixed namespace and a stable key, inserts use
// ON CONFLICT DO NOTHING, existing rows are never updated, files are written only when their
// material_files row is missing (or its file is gone), and MongoDB documents are inserted only when
// their _id is missing. Dates are relative to the first run that inserts a row.

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"slices"
	"strings"
	"time"
	_ "time/tzdata" // Asia/Jakarta on hosts without zoneinfo (Windows)

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/learning"
	"github.com/temantumbuh/backend/internal/platform"
)

// Demo markings (TT-025 §2).
const (
	DemoDataEmailDomain = "demo.temantumbuh.local"
	DemoOrderPrefix     = "DEMO-"
	DemoPaymentProvider = "DEMO_SEED"
	DemoTitlePrefix     = "[DEMO]"
	DemoNameSuffix      = "(Demo)"
	DemoMeetingPrefix   = "https://example.invalid/demo-"
	// demoDataLockKey is the transaction-scoped advisory lock of `seed demo-data` ("TTDDAT"); it
	// differs from the migration lock, the `seed demo` lock and 4242 (admin.go).
	demoDataLockKey int64 = 0x5454_4444_4154
)

var demoNamespace = uuid.MustParse("3b0f8a52-6c1e-4d7a-9f25-8e4c1b7d2a60")

// DemoID is the deterministic id of a demo row (UUIDv5 of a fixed namespace and a stable key).
func DemoID(key string) uuid.UUID { return uuid.NewSHA1(demoNamespace, []byte("tt-demo-data:"+key)) }

var jakartaTZ = func() *time.Location {
	l, err := time.LoadLocation("Asia/Jakarta")
	if err != nil {
		return time.FixedZone("WIB", 7*3600)
	}
	return l
}()

// demoWIB formats like fmtWIB in internal/app.
func demoWIB(t time.Time) string { return t.In(jakartaTZ).Format("02 Jan 2006 15:04") + " WIB" }

// demoIDR formats like formatIDR in internal/app.
func demoIDR(n int64) string {
	s := fmt.Sprint(n)
	var b []byte
	for i := range s {
		if i > 0 && (len(s)-i)%3 == 0 {
			b = append(b, '.')
		}
		b = append(b, s[i])
	}
	return string(b)
}

// DemoDataInput is what DemoData needs from the command.
type DemoDataInput struct {
	Now          time.Time
	PasswordHash string // hash of SEED_PASSWORD, used for new demo accounts only
	// OpenStorage opens the dedicated demo storage folder. It is called only after every in-transaction
	// gate passed, so a refusal creates no folder.
	OpenStorage func() (platform.Storage, error)
}

type DemoAccount struct{ Email, Role, Status string }

// DemoLearning holds the MongoDB documents to write after the PostgreSQL transaction committed.
type DemoLearning struct {
	Sessions []learning.Session
	Events   []learning.Event
}

// DemoDataResult reports what DemoData did. NewFileKeys must be deleted by the caller when the
// transaction does not commit.
type DemoDataResult struct {
	Admin       uuid.UUID
	Accounts    []DemoAccount
	Inserted    map[string]int
	NewFileKeys []string
	Learning    DemoLearning
}

func demoRefuse(format string, a ...any) error {
	return &platform.GateError{Reason: fmt.Sprintf(format, a...)}
}

// ---------- data set ----------

type demoUser struct {
	key, name, local, role, status, reason string
	created                                float64 // days relative to now
}

const demoSuspendReason = "Pelanggaran ketentuan penggunaan setelah laporan pengguna (data demo)."

var demoUsers = []demoUser{
	{"p-rina", "Bunda Rina (Demo)", "parent.rina", "PARENT", "ACTIVE", "", -60},
	{"p-budi", "Ayah Budi (Demo)", "parent.budi", "PARENT", "ACTIVE", "", -50},
	{"p-sari", "Bunda Sari (Demo)", "parent.sari", "PARENT", "ACTIVE", "", -1},
	{"p-dodi", "Ayah Dodi (Demo)", "parent.dodi", "PARENT", "SUSPENDED", demoSuspendReason, -40},
	{"t-ani", "Bu Ani (Demo)", "guru.ani", "TEACHER", "ACTIVE", "", -90},
	{"t-bayu", "Pak Bayu (Demo)", "guru.bayu", "TEACHER", "ACTIVE", "", -80},
	{"t-citra", "Bu Citra (Demo)", "guru.citra", "TEACHER", "ACTIVE", "", -70},
	{"t-dimas", "Pak Dimas (Demo)", "guru.dimas", "TEACHER", "ACTIVE", "", -1},
}

func demoEmail(local string) string { return local + "@" + DemoDataEmailDomain }

type demoProfile struct {
	user, bio, qual  string
	expertise, langs []string
	verifiedAt       float64 // 0 = PENDING
}

var demoProfiles = []demoProfile{
	{"t-ani", "Guru PAUD (profil demo). Senang menemani orang tua mengenalkan angka dan huruf lewat permainan.", "S1 PG-PAUD (data demo)",
		[]string{"Calistung", "Kesiapan Sekolah"}, []string{"Indonesia"}, -85},
	{"t-bayu", "Pengajar bahasa Inggris anak usia dini (profil demo). Fokus pada lagu dan kosakata sehari-hari.", "S1 Pendidikan Bahasa Inggris (data demo)",
		[]string{"Bahasa Inggris Anak", "Kosakata"}, []string{"Indonesia", "Inggris"}, -75},
	{"t-citra", "Pendamping tumbuh kembang (profil demo). Membantu kegiatan motorik halus dan kemandirian di rumah.", "S1 Psikologi (data demo)",
		[]string{"Motorik Halus", "Kemandirian"}, []string{"Indonesia", "Jawa"}, -65},
	{"t-dimas", "Guru TK yang baru mendaftar (profil demo).", "D3 PAUD (data demo)",
		[]string{"Seni dan Kreativitas"}, []string{"Indonesia"}, 0},
}

type demoService struct {
	key, teacher, title, desc, channel string
	minutes                            int
	price                              int64
}

var demoServices = []demoService{
	{"s-calistung", "t-ani", "Konsultasi Chat Online (Calistung)", "Sesi chat online 30 menit di dalam aplikasi tentang cara mengenalkan angka dan huruf (layanan demo).", "CHAT", 30, 75000},
	{"s-pendampingan", "t-ani", "Konsultasi Video Call (VC)", "Sesi video call online 60 menit di dalam aplikasi untuk menyusun rutinitas belajar anak (layanan demo).", "VIDEO_CALL", 60, 120000},
	{"s-english", "t-bayu", "Konsultasi Chat Online (Bahasa Inggris)", "Sesi chat online 45 menit di dalam aplikasi memilih lagu dan kosakata bahasa Inggris untuk anak (layanan demo).", "CHAT", 45, 90000},
	{"s-english-vc", "t-bayu", "Konsultasi Video Call (VC)", "Sesi video call online 60 menit di dalam aplikasi untuk latihan kosakata bahasa Inggris anak (layanan demo).", "VIDEO_CALL", 60, 130000},
	{"s-motorik", "t-citra", "Konsultasi Chat Online (Motorik)", "Sesi chat online 30 menit di dalam aplikasi tentang kegiatan motorik halus di rumah (layanan demo).", "CHAT", 30, 60000},
	{"s-motorik-vc", "t-citra", "Konsultasi Video Call (VC)", "Sesi video call online 60 menit di dalam aplikasi untuk pendampingan motorik dan kemandirian anak (layanan demo).", "VIDEO_CALL", 60, 110000},
}

type demoAvail struct {
	teacher    string
	weekday    int
	start, end string // HH:MM, Asia/Jakarta (like the API)
}

var demoAvailability = []demoAvail{
	{"t-ani", 1, "09:00", "12:00"}, {"t-ani", 2, "09:00", "12:00"}, {"t-ani", 3, "09:00", "12:00"}, {"t-ani", 4, "09:00", "12:00"}, {"t-ani", 5, "09:00", "12:00"},
	{"t-bayu", 2, "13:00", "16:00"}, {"t-bayu", 4, "13:00", "16:00"}, {"t-bayu", 6, "09:00", "12:00"},
	{"t-citra", 1, "15:00", "18:00"}, {"t-citra", 3, "15:00", "18:00"}, {"t-citra", 5, "15:00", "18:00"},
}

type demoMaterial struct {
	key, teacher, cat, title, desc, lang, mtype string
	price                                       int64
	sub, featured                               bool
	status, reason                              string
	created, submitted, decided, unpublished    float64
}

var demoMaterials = []demoMaterial{
	{"m01", "t-ani", "lembar-kerja", "[DEMO] Lembar Kerja Angka 1-10", "Contoh materi demo: lembar kerja angka.", "id", "PDF", 15000, true, true, "APPROVED", "", -40, -39, -38, 0},
	{"m02", "t-ani", "cerita-bergambar", "[DEMO] Cerita Bergambar Kancil", "Contoh materi demo: cerita bergambar.", "id", "PDF", 25000, false, true, "APPROVED", "", -40, -39, -38, 0},
	{"m03", "t-ani", "lagu-audio", "[DEMO] Lagu Mengenal Huruf", "Contoh materi demo: lagu huruf.", "id", "AUDIO", 12000, true, false, "APPROVED", "", -36, -35, -34, 0},
	{"m04", "t-ani", "video-belajar", "[DEMO] Video Mengenal Warna", "Contoh materi demo: video warna.", "id", "VIDEO", 35000, false, false, "APPROVED", "", -33, -32, -31, 0},
	{"m05", "t-bayu", "lembar-kerja", "[DEMO] Alphabet Tracing Worksheet", "Demo material: alphabet tracing.", "en", "WORKSHEET", 10000, false, false, "APPROVED", "", -35, -34, -33, 0},
	{"m06", "t-bayu", "lagu-audio", "[DEMO] English Songs for Kids", "Demo material: English songs.", "en", "AUDIO", 20000, true, true, "APPROVED", "", -35, -34, -33, 0},
	{"m07", "t-bayu", "video-belajar", "[DEMO] Video Mengenal Bentuk", "Contoh materi demo: video bentuk.", "id", "VIDEO", 30000, false, false, "APPROVED", "", -30, -29, -28, 0},
	{"m08", "t-bayu", "cerita-bergambar", "[DEMO] Cerita Hewan di Kebun", "Contoh materi demo khusus langganan.", "id", "PDF", 0, true, false, "APPROVED", "", -30, -29, -28, 0},
	{"m09", "t-citra", "lembar-kerja", "[DEMO] Lembar Kerja Motorik Halus", "Contoh materi demo: motorik halus.", "id", "PDF", 8000, false, false, "APPROVED", "", -32, -31, -30, 0},
	{"m10", "t-citra", "cerita-bergambar", "[DEMO] Cerita Rutinitas Pagi", "Contoh materi demo: rutinitas pagi.", "id", "PDF", 18000, true, false, "APPROVED", "", -32, -31, -30, 0},
	{"m11", "t-citra", "video-belajar", "[DEMO] Video Senam Pagi Anak", "Contoh materi demo: senam pagi.", "id", "VIDEO", 22000, false, false, "APPROVED", "", -29, -28, -27, 0},
	{"m12", "t-ani", "lembar-kerja", "[DEMO] Lembar Kerja Pola Sederhana", "Contoh materi demo menunggu moderasi.", "id", "WORKSHEET", 9000, false, false, "PENDING", "", -3, -2, 0, 0},
	{"m13", "t-citra", "lagu-audio", "[DEMO] Lagu Kebersihan Diri", "Contoh materi demo menunggu moderasi.", "id", "AUDIO", 14000, true, false, "PENDING", "", -2, -1, 0, 0},
	{"m14", "t-bayu", "lembar-kerja", "[DEMO] Draf Kartu Kosakata", "Contoh materi demo yang masih draf.", "id", "WORKSHEET", 11000, false, false, "DRAFT", "", -4, 0, 0, 0},
	{"m15", "t-ani", "lembar-kerja", "[DEMO] Kumpulan Gambar Mewarnai", "Contoh materi demo yang ditolak.", "id", "PDF", 16000, false, false, "REJECTED",
		"File utama buram dan beberapa halaman terpotong; unggah ulang versi yang jelas (alasan demo).", -12, -11, -10, 0},
	{"m16", "t-citra", "video-belajar", "[DEMO] Video Cuci Tangan", "Contoh materi demo yang diturunkan admin.", "id", "VIDEO", 20000, false, false, "UNPUBLISHED",
		"Diturunkan sementara untuk pembaruan isi (alasan demo).", -28, -27, -26, -2},
}

type demoMatOrder struct {
	key, parent, material, status string // status: PAID, EXPIRED, FAILED, REFUNDED
	at                            float64
	refund, refundReason          string // "", REQUESTED (order PAID) or COMPLETED (order REFUNDED)
	refundAt                      float64
}

var demoMatOrders = []demoMatOrder{
	{"mat-m16-rina", "p-rina", "m16", "PAID", -20, "", "", 0},
	{"mat-m01-rina", "p-rina", "m01", "PAID", -13, "", "", 0},
	{"mat-m02-rina", "p-rina", "m02", "PAID", -11, "", "", 0},
	{"mat-m03-budi", "p-budi", "m03", "REFUNDED", -10, "COMPLETED", "Materi terbeli dua kali oleh anggota keluarga (alasan demo).", -9.5},
	{"mat-m06-rina", "p-rina", "m06", "PAID", -9, "", "", 0},
	{"mat-m02-budi", "p-budi", "m02", "PAID", -8, "", "", 0},
	{"mat-m09-budi", "p-budi", "m09", "PAID", -7, "", "", 0},
	{"mat-m07-rina", "p-rina", "m07", "EXPIRED", -6, "", "", 0},
	{"mat-m10-budi", "p-budi", "m10", "FAILED", -5, "", "", 0},
	{"mat-m05-rina", "p-rina", "m05", "PAID", -4, "", "", 0},
	{"mat-m11-rina", "p-rina", "m11", "PAID", -3, "REQUESTED", "Video tidak dapat diputar di perangkat kami (alasan demo).", -1},
	{"mat-m04-budi", "p-budi", "m04", "PAID", -2, "", "", 0},
}

type demoBooking struct {
	key, parent, service, status string // COMPLETED, CONFIRMED, WAITING_CONFIRMATION, CANCELLED (unpaid), REJECTED (paid)
	day                          int    // negative: latest available day on or before; positive: first on or after
	slot                         int
	topic, reason                string
	rating                       int
	comment                      string
}

var demoBookings = []demoBooking{
	{"b-completed-rina", "p-rina", "s-calistung", "COMPLETED", -12, 1, "Anak mulai tertarik huruf; ingin tahu cara memulai (catatan demo).", "", 5, "Penjelasan jelas dan mudah dipraktikkan (ulasan demo)."},
	{"b-completed-budi", "p-budi", "s-english", "COMPLETED", -6, 0, "Memilih lagu bahasa Inggris yang cocok (catatan demo).", "", 4, "Saran lagunya membantu (ulasan demo)."},
	{"b-confirmed-rina", "p-rina", "s-calistung", "CONFIRMED", 3, 2, "Lanjutan sesi calistung (catatan demo).", "", 0, ""},
	{"b-waiting-rina", "p-rina", "s-english", "WAITING_CONFIRMATION", 5, 1, "Kosakata benda di rumah (catatan demo).", "", 0, ""},
	{"b-cancelled-budi", "p-budi", "s-motorik", "CANCELLED", 4, 0, "Kegiatan menggunting (catatan demo).", "Jadwal keluarga berubah (alasan demo).", 0, ""},
	{"b-rejected-rina", "p-rina", "s-motorik", "REJECTED", 6, 2, "Kemandirian makan (catatan demo).", "Guru berhalangan pada jadwal ini (alasan demo).", 0, ""},
}

type demoPayout struct {
	key, teacher string
	created      float64
	processed    float64 // 0 = PENDING
}

var demoPayouts = []demoPayout{
	{"po-ani", "t-ani", -6, -5},
	{"po-bayu", "t-bayu", -1, 0},
}

const demoPayoutNote = "Simulasi pencairan: tidak ada dana yang ditransfer"

type demoSession struct {
	key, parent, cat string
	day              float64
	items            []string
	completed, audio int
	sims             []string
	open             bool
}

var demoSessions = []demoSession{
	{"rina-01", "p-rina", "NUMBER", -13, []string{"1", "2", "3", "4"}, 4, 2, nil, false},
	{"rina-02", "p-rina", "LETTER", -11, []string{"A", "B", "C"}, 2, 3, nil, false},
	{"rina-03", "p-rina", "OBJECT", -9, []string{"apple", "ball"}, 2, 1, []string{"apple", "ball"}, false},
	{"rina-04", "p-rina", "VOCABULARY", -7, []string{"makan", "minum", "tidur"}, 3, 2, nil, false},
	{"rina-05", "p-rina", "NUMBER", -5, []string{"5", "6", "7"}, 2, 1, nil, false},
	{"rina-06", "p-rina", "OBJECT", -3, []string{"cat", "car", "book"}, 2, 2, []string{"cat", "car", "book"}, false},
	{"rina-07", "p-rina", "LETTER", -1, []string{"D", "E", "F", "G"}, 3, 2, nil, false},
	{"rina-08", "p-rina", "LETTER", -0.014, []string{"H", "I"}, 1, 1, nil, true},
	{"budi-01", "p-budi", "VOCABULARY", -12, []string{"senang", "besar", "kecil"}, 2, 3, nil, false},
	{"budi-02", "p-budi", "NUMBER", -8, []string{"1", "2", "3"}, 3, 1, nil, false},
	{"budi-03", "p-budi", "OBJECT", -4, []string{"elephant", "apple"}, 1, 1, []string{"elephant"}, false},
	{"budi-04", "p-budi", "LETTER", -2, []string{"A", "B"}, 2, 2, nil, false},
}

var demoReports = []struct {
	key, reporter, targetType, target, reason, resolution string
	at, resolvedAt                                        float64
}{
	{"r-open", "p-rina", "MATERIAL", "m07", "Pratinjau video tidak sesuai dengan deskripsi materi (laporan demo).", "", -1, 0},
	{"r-resolved", "p-budi", "USER", "p-dodi", "Akun ini mengirim pesan yang tidak pantas di catatan booking (laporan demo).", "Akun ditangguhkan setelah peninjauan (keputusan demo).", -8, -7},
}

// ---------- builder ----------

type demoComm struct {
	id, order, teacher   uuid.UUID
	source, title        string
	gross                int64
	created              time.Time
	earned, voided, last *time.Time
	payout               *uuid.UUID
	paidOut              bool
}

type demoBuilder struct {
	ctx      context.Context
	tx       pgx.Tx
	now      time.Time
	hash     string
	admin    uuid.UUID
	admins   []uuid.UUID
	rate     int
	planID   uuid.UUID
	planName string
	planPx   int64
	planDays int
	cats     map[string]uuid.UUID
	contents map[string]map[string]uuid.UUID
	store    platform.Storage
	res      *DemoDataResult
	notifs   []uuid.UUID
	comms    []*demoComm
	coverPNG []byte
}

func (b *demoBuilder) at(days float64) time.Time {
	return b.now.Add(time.Duration(days * float64(24*time.Hour))).Truncate(time.Second)
}

func uid(key string) uuid.UUID { return DemoID("user:" + key) }
func mid(key string) uuid.UUID { return DemoID("material:" + key) }
func sid(key string) uuid.UUID { return DemoID("service:" + key) }
func oid(key string) uuid.UUID { return DemoID("order:" + key) }
func bid(key string) uuid.UUID { return DemoID("booking:" + key) }

func demoOrderCode(key string) string { return DemoOrderPrefix + strings.ToUpper(key) }

func (b *demoBuilder) exec(table, sql string, args ...any) (int64, error) {
	tag, err := b.tx.Exec(b.ctx, sql, args...)
	if err != nil {
		return 0, fmt.Errorf("%s: %w", table, err)
	}
	b.res.Inserted[table] += int(tag.RowsAffected())
	return tag.RowsAffected(), nil
}

// notify writes one in-app notification like notify.Send, but never an outbox row (TT-025).
func (b *demoBuilder) notify(user uuid.UUID, typ, cat, title, body, link, dedupe string, at time.Time) error {
	id := DemoID("notification:" + user.String() + ":" + dedupe)
	b.notifs = append(b.notifs, id)
	var read *time.Time
	if at.Before(b.now.Add(-48 * time.Hour)) {
		r := at.Add(time.Hour)
		read = &r
	}
	_, err := b.exec("notifications", `INSERT INTO notifications (id, user_id, type, category, title, body, deep_link, data, dedupe_key, read_at, created_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7,'{}'::jsonb,$8,$9,$10) ON CONFLICT DO NOTHING`, id, user, typ, cat, title, body, link, dedupe, read, at)
	return err
}

// notifyAdmins fans out like notify.SendToAdmins (every ACTIVE Admin).
func (b *demoBuilder) notifyAdmins(typ, title, body, link, dedupe string, at time.Time) error {
	for _, a := range b.admins {
		if err := b.notify(a, typ, "ADMIN", title, body, link, dedupe, at); err != nil {
			return err
		}
	}
	return nil
}

// audit writes like audit() in internal/app, with the verifying Admin as actor.
func (b *demoBuilder) audit(action, targetType, targetID string, details map[string]any, at time.Time) error {
	d, _ := json.Marshal(details)
	_, err := b.exec("administrative_audit_logs", `INSERT INTO administrative_audit_logs (id, actor_id, action, target_type, target_id, details, created_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7) ON CONFLICT (id) DO NOTHING`, DemoID("audit:"+action+":"+targetID), b.admin, action, targetType, targetID, d, at)
	return err
}

func (b *demoBuilder) moderation(material uuid.UUID, n int, actor uuid.UUID, action, from, to, reason string, at time.Time) (uuid.UUID, error) {
	id := DemoID(fmt.Sprintf("moderation:%s:%d", material, n))
	var r *string
	if reason != "" {
		r = &reason
	}
	_, err := b.exec("moderation_records", `INSERT INTO moderation_records (id, material_id, actor_id, action, from_status, to_status, reason, created_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8) ON CONFLICT (id) DO NOTHING`, id, material, actor, action, from, to, r, at)
	return id, err
}

// DemoData writes the PostgreSQL part of the demo data set in the caller's read-write transaction:
// advisory lock, gates (database name, ACTIVE Admin, reference data, reserved emails), inserts and
// verification. Any error rolls the transaction back; the caller then deletes res.NewFileKeys.
func DemoData(ctx context.Context, tx pgx.Tx, in DemoDataInput) (*DemoDataResult, error) {
	res := &DemoDataResult{Inserted: map[string]int{}}
	if in.PasswordHash == "" || in.OpenStorage == nil {
		return res, fmt.Errorf("demo data: password hash and storage are required")
	}
	if _, err := tx.Exec(ctx, `SET LOCAL lock_timeout = '10s'`); err != nil {
		return res, err
	}
	if _, err := tx.Exec(ctx, `SELECT pg_advisory_xact_lock($1)`, demoDataLockKey); err != nil {
		return res, err
	}
	var dbName string
	if err := tx.QueryRow(ctx, `SELECT current_database()`).Scan(&dbName); err != nil {
		return res, err
	}
	if dbName != platform.DemoDatabase {
		return res, demoRefuse("connected to %s, not %s; nothing was changed", dbName, platform.DemoDatabase)
	}
	b := &demoBuilder{ctx: ctx, tx: tx, now: in.Now.UTC().Truncate(time.Second), hash: in.PasswordHash, res: res}
	rows, err := tx.Query(ctx, `SELECT id FROM users WHERE role = 'ADMIN' AND status = 'ACTIVE' ORDER BY created_at, id`)
	if err != nil {
		return res, err
	}
	if b.admins, err = pgx.CollectRows(rows, pgx.RowTo[uuid.UUID]); err != nil {
		return res, err
	}
	if len(b.admins) == 0 {
		return res, demoRefuse("no ACTIVE Admin in %s; run `seed admin` first; nothing was changed", platform.DemoDatabase)
	}
	b.admin = b.admins[0]
	res.Admin = b.admin
	if err := b.loadReference(); err != nil {
		return res, err
	}
	if err := b.checkAccounts(); err != nil {
		return res, err
	}
	if b.store, err = in.OpenStorage(); err != nil {
		return res, fmt.Errorf("open demo storage: %w", err)
	}
	if b.coverPNG, err = demoCoverPNG(); err != nil {
		return res, err
	}
	for _, step := range []func() error{b.accounts, b.teacherSide, b.materials, b.materialOrders, b.subscriptions, b.bookings, b.payoutsAndCommissions, b.reportsAndSuspension, b.learningDocs} {
		if err := step(); err != nil {
			return res, err
		}
	}
	for _, u := range demoUsers {
		res.Accounts = append(res.Accounts, DemoAccount{Email: demoEmail(u.local), Role: u.role, Status: u.status})
	}
	if err := VerifyDemoData(ctx, tx, b.notifs); err != nil {
		return res, fmt.Errorf("demo data verification failed: %w; the transaction was rolled back", err)
	}
	return res, nil
}

func (b *demoBuilder) loadReference() error {
	b.cats = map[string]uuid.UUID{}
	rows, err := b.tx.Query(b.ctx, `SELECT slug, id FROM categories WHERE type = 'MARKETPLACE' AND is_active`)
	if err != nil {
		return err
	}
	for rows.Next() {
		var slug string
		var id uuid.UUID
		if err := rows.Scan(&slug, &id); err != nil {
			rows.Close()
			return err
		}
		b.cats[slug] = id
	}
	rows.Close()
	for _, m := range demoMaterials {
		if _, ok := b.cats[m.cat]; !ok {
			return demoRefuse("marketplace category %q is missing; run `seed reference` first; nothing was changed", m.cat)
		}
	}
	b.contents = map[string]map[string]uuid.UUID{}
	rows, err = b.tx.Query(b.ctx, `SELECT c.code, lc.key, lc.id FROM learning_contents lc JOIN categories c ON c.id = lc.category_id
		WHERE c.type = 'LEARNING' AND c.code IS NOT NULL`)
	if err != nil {
		return err
	}
	for rows.Next() {
		var code, key string
		var id uuid.UUID
		if err := rows.Scan(&code, &key, &id); err != nil {
			rows.Close()
			return err
		}
		if b.contents[code] == nil {
			b.contents[code] = map[string]uuid.UUID{}
		}
		b.contents[code][key] = id
	}
	rows.Close()
	for _, s := range demoSessions {
		for _, k := range append(slices.Clone(s.items), s.sims...) {
			cat := s.cat
			if _, ok := b.contents[cat][k]; !ok {
				return demoRefuse("learning content %s/%s is missing; run `seed reference` first; nothing was changed", cat, k)
			}
		}
	}
	err = b.tx.QueryRow(b.ctx, `SELECT id, name, price, duration_days FROM subscription_plans WHERE is_active ORDER BY duration_days, created_at, id LIMIT 1`).
		Scan(&b.planID, &b.planName, &b.planPx, &b.planDays)
	if platform.IsNoRows(err) {
		return demoRefuse("no active subscription plan; run `seed reference` first; nothing was changed")
	}
	if err != nil {
		return err
	}
	b.rate = 2000 // same default as settingInt in internal/app
	var v int
	if err := b.tx.QueryRow(b.ctx, `SELECT (value #>> '{}')::int FROM platform_settings WHERE key = 'commission_rate_bps'`).Scan(&v); err == nil {
		b.rate = v
	} else if !platform.IsNoRows(err) {
		return err
	}
	return nil
}

// checkAccounts refuses when a demo email belongs to an account the demo seed did not create.
func (b *demoBuilder) checkAccounts() error {
	for _, u := range demoUsers {
		var id uuid.UUID
		var role string
		err := b.tx.QueryRow(b.ctx, `SELECT id, role FROM users WHERE lower(email) = lower($1)`, demoEmail(u.local)).Scan(&id, &role)
		if platform.IsNoRows(err) {
			continue
		}
		if err != nil {
			return err
		}
		if id != uid(u.key) || role != u.role {
			return demoRefuse("%s already belongs to another account (id %s, %s); it is never taken over; nothing was changed", demoEmail(u.local), id, role)
		}
	}
	return nil
}

func (b *demoBuilder) accounts() error {
	for _, u := range demoUsers {
		var reason *string
		tokenVersion := 0
		if u.status == "SUSPENDED" {
			reason, tokenVersion = &u.reason, 1 // suspension bumps token_version (admin.go)
		}
		at := b.at(u.created)
		if _, err := b.exec("users", `INSERT INTO users (id, name, email, password_hash, role, status, suspended_reason, token_version, created_at, updated_at)
			VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$9) ON CONFLICT (id) DO NOTHING`,
			uid(u.key), u.name, demoEmail(u.local), b.hash, u.role, u.status, reason, tokenVersion, at); err != nil {
			return err
		}
	}
	return nil
}

func (b *demoBuilder) userName(key string) string {
	for _, u := range demoUsers {
		if u.key == key {
			return u.name
		}
	}
	return key
}

func (b *demoBuilder) teacherSide() error {
	for _, p := range demoProfiles {
		t := uid(p.user)
		var created float64
		for _, u := range demoUsers {
			if u.key == p.user {
				created = u.created
			}
		}
		reg := b.at(created)
		vid := DemoID("verification:" + p.user)
		if p.verifiedAt == 0 {
			if _, err := b.exec("teacher_profiles", `INSERT INTO teacher_profiles (user_id, bio, expertise, languages, qualifications, created_at, updated_at)
				VALUES ($1,$2,$3,$4,$5,$6,$6) ON CONFLICT (user_id) DO NOTHING`, t, p.bio, p.expertise, p.langs, p.qual, reg); err != nil {
				return err
			}
			if _, err := b.exec("teacher_verifications", `INSERT INTO teacher_verifications (id, teacher_id, note, created_at) VALUES ($1,$2,'Pendaftaran awal',$3)
				ON CONFLICT (id) DO NOTHING`, vid, t, reg); err != nil {
				return err
			}
			if err := b.notifyAdmins("TEACHER_VERIFICATION_REQUESTED", "Permintaan verifikasi guru", b.userName(p.user)+" mendaftar sebagai guru dan menunggu verifikasi.",
				"/admin/teachers/"+t.String(), "teacher-verif-req:"+t.String(), reg); err != nil {
				return err
			}
			continue
		}
		ver := b.at(p.verifiedAt)
		if _, err := b.exec("teacher_profiles", `INSERT INTO teacher_profiles (user_id, bio, expertise, languages, qualifications, verification_status, verified_at, verified_by, created_at, updated_at)
			VALUES ($1,$2,$3,$4,$5,'VERIFIED',$6,$7,$8,$6) ON CONFLICT (user_id) DO NOTHING`, t, p.bio, p.expertise, p.langs, p.qual, ver, b.admin, reg); err != nil {
			return err
		}
		if _, err := b.exec("teacher_verifications", `INSERT INTO teacher_verifications (id, teacher_id, note, status, reviewed_by, reviewed_at, created_at)
			VALUES ($1,$2,'Pendaftaran awal','VERIFIED',$3,$4,$5) ON CONFLICT (id) DO NOTHING`, vid, t, b.admin, ver, reg); err != nil {
			return err
		}
		if err := b.audit("TEACHER_VERIFIED", "TEACHER", t.String(), map[string]any{"reason": ""}, ver); err != nil {
			return err
		}
		if err := b.notify(t, "TEACHER_VERIFICATION_VERIFIED", "ACCOUNT", "Akun guru terverifikasi",
			"Selamat! Akun Anda telah diverifikasi. Anda sekarang dapat mengajukan materi dan layanan konsultasi.", "/teacher/profile", "teacher-verif:"+vid.String(), ver); err != nil {
			return err
		}
	}
	for _, s := range demoServices {
		var created float64
		for _, p := range demoProfiles {
			if p.user == s.teacher {
				created = p.verifiedAt + 1
			}
		}
		if _, err := b.exec("consultation_services", `INSERT INTO consultation_services (id, teacher_id, title, description, duration_minutes, price, channel, created_at, updated_at)
			VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$8) ON CONFLICT (id) DO NOTHING`, sid(s.key), uid(s.teacher), s.title, s.desc, s.minutes, s.price, s.channel, b.at(created)); err != nil {
			return err
		}
	}
	// Availability is replaced as a whole by the teacher (putAvailability); it is added only for a demo
	// teacher who has none, so a teacher's own edits are never extended by a later run.
	for _, t := range []string{"t-ani", "t-bayu", "t-citra"} {
		var n int
		if err := b.tx.QueryRow(b.ctx, `SELECT count(*) FROM teacher_availability WHERE teacher_id = $1`, uid(t)).Scan(&n); err != nil {
			return err
		}
		if n > 0 {
			continue
		}
		for i, a := range demoAvailability {
			if a.teacher != t {
				continue
			}
			if _, err := b.exec("teacher_availability", `INSERT INTO teacher_availability (id, teacher_id, weekday, start_time, end_time) VALUES ($1,$2,$3,$4::time,$5::time)
				ON CONFLICT (id) DO NOTHING`, DemoID(fmt.Sprintf("availability:%s:%d", t, i)), uid(t), a.weekday, a.start, a.end); err != nil {
				return err
			}
		}
	}
	return nil
}

// putFile stores a placeholder through the storage interface when the material has no such file
// (or its file is gone), like uploadMaterialFile; existing files are skipped.
func (b *demoBuilder) putFile(material uuid.UUID, kind, area, ext, mime, name string, content []byte, at time.Time) error {
	var key string
	err := b.tx.QueryRow(b.ctx, `SELECT storage_key FROM material_files WHERE material_id = $1 AND kind = $2`, material, kind).Scan(&key)
	exists := err == nil
	if err != nil && !platform.IsNoRows(err) {
		return err
	}
	if exists {
		if f, oerr := b.store.Open(b.ctx, key); oerr == nil {
			_ = f.Close()
			return nil
		}
	}
	newKey, size, err := b.store.Put(b.ctx, area, ext, bytes.NewReader(content))
	if err != nil {
		return fmt.Errorf("store %s file: %w", kind, err)
	}
	b.res.NewFileKeys = append(b.res.NewFileKeys, newKey)
	b.res.Inserted["files"]++
	if exists {
		_, err = b.tx.Exec(b.ctx, `UPDATE material_files SET storage_key = $3, size_bytes = $4 WHERE material_id = $1 AND kind = $2`, material, kind, newKey, size)
		return err
	}
	_, err = b.exec("material_files", `INSERT INTO material_files (id, material_id, kind, storage_key, original_name, mime_type, size_bytes, created_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8) ON CONFLICT DO NOTHING`, DemoID("file:"+material.String()+":"+kind), material, kind, newKey, name, mime, size, at)
	return err
}

func (b *demoBuilder) materials() error {
	for _, m := range demoMaterials {
		id, teacher := mid(m.key), uid(m.teacher)
		created := b.at(m.created)
		var published *time.Time
		last := created
		if m.status == "APPROVED" || m.status == "UNPUBLISHED" {
			p := b.at(m.decided)
			published, last = &p, p
		}
		switch m.status {
		case "PENDING":
			last = b.at(m.submitted)
		case "REJECTED":
			last = b.at(m.decided)
		case "UNPUBLISHED":
			last = b.at(m.unpublished)
		}
		var reason *string
		if m.reason != "" {
			reason = &m.reason
		}
		if _, err := b.exec("materials", `INSERT INTO materials (id, teacher_id, category_id, title, description, language, material_type, price, subscription_eligible,
			status, featured, rejection_reason, published_at, created_at, updated_at) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15) ON CONFLICT (id) DO NOTHING`,
			id, teacher, b.cats[m.cat], m.title, m.desc, m.lang, m.mtype, m.price, m.sub, m.status, m.featured, reason, published, created, last); err != nil {
			return err
		}
		if m.status == "DRAFT" {
			continue
		}
		n := 0
		step := func(actor uuid.UUID, action, from, to, reason string, at time.Time) (uuid.UUID, error) {
			n++
			return b.moderation(id, n, actor, action, from, to, reason, at)
		}
		up := created.Add(10 * time.Minute)
		if err := b.putFile(id, "MAIN", "private", "pdf", "application/pdf", "demo-"+m.key+".pdf", demoPlaceholderPDF(m.title), up); err != nil {
			return err
		}
		if _, err := step(teacher, "EDITED", "DRAFT", "DRAFT", "file MAIN", up); err != nil {
			return err
		}
		if m.status != "REJECTED" {
			if err := b.putFile(id, "COVER", "public", "png", "image/png", "demo-cover-"+m.key+".png", b.coverPNG, up.Add(time.Minute)); err != nil {
				return err
			}
			if _, err := step(teacher, "EDITED", "DRAFT", "DRAFT", "file COVER", up.Add(time.Minute)); err != nil {
				return err
			}
		}
		sub := b.at(m.submitted)
		if _, err := step(teacher, "SUBMITTED", "DRAFT", "PENDING", "", sub); err != nil {
			return err
		}
		if err := b.notifyAdmins("MATERIAL_PENDING_REVIEW", "Materi menunggu moderasi", "\""+m.title+"\" diajukan untuk review.",
			"/admin/materials/"+id.String(), "material-pending:"+id.String()+":"+DemoID("pending:"+m.key).String(), sub); err != nil {
			return err
		}
		if m.status == "PENDING" {
			continue
		}
		dec := b.at(m.decided)
		link := "/teacher/materials/" + id.String()
		if m.status == "REJECTED" {
			rec, err := step(b.admin, "ADMIN_REJECTED", "PENDING", "REJECTED", m.reason, dec)
			if err != nil {
				return err
			}
			if err := b.audit("MATERIAL_ADMIN_REJECTED", "MATERIAL", id.String(), map[string]any{"reason": m.reason, "from": "PENDING", "to": "REJECTED"}, dec); err != nil {
				return err
			}
			if err := b.notify(teacher, "MATERIAL_REJECTED", "MATERIAL", "Materi ditolak", "\""+m.title+"\" ditolak: "+m.reason, link, "moderation:"+rec.String(), dec); err != nil {
				return err
			}
			continue
		}
		rec, err := step(b.admin, "ADMIN_APPROVED", "PENDING", "APPROVED", "", dec)
		if err != nil {
			return err
		}
		if err := b.audit("MATERIAL_ADMIN_APPROVED", "MATERIAL", id.String(), map[string]any{"reason": "", "from": "PENDING", "to": "APPROVED"}, dec); err != nil {
			return err
		}
		if err := b.notify(teacher, "MATERIAL_APPROVED", "MATERIAL", "Materi disetujui", "\""+m.title+"\" disetujui dan tayang di marketplace.", link, "moderation:"+rec.String(), dec); err != nil {
			return err
		}
		if m.featured {
			if err := b.audit("MATERIAL_FEATURED", "MATERIAL", id.String(), map[string]any{"featured": true}, dec.Add(time.Hour)); err != nil {
				return err
			}
		}
		if m.status == "UNPUBLISHED" {
			un := b.at(m.unpublished)
			rec, err := step(b.admin, "ADMIN_UNPUBLISHED", "APPROVED", "UNPUBLISHED", m.reason, un)
			if err != nil {
				return err
			}
			if err := b.audit("MATERIAL_ADMIN_UNPUBLISHED", "MATERIAL", id.String(), map[string]any{"reason": m.reason, "from": "APPROVED", "to": "UNPUBLISHED"}, un); err != nil {
				return err
			}
			if err := b.notify(teacher, "MATERIAL_UNPUBLISHED", "MATERIAL", "Materi diturunkan", "\""+m.title+"\" diturunkan oleh admin: "+m.reason, link, "moderation:"+rec.String(), un); err != nil {
				return err
			}
		}
	}
	return nil
}

type demoOrder struct {
	key, typ, status, itemType, title string
	parent                            uuid.UUID
	amount                            int64
	created, updated                  time.Time
	paid                              *time.Time
	materialID, planID, bookingID     *uuid.UUID
	teacherID                         *uuid.UUID
}

// insertOrder writes orders and payments (provider DEMO_SEED, no payment_events). The order item is
// written by insertItem, after the booking it may reference.
func (b *demoBuilder) insertOrder(o demoOrder) error {
	id := oid(o.key)
	if _, err := b.exec("orders", `INSERT INTO orders (id, order_code, parent_id, type, status, total_amount, expires_at, paid_at, created_at, updated_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10) ON CONFLICT (id) DO NOTHING`,
		id, demoOrderCode(o.key), o.parent, o.typ, o.status, o.amount, o.created.Add(30*time.Minute), o.paid, o.created, o.updated); err != nil {
		return err
	}
	if _, err := b.exec("payments", `INSERT INTO payments (id, order_id, provider, status, gross_amount, paid_at, created_at, updated_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8) ON CONFLICT (id) DO NOTHING`,
		DemoID("payment:"+o.key), id, DemoPaymentProvider, o.status, o.amount, o.paid, o.created, o.updated); err != nil {
		return err
	}
	return b.notify(o.parent, "PAYMENT_PENDING", "PAYMENT", "Menunggu pembayaran", "Selesaikan pembayaran "+o.title+" sebelum "+demoWIB(o.created.Add(30*time.Minute))+".",
		"orders/"+id.String(), "payment-pending:"+id.String(), o.created)
}

func (b *demoBuilder) insertItem(o demoOrder) error {
	_, err := b.exec("order_items", `INSERT INTO order_items (id, order_id, item_type, title, unit_price, material_id, plan_id, booking_id, teacher_id)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9) ON CONFLICT (id) DO NOTHING`,
		DemoID("item:"+o.key), oid(o.key), o.itemType, o.title, o.amount, o.materialID, o.planID, o.bookingID, o.teacherID)
	return err
}

// parentPayment writes the parent notification onTransition sends for a terminal payment status.
func (b *demoBuilder) parentPayment(o demoOrder, status string, at time.Time) error {
	id := oid(o.key).String()
	labels := map[string][2]string{"PAID": {"PAYMENT_SUCCESS", "Pembayaran berhasil"}, "FAILED": {"PAYMENT_FAILED", "Pembayaran gagal"},
		"EXPIRED": {"PAYMENT_EXPIRED", "Pembayaran kedaluwarsa"}, "CANCELLED": {"PAYMENT_CANCELLED", "Pembayaran dibatalkan"}}[status]
	body := labels[1] + " untuk " + o.title + ". Anda dapat membuat pesanan baru."
	if status == "PAID" {
		body = "Pembayaran " + o.title + " tercatat sebagai riwayat demo (tanpa Midtrans)."
	}
	if err := b.notify(o.parent, labels[0], "PAYMENT", labels[1], body, "orders/"+id, strings.ToLower(labels[0])+":"+id, at); err != nil {
		return err
	}
	if status == "FAILED" {
		return b.notifyAdmins("PAYMENT_FAILED", "Pembayaran gagal", "Pembayaran order ditolak/gagal (riwayat demo).", "/admin/transactions?order="+id, "admin-payment-failed:"+id, at)
	}
	return nil
}

func (b *demoBuilder) addComm(order uuid.UUID, teacher uuid.UUID, source, title string, gross int64, created time.Time) *demoComm {
	c := &demoComm{id: DemoID("commission:" + order.String()), order: order, teacher: teacher, source: source, title: title, gross: gross, created: created}
	b.comms = append(b.comms, c)
	return c
}

func tp(t time.Time) *time.Time { return &t }

func (b *demoBuilder) materialOrders() error {
	byKey := map[string]demoMaterial{}
	for _, m := range demoMaterials {
		byKey[m.key] = m
	}
	for _, x := range demoMatOrders {
		m := byKey[x.material]
		mID, teacher, parent := mid(m.key), uid(m.teacher), uid(x.parent)
		created := b.at(x.at)
		o := demoOrder{key: x.key, typ: "MATERIAL", status: x.status, itemType: "MATERIAL", title: m.title, parent: parent, amount: m.price,
			created: created, updated: created.Add(35 * time.Minute), materialID: &mID, teacherID: &teacher}
		paid := created.Add(5 * time.Minute)
		if x.status == "PAID" || x.status == "REFUNDED" {
			o.paid, o.updated = &paid, paid
		}
		if x.status == "REFUNDED" {
			o.updated = b.at(x.refundAt).Add(4 * time.Hour)
		}
		if err := b.insertOrder(o); err != nil {
			return err
		}
		if err := b.insertItem(o); err != nil {
			return err
		}
		if o.paid == nil {
			if err := b.parentPayment(o, x.status, o.updated); err != nil {
				return err
			}
			continue
		}
		// fulfilMaterial: entitlement, sales_count + 1, commission EARNED, notifications.
		if err := b.parentPayment(o, "PAID", paid); err != nil {
			return err
		}
		order := oid(x.key)
		var revoked *time.Time
		if x.status == "REFUNDED" {
			revoked = &o.updated
		}
		n, err := b.exec("entitlements", `INSERT INTO entitlements (id, parent_id, material_id, order_id, granted_at, revoked_at) VALUES ($1,$2,$3,$4,$5,$6)
			ON CONFLICT DO NOTHING`, DemoID("entitlement:"+x.key), parent, mID, order, paid, revoked)
		if err != nil {
			return err
		}
		if n == 1 && revoked == nil {
			// +1 on fulfilment; a refunded order also got -1 in onRefunded, so its net change is 0.
			if _, err := b.tx.Exec(b.ctx, `UPDATE materials SET sales_count = sales_count + 1 WHERE id = $1`, mID); err != nil {
				return err
			}
		}
		c := b.addComm(order, teacher, "MATERIAL", m.title, m.price, paid)
		c.earned = &paid
		if err := b.notify(parent, "MATERIAL_ACCESS_GRANTED", "MATERIAL", "Akses materi diberikan", m.title+" sudah tersedia di Materi Saya.",
			"materials/"+mID.String(), "access:"+order.String(), paid); err != nil {
			return err
		}
		if err := b.notify(teacher, "MATERIAL_SOLD", "EARNINGS", "Materi terjual", "\""+m.title+"\" baru saja dibeli.", "/teacher/earnings", "sold:"+order.String(), paid); err != nil {
			return err
		}
		if x.refund != "" {
			if err := b.refund(x.key, parent, &parent, x.refundReason, m.price, x.refund, b.at(x.refundAt)); err != nil {
				return err
			}
		}
		if x.refund == "COMPLETED" {
			c.voided = &o.updated
			c.last = &o.updated
			if err := b.notify(teacher, "ORDER_REFUNDED", "EARNINGS", "Transaksi dikembalikan", "Dana untuk \""+m.title+"\" dikembalikan ke pembeli; pendapatan terkait dibatalkan.",
				"/teacher/earnings", "refunded-teacher:"+order.String(), o.updated); err != nil {
				return err
			}
			if err := b.notify(parent, "PAYMENT_REFUNDED", "PAYMENT", "Dana dikembalikan", "Pengembalian dana untuk "+m.title+" tercatat (riwayat demo, tanpa Midtrans).",
				"orders/"+order.String(), "refunded:"+order.String(), o.updated); err != nil {
				return err
			}
		}
	}
	return nil
}

// refund writes a refund request (requestRefundTx) and, for COMPLETED, the Admin approval
// (decideRefund) and the completion (onRefunded).
func (b *demoBuilder) refund(orderKey string, parent uuid.UUID, by *uuid.UUID, reason string, amount int64, status string, at time.Time) error {
	id := DemoID("refund:" + orderKey)
	var reviewedBy *uuid.UUID
	var reviewed, completed *time.Time
	updated := at
	if status == "COMPLETED" {
		reviewedBy, reviewed, completed = &b.admin, tp(at.Add(2*time.Hour)), tp(at.Add(4*time.Hour))
		updated = *completed
	}
	if _, err := b.exec("refunds", `INSERT INTO refunds (id, order_id, requested_by, reason, status, amount, reviewed_by, reviewed_at, completed_at, created_at, updated_at)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11) ON CONFLICT DO NOTHING`,
		id, oid(orderKey), by, reason, status, amount, reviewedBy, reviewed, completed, at, updated); err != nil {
		return err
	}
	if err := b.notifyAdmins("REFUND_REQUESTED", "Permintaan pengembalian dana", reason, "/admin/transactions?refund="+id.String(), "refund-req:"+id.String(), at); err != nil {
		return err
	}
	if status != "COMPLETED" {
		return nil
	}
	if err := b.audit("REFUND_APPROVED", "REFUND", id.String(), map[string]any{"note": ""}, *reviewed); err != nil {
		return err
	}
	return b.notify(parent, "REFUND_APPROVED", "PAYMENT", "Status pengembalian dana",
		"Permintaan pengembalian dana disetujui (riwayat demo, tanpa Midtrans).", "orders/"+oid(orderKey).String(), "refund-decision:"+id.String(), *reviewed)
}

func (b *demoBuilder) subscriptions() error {
	type sub struct {
		key, parent string
		start       time.Time
		active      bool
	}
	days := time.Duration(b.planDays) * 24 * time.Hour
	activeStart := b.at(-10)
	if b.planDays <= 10 {
		activeStart = b.at(-1)
	}
	expiredEnd := b.at(-15)
	subs := []sub{{"sub-expired-rina", "p-rina", expiredEnd.Add(-days), false}, {"sub-active-budi", "p-budi", activeStart, true}}
	title := "Langganan " + b.planName
	for _, s := range subs {
		parent := uid(s.parent)
		created := s.start.Add(-5 * time.Minute)
		paid := s.start
		o := demoOrder{key: s.key, typ: "SUBSCRIPTION", status: "PAID", itemType: "SUBSCRIPTION", title: title, parent: parent, amount: b.planPx,
			created: created, updated: paid, paid: &paid, planID: &b.planID}
		if err := b.insertOrder(o); err != nil {
			return err
		}
		if err := b.insertItem(o); err != nil {
			return err
		}
		if err := b.parentPayment(o, "PAID", paid); err != nil {
			return err
		}
		end := s.start.Add(days)
		subID := DemoID("subscription:" + s.key)
		status, updated := "ACTIVE", paid
		var reminder *time.Time
		if !s.active {
			status, updated, reminder = "EXPIRED", end.Add(5*time.Minute), tp(end.Add(-72*time.Hour))
		}
		if _, err := b.exec("subscriptions", `INSERT INTO subscriptions (id, parent_id, plan_id, order_id, status, starts_at, ends_at, reminder_sent_at, created_at, updated_at)
			VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10) ON CONFLICT DO NOTHING`, subID, parent, b.planID, oid(s.key), status, s.start, end, reminder, paid, updated); err != nil {
			return err
		}
		if err := b.notify(parent, "SUBSCRIPTION_ACTIVATED", "PAYMENT", "Langganan aktif", title+" aktif sampai "+demoWIB(end)+".", "subscription", "sub-active:"+oid(s.key).String(), paid); err != nil {
			return err
		}
		if !s.active {
			if err := b.notify(parent, "SUBSCRIPTION_EXPIRING", "PAYMENT", "Langganan segera berakhir", "Langganan Anda berakhir dalam 3 hari.", "subscription", "sub-expiring:"+subID.String(), *reminder); err != nil {
				return err
			}
			if err := b.notify(parent, "SUBSCRIPTION_EXPIRED", "PAYMENT", "Langganan berakhir", "Langganan Anda telah berakhir. Materi khusus langganan tidak lagi dapat diakses.",
				"subscription", "sub-expired:"+subID.String(), updated); err != nil {
				return err
			}
		}
	}
	return nil
}

// demoSlot returns a start time generated from the teacher's availability like computeSlots: the
// rule start plus slot*duration, on the latest matching day on or before `day` (past) or the first
// matching day on or after it (future).
func (b *demoBuilder) demoSlot(teacher string, minutes, day, slot int) (time.Time, error) {
	base := b.now.In(jakartaTZ).AddDate(0, 0, day)
	dir := 1
	if day < 0 {
		dir = -1
	}
	for i := 0; i < 8; i++ {
		d := base.AddDate(0, 0, i*dir)
		for _, a := range demoAvailability {
			if a.teacher != teacher || a.weekday != int(d.Weekday()) {
				continue
			}
			var sh, sm, eh, em int
			fmt.Sscanf(a.start, "%d:%d", &sh, &sm)
			fmt.Sscanf(a.end, "%d:%d", &eh, &em)
			startMin := sh*60 + sm + slot*minutes
			if startMin+minutes > eh*60+em {
				return time.Time{}, fmt.Errorf("demo slot %d does not fit the availability of %s", slot, teacher)
			}
			return time.Date(d.Year(), d.Month(), d.Day(), startMin/60, startMin%60, 0, 0, jakartaTZ).UTC(), nil
		}
	}
	return time.Time{}, fmt.Errorf("no availability day found for %s", teacher)
}

func (b *demoBuilder) bookings() error {
	svcs := map[string]demoService{}
	for _, s := range demoServices {
		svcs[s.key] = s
	}
	for _, x := range demoBookings {
		s := svcs[x.service]
		start, err := b.demoSlot(s.teacher, s.minutes, x.day, x.slot)
		if err != nil {
			return err
		}
		end := start.Add(time.Duration(s.minutes) * time.Minute)
		if x.day > 0 && !start.After(b.now.Add(24*time.Hour)) {
			return fmt.Errorf("future demo booking %s is not in the future", x.key)
		}
		if x.day < 0 && !end.Before(b.now) {
			return fmt.Errorf("past demo booking %s has not ended", x.key)
		}
		created := start.Add(-72 * time.Hour)
		if x.day > 0 {
			created = b.at(-2)
			if x.status == "CANCELLED" {
				created = b.at(-1)
			}
		}
		id, teacher, parent, order := bid(x.key), uid(s.teacher), uid(x.parent), oid(x.key)
		title := "Konsultasi: " + s.title
		paid := created.Add(5 * time.Minute)
		o := demoOrder{key: x.key, typ: "CONSULTATION", status: "PAID", itemType: "CONSULTATION", title: title, parent: parent, amount: s.price,
			created: created, updated: paid, paid: &paid, bookingID: &id, teacherID: &teacher}
		var meeting, notes, cancel *string
		updated := paid
		switch x.status {
		case "CANCELLED":
			o.status, o.paid, o.updated = "CANCELLED", nil, created.Add(10*time.Minute)
			cancel, updated = &x.reason, o.updated
		case "CONFIRMED", "COMPLETED":
			u := DemoMeetingPrefix + x.key
			meeting, updated = &u, paid.Add(3*time.Hour)
			if x.status == "COMPLETED" {
				n := "Sesi berjalan baik; lanjutkan latihan di rumah (catatan demo)."
				notes, updated = &n, end.Add(30*time.Minute)
			}
		case "REJECTED":
			cancel, updated = &x.reason, b.at(-1)
		}
		if err := b.insertOrder(o); err != nil {
			return err
		}
		if _, err := b.exec("consultation_bookings", `INSERT INTO consultation_bookings (id, service_id, teacher_id, parent_id, start_at, end_at, price, status, topic_note,
			meeting_url, teacher_notes, cancel_reason, order_id, created_at, updated_at) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15) ON CONFLICT (id) DO NOTHING`,
			id, sid(x.service), teacher, parent, start, end, s.price, x.status, x.topic, meeting, notes, cancel, order, created, updated); err != nil {
			return err
		}
		if err := b.insertItem(o); err != nil {
			return err
		}
		if x.status == "CANCELLED" {
			// Parent cancelled while unpaid: booking CANCELLED, the pending order cancelled (no refund).
			if err := b.parentPayment(o, "CANCELLED", o.updated); err != nil {
				return err
			}
			continue
		}
		// fulfilConsultation: WAITING_CONFIRMATION, commission PENDING, notifications.
		if err := b.parentPayment(o, "PAID", paid); err != nil {
			return err
		}
		c := b.addComm(order, teacher, "CONSULTATION", title, s.price, paid)
		if err := b.notify(parent, "BOOKING_PAID", "CONSULTATION", "Booking menunggu konfirmasi guru",
			"Pembayaran konsultasi "+demoWIB(start)+" berhasil. Guru akan mengonfirmasi jadwal.", "bookings/"+id.String(), "booking-paid:"+order.String(), paid); err != nil {
			return err
		}
		if err := b.notify(teacher, "BOOKING_NEW", "CONSULTATION", "Booking konsultasi baru", "Booking baru "+demoWIB(start)+" menunggu konfirmasi Anda.",
			"/teacher/consultations?booking="+id.String(), "booking-new:"+order.String(), paid); err != nil {
			return err
		}
		switch x.status {
		case "CONFIRMED", "COMPLETED":
			// The app's key also holds the slot start (consultations.go), but here start is recomputed
			// from the run date, so the id and dedupe key use only the stable booking id (TT-025 M-02).
			if err := b.notify(parent, "BOOKING_CONFIRMED", "CONSULTATION", "Konsultasi dikonfirmasi",
				"Guru mengonfirmasi konsultasi "+demoWIB(start)+". Tautan pertemuan tersedia di detail booking.", "bookings/"+id.String(),
				"booking-confirmed:"+id.String(), paid.Add(3*time.Hour)); err != nil {
				return err
			}
		case "REJECTED":
			// cancelBookingTx (teacher): commission VOID, refund requested, parent notified.
			c.voided, c.last = &updated, &updated
			if err := b.refund(x.key, parent, &teacher, "Booking rejected: "+x.reason, s.price, "REQUESTED", updated); err != nil {
				return err
			}
			if err := b.notify(parent, "BOOKING_REJECTED", "CONSULTATION", "Konsultasi ditolak",
				"Konsultasi "+demoWIB(start)+" ditolak. Alasan: "+x.reason+" Pengembalian dana sedang diproses admin.", "bookings/"+id.String(), "booking-rejected:"+id.String(), updated); err != nil {
				return err
			}
		}
		if x.status != "COMPLETED" {
			continue
		}
		// finishBooking COMPLETED: commission EARNED, parent notified; the parent then reviews.
		c.earned = &updated
		if err := b.notify(parent, "BOOKING_COMPLETED", "CONSULTATION", "Konsultasi selesai", "Konsultasi "+demoWIB(start)+" telah selesai. Bagikan ulasan Anda untuk guru.",
			"bookings/"+id.String(), "booking-completed:"+id.String(), updated); err != nil {
			return err
		}
		if x.rating > 0 {
			if _, err := b.exec("reviews", `INSERT INTO reviews (id, booking_id, parent_id, teacher_id, rating, comment, created_at) VALUES ($1,$2,$3,$4,$5,$6,$7)
				ON CONFLICT DO NOTHING`, DemoID("review:"+x.key), id, parent, teacher, x.rating, x.comment, updated.Add(2*time.Hour)); err != nil {
				return err
			}
		}
	}
	return nil
}

// payoutsAndCommissions decides each payout like adminCreatePayout (every EARNED commission of the
// teacher without payout at creation time) and decidePayout (they become PAID_OUT and the amount
// equals their net sum), then writes payouts first and commissions after.
func (b *demoBuilder) payoutsAndCommissions() error {
	net := func(c *demoComm) int64 { return c.gross - c.gross*int64(b.rate)/10000 }
	for _, p := range demoPayouts {
		teacher, created := uid(p.teacher), b.at(p.created)
		id := DemoID("payout:" + p.key)
		var total int64
		var members []*demoComm
		for _, c := range b.comms {
			if c.teacher != teacher || c.payout != nil || c.earned == nil || c.earned.After(created) || (c.voided != nil && !c.voided.After(created)) {
				continue
			}
			if c.voided != nil {
				return fmt.Errorf("demo data bug: commission %s is voided after joining a payout", c.id)
			}
			members = append(members, c)
			total += net(c)
		}
		if total <= 0 {
			return fmt.Errorf("demo data bug: payout %s has no EARNED commissions", p.key)
		}
		status, updated := "PENDING", created
		var processed *time.Time
		if p.processed != 0 {
			status, processed = "PROCESSED_SIMULATED", tp(b.at(p.processed))
			updated = *processed
		}
		for _, c := range members {
			c.payout = &id
			c.last = &created
			if processed != nil {
				c.paidOut, c.last = true, processed
			}
		}
		if _, err := b.exec("payouts", `INSERT INTO payouts (id, teacher_id, amount, status, note, created_by, processed_at, created_at, updated_at)
			VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9) ON CONFLICT (id) DO NOTHING`, id, teacher, total, status, demoPayoutNote, b.admin, processed, created, updated); err != nil {
			return err
		}
		if err := b.audit("PAYOUT_CREATED", "PAYOUT", id.String(), map[string]any{"amount": total, "teacher_id": teacher}, created); err != nil {
			return err
		}
		if processed != nil {
			if err := b.audit("PAYOUT_PROCESSED_SIMULATED", "PAYOUT", id.String(), map[string]any{"reason": ""}, *processed); err != nil {
				return err
			}
			if err := b.notify(teacher, "PAYOUT_PROCESSED_SIMULATED", "EARNINGS", "Pencairan disimulasikan",
				"Pencairan Rp "+demoIDR(total)+" ditandai diproses (SIMULASI: tidak ada dana yang ditransfer).", "/teacher/earnings", "payout:"+id.String(), *processed); err != nil {
				return err
			}
		}
	}
	for _, c := range b.comms {
		comm := c.gross * int64(b.rate) / 10000
		status := "EARNED"
		switch {
		case c.voided != nil:
			status = "VOID"
		case c.paidOut:
			status = "PAID_OUT"
		case c.earned == nil:
			status = "PENDING"
		}
		updated := c.created
		for _, t := range []*time.Time{c.earned, c.voided, c.last} {
			if t != nil && t.After(updated) {
				updated = *t
			}
		}
		if _, err := b.exec("commissions", `INSERT INTO commissions (id, order_id, teacher_id, source_type, title, gross_amount, rate_bps, commission_amount, net_amount,
			status, payout_id, created_at, updated_at) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13) ON CONFLICT DO NOTHING`,
			c.id, c.order, c.teacher, c.source, c.title, c.gross, b.rate, comm, c.gross-comm, status, c.payout, c.created, updated); err != nil {
			return err
		}
	}
	return nil
}

func (b *demoBuilder) reportsAndSuspension() error {
	for _, r := range demoReports {
		id := DemoID("report:" + r.key)
		target := uid(r.target)
		if r.targetType == "MATERIAL" {
			target = mid(r.target)
		}
		at := b.at(r.at)
		status := "OPEN"
		var resolution *string
		var resolvedBy *uuid.UUID
		var resolvedAt *time.Time
		if r.resolution != "" {
			status, resolution, resolvedBy, resolvedAt = "RESOLVED", &r.resolution, &b.admin, tp(b.at(r.resolvedAt))
		}
		if _, err := b.exec("user_reports", `INSERT INTO user_reports (id, reporter_id, target_type, target_id, reason, status, resolution, resolved_by, resolved_at, created_at)
			VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10) ON CONFLICT (id) DO NOTHING`, id, uid(r.reporter), r.targetType, target, r.reason, status, resolution, resolvedBy, resolvedAt, at); err != nil {
			return err
		}
		if err := b.notifyAdmins("USER_REPORT", "Laporan baru ("+r.targetType+")", r.reason, "/admin/reports", "report:"+id.String(), at); err != nil {
			return err
		}
		if resolvedAt != nil {
			if err := b.audit("REPORT_RESOLVED", "REPORT", id.String(), map[string]any{"resolution": r.resolution}, *resolvedAt); err != nil {
				return err
			}
		}
	}
	for _, u := range demoUsers {
		if u.status == "SUSPENDED" {
			if err := b.audit("USER_SUSPENDED", "USER", uid(u.key).String(), map[string]any{"reason": u.reason}, b.at(-7).Add(time.Hour)); err != nil {
				return err
			}
		}
	}
	return nil
}

// learningDocs prepares the MongoDB documents exactly as internal/learning writes them: session ids
// are UUID strings, attempted/completed hold learning_contents ids, events carry the category code,
// and OBJECT simulation events use mode SIMULATED (never GESTURE, ADR 0008).
func (b *demoBuilder) learningDocs() error {
	for _, s := range demoSessions {
		start := b.at(s.day)
		sess := learning.Session{ID: DemoID("session:" + s.key).String(), ParentID: uid(s.parent).String(), CategoryCodes: []string{s.cat},
			Attempted: []string{}, Completed: []string{}, StartedAt: start}
		t := start
		n := 0
		ev := func(e learning.Event) {
			n++
			t = t.Add(40 * time.Second)
			e.ID, e.SessionID, e.ParentID, e.CreatedAt = DemoID(fmt.Sprintf("event:%s:%d", s.key, n)).String(), sess.ID, sess.ParentID, t
			b.res.Learning.Events = append(b.res.Learning.Events, e)
		}
		for i, k := range s.items {
			cid := b.contents[s.cat][k].String()
			sess.Attempted = append(sess.Attempted, cid)
			ev(learning.Event{Type: "ITEM_VIEWED", ContentID: cid, CategoryCode: s.cat})
			if i < s.audio {
				ev(learning.Event{Type: "AUDIO_PLAYED", ContentID: cid, CategoryCode: s.cat})
			}
			if i < s.completed {
				sess.Completed = append(sess.Completed, cid)
				ev(learning.Event{Type: "ITEM_COMPLETED", ContentID: cid, CategoryCode: s.cat})
			}
		}
		for _, label := range s.sims {
			sess.SimulatedEvents++
			ev(learning.Event{Type: "SIMULATION_RESULT", SimKind: "OBJECT", SimLabel: label, Mode: "SIMULATED",
				ContentID: b.contents["OBJECT"][label].String(), CategoryCode: "OBJECT"})
		}
		if !s.open {
			e := t.Add(2 * time.Minute)
			sess.EndedAt = &e
		}
		b.res.Learning.Sessions = append(b.res.Learning.Sessions, sess)
	}
	return nil
}

// VerifyDemoData checks the demo rows against the rules of the real code paths (TT-025 acceptance
// criteria). notifIDs are the notifications the run wrote; none may have an outbox row.
func VerifyDemoData(ctx context.Context, q platform.Querier, notifIDs []uuid.UUID) error {
	if notifIDs == nil {
		notifIDs = []uuid.UUID{}
	}
	domain := "%@" + DemoDataEmailDomain
	checks := []struct{ what, sql string }{
		{"commission != gross*rate/10000, commission+net != gross or gross != order total",
			`SELECT count(*) FROM commissions c JOIN orders o ON o.id = c.order_id WHERE o.order_code LIKE 'DEMO-%'
			AND (c.commission_amount <> c.gross_amount * c.rate_bps / 10000 OR c.commission_amount + c.net_amount <> c.gross_amount OR c.gross_amount <> o.total_amount)`},
		{"sales_count differs from the active entitlements",
			`SELECT count(*) FROM materials m JOIN users u ON u.id = m.teacher_id WHERE u.email LIKE $1
			AND m.sales_count <> (SELECT count(*) FROM entitlements e WHERE e.material_id = m.id AND e.revoked_at IS NULL)`},
		{"entitlement active state does not match a PAID order",
			`SELECT count(*) FROM entitlements e JOIN orders o ON o.id = e.order_id WHERE o.order_code LIKE 'DEMO-%' AND ((o.status = 'PAID') <> (e.revoked_at IS NULL))`},
		{"refunded order with an active entitlement, a non-VOID commission or no COMPLETED refund",
			`SELECT count(*) FROM orders o WHERE o.order_code LIKE 'DEMO-%' AND o.status = 'REFUNDED' AND (
			EXISTS (SELECT 1 FROM entitlements e WHERE e.order_id = o.id AND e.revoked_at IS NULL)
			OR EXISTS (SELECT 1 FROM commissions c WHERE c.order_id = o.id AND c.status <> 'VOID')
			OR NOT EXISTS (SELECT 1 FROM refunds r WHERE r.order_id = o.id AND r.status = 'COMPLETED'))`},
		{"payout amount differs from its commissions, or a member has the wrong status",
			`SELECT count(*) FROM payouts p JOIN users u ON u.id = p.teacher_id WHERE u.email LIKE $1 AND (
			p.amount <> (SELECT COALESCE(sum(c.net_amount), 0) FROM commissions c WHERE c.payout_id = p.id)
			OR EXISTS (SELECT 1 FROM commissions c WHERE c.payout_id = p.id AND c.status <> CASE p.status WHEN 'PROCESSED_SIMULATED' THEN 'PAID_OUT' WHEN 'PENDING' THEN 'EARNED' ELSE '-' END))`},
		{"PAID_OUT commission without a processed payout",
			`SELECT count(*) FROM commissions c JOIN orders o ON o.id = c.order_id WHERE o.order_code LIKE 'DEMO-%' AND c.status = 'PAID_OUT'
			AND NOT EXISTS (SELECT 1 FROM payouts p WHERE p.id = c.payout_id AND p.status = 'PROCESSED_SIMULATED')`},
		{"demo payment not DEMO_SEED or not matching its order",
			`SELECT count(*) FROM payments p JOIN orders o ON o.id = p.order_id WHERE o.order_code LIKE 'DEMO-%'
			AND (p.provider <> 'DEMO_SEED' OR p.status <> o.status OR p.gross_amount <> o.total_amount)`},
		{"payment_events on a demo payment",
			`SELECT count(*) FROM payment_events e JOIN payments p ON p.id = e.payment_id JOIN orders o ON o.id = p.order_id WHERE o.order_code LIKE 'DEMO-%'`},
		{"demo booking outside the teacher's availability",
			`SELECT count(*) FROM consultation_bookings b JOIN users t ON t.id = b.teacher_id WHERE t.email LIKE $1 AND NOT EXISTS (
			SELECT 1 FROM teacher_availability a WHERE a.teacher_id = b.teacher_id
			AND a.weekday = extract(dow FROM b.start_at AT TIME ZONE 'Asia/Jakarta')
			AND (b.start_at AT TIME ZONE 'Asia/Jakarta')::time >= a.start_time AND (b.end_at AT TIME ZONE 'Asia/Jakarta')::time <= a.end_time
			AND (b.start_at AT TIME ZONE 'Asia/Jakarta')::date = (b.end_at AT TIME ZONE 'Asia/Jakarta')::date)`},
		{"review on a booking that is not COMPLETED",
			`SELECT count(*) FROM reviews r JOIN consultation_bookings b ON b.id = r.booking_id WHERE b.status <> 'COMPLETED'`},
		{"demo account name without (Demo)",
			`SELECT count(*) FROM users WHERE email LIKE $1 AND name NOT LIKE '%(Demo)'`},
		{"demo material title without [DEMO]",
			`SELECT count(*) FROM materials m JOIN users u ON u.id = m.teacher_id WHERE u.email LIKE $1 AND m.title NOT LIKE '[DEMO]%'`},
		{"demo meeting URL not https://example.invalid/demo-",
			`SELECT count(*) FROM consultation_bookings b JOIN users t ON t.id = b.teacher_id WHERE t.email LIKE $1 AND b.meeting_url IS NOT NULL AND b.meeting_url NOT LIKE 'https://example.invalid/demo-%'`},
	}
	for _, c := range checks {
		var n int
		args := []any{}
		if strings.Contains(c.sql, "$1") {
			args = append(args, domain)
		}
		if err := q.QueryRow(ctx, c.sql, args...).Scan(&n); err != nil {
			return fmt.Errorf("%s: %w", c.what, err)
		}
		if n != 0 {
			return fmt.Errorf("%s: %d row(s)", c.what, n)
		}
	}
	var outbox int
	if err := q.QueryRow(ctx, `SELECT count(*) FROM notification_outbox WHERE notification_id = ANY($1)`, notifIDs).Scan(&outbox); err != nil {
		return err
	}
	if outbox != 0 {
		return fmt.Errorf("%d notification_outbox row(s) for demo notifications", outbox)
	}
	return nil
}
