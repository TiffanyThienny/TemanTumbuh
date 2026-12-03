package app

import (
	"bytes"
	"context"
	"crypto/sha256"
	"strings"
	"testing"
	"testing/fstest"
	"time"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/migrations"
)

// TT-034 tests: email verification, password policy and phone normalisation, through the router with
// the fake mailer of the harness.

func (e *env) registerParentRaw(email string, extra map[string]any) resp {
	e.t.Helper()
	body := map[string]any{"name": "Ortu Uji", "email": email, "password": testPassword}
	for k, v := range extra {
		body[k] = v
	}
	return e.do("POST", "/auth/register/parent", "", body)
}

func (e *env) verify(email, code string) resp {
	e.t.Helper()
	return e.verifyWith(email, code, testPassword)
}

func (e *env) verifyWith(email, code, password string) resp {
	e.t.Helper()
	return e.do("POST", "/auth/verify-email", "", map[string]any{"email": email, "code": code, "password": password})
}

func (e *env) resend(email string) resp {
	e.t.Helper()
	r := e.do("POST", "/auth/verify-email/resend", "", map[string]any{"email": email})
	e.srv.mailWG.Wait()
	return r
}

func errDetails(r resp) map[string]any {
	er, _ := r.Body["error"].(map[string]any)
	d, _ := er["details"].(map[string]any)
	return d
}

func wrongCode(code string) string {
	if code == "000000" {
		return "000001"
	}
	return "000000"
}

func TestParentRegisterVerifyLogin(t *testing.T) {
	e := newEnv(t)
	email := uniq("verify")
	r := e.must(e.registerParentRaw(email, nil), 201)
	d := r.data()
	if _, has := d["tokens"]; has || d["verification_required"] != true || d["email_sent"] != true {
		t.Fatalf("register response: %s", r.Raw)
	}
	userID := d["user"].(map[string]any)["id"].(string)
	code, n := e.mailer.lastCode(email)
	if n != 1 || len(code) != 6 {
		t.Fatalf("emails %d, code %q", n, code)
	}
	// The email has a text and an HTML part, Indonesian by default, and carries the code.
	m := e.mailer.sent[len(e.mailer.sent)-1]
	if !strings.Contains(m.HTML, code) || !strings.Contains(m.Subject, "Kode verifikasi") {
		t.Fatalf("email content: %q", m.Subject)
	}
	// Only a 32-byte HMAC is stored: neither the code nor its plain SHA-256.
	var hash []byte
	var verifiedNull bool
	if err := testDB.Pool.QueryRow(context.Background(), `SELECT v.code_hash, u.email_verified_at IS NULL FROM email_verifications v
		JOIN users u ON u.id = v.user_id WHERE v.user_id = $1`, userID).Scan(&hash, &verifiedNull); err != nil {
		t.Fatal(err)
	}
	plain := sha256.Sum256([]byte(code))
	if len(hash) != 32 || bytes.Equal(hash, plain[:]) || bytes.Contains(hash, []byte(code)) || !verifiedNull {
		t.Fatal("code stored in a recoverable form or user marked verified")
	}

	// Login: wrong password stays INVALID_CREDENTIALS; correct password → 403 EMAIL_NOT_VERIFIED, no tokens.
	if r := e.do("POST", "/auth/login", "", map[string]any{"email": email, "password": "Salah#20261"}); r.Code != 401 || r.errCode() != "INVALID_CREDENTIALS" {
		t.Fatalf("wrong password: %d %s", r.Code, r.Raw)
	}
	r = e.do("POST", "/auth/login", "", map[string]any{"email": email, "password": testPassword})
	if r.Code != 403 || r.errCode() != "EMAIL_NOT_VERIFIED" || r.data() != nil {
		t.Fatalf("unverified login: %d %s", r.Code, r.Raw)
	}
	if n := e.count(`SELECT count(*) FROM refresh_tokens WHERE user_id=$1`, userID); n != 0 {
		t.Fatalf("tokens issued before verification: %d", n)
	}

	// Wrong code → 422 INVALID_CODE with attempts_left; bad format → VALIDATION_ERROR (no attempt used).
	r = e.verify(email, wrongCode(code))
	if r.Code != 422 || r.errCode() != "INVALID_CODE" || errDetails(r)["attempts_left"] != "4" {
		t.Fatalf("wrong code: %d %s", r.Code, r.Raw)
	}
	if r := e.verify(email, "12ab56"); r.Code != 422 || r.errCode() != "VALIDATION_ERROR" || errDetails(r)["code"] == nil {
		t.Fatalf("bad format: %d %s", r.Code, r.Raw)
	}
	// Correct code → tokens; the user is verified and the row is gone.
	r = e.must(e.verify(email, code), 200)
	tok := r.data()["tokens"].(map[string]any)["access_token"].(string)
	e.must(e.do("GET", "/me", tok, nil), 200)
	if n := e.count(`SELECT count(*) FROM email_verifications WHERE user_id=$1`, userID); n != 0 {
		t.Fatal("verification row kept")
	}
	if n := e.count(`SELECT count(*) FROM users WHERE id=$1 AND email_verified_at IS NOT NULL`, userID); n != 1 {
		t.Fatal("user not verified")
	}
	// Re-using the code on a verified account → 422 INVALID_CODE without details (no state leak).
	if r := e.verify(email, code); r.Code != 422 || r.errCode() != "INVALID_CODE" || errDetails(r) != nil {
		t.Fatalf("verified account: %d %s", r.Code, r.Raw)
	}
	// Unknown email → the same response.
	if r := e.verify(uniq("nobody"), code); r.Code != 422 || r.errCode() != "INVALID_CODE" || errDetails(r) != nil {
		t.Fatalf("unknown email: %d %s", r.Code, r.Raw)
	}
	e.must(e.do("POST", "/auth/login", "", map[string]any{"email": email, "password": testPassword}), 200)
}

