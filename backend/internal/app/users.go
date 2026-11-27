package app

import (
	"context"
	"errors"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/platform"
)

type UserDTO struct {
	ID        uuid.UUID `json:"id"`
	Name      string    `json:"name"`
	Email     string    `json:"email"`
	Phone     *string   `json:"phone"`
	Role      string    `json:"role"`
	Status    string    `json:"status"`
	Language  string    `json:"language"`
	CreatedAt time.Time `json:"created_at"`
}

const userCols = `id, name, email, phone, role, status, language, created_at`

func scanUser(r pgx.Row) (*UserDTO, error) {
	u := &UserDTO{}
	return u, r.Scan(&u.ID, &u.Name, &u.Email, &u.Phone, &u.Role, &u.Status, &u.Language, &u.CreatedAt)
}

// errLoginChanged means the account's password (or the account) changed between the password check
// and the locked token issue (R-01); the login is refused like a wrong password.
var errLoginChanged = errors.New("login: account changed during login")

type TokensDTO struct {
	AccessToken  string `json:"access_token"`
	RefreshToken string `json:"refresh_token"`
	TokenType    string `json:"token_type"`
	ExpiresIn    int    `json:"expires_in"`
}

func (s *Server) issueTokens(ctx context.Context, q platform.Querier, userID uuid.UUID, role string, family uuid.UUID) (*TokensDTO, error) {
	var ver int
	if err := q.QueryRow(ctx, `SELECT token_version FROM users WHERE id=$1`, userID).Scan(&ver); err != nil {
		return nil, err
	}
	at, err := s.Issuer.Sign(userID, role, ver)
	if err != nil {
		return nil, err
	}
	rt, hash, err := auth.NewRefreshToken()
	if err != nil {
		return nil, err
	}
	if family == uuid.Nil {
		family = uuid.New()
	}
	if _, err := q.Exec(ctx, `INSERT INTO refresh_tokens (user_id, family_id, token_hash, expires_at) VALUES ($1,$2,$3,$4)`,
		userID, family, hash, s.now().Add(s.Cfg.RefreshTokenTTL)); err != nil {
		return nil, err
	}
	return &TokensDTO{AccessToken: at, RefreshToken: rt, TokenType: "Bearer", ExpiresIn: int(s.Issuer.TTL().Seconds())}, nil
}

type registerReq struct {
	Name      string   `json:"name" binding:"required,min=2,max=100"`
	Email     string   `json:"email" binding:"required,email,max=254"`
	Password  string   `json:"password" binding:"required"`
	Phone     *string  `json:"phone" binding:"omitempty,max=20"`
	Bio       string   `json:"bio" binding:"max=2000"`
	Expertise []string `json:"expertise" binding:"max=10,dive,min=2,max=50"`
}

func (s *Server) register(c *gin.Context, role string) {
	var req registerReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if msg := auth.ValidatePassword(req.Password); msg != "" {
		httpx.Fail(c, httpx.Field("password", msg))
		return
	}
	req.Name, req.Email = strings.TrimSpace(req.Name), strings.ToLower(strings.TrimSpace(req.Email))
	hash, err := auth.HashPassword(req.Password)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var out gin.H
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		u, err := scanUser(tx.QueryRow(ctx, `INSERT INTO users (name, email, password_hash, phone, role) VALUES ($1,$2,$3,$4,$5) RETURNING `+userCols,
			req.Name, req.Email, hash, req.Phone, role))
		if platform.IsUniqueViolation(err, "users_email_lower_uq") {
			return httpx.Conflict("EMAIL_TAKEN", "Email sudah terdaftar")
		}
		if err != nil {
			return err
		}
		out = gin.H{"user": u}
		if role == auth.RoleTeacher {
			if req.Expertise == nil {
				req.Expertise = []string{}
			}
			if _, err := tx.Exec(ctx, `INSERT INTO teacher_profiles (user_id, bio, expertise) VALUES ($1,$2,$3)`, u.ID, req.Bio, req.Expertise); err != nil {
				return err
			}
			if _, err := tx.Exec(ctx, `INSERT INTO teacher_verifications (teacher_id, note) VALUES ($1,'Pendaftaran awal')`, u.ID); err != nil {
				return err
			}
			if err := notify.SendToAdmins(ctx, tx, notify.Event{Type: "TEACHER_VERIFICATION_REQUESTED", Category: "ADMIN",
				Title: "Permintaan verifikasi guru", Body: u.Name + " mendaftar sebagai guru dan menunggu verifikasi.",
				DeepLink: "/admin/teachers/" + u.ID.String(), DedupeKey: "teacher-verif-req:" + u.ID.String()}); err != nil {
				return err
			}
			tp, err := s.loadTeacherProfile(ctx, tx, u.ID)
			if err != nil {
				return err
			}
			out["teacher_profile"] = tp
		}
		tok, err := s.issueTokens(ctx, tx, u.ID, u.Role, uuid.Nil)
		out["tokens"] = tok
		return err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.Created(c, out)
}

