package app

// TT-034: email verification for Parent registration, the account password policy and Indonesian
// phone normalisation.
//
// Verification codes are 6 random digits. Only an HMAC-SHA256 of the code is stored
// (email_verifications.code_hash, keyed from JWT_SECRET and bound to the user id) and it is compared in
// constant time. Codes, email bodies, recipients and SMTP credentials are never logged.
//
// Email is sent after the database transaction commits, never inside it: a slow or failing SMTP
// provider never holds row locks, and a failed send leaves the account unverified but resendable
// (the send is released: the cooldown and the hourly quota are given back).

import (
	"context"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"fmt"
	"html"
	"math/big"
	"strings"
	"time"
	"unicode"
	"unicode/utf8"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/mail"
	"github.com/temantumbuh/backend/internal/platform"
)

const (
	verifyCodeTTL        = 15 * time.Minute
	verifyMaxAttempts    = 5
	verifyResendCooldown = 60 * time.Second
	verifySendWindow     = time.Hour
	verifyMaxSends       = 5
	verifySendTimeout    = 30 * time.Second
)

// ---------- password policy ----------

// passwordPolicy enforces the TT-034 policy for new passwords (register/parent, register/teacher and
// the password change; never login): 10..72 bytes, at least one lowercase letter, one uppercase
// letter, one digit and one symbol, and not containing the email local part (case-insensitive, when
// it has at least 3 characters). symbol = any rune that is not a letter, a digit or whitespace (a
// space is allowed but is not a symbol); lengths are UTF-8 bytes. It returns "" when the password is acceptable, else an Indonesian
// message for field `password` (or `new_password`).
//
// The seed commands keep auth.ValidatePassword (8..72, letter+digit) so that existing seed and Admin
// passwords stay usable (TT-034: seeds are out of scope).
func passwordPolicy(pw, email string) string {
	if len(pw) < 10 {
		return "Kata sandi minimal 10 karakter."
	}
	if len(pw) > 72 {
		return "Kata sandi maksimal 72 karakter."
	}
	var lower, upper, digit, symbol bool
	for _, r := range pw {
		switch {
		case unicode.IsLower(r):
			lower = true
		case unicode.IsUpper(r):
			upper = true
		case unicode.IsDigit(r):
			digit = true
		case unicode.IsLetter(r), unicode.IsSpace(r):
			// other letters and whitespace (allowed) count for no class
		default:
			symbol = true
		}
	}
	var missing []string
	if !lower {
		missing = append(missing, "huruf kecil")
	}
	if !upper {
		missing = append(missing, "huruf besar")
	}
	if !digit {
		missing = append(missing, "angka")
	}
	if !symbol {
		missing = append(missing, "simbol (misalnya ! @ # ?)")
	}
	if len(missing) > 0 {
		return "Kata sandi harus memuat huruf kecil, huruf besar, angka, dan simbol. Belum ada: " + joinID(missing) + "."
	}
	local := strings.ToLower(strings.TrimSpace(email))
	if at := strings.LastIndex(local, "@"); at >= 0 {
		local = local[:at]
	}
	if utf8.RuneCountInString(local) >= 3 && strings.Contains(strings.ToLower(pw), local) {
		return "Kata sandi tidak boleh memuat nama email Anda."
	}
	return ""
}

// joinID joins items as an Indonesian list ("a, b dan c").
func joinID(items []string) string {
	if len(items) == 1 {
		return items[0]
	}
	return strings.Join(items[:len(items)-1], ", ") + " dan " + items[len(items)-1]
}

// ---------- phone ----------

const phoneInvalidMsg = "Nomor HP tidak valid. Gunakan nomor seluler Indonesia, misalnya 081234567890 atau +6281234567890."