func TestVerifyAttemptsExpiryAndEnglishEmail(t *testing.T) {
	e := newEnv(t)
	email := uniq("attempts")
	e.must(e.registerParentRaw(email, map[string]any{"language": "en"}), 201)
	code, _ := e.mailer.lastCode(email)
	if m := e.mailer.sent[len(e.mailer.sent)-1]; !strings.Contains(m.Subject, "verification code") || !strings.Contains(m.Text, code) {
		t.Fatalf("English email expected: %q", m.Subject)
	}
	for left := 4; left >= 0; left-- {
		r := e.verify(email, wrongCode(code))
		if r.Code != 422 || errDetails(r)["attempts_left"] != strings.TrimSpace(string(rune('0'+left))) {
			t.Fatalf("attempt (left %d): %d %s", left, r.Code, r.Raw)
		}
	}
	// After 5 wrong attempts even the right code is refused: 410 CODE_EXPIRED.
	if r := e.verify(email, code); r.Code != 410 || r.errCode() != "CODE_EXPIRED" {
		t.Fatalf("after 5 attempts: %d %s", r.Code, r.Raw)
	}
	// A resend (after the cooldown) issues a new code and resets the attempts.
	e.must(e.do("POST", "/auth/verify-email/resend", "", map[string]any{"email": email}), 202) // cooldown: no email
	e.srv.mailWG.Wait()
	if _, n := e.mailer.lastCode(email); n != 1 {
		t.Fatalf("resend inside the cooldown sent an email (%d)", n)
	}
	mustExec(t, testDB, `UPDATE email_verifications v SET last_sent_at = last_sent_at - interval '61 seconds' FROM users u WHERE u.id=v.user_id AND u.email=$1`, email)
	e.must(e.resend(email), 202)
	code2, n := e.mailer.lastCode(email)
	if n != 2 {
		t.Fatalf("resend after cooldown: %d emails", n)
	}
	// Expiry (15 min): 410.
	mustExec(t, testDB, `UPDATE email_verifications v SET expires_at = now() - interval '1 second' FROM users u WHERE u.id=v.user_id AND u.email=$1`, email)
	if r := e.verify(email, code2); r.Code != 410 || r.errCode() != "CODE_EXPIRED" {
		t.Fatalf("expired: %d %s", r.Code, r.Raw)
	}
	mustExec(t, testDB, `UPDATE email_verifications v SET last_sent_at = last_sent_at - interval '61 seconds' FROM users u WHERE u.id=v.user_id AND u.email=$1`, email)
	e.must(e.resend(email), 202)
	code3, _ := e.mailer.lastCode(email)
	e.must(e.verify(email, code3), 200)
}

