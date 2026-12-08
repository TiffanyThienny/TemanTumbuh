package app

import (
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/platform"
)

// ---------- plan access and the AI trial (ADR 0024) ----------

// aiTrialDays is the length of the one free trial of the AI features per Parent account.
const aiTrialDays = 3

// AccessDTO says what the Parent can open now. Computed from PostgreSQL on every request, never cached.
type AccessDTO struct {
	Materials bool `json:"materials"`
	AI        bool `json:"ai"`
	// AISource is SUBSCRIPTION, TRIAL or null.
	AISource         *string    `json:"ai_source"`
	AITrialEndsAt    *time.Time `json:"ai_trial_ends_at"`
	AITrialAvailable bool       `json:"ai_trial_available"`
	// Subscriptions are the active ones (any plan), latest end first.
	Subscriptions []SubscriptionDTO `json:"subscriptions"`
}

func (s *Server) loadAccess(c *gin.Context, q platform.Querier, parentID uuid.UUID) (*AccessDTO, error) {
	ctx := c.Request.Context()
	out := &AccessDTO{Subscriptions: []SubscriptionDTO{}}
	var err error
	if out.Materials, err = s.hasPlanAccess(ctx, q, parentID, "MATERIALS"); err != nil {
		return nil, err
	}
	aiSub, err := s.hasPlanAccess(ctx, q, parentID, "AI")
	if err != nil {
		return nil, err
	}
	var trialActive bool
	if err := q.QueryRow(ctx, `SELECT ai_trial_ends_at, COALESCE(ai_trial_ends_at > now(), false) FROM users WHERE id=$1`, parentID).
		Scan(&out.AITrialEndsAt, &trialActive); err != nil {
		return nil, err
	}
	out.AITrialAvailable = out.AITrialEndsAt == nil
	switch {
	case aiSub:
		src := "SUBSCRIPTION"
		out.AI, out.AISource = true, &src
	case trialActive:
		src := "TRIAL"
		out.AI, out.AISource = true, &src
	}
	rows, err := q.Query(ctx, subSelect+` WHERE s.parent_id=$1 AND s.status='ACTIVE' AND s.starts_at<=now() AND s.ends_at>now() ORDER BY s.ends_at DESC`, parentID)
	if err != nil {
		return nil, err
	}
	subs, err := pgx.CollectRows(rows, scanSub)
	if err != nil {
		return nil, err
	}
	if subs != nil {
		out.Subscriptions = subs
	}
	return out, nil
}

// myAccess: GET /me/access (Parent).
func (s *Server) myAccess(c *gin.Context) {
	out, err := s.loadAccess(c, s.DB.Pool, me(c).ID)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	c.Header("Cache-Control", "no-store")
	httpx.OK(c, out)
}

// startAITrial: POST /me/ai-trial (Parent). Starts the one 3-day trial; a second start is 409 TRIAL_USED.
func (s *Server) startAITrial(c *gin.Context) {
	ctx := c.Request.Context()
	pid := me(c).ID
	var out *AccessDTO
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		tag, err := tx.Exec(ctx, `UPDATE users SET ai_trial_ends_at = now() + make_interval(days => $2), updated_at=now()
			WHERE id=$1 AND ai_trial_ends_at IS NULL`, pid, aiTrialDays)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return httpx.E(409, "TRIAL_USED", "Masa coba gratis sudah pernah dipakai. Pilih paket Main Ajaib atau Tumbuh Lengkap untuk melanjutkan.")
		}
		if out, err = s.loadAccess(c, tx, pid); err != nil {
			return err
		}
		return audit(ctx, tx, pid, "AI_TRIAL_STARTED", "USER", pid.String(), map[string]any{"days": aiTrialDays})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	c.Header("Cache-Control", "no-store")
	httpx.OK(c, out)
}
