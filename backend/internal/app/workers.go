package app

import (
	"context"
	"fmt"
	"time"

	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/notify"
)

// RunWorkers starts background jobs until ctx is cancelled. Each job is safe to run on many replicas.
func (s *Server) RunWorkers(ctx context.Context) {
	outbox := &notify.Worker{DB: s.DB, Pusher: s.Pusher, Log: s.Log}
	every := func(d time.Duration, name string, fn func(context.Context) error) {
		go func() {
			t := time.NewTicker(d)
			defer t.Stop()
			for {
				if err := fn(ctx); err != nil && ctx.Err() == nil {
					s.Log.Error("worker failed", "worker", name, "err", err)
				}
				select {
				case <-ctx.Done():
					return
				case <-t.C:
				}
			}
		}()
	}
	every(5*time.Second, "notification-outbox", func(ctx context.Context) error { _, err := outbox.RunOnce(ctx); return err })
	every(time.Minute, "booking-holds", s.ExpireBookingHolds)
	every(5*time.Minute, "subscriptions", s.ExpireSubscriptions)
	every(5*time.Minute, "payment-reconcile", s.ReconcilePayments)
	every(5*time.Minute, "consultation-reminders", s.ConsultationReminders)
	every(15*time.Minute, "no-show-commissions", s.ReleaseNoShowCommissions)
	if s.videoConfigured() {
		every(30*time.Second, "video-rooms", s.CloseEndedVideoRooms)
	}
}

// NoShowDisputeWindow is how long a NO_SHOW commission is held for a parent report (ADR 0005).
const NoShowDisputeWindow = 72 * time.Hour

// ReleaseNoShowCommissions earns NO_SHOW commissions after the dispute window unless the booking has
// an open report.
func (s *Server) ReleaseNoShowCommissions(ctx context.Context) error {
	_, err := s.DB.Pool.Exec(ctx, `UPDATE commissions c SET status='EARNED', updated_at=now()
		FROM consultation_bookings b
		WHERE b.order_id=c.order_id AND b.status='NO_SHOW' AND c.status='PENDING' AND b.updated_at < now() - $1::interval
		  AND NOT EXISTS (SELECT 1 FROM user_reports r WHERE r.target_type='BOOKING' AND r.target_id=b.id AND r.status='OPEN')`,
		fmt.Sprintf("%d seconds", int(NoShowDisputeWindow.Seconds())))
	return err
}

// ExpireBookingHolds releases slots whose payment hold lapsed.
func (s *Server) ExpireBookingHolds(ctx context.Context) error {
	_, err := s.DB.Pool.Exec(ctx, `UPDATE consultation_bookings SET status='EXPIRED', updated_at=now() WHERE status='PENDING_PAYMENT' AND hold_expires_at <= now()`)
	return err
}

// ExpireSubscriptions marks ended subscriptions and sends 3-day reminders.
func (s *Server) ExpireSubscriptions(ctx context.Context) error {
	return s.DB.Tx(ctx, func(tx pgx.Tx) error {
		rows, err := tx.Query(ctx, `UPDATE subscriptions SET status='EXPIRED', updated_at=now() WHERE status='ACTIVE' AND ends_at <= now() RETURNING id, parent_id`)
		if err != nil {
			return err
		}
		type r struct{ id, parent uuid.UUID }
		expired, err := pgx.CollectRows(rows, func(x pgx.CollectableRow) (r, error) {
			var v r
			return v, x.Scan(&v.id, &v.parent)
		})
		if err != nil {
			return err
		}
		for _, e := range expired {
			if err := notify.Send(ctx, tx, notify.Event{UserID: e.parent, Type: "SUBSCRIPTION_EXPIRED", Category: "PAYMENT", Title: "Langganan berakhir",
				Body: "Langganan Anda telah berakhir. Materi khusus langganan tidak lagi dapat diakses.", DeepLink: "subscription",
				DedupeKey: "sub-expired:" + e.id.String()}); err != nil {
				return err
			}
		}
		rows, err = tx.Query(ctx, `UPDATE subscriptions SET reminder_sent_at=now() WHERE status='ACTIVE' AND reminder_sent_at IS NULL
			AND ends_at > now() AND ends_at <= now() + interval '3 days' RETURNING id, parent_id`)
		if err != nil {
			return err
		}
		soon, err := pgx.CollectRows(rows, func(x pgx.CollectableRow) (r, error) {
			var v r
			return v, x.Scan(&v.id, &v.parent)
		})
		if err != nil {
			return err
		}
		for _, e := range soon {
			if err := notify.Send(ctx, tx, notify.Event{UserID: e.parent, Type: "SUBSCRIPTION_EXPIRING", Category: "PAYMENT", Title: "Langganan segera berakhir",
				Body: "Langganan Anda berakhir dalam 3 hari.", DeepLink: "subscription", DedupeKey: "sub-expiring:" + e.id.String()}); err != nil {
				return err
			}
		}
		return nil
	})
}

