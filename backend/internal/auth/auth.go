// Package auth implements password hashing, JWT access tokens, refresh tokens, and middleware.
package auth

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"errors"
	"fmt"
	"strings"
	"time"
	"unicode"

	"github.com/gin-gonic/gin"
	"github.com/golang-jwt/jwt/v5"
	"github.com/google/uuid"
	"golang.org/x/crypto/bcrypt"

	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/platform"
)

const (
	RoleParent  = "PARENT"
	RoleTeacher = "TEACHER"
	RoleAdmin   = "ADMIN"
)

const bcryptCost = 12

func HashPassword(p string) (string, error) {
	b, err := bcrypt.GenerateFromPassword([]byte(p), bcryptCost)
	return string(b), err
}

func CheckPassword(hash, p string) bool {
	return bcrypt.CompareHashAndPassword([]byte(hash), []byte(p)) == nil
}

// dummyHash equalises timing for unknown emails.
var dummyHash, _ = bcrypt.GenerateFromPassword([]byte("timing-equaliser-password"), bcryptCost)

func CheckPasswordDummy(p string) { _ = bcrypt.CompareHashAndPassword(dummyHash, []byte(p)) }

// ValidatePassword enforces 8..72 bytes with at least one letter and one digit.
func ValidatePassword(p string) string {
	if len(p) < 8 {
		return "minimal 8 karakter"
	}
	if len(p) > 72 {
		return "maksimal 72 karakter"
	}
	var l, d bool
	for _, r := range p {
		if unicode.IsLetter(r) {
			l = true
		}
		if unicode.IsDigit(r) {
			d = true
		}
	}
	if !l || !d {
		return "harus mengandung huruf dan angka"
	}
	return ""
}

type Claims struct {
	Role    string `json:"role"`
	Version int    `json:"ver"`
	jwt.RegisteredClaims
}

type Issuer struct {
	secret []byte
	ttl    time.Duration
}

func NewIssuer(secret string, ttl time.Duration) *Issuer { return &Issuer{secret: []byte(secret), ttl: ttl} }

func (i *Issuer) TTL() time.Duration { return i.ttl }

func (i *Issuer) Sign(userID uuid.UUID, role string, version int) (string, error) {
	now := time.Now()
	c := Claims{Role: role, Version: version, RegisteredClaims: jwt.RegisteredClaims{
		Subject: userID.String(), IssuedAt: jwt.NewNumericDate(now), ExpiresAt: jwt.NewNumericDate(now.Add(i.ttl)),
		Issuer: "temantumbuh", ID: uuid.NewString(),
	}}
	return jwt.NewWithClaims(jwt.SigningMethodHS256, c).SignedString(i.secret)
}

var ErrTokenExpired = errors.New("token expired")

func (i *Issuer) Parse(tok string) (*Claims, error) {
	c := &Claims{}
	_, err := jwt.ParseWithClaims(tok, c, func(t *jwt.Token) (any, error) { return i.secret, nil },
		jwt.WithValidMethods([]string{"HS256"}), jwt.WithIssuer("temantumbuh"))
	if errors.Is(err, jwt.ErrTokenExpired) {
		return nil, ErrTokenExpired
	}
	if err != nil {
		return nil, err
	}
	return c, nil
}

// NewRefreshToken returns an opaque token and its SHA-256 hash for storage.
func NewRefreshToken() (string, []byte, error) {
	b := make([]byte, 32)
	if _, err := rand.Read(b); err != nil {
		return "", nil, err
	}
	t := base64.RawURLEncoding.EncodeToString(b)
	return t, HashRefresh(t), nil
}

func HashRefresh(t string) []byte { h := sha256.Sum256([]byte(t)); return h[:] }

// Principal is the authenticated caller, loaded from PostgreSQL on every request.
type Principal struct {
	ID     uuid.UUID
	Role   string
	Name   string
	Email  string
	Status string
}

const ctxKey = "tt.principal"

func FromContext(c *gin.Context) *Principal {
	if v, ok := c.Get(ctxKey); ok {
		return v.(*Principal)
	}
	return nil
}

// Middleware authenticates bearer tokens against the database (role, status, token version).
type Middleware struct {
	Issuer *Issuer
	DB     platform.Querier
}

func (m *Middleware) load(ctx context.Context, header string) (*Principal, error) {
	tok, ok := strings.CutPrefix(header, "Bearer ")
	if !ok || tok == "" {
		return nil, httpx.Unauthenticated("Token tidak ada")
	}
	cl, err := m.Issuer.Parse(tok)
	if errors.Is(err, ErrTokenExpired) {
		return nil, httpx.E(401, "TOKEN_EXPIRED", "Sesi berakhir, silakan masuk lagi")
	}
	if err != nil {
		return nil, httpx.Unauthenticated("Token tidak valid")
	}
	id, err := uuid.Parse(cl.Subject)
	if err != nil {
		return nil, httpx.Unauthenticated("Token tidak valid")
	}
	p := &Principal{ID: id}
	var ver int
	err = m.DB.QueryRow(ctx, `SELECT role, name, email, status, token_version FROM users WHERE id=$1`, id).
		Scan(&p.Role, &p.Name, &p.Email, &p.Status, &ver)
	if platform.IsNoRows(err) {
		return nil, httpx.Unauthenticated("Akun tidak ditemukan")
	}
	if err != nil {
		return nil, fmt.Errorf("load principal: %w", err)
	}
	if ver != cl.Version || p.Role != cl.Role {
		return nil, httpx.Unauthenticated("Token sudah tidak berlaku")
	}
	if p.Status != "ACTIVE" {
		return nil, httpx.ForbiddenCode("ACCOUNT_SUSPENDED", "Akun ditangguhkan")
	}
	return p, nil
}

// Required rejects unauthenticated requests.
func (m *Middleware) Required() gin.HandlerFunc {
	return func(c *gin.Context) {
		p, err := m.load(c.Request.Context(), c.GetHeader("Authorization"))
		if err != nil {
			httpx.Fail(c, err)
			return
		}
		c.Set(ctxKey, p)
		c.Next()
	}
}

// Optional attaches the principal when a valid token is present; invalid tokens are ignored.
func (m *Middleware) Optional() gin.HandlerFunc {
	return func(c *gin.Context) {
		if h := c.GetHeader("Authorization"); h != "" {
			if p, err := m.load(c.Request.Context(), h); err == nil {
				c.Set(ctxKey, p)
			}
		}
		c.Next()
	}
}

// RequireRole must run after Required.
func RequireRole(roles ...string) gin.HandlerFunc {
	return func(c *gin.Context) {
		p := FromContext(c)
		if p == nil {
			httpx.Fail(c, httpx.Unauthenticated("Perlu masuk"))
			return
		}
		for _, r := range roles {
			if p.Role == r {
				c.Next()
				return
			}
		}
		httpx.Fail(c, httpx.Forbidden("Peran Anda tidak memiliki akses"))
	}
}