func TestResendLimitsWithoutEnumeration(t *testing.T) {
	e := newEnv(t)
	email := uniq("resend")
	e.must(e.registerParentRaw(email, nil), 201)
	verified := e.register(auth.RoleParent)
	teacher := e.register(auth.RoleTeacher)

	// Every case returns the same 202 body.
	var bodies [][]byte
	for _, target := range []string{email, uniq("unknown"), verified.Email, teacher.Email} {
		r := e.must(e.resend(target), 202)
		bodies = append(bodies, r.Raw)
	}
	for _, b := range bodies[1:] {
		if !bytes.Equal(b, bodies[0]) {
			t.Fatalf("resend responses differ: %s vs %s", bodies[0], b)
		}
	}
	if !strings.Contains(string(bodies[0]), `"resend_after_seconds":60`) {
		t.Fatalf("resend body %s", bodies[0])
	}
	if _, n := e.mailer.lastCode(verified.Email); n != 1 { // only the registration email
		t.Fatalf("verified account got %d emails", n)
	}
	if _, n := e.mailer.lastCode(teacher.Email); n != 0 {
		t.Fatal("teacher got a verification email")
	}
	if _, n := e.mailer.lastCode(email); n != 1 {
		t.Fatal("resend inside the 60 s cooldown sent an email")
	}
	age := func() {
		mustExec(t, testDB, `UPDATE email_verifications v SET last_sent_at = last_sent_at - interval '61 seconds' FROM users u WHERE u.id=v.user_id AND u.email=$1`, email)
	}
	// Hourly limit: 5 sends per window (the registration counted as the first).
	for i := 2; i <= 5; i++ {
		age()
		e.must(e.resend(email), 202)
		if _, n := e.mailer.lastCode(email); n != i {
			t.Fatalf("send %d: %d emails", i, n)
		}
	}
	age()
	if r := e.must(e.resend(email), 202); !bytes.Equal(r.Raw, bodies[0]) {
		t.Fatal("limited resend differs from the others")
	}
	if _, n := e.mailer.lastCode(email); n != 5 {
		t.Fatalf("6th send in the hour went out: %d", n)
	}
	if n := e.count(`SELECT send_count FROM email_verifications v JOIN users u ON u.id=v.user_id WHERE u.email=$1`, email); n != 5 {
		t.Fatalf("send_count %d", n)
	}
	// A new window opens after an hour.
	mustExec(t, testDB, `UPDATE email_verifications v SET send_count_window_start = send_count_window_start - interval '61 minutes' FROM users u WHERE u.id=v.user_id AND u.email=$1`, email)
	e.must(e.resend(email), 202)
	if _, n := e.mailer.lastCode(email); n != 6 {
		t.Fatalf("new window: %d", n)
	}
}

func TestRegisterWithoutEmailProvider(t *testing.T) {
	e := newEnv(t)
	admin := e.admin()
	ready := e.do("GET", "/health/ready", "", nil)
	integ := e.must(e.do("GET", "/admin/integrations", admin.Token, nil), 200)
	if ready.Body["email"] != "configured" || integ.data()["email"].(map[string]any)["configured"] != true {
		t.Fatalf("configured report: %s / %s", ready.Raw, integ.Raw)
	}
	e.srv.Mailer = nil
	email := uniq("nosmtp")
	r := e.registerParentRaw(email, nil)
	if r.Code != 503 || r.errCode() != "EMAIL_NOT_CONFIGURED" {
		t.Fatalf("register without SMTP: %d %s", r.Code, r.Raw)
	}
	if n := e.count(`SELECT count(*) FROM users WHERE lower(email)=$1`, email); n != 0 {
		t.Fatal("user created without SMTP")
	}
	if r := e.do("POST", "/auth/verify-email/resend", "", map[string]any{"email": email}); r.Code != 503 || r.errCode() != "EMAIL_NOT_CONFIGURED" {
		t.Fatalf("resend without SMTP: %d", r.Code)
	}
	ready = e.do("GET", "/health/ready", "", nil)
	integ = e.must(e.do("GET", "/admin/integrations", admin.Token, nil), 200)
	if ready.Body["email"] != "not_configured" || integ.data()["email"].(map[string]any)["configured"] != false {
		t.Fatalf("not configured report: %s / %s", ready.Raw, integ.Raw)
	}
	// Teachers register without email verification and get tokens at once.
	tc := e.register(auth.RoleTeacher)
	e.must(e.do("GET", "/teacher/dashboard", tc.Token, nil), 200)
	e.must(e.do("POST", "/auth/login", "", map[string]any{"email": tc.Email, "password": testPassword}), 200)
}