// normalizePhone validates an Indonesian mobile number and returns it as +628… (E.164). Accepted
// inputs: 08…, 628… and +628…, with optional spaces, hyphens, dots or parentheses. In the 08… form the
// number has 10..13 digits (9..12 digits after the country code 62). An empty value returns ("", true):
// the phone stays optional.
func normalizePhone(raw string) (string, bool) {
	var b strings.Builder
	for _, r := range strings.TrimSpace(raw) {
		switch r {
		case ' ', '-', '.', '(', ')':
			continue
		}
		b.WriteRune(r)
	}
	s := b.String()
	if s == "" {
		return "", true
	}
	var national string
	switch {
	case strings.HasPrefix(s, "+62"):
		national = s[3:]
	case strings.HasPrefix(s, "+"):
		rest := s[1:]
		if len(rest) < 7 || len(rest) > 15 || rest[0] < '1' || rest[0] > '9' {
			return "", false
		}
		for _, r := range rest {
			if r < '0' || r > '9' {
				return "", false
			}
		}
		return s, true
	case strings.HasPrefix(s, "62"):
		national = s[2:]
	case strings.HasPrefix(s, "0"):
		national = s[1:]
	default:
		return "", false
	}
	if len(national) < 9 || len(national) > 12 || national[0] != '8' {
		return "", false
	}
	for _, r := range national {
		if r < '0' || r > '9' {
			return "", false
		}
	}
	return "+62" + national, true
}

// phoneValue validates an optional phone from a request: nil or empty → nil (no phone).
func phoneValue(p *string) (*string, error) {
	if p == nil {
		return nil, nil
	}
	n, ok := normalizePhone(*p)
	if !ok {
		return nil, httpx.Field("phone", phoneInvalidMsg)
	}
	if n == "" {
		return nil, nil
	}
	return &n, nil
}

// ---------- codes ----------

func (s *Server) emailConfigured() bool { return s.Mailer != nil && s.Mailer.Configured() }

func errEmailNotConfigured() *httpx.Error {
	return httpx.E(503, "EMAIL_NOT_CONFIGURED", "Layanan email belum dikonfigurasi, pendaftaran belum dapat dilakukan. Coba lagi nanti.")
}

func newVerifyCode() (string, error) {
	n, err := rand.Int(rand.Reader, big.NewInt(1_000_000))
	if err != nil {
		return "", err
	}
	return fmt.Sprintf("%06d", n.Int64()), nil
}

// verifyCodeHash is HMAC-SHA256(k, user_id || 0x00 || code) with k = HMAC-SHA256(JWT_SECRET, label).
// A leaked table alone does not allow testing codes offline; the user id binding stops reuse of a
// hash for another account.
func (s *Server) verifyCodeHash(userID uuid.UUID, code string) []byte {
	k := hmac.New(sha256.New, []byte(s.Cfg.JWTSecret))
	k.Write([]byte("tt:v1:email-verification"))
	m := hmac.New(sha256.New, k.Sum(nil))
	m.Write(userID[:])
	m.Write([]byte{0})
	m.Write([]byte(code))
	return m.Sum(nil)
}

func isSixDigits(code string) bool {
	if len(code) != 6 {
		return false
	}
	for i := 0; i < len(code); i++ {
		if code[i] < '0' || code[i] > '9' {
			return false
		}
	}
	return true
}

// pendingEmail is a verification email to send after commit.
type pendingEmail struct {
	userID         uuid.UUID
	to, name, lang string
	code           string
}

// createVerification stores a fresh code for a just-registered user (first send of the window).
func (s *Server) createVerification(ctx context.Context, tx pgx.Tx, userID uuid.UUID) (string, error) {
	code, err := newVerifyCode()
	if err != nil {
		return "", err
	}
	now := s.now()
	_, err = tx.Exec(ctx, `INSERT INTO email_verifications (user_id, code_hash, expires_at, attempts, last_sent_at, send_count_window_start, send_count)
		VALUES ($1, $2, $3, 0, $4, $4, 1)`, userID, s.verifyCodeHash(userID, code), now.Add(verifyCodeTTL), now)
	return code, err
}

// deliverVerification sends the code by email (outside any transaction). On failure the send is
// released so that the user can ask for a new code at once. It reports whether the email was accepted
// by the SMTP server.
func (s *Server) deliverVerification(p pendingEmail) bool {
	ctx, cancel := context.WithTimeout(context.Background(), verifySendTimeout)
	defer cancel()
	if !s.emailConfigured() {
		s.releaseSend(ctx, p.userID)
		return false
	}
	if err := s.Mailer.Send(ctx, verificationMessage(p)); err != nil {
		// Never log the recipient, the code or the body.
		s.Log.Warn("verification email not sent", "user_id", p.userID, "err", err)
		s.releaseSend(ctx, p.userID)
		return false
	}
	return true
}

