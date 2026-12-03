// Command api runs the TemanTumbuh REST API and background workers.
package main

import (
	"context"
	"errors"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/temantumbuh/backend/internal/app"
	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/config"
	"github.com/temantumbuh/backend/internal/learning"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/payment"
	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/migrations"
)

func main() {
	log := slog.New(slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo}))
	slog.SetDefault(log)
	if err := run(log); err != nil {
		log.Error("fatal", "err", err)
		os.Exit(1)
	}
}

func run(log *slog.Logger) error {
	cfg, err := config.Load()
	if err != nil {
		return err
	}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	db, err := platform.OpenDB(ctx, cfg.DatabaseURL)
	if err != nil {
		return err
	}
	defer db.Close()
	// Read-only startup check (MANAGED schema, UTF8). The API never migrates and never seeds
	// (ADR 0015): migrations are applied only with `go run ./cmd/seed migrate` after its safety gate.
	schema, err := db.CheckStartup(ctx, migrations.FS)
	if err != nil {
		return err
	}
	log.Info("schema ok", "database", schema.Server.Database, "state", schema.State, "applied", schema.Applied)

	cache := platform.NewCache(nil, log)
	if cfg.RedisURL != "" {
		rdb, err := platform.OpenRedis(ctx, cfg.RedisURL)
		if err != nil {
			log.Warn("redis unavailable; caching disabled, reads go to PostgreSQL", "err", err)
		} else {
			cache = platform.NewCache(rdb, log)
			defer rdb.Close()
		}
	} else {
		log.Warn("REDIS_URL not set; caching disabled")
	}

	var store learning.Store
	if cfg.MongoURI != "" {
		m, err := learning.OpenMongo(ctx, cfg.MongoURI, cfg.MongoDB)
		if err != nil {
			log.Warn("mongodb unavailable; learning session endpoints will return 503", "err", err)
		} else {
			store = m
			defer m.Close(context.Background())
		}
	} else {
		log.Warn("MONGO_URI not set; learning session endpoints will return 503")
	}

	storage, err := platform.NewLocalStorage(cfg.StorageDir)
	if err != nil {
		return err
	}

	pay := payment.NewMidtrans(cfg.MidtransServerKey, cfg.MidtransClientKey, cfg.MidtransIsProduction, cfg.MidtransNotificationURL, cfg.MidtransFinishURL)
	if !pay.Configured() {
		log.Warn("Midtrans keys not set; checkout endpoints return 503 PAYMENT_NOT_CONFIGURED")
	}
	var pusher notify.Pusher
	fcm, err := notify.NewFCM(ctx, cfg.FCMCredentialsFile, cfg.FCMProjectID)
	if err != nil {
		log.Warn("FCM misconfigured; push delivery disabled", "err", err)
	} else if fcm != nil {
		pusher = fcm
	} else {
		log.Warn("FCM_CREDENTIALS_FILE not set; push notifications are recorded as SKIPPED")
	}

	srv := &app.Server{Cfg: cfg, DB: db, Cache: cache, Storage: storage, Learning: store, Pay: pay, Pusher: pusher,
		Issuer: auth.NewIssuer(cfg.JWTSecret, cfg.AccessTokenTTL), Log: log}
	if cfg.WorkersEnabled {
		srv.RunWorkers(ctx)
	}
	httpSrv := &http.Server{Addr: cfg.HTTPAddr, Handler: srv.Router(), ReadHeaderTimeout: 10 * time.Second,
		ReadTimeout: 2 * time.Minute, WriteTimeout: 5 * time.Minute, IdleTimeout: 2 * time.Minute}
	errCh := make(chan error, 1)
	go func() {
		log.Info("listening", "addr", cfg.HTTPAddr, "env", cfg.Env, "midtrans_production", cfg.MidtransIsProduction)
		errCh <- httpSrv.ListenAndServe()
	}()
	select {
	case <-ctx.Done():
	case err := <-errCh:
		if !errors.Is(err, http.ErrServerClosed) {
			return err
		}
	}
	shutdown, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	err = httpSrv.Shutdown(shutdown)
	// Drain in-flight verification emails (TT-034 review L-2), at most 10 s and within the same budget.
	mailCtx, mailCancel := context.WithTimeout(shutdown, 10*time.Second)
	defer mailCancel()
	if !srv.WaitMail(mailCtx) {
		log.Warn("shutdown: verification emails still in flight were abandoned")
	}
	return err
}