// ReconcilePayments re-checks pending payments older than 15 minutes with Midtrans's Status API.
func (s *Server) ReconcilePayments(ctx context.Context) error {
	if s.Pay == nil || !s.Pay.Configured() {
		return nil
	}
	// PENDING orders, plus orders closed locally (CANCELLED/EXPIRED) that had a live Snap checkout
	// within the last 24 h, so a late capture is not missed if its webhook never arrives (review F-09).
	rows, err := s.DB.Pool.Query(ctx, `SELECT o.order_code FROM orders o JOIN payments p ON p.order_id=o.id
		WHERE (o.status='PENDING' AND o.created_at < now() - interval '15 minutes')
		   OR (o.status IN ('CANCELLED','EXPIRED') AND p.snap_token IS NOT NULL AND o.updated_at > now() - interval '24 hours')
		ORDER BY o.updated_at LIMIT 50`)
	if err != nil {
		return err
	}
	codes, err := pgx.CollectRows(rows, pgx.RowTo[string])
	if err != nil {
		return err
	}
	for _, code := range codes {
		if err := s.syncOrder(ctx, code); err != nil {
			s.Log.Warn("reconcile order", "order_code", code, "err", err)
		}
	}
	return nil
}

// ConsultationReminders notifies parent and teacher once, about 24h before a confirmed session.
func (s *Server) ConsultationReminders(ctx context.Context) error {
	return s.DB.Tx(ctx, func(tx pgx.Tx) error {
		rows, err := tx.Query(ctx, `UPDATE consultation_bookings SET reminder_sent_at=now() WHERE status='CONFIRMED' AND reminder_sent_at IS NULL
			AND start_at > now() AND start_at <= now() + interval '24 hours' RETURNING id, parent_id, teacher_id, start_at`)
		if err != nil {
			return err
		}
		type r struct {
			id, parent, teacher uuid.UUID
			start               time.Time
		}
		list, err := pgx.CollectRows(rows, func(x pgx.CollectableRow) (r, error) {
			var v r
			return v, x.Scan(&v.id, &v.parent, &v.teacher, &v.start)
		})
		if err != nil {
			return err
		}
		for _, b := range list {
			key := "reminder:" + b.id.String() + ":" + b.start.Format(time.RFC3339)
			body := "Pengingat: konsultasi pada " + fmtWIB(b.start) + "."
			if err := notify.Send(ctx, tx, notify.Event{UserID: b.parent, Type: "BOOKING_REMINDER", Category: "CONSULTATION", Title: "Konsultasi besok",
				Body: body, DeepLink: "bookings/" + b.id.String(), DedupeKey: key}); err != nil {
				return err
			}
			if err := notify.Send(ctx, tx, notify.Event{UserID: b.teacher, Type: "BOOKING_REMINDER", Category: "CONSULTATION", Title: "Konsultasi besok",
				Body: body, DeepLink: "/teacher/consultations?booking=" + b.id.String(), DedupeKey: key}); err != nil {
				return err
			}
		}
		return nil
	})
}