func (s *Server) registerParent(c *gin.Context)  { s.register(c, auth.RoleParent) }
func (s *Server) registerTeacher(c *gin.Context) { s.register(c, auth.RoleTeacher) }

func (s *Server) login(c *gin.Context) {
	var req struct {
		Email    string `json:"email" binding:"required,email"`
		Password string `json:"password" binding:"required,max=200"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	emailKey := strings.ToLower(strings.TrimSpace(req.Email))
	// Per-account throttle on failed attempts, independent of client IP (review F-05).
	if s.loginFails != nil && s.loginFails.Exhausted(emailKey) {
		c.Header("Retry-After", "60")
		httpx.Fail(c, httpx.E(429, "RATE_LIMITED", "Terlalu banyak percobaan masuk. Coba lagi beberapa menit lagi."))
		return
	}
	failed := func() {
		if s.loginFails != nil {
			s.loginFails.Consume(emailKey)
		}
		httpx.Fail(c, httpx.E(401, "INVALID_CREDENTIALS", "Email atau kata sandi salah"))
	}
	var hash string
	row := s.DB.Pool.QueryRow(ctx, `SELECT `+userCols+`, password_hash FROM users WHERE lower(email)=$1`, emailKey)
	u := &UserDTO{}
	err := row.Scan(&u.ID, &u.Name, &u.Email, &u.Phone, &u.Role, &u.Status, &u.Language, &u.CreatedAt, &hash)
	if platform.IsNoRows(err) {
		auth.CheckPasswordDummy(req.Password)
		failed()
		return
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if !auth.CheckPassword(hash, req.Password) {
		failed()
		return
	}
	if u.Status != "ACTIVE" {
		httpx.Fail(c, httpx.ForbiddenCode("ACCOUNT_SUSPENDED", "Akun ditangguhkan. Hubungi admin."))
		return
	}
	// R-01: the password was checked against the hash read above, without a lock (bcrypt is slow).
	// The tokens are issued in one transaction that first locks the user row (FOR SHARE) and re-reads
	// it. Every path that changes the password, the status or token_version (password change, Admin
	// reset, suspension) takes FOR UPDATE on that row and revokes refresh tokens in the same
	// transaction, so it either committed before this lock (the stored hash then differs and this login
	// is refused) or waits until this login has committed (and then revokes the token issued here).
	var tok *TokensDTO
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var current string
		err := tx.QueryRow(ctx, `SELECT password_hash, role, status FROM users WHERE id=$1 FOR SHARE`, u.ID).Scan(&current, &u.Role, &u.Status)
		if platform.IsNoRows(err) || (err == nil && current != hash) {
			return errLoginChanged
		}
		if err != nil {
			return err
		}
		if u.Status != "ACTIVE" {
			return httpx.ForbiddenCode("ACCOUNT_SUSPENDED", "Akun ditangguhkan. Hubungi admin.")
		}
		tok, err = s.issueTokens(ctx, tx, u.ID, u.Role, uuid.Nil)
		return err
	})
	if errors.Is(err, errLoginChanged) {
		httpx.Fail(c, httpx.E(401, "INVALID_CREDENTIALS", "Email atau kata sandi salah"))
		return
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"user": u, "tokens": tok})
}

func (s *Server) refresh(c *gin.Context) {
	var req struct {
		RefreshToken string `json:"refresh_token" binding:"required,max=200"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var tok *TokensDTO
	reuse := false
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var (
			id, userID, family uuid.UUID
			expires            time.Time
			revoked            *time.Time
			role, status       string
		)
		tokenHash := auth.HashRefresh(req.RefreshToken)
		// R-01: lock the user row (FOR SHARE) before the token row, the same order (users, then
		// refresh_tokens) as password change, suspension and Admin reset. A refresh therefore never
		// deadlocks with them: it either commits first (and its new token is revoked by that
		// transaction) or runs after it (and finds its token revoked).
		err := tx.QueryRow(ctx, `SELECT user_id FROM refresh_tokens WHERE token_hash=$1`, tokenHash).Scan(&userID)
		if err == nil {
			err = tx.QueryRow(ctx, `SELECT role, status FROM users WHERE id=$1 FOR SHARE`, userID).Scan(&role, &status)
		}
		if err == nil {
			err = tx.QueryRow(ctx, `SELECT id, family_id, expires_at, revoked_at FROM refresh_tokens WHERE token_hash=$1 AND user_id=$2 FOR UPDATE`, tokenHash, userID).
				Scan(&id, &family, &expires, &revoked)
		}
		if platform.IsNoRows(err) {
			return httpx.Unauthenticated("Refresh token tidak valid")
		}
		if err != nil {
			return err
		}
		if revoked != nil {
			// Reuse of a rotated token: revoke the whole family (possible theft).
			reuse = true
			_, err := tx.Exec(ctx, `UPDATE refresh_tokens SET revoked_at=now() WHERE family_id=$1 AND revoked_at IS NULL`, family)
			return err
		}
		if s.now().After(expires) {
			return httpx.Unauthenticated("Refresh token kedaluwarsa")
		}
		if status != "ACTIVE" {
			return httpx.ForbiddenCode("ACCOUNT_SUSPENDED", "Akun ditangguhkan")
		}
		if _, err := tx.Exec(ctx, `UPDATE refresh_tokens SET revoked_at=now() WHERE id=$1`, id); err != nil {
			return err
		}
		tok, err = s.issueTokens(ctx, tx, userID, role, family)
		return err
	})
	if err == nil && reuse {
		err = httpx.Unauthenticated("Refresh token sudah digunakan")
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"tokens": tok})
}

