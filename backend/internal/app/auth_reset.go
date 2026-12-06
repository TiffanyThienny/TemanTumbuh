package app

import (
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"errors"
	"fmt"
	netmail "net/mail"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/mail"
)

const (
	resetTTL         = 15 * time.Minute
	resetCooldown    = 60 * time.Second
	resetMaxAttempts = 5
	resetMaxSendsHr  = 5
)

type forgotPasswordReq struct {
	Email string `json:"email"`
}

type resetPasswordReq struct {
	Email    string `json:"email"`
	Code     string `json:"code"`
	Password string `json:"password"`
}

func (s *Server) resetCodeHash(userID uuid.UUID, code string) []byte {
	k := hmac.New(sha256.New, []byte(s.Cfg.JWTSecret))
	k.Write([]byte("tt:v1:password-reset"))
	m := hmac.New(sha256.New, k.Sum(nil))
	m.Write(userID[:])
	m.Write([]byte{0})
	m.Write([]byte(code))
	return m.Sum(nil)
}

func (s *Server) forgotPassword(c *gin.Context) {
	var req forgotPasswordReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	email := strings.TrimSpace(req.Email)
	if addr, err := netmail.ParseAddress(email); err != nil || addr.Address != email || !strings.Contains(strings.SplitN(email, "@", 2)[1], ".") {
		httpx.Fail(c, httpx.Field("email", "Email belum valid"))
		return
	}
	if !s.emailConfigured() {
		httpx.Fail(c, errEmailNotConfigured())
		return
	}

	ctx := c.Request.Context()
	var userID uuid.UUID
	var name, role, status, lang string
	err := s.DB.Pool.QueryRow(ctx,
		`SELECT id, name, role, status, language FROM users WHERE lower(email)=lower($1)`,
		email,
	).Scan(&userID, &name, &role, &status, &lang)
	if err != nil {
		if errors.Is(err, pgx.ErrNoRows) {
			httpx.OK(c, gin.H{"sent": true})
			return
		}
		httpx.Fail(c, err)
		return
	}
	// Admin accounts are never reset over email (ADR 0015).
	if status != "ACTIVE" || role == auth.RoleAdmin {
		httpx.OK(c, gin.H{"sent": true})
		return
	}

	now := s.now()
	code, err := newVerifyCode()
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	hash := s.resetCodeHash(userID, code)

	var lastSent, winStart time.Time
	var sendCount int
	err = s.DB.Pool.QueryRow(ctx,
		`SELECT last_sent_at, send_count_window_start, send_count FROM password_resets WHERE user_id=$1`,
		userID,
	).Scan(&lastSent, &winStart, &sendCount)
	if err != nil && !errors.Is(err, pgx.ErrNoRows) {
		httpx.Fail(c, err)
		return
	}
	if err == nil {
		if now.Sub(lastSent) < resetCooldown {
			httpx.OK(c, gin.H{"sent": true})
			return
		}
		if now.Sub(winStart) < time.Hour && sendCount >= resetMaxSendsHr {
			httpx.OK(c, gin.H{"sent": true})
			return
		}
	}

	if _, err := s.DB.Pool.Exec(ctx, `
		INSERT INTO password_resets (user_id, code_hash, expires_at, attempts, last_sent_at, send_count_window_start, send_count)
		VALUES ($1, $2, $3, 0, $4, $4, 1)
		ON CONFLICT (user_id) DO UPDATE SET
			code_hash = EXCLUDED.code_hash,
			expires_at = EXCLUDED.expires_at,
			attempts = 0,
			last_sent_at = EXCLUDED.last_sent_at,
			send_count_window_start = CASE
				WHEN password_resets.send_count_window_start + interval '1 hour' <= EXCLUDED.last_sent_at THEN EXCLUDED.last_sent_at
				ELSE password_resets.send_count_window_start
			END,
			send_count = CASE
				WHEN password_resets.send_count_window_start + interval '1 hour' <= EXCLUDED.last_sent_at THEN 1
				ELSE password_resets.send_count + 1
			END,
			updated_at = now()`,
		userID, hash, now.Add(resetTTL), now,
	); err != nil {
		httpx.Fail(c, err)
		return
	}

	sendCtx, cancel := context.WithTimeout(ctx, 10*time.Second)
	defer cancel()
	_ = s.Mailer.Send(sendCtx, mail.Message{
		To:      email,
		Subject: "Kode reset kata sandi TemanTumbuh",
		Text:    fmt.Sprintf("Halo %s,\n\nKode reset kata sandi Anda adalah: %s\nKode berlaku 15 menit.\n\nJika Anda tidak meminta reset kata sandi, abaikan email ini.", name, code),
		HTML:    fmt.Sprintf("<p>Halo %s,</p><p>Kode reset kata sandi Anda adalah:</p><p style=\"font-size:24px;font-weight:bold;letter-spacing:4px\">%s</p><p>Kode berlaku 15 menit. Jika Anda tidak meminta reset kata sandi, abaikan email ini.</p>", name, code),
	})
	httpx.OK(c, gin.H{"sent": true})
}