func (s *Server) releaseSend(ctx context.Context, userID uuid.UUID) {
	if _, err := s.DB.Pool.Exec(ctx, `UPDATE email_verifications SET last_sent_at = last_sent_at - $2::interval,
		send_count = GREATEST(send_count - 1, 0), updated_at = now() WHERE user_id = $1`,
		userID, fmt.Sprintf("%d seconds", int(verifyResendCooldown.Seconds()))); err != nil {
		s.Log.Warn("verification send release failed", "user_id", userID, "err", err)
	}
}

// deliverAsync sends without making the HTTP response wait, so that the resend endpoint answers in
// the same time whether or not an email is sent (no account enumeration by timing).
func (s *Server) deliverAsync(p pendingEmail) {
	s.mailWG.Add(1)
	go func() {
		defer s.mailWG.Done()
		s.deliverVerification(p)
	}()
}

func verificationMessage(p pendingEmail) mail.Message {
	name := strings.TrimSpace(p.name)
	esc := html.EscapeString(name)
	if p.lang == "en" {
		text := "Hello " + name + ",\n\nYour TemanTumbuh email verification code is:\n\n    " + p.code +
			"\n\nThe code is valid for 15 minutes and can be used once. Never share it with anyone.\n\n" +
			"If you did not sign up for TemanTumbuh, you can ignore this email.\n\nThe TemanTumbuh team\n"
		htm := `<!doctype html><html lang="en"><body style="font-family:Arial,sans-serif;color:#493A32;background:#FFF5E9;padding:24px">` +
			`<p>Hello ` + esc + `,</p><p>Your TemanTumbuh email verification code is:</p>` +
			`<p style="font-size:28px;font-weight:bold;letter-spacing:6px;color:#2F7653">` + p.code + `</p>` +
			`<p>The code is valid for 15 minutes and can be used once. Never share it with anyone.</p>` +
			`<p>If you did not sign up for TemanTumbuh, you can ignore this email.</p><p>The TemanTumbuh team</p></body></html>`
		return mail.Message{To: p.to, Subject: "Your TemanTumbuh verification code", Text: text, HTML: htm}
	}
	text := "Halo " + name + ",\n\nKode verifikasi email TemanTumbuh Anda:\n\n    " + p.code +
		"\n\nKode berlaku 15 menit dan hanya dapat dipakai sekali. Jangan bagikan kode ini kepada siapa pun.\n\n" +
		"Jika Anda tidak mendaftar di TemanTumbuh, abaikan email ini.\n\nSalam,\nTim TemanTumbuh\n"
	htm := `<!doctype html><html lang="id"><body style="font-family:Arial,sans-serif;color:#493A32;background:#FFF5E9;padding:24px">` +
		`<p>Halo ` + esc + `,</p><p>Kode verifikasi email TemanTumbuh Anda:</p>` +
		`<p style="font-size:28px;font-weight:bold;letter-spacing:6px;color:#2F7653">` + p.code + `</p>` +
		`<p>Kode berlaku 15 menit dan hanya dapat dipakai sekali. Jangan bagikan kode ini kepada siapa pun.</p>` +
		`<p>Jika Anda tidak mendaftar di TemanTumbuh, abaikan email ini.</p><p>Salam,<br>Tim TemanTumbuh</p></body></html>`
	return mail.Message{To: p.to, Subject: "Kode verifikasi email TemanTumbuh", Text: text, HTML: htm}
}

// ---------- handlers ----------

