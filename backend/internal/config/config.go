// Package config loads configuration from environment variables.
package config

import (
	"errors"
	"fmt"
	"os"
	"strconv"
	"strings"
	"time"
)

type Config struct {
	Env             string // development | test | production
	HTTPAddr        string
	DatabaseURL     string
	MongoURI        string
	MongoDB         string
	RedisURL        string
	JWTSecret       string
	AccessTokenTTL  time.Duration
	RefreshTokenTTL time.Duration
	CORSOrigins     []string
	StorageDir      string
	PublicBaseURL   string // used to build public file URLs, e.g. http://localhost:8080

	MidtransServerKey       string
	MidtransClientKey       string
	MidtransIsProduction    bool
	MidtransNotificationURL string // optional X-Override-Notification
	MidtransFinishURL       string // optional Snap finish redirect
	PaymentExpiryMinutes    int

	FCMCredentialsFile string
	FCMProjectID       string

	// BFFSharedSecret authenticates X-TT-Client-IP sent by the Next.js BFF (rate limiting only).
	BFFSharedSecret string

	WorkersEnabled bool
}

func getenv(k, def string) string {
	if v, ok := os.LookupEnv(k); ok && strings.TrimSpace(v) != "" {
		return strings.TrimSpace(v)
	}
	return def
}

func getbool(k string, def bool) bool {
	v := getenv(k, "")
	if v == "" {
		return def
	}
	b, err := strconv.ParseBool(v)
	if err != nil {
		return def
	}
	return b
}

func getint(k string, def int) int {
	v := getenv(k, "")
	if v == "" {
		return def
	}
	n, err := strconv.Atoi(v)
	if err != nil {
		return def
	}
	return n
}

// Load reads and validates configuration.
func Load() (*Config, error) {
	c := &Config{
		Env:                     getenv("APP_ENV", "development"),
		HTTPAddr:                getenv("HTTP_ADDR", ":8080"),
		DatabaseURL:             getenv("DATABASE_URL", ""),
		MongoURI:                getenv("MONGO_URI", ""),
		MongoDB:                 getenv("MONGO_DB", "temantumbuh"),
		RedisURL:                getenv("REDIS_URL", ""),
		JWTSecret:               getenv("JWT_SECRET", ""),
		AccessTokenTTL:          time.Duration(getint("ACCESS_TOKEN_TTL_MINUTES", 15)) * time.Minute,
		RefreshTokenTTL:         time.Duration(getint("REFRESH_TOKEN_TTL_DAYS", 30)) * 24 * time.Hour,
		StorageDir:              getenv("STORAGE_DIR", "./storage"),
		PublicBaseURL:           strings.TrimRight(getenv("PUBLIC_BASE_URL", "http://localhost:8080"), "/"),
		MidtransServerKey:       getenv("MIDTRANS_SERVER_KEY", ""),
		MidtransClientKey:       getenv("MIDTRANS_CLIENT_KEY", ""),
		MidtransIsProduction:    getbool("MIDTRANS_IS_PRODUCTION", false),
		MidtransNotificationURL: getenv("MIDTRANS_NOTIFICATION_URL", ""),
		MidtransFinishURL:       getenv("MIDTRANS_FINISH_URL", ""),
		PaymentExpiryMinutes:    getint("PAYMENT_EXPIRY_MINUTES", 30),
		FCMCredentialsFile:      getenv("FCM_CREDENTIALS_FILE", ""),
		FCMProjectID:            getenv("FCM_PROJECT_ID", ""),
		BFFSharedSecret:         getenv("BFF_SHARED_SECRET", ""),
		WorkersEnabled:          getbool("WORKERS_ENABLED", true),
	}
	for _, o := range strings.Split(getenv("CORS_ORIGINS", "http://localhost:3000"), ",") {
		if o = strings.TrimSpace(o); o != "" {
			c.CORSOrigins = append(c.CORSOrigins, o)
		}
	}
	var errs []error
	if c.DatabaseURL == "" {
		errs = append(errs, errors.New("DATABASE_URL is required"))
	}
	if len(c.JWTSecret) < 32 {
		errs = append(errs, errors.New("JWT_SECRET must be at least 32 characters"))
	}
	// Refuse the published .env.example placeholder outside local development (review F-06).
	if c.Env != "development" && (strings.Contains(c.JWTSecret, "replace-with") || len(c.JWTSecret) < 48) {
		errs = append(errs, errors.New("JWT_SECRET must be a random value of at least 48 characters outside development"))
	}
	if c.Env != "development" && c.BFFSharedSecret != "" && len(c.BFFSharedSecret) < 32 {
		errs = append(errs, errors.New("BFF_SHARED_SECRET must be at least 32 characters"))
	}
	if c.MidtransIsProduction {
		if c.Env != "production" {
			errs = append(errs, errors.New("MIDTRANS_IS_PRODUCTION=true requires APP_ENV=production"))
		}
		if !strings.HasPrefix(c.MidtransServerKey, "Mid-server-") {
			errs = append(errs, errors.New("production Midtrans server key must start with Mid-server-"))
		}
	} else if c.MidtransServerKey != "" && !strings.HasPrefix(c.MidtransServerKey, "SB-Mid-server-") {
		errs = append(errs, errors.New("sandbox mode requires a SB-Mid-server- key"))
	}
	if c.PaymentExpiryMinutes < 5 || c.PaymentExpiryMinutes > 1440 {
		errs = append(errs, fmt.Errorf("PAYMENT_EXPIRY_MINUTES must be 5..1440"))
	}
	if len(errs) > 0 {
		return nil, errors.Join(errs...)
	}
	return c, nil
}

func (c *Config) MidtransConfigured() bool {
	return c.MidtransServerKey != "" && c.MidtransClientKey != ""
}