func TestFailedSendStaysResendable(t *testing.T) {
	e := newEnv(t)
	email := uniq("failsend")
	e.mailer.fail = true
	r := e.must(e.registerParentRaw(email, nil), 201)
	if r.data()["email_sent"] != false {
		t.Fatalf("email_sent: %s", r.Raw)
	}
	e.mailer.fail = false
	// The failed send was released: an immediate resend goes out (no cooldown, quota given back).
	e.must(e.resend(email), 202)
	code, n := e.mailer.lastCode(email)
	if n != 1 {
		t.Fatalf("resend after failed send: %d", n)
	}
	if c := e.count(`SELECT send_count FROM email_verifications v JOIN users u ON u.id=v.user_id WHERE u.email=$1`, email); c != 1 {
		t.Fatalf("send_count %d", c)
	}
	e.must(e.verify(email, code), 200)
}

func TestVerifySuspendedParent(t *testing.T) {
	e := newEnv(t)
	email := uniq("suspv")
	id := e.must(e.registerParentRaw(email, nil), 201).data()["user"].(map[string]any)["id"].(string)
	code, _ := e.mailer.lastCode(email)
	e.must(e.do("POST", "/admin/users/"+id+"/suspend", e.admin().Token, map[string]any{"reason": "uji coba"}), 200)
	if r := e.verify(email, code); r.Code != 403 || r.errCode() != "ACCOUNT_SUSPENDED" {
		t.Fatalf("suspended verify: %d %s", r.Code, r.Raw)
	}
	if n := e.count(`SELECT count(*) FROM refresh_tokens WHERE user_id=$1`, id); n != 0 {
		t.Fatal("tokens issued to a suspended account")
	}
}

