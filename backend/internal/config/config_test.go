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