func (s *Server) logout(c *gin.Context) {
	var req struct {
		RefreshToken string `json:"refresh_token" binding:"required,max=200"`
		DeviceToken  string `json:"device_token" binding:"max=4096"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var userID uuid.UUID
	err := s.DB.Pool.QueryRow(ctx, `UPDATE refresh_tokens SET revoked_at=COALESCE(revoked_at, now()) WHERE token_hash=$1 RETURNING user_id`,
		auth.HashRefresh(req.RefreshToken)).Scan(&userID)
	if err == nil && req.DeviceToken != "" {
		_, _ = s.DB.Pool.Exec(ctx, `DELETE FROM device_tokens WHERE token=$1 AND user_id=$2`, req.DeviceToken, userID)
	}
	if err != nil && !platform.IsNoRows(err) {
		httpx.Fail(c, err)
		return
	}
	httpx.NoContent(c)
}

func (s *Server) me(c *gin.Context) {
	ctx := c.Request.Context()
	u, err := scanUser(s.DB.Pool.QueryRow(ctx, `SELECT `+userCols+` FROM users WHERE id=$1`, me(c).ID))
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out := gin.H{"user": u}
	if u.Role == auth.RoleTeacher {
		tp, err := s.loadTeacherProfile(ctx, s.DB.Pool, u.ID)
		if err != nil {
			httpx.Fail(c, err)
			return
		}
		out["teacher_profile"] = tp
	}
	httpx.OK(c, out)
}

func (s *Server) updateMe(c *gin.Context) {
	var req struct {
		Name     *string `json:"name" binding:"omitempty,min=2,max=100"`
		Phone    *string `json:"phone" binding:"omitempty,max=20"`
		Language *string `json:"language" binding:"omitempty,oneof=id en"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	u, err := scanUser(s.DB.Pool.QueryRow(ctx, `UPDATE users SET name=COALESCE($2,name), phone=COALESCE($3,phone),
		language=COALESCE($4,language), updated_at=now() WHERE id=$1 RETURNING `+userCols, me(c).ID, req.Name, req.Phone, req.Language))
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if u.Role == auth.RoleTeacher {
		s.Cache.Delete(ctx, platform.KeyTeacher(u.ID.String()))
		s.Cache.DeletePrefix(ctx, platform.KeyCatalogPrefix())
	}
	httpx.OK(c, gin.H{"user": u})
}

func (s *Server) changePassword(c *gin.Context) {
	var req struct {
		Current string `json:"current_password" binding:"required,max=200"`
		New     string `json:"new_password" binding:"required"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if msg := auth.ValidatePassword(req.New); msg != "" {
		httpx.Fail(c, httpx.Field("new_password", msg))
		return
	}
	ctx := c.Request.Context()
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var hash string
		if err := tx.QueryRow(ctx, `SELECT password_hash FROM users WHERE id=$1 FOR UPDATE`, me(c).ID).Scan(&hash); err != nil {
			return err
		}
		if !auth.CheckPassword(hash, req.Current) {
			return httpx.Field("current_password", "kata sandi saat ini salah")
		}
		nh, err := auth.HashPassword(req.New)
		if err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `UPDATE users SET password_hash=$2, token_version=token_version+1, updated_at=now() WHERE id=$1`, me(c).ID, nh); err != nil {
			return err
		}
		_, err = tx.Exec(ctx, `UPDATE refresh_tokens SET revoked_at=now() WHERE user_id=$1 AND revoked_at IS NULL`, me(c).ID)
		return err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.NoContent(c)
}