// rotateVerification issues a new code for userID within the send limits (60 s cooldown, 5 sends per
// rolling hour, counted per account). The caller holds the users row FOR UPDATE. It returns "" when a
// limit applies; then, if invalidate is set, the current code is made unusable (attempts = max, so
// verify answers 410 CODE_EXPIRED until a resend is allowed).
func (s *Server) rotateVerification(ctx context.Context, tx pgx.Tx, userID uuid.UUID, invalidate bool) (string, error) {
	now := s.now()
	var (
		lastSent, windowStart time.Time
		count                 int
	)
	err := tx.QueryRow(ctx, `SELECT last_sent_at, send_count_window_start, send_count FROM email_verifications WHERE user_id=$1 FOR UPDATE`, userID).
		Scan(&lastSent, &windowStart, &count)
	if platform.IsNoRows(err) {
		return s.createVerification(ctx, tx, userID)
	}
	if err != nil {
		return "", err
	}
	if now.Sub(windowStart) >= verifySendWindow {
		windowStart, count = now, 0
	}
	if now.Sub(lastSent) < verifyResendCooldown || count >= verifyMaxSends {
		if invalidate {
			_, err := tx.Exec(ctx, `UPDATE email_verifications SET attempts=$2, updated_at=now() WHERE user_id=$1`, userID, verifyMaxAttempts)
			return "", err
		}
		return "", nil
	}
	code, err := newVerifyCode()
	if err != nil {
		return "", err
	}
	_, err = tx.Exec(ctx, `UPDATE email_verifications SET code_hash=$2, expires_at=$3, attempts=0, last_sent_at=$4,
		send_count_window_start=$5, send_count=$6, updated_at=now() WHERE user_id=$1`,
		userID, s.verifyCodeHash(userID, code), now.Add(verifyCodeTTL), now, windowStart, count+1)
	return code, err
}

type verifyOutcome int

const (
	verifyInvalid   verifyOutcome = iota // unknown email, verified account, non-parent: no details
	verifyWrongCode                      // wrong code or wrong password, attempts left reported
	verifyExpired                        // expired, attempts exhausted or no pending code
	verifySuspended                      // correct code and password, account suspended: verified but no tokens
	verifyOK
)

