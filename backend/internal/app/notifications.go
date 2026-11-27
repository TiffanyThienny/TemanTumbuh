package app

import (
	"encoding/json"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/notify"
)

type NotificationDTO struct {
	ID        uuid.UUID       `json:"id"`
	Type      string          `json:"type"`
	Category  string          `json:"category"`
	Title     string          `json:"title"`
	Body      string          `json:"body"`
	DeepLink  string          `json:"deep_link"`
	Data      json.RawMessage `json:"data"`
	ReadAt    *time.Time      `json:"read_at"`
	CreatedAt time.Time       `json:"created_at"`
}

func (s *Server) listNotifications(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	unread := c.Query("unread_only") == "true"
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM notifications WHERE user_id=$1 AND (NOT $2 OR read_at IS NULL)`, me(c).ID, unread).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT id, type, category, title, body, deep_link, data, read_at, created_at FROM notifications
		WHERE user_id=$1 AND (NOT $2 OR read_at IS NULL) ORDER BY created_at DESC, id LIMIT $3 OFFSET $4`, me(c).ID, unread, pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (NotificationDTO, error) {
		var n NotificationDTO
		return n, r.Scan(&n.ID, &n.Type, &n.Category, &n.Title, &n.Body, &n.DeepLink, &n.Data, &n.ReadAt, &n.CreatedAt)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	c.Header("Cache-Control", "no-store")
	httpx.List(c, out, pg, total)
}

func (s *Server) unreadCount(c *gin.Context) {
	var n int
	if err := s.DB.Pool.QueryRow(c.Request.Context(), `SELECT count(*) FROM notifications WHERE user_id=$1 AND read_at IS NULL`, me(c).ID).Scan(&n); err != nil {
		httpx.Fail(c, err)
		return
	}
	c.Header("Cache-Control", "no-store")
	httpx.OK(c, gin.H{"count": n})
}

func (s *Server) readNotification(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	tag, err := s.DB.Pool.Exec(c.Request.Context(), `UPDATE notifications SET read_at=COALESCE(read_at, now()) WHERE id=$1 AND user_id=$2`, id, me(c).ID)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if tag.RowsAffected() == 0 {
		httpx.Fail(c, httpx.NotFound("Notifikasi"))
		return
	}
	httpx.NoContent(c)
}

func (s *Server) readAll(c *gin.Context) {
	tag, err := s.DB.Pool.Exec(c.Request.Context(), `UPDATE notifications SET read_at=now() WHERE user_id=$1 AND read_at IS NULL`, me(c).ID)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"updated": tag.RowsAffected()})
}

var notificationCategories = []string{"PAYMENT", "CONSULTATION", "MATERIAL", "ACCOUNT", "EARNINGS", "ADMIN", "ANNOUNCEMENT"}

type prefItem struct {
	Category     string `json:"category" binding:"required,oneof=PAYMENT CONSULTATION MATERIAL ACCOUNT EARNINGS ADMIN ANNOUNCEMENT"`
	PushEnabled  bool   `json:"push_enabled"`
	EmailEnabled bool   `json:"email_enabled"`
}

func (s *Server) getPreferences(c *gin.Context) {
	rows, err := s.DB.Pool.Query(c.Request.Context(), `SELECT category, push_enabled, email_enabled FROM notification_preferences WHERE user_id=$1`, me(c).ID)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	saved, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (prefItem, error) {
		var p prefItem
		return p, r.Scan(&p.Category, &p.PushEnabled, &p.EmailEnabled)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	by := map[string]prefItem{}
	for _, p := range saved {
		by[p.Category] = p
	}
	out := make([]prefItem, 0, len(notificationCategories))
	for _, cat := range notificationCategories {
		p, ok := by[cat]
		if !ok {
			p = prefItem{Category: cat, PushEnabled: true}
		}
		out = append(out, p)
	}
	httpx.OK(c, gin.H{"items": out, "email_available": false})
}

func (s *Server) putPreferences(c *gin.Context) {
	var req struct {
		Items []prefItem `json:"items" binding:"required,max=10,dive"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		for _, p := range req.Items {
			if _, err := tx.Exec(ctx, `INSERT INTO notification_preferences (user_id, category, push_enabled, email_enabled) VALUES ($1,$2,$3,$4)
				ON CONFLICT (user_id, category) DO UPDATE SET push_enabled=EXCLUDED.push_enabled, email_enabled=EXCLUDED.email_enabled`,
				me(c).ID, p.Category, p.PushEnabled, p.EmailEnabled); err != nil {
				return err
			}
		}
		return nil
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.getPreferences(c)
}

func (s *Server) registerDevice(c *gin.Context) {
	var req struct {
		Token    string `json:"token" binding:"required,min=20,max=4096"`
		Platform string `json:"platform" binding:"required,oneof=ANDROID"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	// Upsert re-associates a token to the current user (device changed hands / re-login).
	if _, err := s.DB.Pool.Exec(c.Request.Context(), `INSERT INTO device_tokens (user_id, token, platform) VALUES ($1,$2,$3)
		ON CONFLICT (token) DO UPDATE SET user_id=EXCLUDED.user_id, platform=EXCLUDED.platform, last_seen_at=now()`, me(c).ID, req.Token, req.Platform); err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.NoContent(c)
}

func (s *Server) deleteDevice(c *gin.Context) {
	if _, err := s.DB.Pool.Exec(c.Request.Context(), `DELETE FROM device_tokens WHERE token=$1 AND user_id=$2`, c.Param("token"), me(c).ID); err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.NoContent(c)
}

func (s *Server) createReport(c *gin.Context) {
	var req struct {
		TargetType string     `json:"target_type" binding:"required,oneof=MATERIAL BOOKING USER SIMULATION"`
		TargetID   *uuid.UUID `json:"target_id"`
		Reason     string     `json:"reason" binding:"required,min=5,max=1000"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var id uuid.UUID
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		if err := tx.QueryRow(ctx, `INSERT INTO user_reports (reporter_id, target_type, target_id, reason) VALUES ($1,$2,$3,$4) RETURNING id`,
			me(c).ID, req.TargetType, req.TargetID, req.Reason).Scan(&id); err != nil {
			return err
		}
		return notify.SendToAdmins(ctx, tx, notify.Event{Type: "USER_REPORT", Category: "ADMIN", Title: "Laporan baru (" + req.TargetType + ")",
			Body: req.Reason, DeepLink: "/admin/reports", DedupeKey: "report:" + id.String()})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.Created(c, gin.H{"id": id, "status": "OPEN"})
}
