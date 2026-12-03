package config

import (
	"strings"
	"testing"
)

func TestLoadRejectsUnsafeConfig(t *testing.T) {
	t.Setenv("DATABASE_URL", "postgres://x")
	t.Setenv("APP_ENV", "production")
	t.Setenv("JWT_SECRET", "replace-with-a-long-random-secret-at-least-32-chars")
	if _, err := Load(); err == nil || !strings.Contains(err.Error(), "JWT_SECRET") {
		t.Fatalf("placeholder secret accepted in production: %v", err)
	}
	t.Setenv("JWT_SECRET", strings.Repeat("k", 64))
	t.Setenv("MIDTRANS_IS_PRODUCTION", "true")
	t.Setenv("MIDTRANS_SERVER_KEY", "SB-Mid-server-abc")
	if _, err := Load(); err == nil {
		t.Fatal("sandbox key accepted in production mode")
	}
	t.Setenv("APP_ENV", "development")
	t.Setenv("MIDTRANS_IS_PRODUCTION", "false")
	if _, err := Load(); err != nil {
		t.Fatalf("valid dev config rejected: %v", err)
	}
	t.Setenv("MIDTRANS_IS_PRODUCTION", "true")
	t.Setenv("MIDTRANS_SERVER_KEY", "Mid-server-abc")
	if _, err := Load(); err == nil {
		t.Fatal("production Midtrans allowed outside APP_ENV=production")
	}
}

// TT-034: SMTP is optional; when SMTP_HOST is set, SMTP_PORT and SMTP_FROM are required, and the
// error messages never echo the configured values.
func TestLoadSMTPValidation(t *testing.T) {
	t.Setenv("DATABASE_URL", "postgres://x")
	t.Setenv("APP_ENV", "development")
	t.Setenv("JWT_SECRET", strings.Repeat("k", 64))
	t.Setenv("MIDTRANS_IS_PRODUCTION", "false")
	t.Setenv("MIDTRANS_SERVER_KEY", "")
	for _, k := range []string{"SMTP_HOST", "SMTP_PORT", "SMTP_USERNAME", "SMTP_PASSWORD", "SMTP_FROM"} {
		t.Setenv(k, "")
	}
	c, err := Load()
	if err != nil || c.EmailConfigured() {
		t.Fatalf("no SMTP: configured=%v err=%v", c != nil && c.EmailConfigured(), err)
	}
	t.Setenv("SMTP_HOST", "smtp.example.test")
	if _, err := Load(); err == nil || !strings.Contains(err.Error(), "SMTP_PORT") || !strings.Contains(err.Error(), "SMTP_FROM") {
		t.Fatalf("missing port/from accepted: %v", err)
	}
	t.Setenv("SMTP_PORT", "abc")
	t.Setenv("SMTP_FROM", "not an address")
	if _, err := Load(); err == nil || !strings.Contains(err.Error(), "SMTP_PORT") || !strings.Contains(err.Error(), "SMTP_FROM") {
		t.Fatalf("bad port/from accepted: %v", err)
	}
	t.Setenv("SMTP_PORT", "587")
	t.Setenv("SMTP_FROM", "TemanTumbuh <no-reply@example.test>")
	t.Setenv("SMTP_USERNAME", "user-only")
	if _, err := Load(); err == nil || !strings.Contains(err.Error(), "SMTP_PASSWORD") || strings.Contains(err.Error(), "user-only") {
		t.Fatalf("username without password: %v", err)
	}
	t.Setenv("SMTP_PASSWORD", "top secret value")
	c, err = Load()
	if err != nil || !c.EmailConfigured() || c.SMTPPort != 587 || c.SMTPPassword != "top secret value" {
		t.Fatalf("valid SMTP rejected: %v", err)
	}
}
