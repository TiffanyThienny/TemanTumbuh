// Package notify persists in-app notifications with a transactional outbox and delivers pushes.
package notify

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/platform"
)

type Event struct {
	UserID    uuid.UUID
	Type      string
	Category  string
	Title     string
	Body      string
	DeepLink  string
	Data      map[string]any
	DedupeKey string // unique per (user, business event); retries of the same event are ignored
}

// Send inserts a notification and its PUSH outbox row using the caller's transaction (q), so the
// notification exists if and only if the business change commits. Duplicate events are no-ops.
func Send(ctx context.Context, q platform.Querier, e Event) error {
	if e.DedupeKey == "" {
		return errors.New("notify: dedupe key required")
	}
	data, _ := json.Marshal(e.Data)
	if e.Data == nil {
		data = []byte("{}")
	}
	var id uuid.UUID
	err := q.QueryRow(ctx, `INSERT INTO notifications (user_id, type, category, title, body, deep_link, data, dedupe_key)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8) ON CONFLICT (user_id, dedupe_key) DO NOTHING RETURNING id`,
		e.UserID, e.Type, e.Category, e.Title, e.Body, e.DeepLink, data, e.DedupeKey).Scan(&id)
	if platform.IsNoRows(err) {
		return nil // duplicate event
	}
	if err != nil {
		return fmt.Errorf("insert notification: %w", err)
	}
	_, err = q.Exec(ctx, `INSERT INTO notification_outbox (notification_id, channel) VALUES ($1,'PUSH')`, id)
	return err
}

// SendToAdmins fans an event out to every active Admin.
func SendToAdmins(ctx context.Context, q platform.Querier, e Event) error {
	rows, err := q.Query(ctx, `SELECT id FROM users WHERE role='ADMIN' AND status='ACTIVE'`)
	if err != nil {
		return err
	}
	ids, err := pgx.CollectRows(rows, pgx.RowTo[uuid.UUID])
	if err != nil {
		return err
	}
	for _, id := range ids {
		ev := e
		ev.UserID = id
		if err := Send(ctx, q, ev); err != nil {
			return err
		}
	}
	return nil
}

// PushMessage is what a Pusher delivers.
type PushMessage struct {
	Title, Body, DeepLink, NotificationID, Category string
}

// ErrInvalidToken means the device token must be removed.
var ErrInvalidToken = errors.New("invalid device token")

type Pusher interface {
	Configured() bool
	Send(ctx context.Context, token string, m PushMessage) error
}

// Worker drains notification_outbox. Safe with multiple replicas (SKIP LOCKED lease).
type Worker struct {
	DB          *platform.DB
	Pusher      Pusher
	Log         *slog.Logger
	MaxAttempts int
}

type outboxRow struct {
	ID, NotificationID uuid.UUID
	Attempts           int
}

func backoff(attempt int) time.Duration {
	d := time.Duration(1<<min(attempt, 8)) * 30 * time.Second
	return min(d, 2*time.Hour)
}

// RunOnce processes up to 50 due outbox rows and returns how many were processed.
func (w *Worker) RunOnce(ctx context.Context) (int, error) {
	if w.MaxAttempts == 0 {
		w.MaxAttempts = 5
	}
	rows, err := w.DB.Pool.Query(ctx, `UPDATE notification_outbox SET attempts = attempts + 1,
			next_attempt_at = now() + interval '5 minutes', updated_at = now()
		WHERE id IN (SELECT id FROM notification_outbox WHERE status='PENDING' AND next_attempt_at <= now()
			ORDER BY next_attempt_at LIMIT 50 FOR UPDATE SKIP LOCKED)
		RETURNING id, notification_id, attempts`)
	if err != nil {
		return 0, err
	}
	claimed, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (outboxRow, error) {
		var o outboxRow
		return o, r.Scan(&o.ID, &o.NotificationID, &o.Attempts)
	})
	if err != nil {
		return 0, err
	}
	for _, o := range claimed {
		w.deliver(ctx, o)
	}
	return len(claimed), nil
}

func (w *Worker) finish(ctx context.Context, id uuid.UUID, status, msg string, sent int) {
	_, err := w.DB.Pool.Exec(ctx, `UPDATE notification_outbox SET status=$2, last_error=NULLIF($3,''), sent_count=$4, updated_at=now() WHERE id=$1`, id, status, msg, sent)
	if err != nil {
		w.Log.Error("outbox finish", "id", id, "err", err)
	}
}

func (w *Worker) deliver(ctx context.Context, o outboxRow) {
	var (
		userID                           uuid.UUID
		title, body, deepLink, category string
		pushEnabled                      bool
	)
	err := w.DB.Pool.QueryRow(ctx, `SELECT n.user_id, n.title, n.body, n.deep_link, n.category,
			COALESCE(p.push_enabled, true)
		FROM notifications n LEFT JOIN notification_preferences p ON p.user_id=n.user_id AND p.category=n.category
		WHERE n.id=$1`, o.NotificationID).Scan(&userID, &title, &body, &deepLink, &category, &pushEnabled)
	if err != nil {
		w.finish(ctx, o.ID, "FAILED", "notification missing", 0)
		return
	}
	if w.Pusher == nil || !w.Pusher.Configured() {
		w.finish(ctx, o.ID, "SKIPPED", "push channel not configured (FCM)", 0)
		return
	}
	if !pushEnabled {
		w.finish(ctx, o.ID, "SKIPPED", "disabled by user preference", 0)
		return
	}
	trows, err := w.DB.Pool.Query(ctx, `SELECT token FROM device_tokens WHERE user_id=$1`, userID)
	if err != nil {
		w.retry(ctx, o, err.Error())
		return
	}
	tokens, err := pgx.CollectRows(trows, pgx.RowTo[string])
	if err != nil {
		w.retry(ctx, o, err.Error())
		return
	}
	if len(tokens) == 0 {
		w.finish(ctx, o.ID, "SKIPPED", "no registered device", 0)
		return
	}
	msg := PushMessage{Title: title, Body: body, DeepLink: deepLink, NotificationID: o.NotificationID.String(), Category: category}
	sent, transient := 0, ""
	for _, t := range tokens {
		err := w.Pusher.Send(ctx, t, msg)
		switch {
		case err == nil:
			sent++
		case errors.Is(err, ErrInvalidToken):
			_, _ = w.DB.Pool.Exec(ctx, `DELETE FROM device_tokens WHERE token=$1`, t)
			w.Log.Info("removed invalid device token", "user_id", userID)
		default:
			transient = err.Error()
		}
	}
	switch {
	case sent > 0:
		w.finish(ctx, o.ID, "SENT", transient, sent)
	case transient == "":
		w.finish(ctx, o.ID, "SKIPPED", "all device tokens invalid", 0)
	default:
		w.retry(ctx, o, transient)
	}
}

func (w *Worker) retry(ctx context.Context, o outboxRow, msg string) {
	if o.Attempts >= w.MaxAttempts {
		w.finish(ctx, o.ID, "FAILED", msg, 0)
		return
	}
	_, err := w.DB.Pool.Exec(ctx, `UPDATE notification_outbox SET next_attempt_at = now() + $2::interval, last_error=$3, updated_at=now() WHERE id=$1`,
		o.ID, fmt.Sprintf("%d seconds", int(backoff(o.Attempts).Seconds())), msg)
	if err != nil {
		w.Log.Error("outbox retry", "err", err)
	}
}