// POST /auth/verify-email {email, code, password} → 200 {user, tokens}.
//
// Review M-1: the password is required and must match the account's current hash, so whoever verifies
// proves they chose the password; a squatter's account can never be handed to the email owner with a
// password the squatter knows. A wrong password is answered exactly like a wrong code and uses an
// attempt.
func (s *Server) verifyEmail(c *gin.Context) {
	var req struct {
		Email    string `json:"email" binding:"required,email,max=254"`
		Code     string `json:"code" binding:"required,max=20"`
		Password string `json:"password" binding:"required,max=200"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	code := strings.TrimSpace(req.Code)
	if !isSixDigits(code) {
		httpx.Fail(c, httpx.Field("code", "Kode harus 6 digit angka."))
		return
	}
	ctx := c.Request.Context()
	emailKey := strings.ToLower(strings.TrimSpace(req.Email))
	// bcrypt runs before the transaction (no row lock held while hashing); the transaction re-reads
	// the hash under the lock and treats a changed hash (account overwritten meanwhile) as wrong.
	var checkedHash string
	passwordOK := false
	err := s.DB.Pool.QueryRow(ctx, `SELECT password_hash FROM users WHERE lower(email)=$1`, emailKey).Scan(&checkedHash)
	switch {
	case platform.IsNoRows(err):
		auth.CheckPasswordDummy(req.Password)
	case err != nil:
		httpx.Fail(c, err)
		return
	default:
		passwordOK = auth.CheckPassword(checkedHash, req.Password)
	}
	var (
		outcome      verifyOutcome
		attemptsLeft int
		u            = &UserDTO{}
		tok          *TokensDTO
	)
	// Lock order: users (FOR UPDATE), then email_verifications, then refresh_tokens, the same order as
	// login (R-01, users FOR SHARE before the token insert), the password change, suspension and the
	// Admin reset. The user row lock also serialises verification with a resend or a re-registration.
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var (
			verifiedAt *time.Time
			current    string
		)
		err := tx.QueryRow(ctx, `SELECT `+userCols+`, email_verified_at, password_hash FROM users WHERE lower(email)=$1 FOR UPDATE`, emailKey).
			Scan(&u.ID, &u.Name, &u.Email, &u.Phone, &u.Role, &u.Status, &u.Language, &u.CreatedAt, &verifiedAt, &current)
		if platform.IsNoRows(err) {
			outcome = verifyInvalid
			return nil
		}
		if err != nil {
			return err
		}
		if verifiedAt != nil || u.Role != auth.RoleParent {
			outcome = verifyInvalid
			return nil
		}
		if current != checkedHash {
			passwordOK = false
		}
		var (
			hash     []byte
			expires  time.Time
			attempts int
		)
		err = tx.QueryRow(ctx, `SELECT code_hash, expires_at, attempts FROM email_verifications WHERE user_id=$1 FOR UPDATE`, u.ID).
			Scan(&hash, &expires, &attempts)
		if platform.IsNoRows(err) {
			outcome = verifyExpired
			return nil
		}
		if err != nil {
			return err
		}
		if attempts >= verifyMaxAttempts || !s.now().Before(expires) {
			outcome = verifyExpired
			return nil
		}
		codeOK := hmac.Equal(hash, s.verifyCodeHash(u.ID, code))
		if !codeOK || !passwordOK {
			if _, err := tx.Exec(ctx, `UPDATE email_verifications SET attempts = attempts + 1, updated_at = now() WHERE user_id=$1`, u.ID); err != nil {
				return err
			}
			outcome, attemptsLeft = verifyWrongCode, verifyMaxAttempts-attempts-1
			return nil
		}
		if _, err := tx.Exec(ctx, `UPDATE users SET email_verified_at = $2, updated_at = now() WHERE id=$1`, u.ID, s.now()); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `DELETE FROM email_verifications WHERE user_id=$1`, u.ID); err != nil {
			return err
		}
		if u.Status != "ACTIVE" {
			outcome = verifySuspended
			return nil
		}
		tok, err = s.issueTokens(ctx, tx, u.ID, u.Role, uuid.Nil)
		outcome = verifyOK
		return err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	switch outcome {
	case verifyOK:
		httpx.OK(c, gin.H{"user": u, "tokens": tok})
	case verifySuspended:
		httpx.Fail(c, httpx.ForbiddenCode("ACCOUNT_SUSPENDED", "Akun ditangguhkan. Hubungi admin."))
	case verifyWrongCode:
		e := httpx.E(422, "INVALID_CODE", "Kode verifikasi salah.")
		e.Details = map[string]string{"attempts_left": fmt.Sprint(attemptsLeft)}
		httpx.Fail(c, e)
	case verifyExpired:
		httpx.Fail(c, httpx.E(410, "CODE_EXPIRED", "Kode verifikasi sudah tidak berlaku. Minta kode baru."))
	default:
		httpx.Fail(c, httpx.E(422, "INVALID_CODE", "Kode verifikasi salah."))
	}
}

// POST /auth/verify-email/resend {email} → 202, whatever the account state (no enumeration).
func (s *Server) resendVerification(c *gin.Context) {
	var req struct {
		Email string `json:"email" binding:"required,email,max=254"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if !s.emailConfigured() {
		httpx.Fail(c, errEmailNotConfigured())
		return
	}
	ctx := c.Request.Context()
	emailKey := strings.ToLower(strings.TrimSpace(req.Email))
	var pending *pendingEmail
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var (
			id                          uuid.UUID
			name, email, lang, role, st string
			verifiedAt                  *time.Time
		)
		err := tx.QueryRow(ctx, `SELECT id, name, email, language, role, status, email_verified_at FROM users WHERE lower(email)=$1 FOR UPDATE`, emailKey).
			Scan(&id, &name, &email, &lang, &role, &st, &verifiedAt)
		if platform.IsNoRows(err) {
			return nil
		}
		if err != nil {
			return err
		}
		if verifiedAt != nil || role != auth.RoleParent || st != "ACTIVE" {
			return nil
		}
		code, err := s.rotateVerification(ctx, tx, id, false)
		if err != nil || code == "" {
			return err
		}
		pending = &pendingEmail{userID: id, to: email, name: name, lang: lang, code: code}
		return nil
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if pending != nil {
		s.deliverAsync(*pending)
	}
	c.JSON(202, gin.H{"data": gin.H{"accepted": true, "resend_after_seconds": int(verifyResendCooldown.Seconds())}})
}

// WaitMail waits for in-flight background verification emails until ctx ends (review L-2: called on
// graceful shutdown). It reports whether all sends finished.
func (s *Server) WaitMail(ctx context.Context) bool {
	done := make(chan struct{})
	go func() {
		s.mailWG.Wait()
		close(done)
	}()
	select {
	case <-done:
		return true
	case <-ctx.Done():
		return false
	}
}

func errEmailNotVerified() *httpx.Error {
	return httpx.ForbiddenCode("EMAIL_NOT_VERIFIED", "Email belum diverifikasi. Masukkan kode yang dikirim ke email Anda.")
}