func (s *Server) resetPassword(c *gin.Context) {
	var req resetPasswordReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	email := strings.TrimSpace(req.Email)
	code := strings.TrimSpace(req.Code)
	if addr, err := netmail.ParseAddress(email); err != nil || addr.Address != email || !strings.Contains(strings.SplitN(email, "@", 2)[1], ".") {
		httpx.Fail(c, httpx.Field("email", "Email belum valid"))
		return
	}
	if !isSixDigits(code) {
		httpx.Fail(c, httpx.Field("code", "Masukkan 6 digit kode verifikasi"))
		return
	}
	if msg := passwordPolicy(req.Password, email); msg != "" {
		httpx.Fail(c, httpx.Field("password", msg))
		return
	}

	hash, err := auth.HashPassword(req.Password)
	if err != nil {
		httpx.Fail(c, err)
		return
	}

	now := s.now()
	var invalidErr error
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var userID uuid.UUID
		var role, status string
		err := tx.QueryRow(ctx,
			`SELECT id, role, status FROM users WHERE lower(email)=lower($1) FOR UPDATE`,
			email,
		).Scan(&userID, &role, &status)
		if err != nil {
			if errors.Is(err, pgx.ErrNoRows) {
				return httpx.E(400, "INVALID_RESET_CODE", "Kode reset salah atau sudah kedaluwarsa")
			}
			return err
		}
		if status != "ACTIVE" || role == auth.RoleAdmin {
			return httpx.E(400, "INVALID_RESET_CODE", "Kode reset salah atau sudah kedaluwarsa")
		}

		var storedHash []byte
		var expiresAt time.Time
		var attempts int
		err = tx.QueryRow(ctx,
			`SELECT code_hash, expires_at, attempts FROM password_resets WHERE user_id=$1 FOR UPDATE`,
			userID,
		).Scan(&storedHash, &expiresAt, &attempts)
		if err != nil {
			if errors.Is(err, pgx.ErrNoRows) {
				return httpx.E(400, "INVALID_RESET_CODE", "Kode reset salah atau sudah kedaluwarsa")
			}
			return err
		}
		if now.After(expiresAt) || attempts >= resetMaxAttempts {
			return httpx.E(400, "RESET_CODE_EXPIRED", "Kode reset sudah kedaluwarsa. Silakan minta kode baru.")
		}
		if !hmac.Equal(storedHash, s.resetCodeHash(userID, code)) {
			if _, uerr := tx.Exec(ctx, `UPDATE password_resets SET attempts = attempts + 1, updated_at = now() WHERE user_id = $1`, userID); uerr != nil {
				return uerr
			}
			invalidErr = httpx.E(400, "INVALID_RESET_CODE", "Kode reset salah. Periksa kembali email Anda.")
			return nil
		}

		if _, err := tx.Exec(ctx,
			`UPDATE users SET password_hash=$2, token_version=token_version+1, updated_at=now() WHERE id=$1`,
			userID, hash,
		); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx,
			`UPDATE refresh_tokens SET revoked_at=now() WHERE user_id=$1 AND revoked_at IS NULL`,
			userID,
		); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `DELETE FROM password_resets WHERE user_id=$1`, userID); err != nil {
			return err
		}
		return nil
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if invalidErr != nil {
		httpx.Fail(c, invalidErr)
		return
	}
	httpx.OK(c, gin.H{"reset": true})
}