// Accounts created outside the API (seeds, existing rows) get email_verified_at from the column
// default and keep logging in; the migration backfills rows that existed before 0004.
func TestExistingAndSeededParentsLogIn(t *testing.T) {
	e := newEnv(t)
	hash, err := auth.HashPassword("lama12345") // an old-policy password stays valid for login
	if err != nil {
		t.Fatal(err)
	}
	email := uniq("legacy")
	mustExec(t, testDB, `INSERT INTO users (name, email, password_hash, role) VALUES ('Ortu Lama', $1, $2, 'PARENT')`, email, hash)
	e.must(e.do("POST", "/auth/login", "", map[string]any{"email": email, "password": "lama12345"}), 200)

	// Backfill: a database at 0003 with a user, then migrated to 0004.
	ctx := context.Background()
	_, url := newTestDatabase(t, "UTF8")
	db := openTestDatabase(t, url)
	old := fstest.MapFS{}
	for _, v := range embeddedVersions(t) {
		if v < "0004" {
			old[v+".up.sql"] = &fstest.MapFile{Data: realMigration(t, v+".up.sql")}
		}
	}
	if _, err := db.Migrate(ctx, old, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	mustExec(t, db, `INSERT INTO users (name, email, password_hash, role) VALUES ('Ortu Lama', 'lama@test.local', 'x', 'PARENT')`)
	if _, err := db.Migrate(ctx, migrations.FS, testMigrateRequest(t, db)); err != nil {
		t.Fatal(err)
	}
	var null bool
	if err := db.Pool.QueryRow(ctx, `SELECT email_verified_at IS NULL FROM users WHERE email='lama@test.local'`).Scan(&null); err != nil || null {
		t.Fatalf("existing user not backfilled (%v)", err)
	}
}

func TestPasswordPolicy(t *testing.T) {
	email := "budi.santoso@test.local"
	for _, c := range []struct {
		pw   string
		ok   bool
		want string
	}{
		{"Rahasia#2026", true, ""},
		{"Ab1!efghij", true, ""},                     // exactly 10 bytes
		{"Ab1!efghi", false, "minimal 10"},           // 9
		{"Ab1!" + strings.Repeat("x", 68), true, ""}, // 72 bytes
		{"Ab1!" + strings.Repeat("x", 69), false, "maksimal 72"},
		{"Ab1!" + strings.Repeat("é", 35), false, "maksimal 72"}, // 74 bytes, 39 runes
		{"rahasia#2026", false, "huruf besar"},
		{"RAHASIA#2026", false, "huruf kecil"},
		{"Rahasia#abcd", false, "angka"},
		{"Rahasia 2026", false, "simbol"}, // a space is not a symbol
		{"Rahasia 2026!", true, ""},       // but is allowed
		{"Xbudi.santoso1!", false, "nama email"},
		{"xBUDI.SANTOSO1!", false, "nama email"},
	} {
		got := passwordPolicy(c.pw, email)
		if (got == "") != c.ok || (!c.ok && !strings.Contains(got, c.want)) {
			t.Errorf("%q: got %q", c.pw, got)
		}
	}
	// A local part shorter than 3 characters is not checked.
	if got := passwordPolicy("Ab#2026xyzw", "ab@test.local"); got != "" {
		t.Errorf("short local part: %q", got)
	}
}

func TestPasswordPolicyOnEndpoints(t *testing.T) {
	e := newEnv(t)
	for _, path := range []string{"/auth/register/parent", "/auth/register/teacher"} {
		r := e.do("POST", path, "", map[string]any{"name": "Uji", "email": uniq("weak"), "password": "secret123"})
		if r.Code != 422 || r.errCode() != "VALIDATION_ERROR" || errDetails(r)["password"] == nil {
			t.Fatalf("%s weak password: %d %s", path, r.Code, r.Raw)
		}
	}
	p := e.register(auth.RoleParent)
	r := e.do("POST", "/me/password", p.Token, map[string]any{"current_password": testPassword, "new_password": "newpass123"})
	if r.Code != 422 || errDetails(r)["new_password"] == nil {
		t.Fatalf("weak new password: %d %s", r.Code, r.Raw)
	}
	e.must(e.do("POST", "/me/password", p.Token, map[string]any{"current_password": testPassword, "new_password": "Kuat!Sekali9"}), 204)
}

func TestPhoneNormalisation(t *testing.T) {
	for _, c := range []struct {
		in, want string
		ok       bool
	}{
		{"", "", true},
		{"081234567890", "+6281234567890", true},
		{"+6281234567890", "+6281234567890", true},
		{"6281234567890", "+6281234567890", true},
		{"0812-3456-7890", "+6281234567890", true},
		{"(0812) 3456.7890", "+6281234567890", true},
		{"0812345678", "+62812345678", true},       // 10 digits
		{"0812345678901", "+62812345678901", true}, // 13 digits
		{"081234567", "", false},                   // 9 digits
		{"08123456789012", "", false},              // 14 digits
		{"0212345678", "", false},                  // landline
		{"+12025550123", "", false},                // not Indonesian
		{"0812345678a", "", false},
		{"+62 0812345678", "", false},
	} {
		got, ok := normalizePhone(c.in)
		if ok != c.ok || got != c.want {
			t.Errorf("%q: got %q %v", c.in, got, ok)
		}
	}

	e := newEnv(t)
	r := e.must(e.do("POST", "/auth/register/teacher", "", map[string]any{"name": "Guru HP", "email": uniq("phone"), "password": testPassword, "phone": "0812 3456 7890"}), 201)
	if r.data()["user"].(map[string]any)["phone"] != "+6281234567890" {
		t.Fatalf("register phone: %s", r.Raw)
	}
	r = e.registerParentRaw(uniq("phonebad"), map[string]any{"phone": "12345"})
	if r.Code != 422 || errDetails(r)["phone"] == nil {
		t.Fatalf("invalid register phone: %d %s", r.Code, r.Raw)
	}
	p := e.register(auth.RoleParent)
	if u := e.must(e.do("PATCH", "/me", p.Token, map[string]any{"phone": "+62 812-1111-2222"}), 200).data()["user"].(map[string]any); u["phone"] != "+6281211112222" {
		t.Fatalf("patch phone: %v", u["phone"])
	}
	if r := e.do("PATCH", "/me", p.Token, map[string]any{"phone": "0812"}); r.Code != 422 || errDetails(r)["phone"] == nil {
		t.Fatalf("patch invalid phone: %d %s", r.Code, r.Raw)
	}
	if u := e.must(e.do("PATCH", "/me", p.Token, map[string]any{"name": "Nama Baru"}), 200).data()["user"].(map[string]any); u["phone"] != "+6281211112222" {
		t.Fatalf("absent phone changed it: %v", u["phone"])
	}
	if u := e.must(e.do("PATCH", "/me", p.Token, map[string]any{"phone": ""}), 200).data()["user"].(map[string]any); u["phone"] != nil {
		t.Fatalf("empty phone not cleared: %v", u["phone"])
	}
}

// Review M-1: verify requires the account password; a wrong password is answered like a wrong code.
func TestVerifyRequiresPassword(t *testing.T) {
	e := newEnv(t)
	email := uniq("verifypw")
	e.must(e.registerParentRaw(email, nil), 201)
	code, _ := e.mailer.lastCode(email)
	wrongPw := e.verifyWith(email, code, "Lain#Sandi2026")
	wrongCd := e.verify(email, wrongCode(code))
	if wrongPw.Code != 422 || wrongPw.errCode() != "INVALID_CODE" || errDetails(wrongPw)["attempts_left"] != "4" {
		t.Fatalf("wrong password: %d %s", wrongPw.Code, wrongPw.Raw)
	}
	if wrongCd.Code != 422 || errDetails(wrongCd)["attempts_left"] != "3" {
		t.Fatalf("wrong code after wrong password: %d %s", wrongCd.Code, wrongCd.Raw)
	}
	var a, b map[string]any
	a, b = wrongPw.Body["error"].(map[string]any), wrongCd.Body["error"].(map[string]any)
	if a["message"] != b["message"] {
		t.Fatal("wrong password and wrong code answered differently")
	}
	if r := e.do("POST", "/auth/verify-email", "", map[string]any{"email": email, "code": code}); r.Code != 422 || errDetails(r)["password"] == nil {
		t.Fatalf("missing password: %d %s", r.Code, r.Raw)
	}
	e.must(e.verify(email, code), 200)
}

// Review M-1: a squatter registers the owner's email with a chosen password; the owner registers
// again (overwrite), verifies with their own password and the new code; the squatter's password and
// the old code no longer work.
func TestReRegisterOverwritesUnverifiedParent(t *testing.T) {
	e := newEnv(t)
	email := uniq("squat")
	const squatterPw, ownerPw = "Penyusup#2026", "Pemilik#2026x"
	r := e.must(e.do("POST", "/auth/register/parent", "", map[string]any{"name": "Penyusup", "email": email, "password": squatterPw, "phone": "081111111111"}), 201)
	firstID := r.data()["user"].(map[string]any)["id"].(string)
	oldCode, _ := e.mailer.lastCode(email)

	// Inside the 60 s cooldown: the account is overwritten, the old code is dead, no new email.
	r = e.must(e.do("POST", "/auth/register/parent", "", map[string]any{"name": "Pemilik Asli", "email": email, "password": ownerPw, "language": "en"}), 201)
	d := r.data()
	u := d["user"].(map[string]any)
	if u["id"] != firstID || u["name"] != "Pemilik Asli" || u["phone"] != nil || u["language"] != "en" || d["verification_required"] != true || d["email_sent"] != false {
		t.Fatalf("overwrite response: %s", r.Raw)
	}
	if _, n := e.mailer.lastCode(email); n != 1 {
		t.Fatalf("send inside the cooldown: %d", n)
	}
	if r := e.verifyWith(email, oldCode, ownerPw); r.Code != 410 || r.errCode() != "CODE_EXPIRED" {
		t.Fatalf("old code after overwrite: %d %s", r.Code, r.Raw)
	}
	if n := e.count(`SELECT count(*) FROM users WHERE lower(email)=$1`, email); n != 1 {
		t.Fatalf("users for the email: %d", n)
	}

	// After the cooldown the owner registers again: a new code is sent (counted per account).
	mustExec(t, testDB, `UPDATE email_verifications SET last_sent_at = last_sent_at - interval '61 seconds' WHERE user_id=$1`, firstID)
	r = e.must(e.do("POST", "/auth/register/parent", "", map[string]any{"name": "Pemilik Asli", "email": email, "password": ownerPw}), 201)
	if r.data()["email_sent"] != true {
		t.Fatalf("re-register after cooldown: %s", r.Raw)
	}
	newCode, n := e.mailer.lastCode(email)
	if n != 2 || e.count(`SELECT send_count FROM email_verifications WHERE user_id=$1`, firstID) != 2 {
		t.Fatalf("emails %d", n)
	}
	// The squatter's password with the new code fails like a wrong code; the owner's succeeds.
	if r := e.verifyWith(email, newCode, squatterPw); r.Code != 422 || r.errCode() != "INVALID_CODE" {
		t.Fatalf("squatter password: %d %s", r.Code, r.Raw)
	}
	e.must(e.verifyWith(email, newCode, ownerPw), 200)
	if r := e.do("POST", "/auth/login", "", map[string]any{"email": email, "password": squatterPw}); r.Code != 401 {
		t.Fatalf("squatter password logs in: %d", r.Code)
	}
	e.must(e.do("POST", "/auth/login", "", map[string]any{"email": email, "password": ownerPw}), 200)

	// Once verified, the email is taken again; so is a Teacher's email.
	if r := e.do("POST", "/auth/register/parent", "", map[string]any{"name": "Lagi", "email": email, "password": squatterPw}); r.Code != 409 || r.errCode() != "EMAIL_TAKEN" {
		t.Fatalf("verified email: %d %s", r.Code, r.Raw)
	}
	tc := e.register(auth.RoleTeacher)
	if r := e.do("POST", "/auth/register/parent", "", map[string]any{"name": "Lagi", "email": tc.Email, "password": squatterPw}); r.Code != 409 {
		t.Fatalf("teacher email: %d", r.Code)
	}
}

// Review M-1: re-registration respects the hourly send limit of the account.
func TestReRegisterRespectsHourlyLimit(t *testing.T) {
	e := newEnv(t)
	email := uniq("squatlimit")
	id := e.must(e.registerParentRaw(email, nil), 201).data()["user"].(map[string]any)["id"].(string)
	mustExec(t, testDB, `UPDATE email_verifications SET send_count = 5, last_sent_at = now() - interval '10 minutes' WHERE user_id=$1`, id)
	r := e.must(e.registerParentRaw(email, nil), 201)
	if r.data()["email_sent"] != false {
		t.Fatalf("limited re-register sent: %s", r.Raw)
	}
	if _, n := e.mailer.lastCode(email); n != 1 {
		t.Fatalf("emails %d", n)
	}
}

// Review L-2: WaitMail drains background sends and honours its deadline.
func TestWaitMail(t *testing.T) {
	e := newEnv(t)
	if !e.srv.WaitMail(context.Background()) {
		t.Fatal("idle WaitMail returned false")
	}
	e.srv.mailWG.Add(1)
	ctx, cancel := context.WithTimeout(context.Background(), 50*time.Millisecond)
	defer cancel()
	if e.srv.WaitMail(ctx) {
		t.Fatal("WaitMail ignored a pending send")
	}
	e.srv.mailWG.Done()
}
