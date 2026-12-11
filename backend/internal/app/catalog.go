package app

import (
	"context"
	"encoding/json"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/platform"
)

// ---------- categories ----------

type CategoryDTO struct {
	ID        uuid.UUID `json:"id"`
	Type      string    `json:"type"`
	Code      *string   `json:"code"`
	Name      string    `json:"name"`
	Slug      string    `json:"slug"`
	SortOrder int       `json:"sort_order"`
	IsActive  bool      `json:"is_active"`
}

const categoryCols = `id, type, code, name, slug, sort_order, is_active`

func scanCategory(r pgx.CollectableRow) (CategoryDTO, error) {
	var c CategoryDTO
	return c, r.Scan(&c.ID, &c.Type, &c.Code, &c.Name, &c.Slug, &c.SortOrder, &c.IsActive)
}

func (s *Server) loadCategories(ctx context.Context, typ string, activeOnly bool) ([]CategoryDTO, error) {
	rows, err := s.DB.Pool.Query(ctx, `SELECT `+categoryCols+` FROM categories WHERE ($1='' OR type=$1) AND (NOT $2 OR is_active) ORDER BY type, sort_order, name`, typ, activeOnly)
	if err != nil {
		return nil, err
	}
	return pgx.CollectRows(rows, scanCategory)
}

func (s *Server) publicCategories(c *gin.Context) {
	typ := c.DefaultQuery("type", "MARKETPLACE")
	if typ != "MARKETPLACE" && typ != "LEARNING" {
		httpx.Fail(c, httpx.Field("type", "harus MARKETPLACE atau LEARNING"))
		return
	}
	ctx := c.Request.Context()
	out, err := platform.Remember(ctx, s.Cache, platform.KeyCategories(typ), platform.TTLCategories, func() ([]CategoryDTO, error) {
		return s.loadCategories(ctx, typ, true)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func (s *Server) learningCategories(c *gin.Context) {
	ctx := c.Request.Context()
	out, err := platform.Remember(ctx, s.Cache, platform.KeyLearningCategories(), platform.TTLCategories, func() ([]CategoryDTO, error) {
		return s.loadCategories(ctx, "LEARNING", true)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func (s *Server) invalidateCategories(ctx context.Context) {
	s.Cache.Delete(ctx, platform.KeyCategories("MARKETPLACE"), platform.KeyCategories("LEARNING"), platform.KeyLearningCategories())
	s.Cache.DeletePrefix(ctx, platform.KeyPrefix+"learning:contents:")
	s.Cache.DeletePrefix(ctx, platform.KeyCatalogPrefix())
	s.Cache.DeletePrefix(ctx, platform.KeyPrefix+"material:")
}

func (s *Server) adminCategories(c *gin.Context) {
	out, err := s.loadCategories(c.Request.Context(), c.Query("type"), false)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

type categoryReq struct {
	Type      string  `json:"type" binding:"required,oneof=MARKETPLACE LEARNING"`
	Code      *string `json:"code" binding:"omitempty,min=2,max=30"`
	Name      string  `json:"name" binding:"required,min=2,max=80"`
	Slug      string  `json:"slug" binding:"required,min=2,max=80"`
	SortOrder int     `json:"sort_order" binding:"gte=0,lte=10000"`
	IsActive  *bool   `json:"is_active"`
}

func validSlug(s string) bool {
	for _, r := range s {
		if !(r >= 'a' && r <= 'z' || r >= '0' && r <= '9' || r == '-') {
			return false
		}
	}
	return s != ""
}

func (s *Server) adminCreateCategory(c *gin.Context) {
	var req categoryReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if !validSlug(req.Slug) {
		httpx.Fail(c, httpx.Field("slug", "hanya huruf kecil, angka, dan tanda hubung"))
		return
	}
	if req.Code != nil {
		up := strings.ToUpper(*req.Code)
		req.Code = &up
	}
	active := req.IsActive == nil || *req.IsActive
	ctx := c.Request.Context()
	var out CategoryDTO
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		rows, err := tx.Query(ctx, `INSERT INTO categories (type, code, name, slug, sort_order, is_active) VALUES ($1,$2,$3,$4,$5,$6) RETURNING `+categoryCols,
			req.Type, req.Code, req.Name, req.Slug, req.SortOrder, active)
		if err != nil {
			return err
		}
		out, err = pgx.CollectExactlyOneRow(rows, scanCategory)
		if platform.IsUniqueViolation(err, "") {
			return httpx.Conflict("CONFLICT", "Slug atau kode kategori sudah digunakan")
		}
		if err != nil {
			return err
		}
		return audit(ctx, tx, me(c).ID, "CATEGORY_CREATED", "CATEGORY", out.ID.String(), map[string]any{"name": out.Name})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateCategories(ctx)
	httpx.Created(c, out)
}

func (s *Server) adminUpdateCategory(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var req struct {
		Name      *string `json:"name" binding:"omitempty,min=2,max=80"`
		Slug      *string `json:"slug" binding:"omitempty,min=2,max=80"`
		SortOrder *int    `json:"sort_order" binding:"omitempty,gte=0,lte=10000"`
		IsActive  *bool   `json:"is_active"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if req.Slug != nil && !validSlug(*req.Slug) {
		httpx.Fail(c, httpx.Field("slug", "hanya huruf kecil, angka, dan tanda hubung"))
		return
	}
	ctx := c.Request.Context()
	var out CategoryDTO
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		rows, err := tx.Query(ctx, `UPDATE categories SET name=COALESCE($2,name), slug=COALESCE($3,slug), sort_order=COALESCE($4,sort_order),
			is_active=COALESCE($5,is_active), updated_at=now() WHERE id=$1 RETURNING `+categoryCols, id, req.Name, req.Slug, req.SortOrder, req.IsActive)
		if err != nil {
			return err
		}
		out, err = pgx.CollectExactlyOneRow(rows, scanCategory)
		if platform.IsNoRows(err) {
			return httpx.NotFound("Kategori")
		}
		if platform.IsUniqueViolation(err, "") {
			return httpx.Conflict("CONFLICT", "Slug sudah digunakan")
		}
		if err != nil {
			return err
		}
		return audit(ctx, tx, me(c).ID, "CATEGORY_UPDATED", "CATEGORY", id.String(), nil)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateCategories(ctx)
	httpx.OK(c, out)
}

func (s *Server) adminDeleteCategory(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		tag, err := tx.Exec(ctx, `DELETE FROM categories WHERE id=$1`, id)
		if platform.IsForeignKeyViolation(err) {
			return httpx.Conflict("CONFLICT", "Kategori masih digunakan; nonaktifkan saja")
		}
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return httpx.NotFound("Kategori")
		}
		return audit(ctx, tx, me(c).ID, "CATEGORY_DELETED", "CATEGORY", id.String(), nil)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateCategories(ctx)
	httpx.NoContent(c)
}

// ---------- learning content ----------

type LearningContentDTO struct {
	ID           uuid.UUID `json:"id"`
	CategoryCode string    `json:"category_code"`
	Key          string    `json:"key"`
	Display      string    `json:"display"`
	Quantity     *int      `json:"quantity"`
	Emoji        string    `json:"emoji"`
	ImageURL     *string   `json:"image_url"`
	WordID       string    `json:"word_id"`
	WordEN       string    `json:"word_en"`
	SentenceID   string    `json:"sentence_id"`
	SentenceEN   string    `json:"sentence_en"`
	AudioTextID  string    `json:"audio_text_id"`
	AudioTextEN  string    `json:"audio_text_en"`
	SortOrder    int       `json:"sort_order"`
	IsActive     bool      `json:"is_active"`
}

const lcSelect = `SELECT lc.id, c.code, lc.key, lc.display, lc.quantity, lc.emoji, lc.image_url, lc.word_id, lc.word_en,
	lc.sentence_id, lc.sentence_en, lc.audio_text_id, lc.audio_text_en, lc.sort_order, lc.is_active
	FROM learning_contents lc JOIN categories c ON c.id=lc.category_id`

func scanLC(r pgx.CollectableRow) (LearningContentDTO, error) {
	var l LearningContentDTO
	var code *string
	err := r.Scan(&l.ID, &code, &l.Key, &l.Display, &l.Quantity, &l.Emoji, &l.ImageURL, &l.WordID, &l.WordEN,
		&l.SentenceID, &l.SentenceEN, &l.AudioTextID, &l.AudioTextEN, &l.SortOrder, &l.IsActive)
	if code != nil {
		l.CategoryCode = *code
	}
	return l, err
}

var learningCodes = map[string]bool{"NUMBER": true, "LETTER": true, "VOCABULARY": true, "OBJECT": true}

func (s *Server) loadLearningContents(ctx context.Context, code string, activeOnly bool) ([]LearningContentDTO, error) {
	rows, err := s.DB.Pool.Query(ctx, lcSelect+` WHERE c.type='LEARNING' AND ($1='' OR c.code=$1) AND (NOT $2 OR (lc.is_active AND c.is_active))
		ORDER BY c.sort_order, lc.sort_order, lc.key`, code, activeOnly)
	if err != nil {
		return nil, err
	}
	return pgx.CollectRows(rows, scanLC)
}

func (s *Server) learningContents(c *gin.Context) {
	code := strings.ToUpper(c.Query("category"))
	if !learningCodes[code] {
		httpx.Fail(c, httpx.Field("category", "harus NUMBER, LETTER, VOCABULARY, atau OBJECT"))
		return
	}
	ctx := c.Request.Context()
	out, err := platform.Remember(ctx, s.Cache, platform.KeyLearningContents(code), platform.TTLLearning, func() ([]LearningContentDTO, error) {
		v, err := s.loadLearningContents(ctx, code, true)
		if v == nil {
			v = []LearningContentDTO{}
		}
		return v, err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func (s *Server) invalidateLearning(ctx context.Context) {
	s.Cache.DeletePrefix(ctx, platform.KeyPrefix+"learning:")
	s.Cache.Delete(ctx, platform.KeySimConfig())
}

func (s *Server) adminLearningContents(c *gin.Context) {
	out, err := s.loadLearningContents(c.Request.Context(), strings.ToUpper(c.Query("category")), false)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

type lcReq struct {
	CategoryCode string  `json:"category_code" binding:"required,oneof=NUMBER LETTER VOCABULARY OBJECT"`
	Key          string  `json:"key" binding:"required,min=1,max=50"`
	Display      string  `json:"display" binding:"required,min=1,max=50"`
	Quantity     *int    `json:"quantity" binding:"omitempty,gte=0,lte=100"`
	Emoji        string  `json:"emoji" binding:"max=50"`
	ImageURL     *string `json:"image_url" binding:"omitempty,url,max=500"`
	WordID       string  `json:"word_id" binding:"max=100"`
	WordEN       string  `json:"word_en" binding:"max=100"`
	SentenceID   string  `json:"sentence_id" binding:"max=300"`
	SentenceEN   string  `json:"sentence_en" binding:"max=300"`
	AudioTextID  string  `json:"audio_text_id" binding:"max=300"`
	AudioTextEN  string  `json:"audio_text_en" binding:"max=300"`
	SortOrder    int     `json:"sort_order" binding:"gte=0,lte=10000"`
	IsActive     *bool   `json:"is_active"`
}

func (s *Server) adminCreateLearningContent(c *gin.Context) {
	var req lcReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	active := req.IsActive == nil || *req.IsActive
	var id uuid.UUID
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		err := tx.QueryRow(ctx, `INSERT INTO learning_contents (category_id, key, display, quantity, emoji, image_url, word_id, word_en,
			sentence_id, sentence_en, audio_text_id, audio_text_en, sort_order, is_active)
			SELECT id,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14 FROM categories WHERE type='LEARNING' AND code=$1 RETURNING id`,
			req.CategoryCode, req.Key, req.Display, req.Quantity, req.Emoji, req.ImageURL, req.WordID, req.WordEN,
			req.SentenceID, req.SentenceEN, req.AudioTextID, req.AudioTextEN, req.SortOrder, active).Scan(&id)
		if platform.IsNoRows(err) {
			return httpx.Field("category_code", "kategori belajar tidak ditemukan")
		}
		if platform.IsUniqueViolation(err, "") {
			return httpx.Conflict("CONFLICT", "Key sudah dipakai di kategori ini")
		}
		if err != nil {
			return err
		}
		return audit(ctx, tx, me(c).ID, "LEARNING_CONTENT_CREATED", "LEARNING_CONTENT", id.String(), map[string]any{"key": req.Key})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateLearning(ctx)
	rows, _ := s.DB.Pool.Query(ctx, lcSelect+` WHERE lc.id=$1`, id)
	out, err := pgx.CollectExactlyOneRow(rows, scanLC)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.Created(c, out)
}

func (s *Server) adminUpdateLearningContent(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var req struct {
		Display     *string `json:"display" binding:"omitempty,min=1,max=50"`
		Quantity    *int    `json:"quantity" binding:"omitempty,gte=0,lte=100"`
		Emoji       *string `json:"emoji" binding:"omitempty,max=50"`
		ImageURL    *string `json:"image_url" binding:"omitempty,url,max=500"`
		WordID      *string `json:"word_id" binding:"omitempty,max=100"`
		WordEN      *string `json:"word_en" binding:"omitempty,max=100"`
		SentenceID  *string `json:"sentence_id" binding:"omitempty,max=300"`
		SentenceEN  *string `json:"sentence_en" binding:"omitempty,max=300"`
		AudioTextID *string `json:"audio_text_id" binding:"omitempty,max=300"`
		AudioTextEN *string `json:"audio_text_en" binding:"omitempty,max=300"`
		SortOrder   *int    `json:"sort_order" binding:"omitempty,gte=0,lte=10000"`
		IsActive    *bool   `json:"is_active"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		tag, err := tx.Exec(ctx, `UPDATE learning_contents SET display=COALESCE($2,display), quantity=COALESCE($3,quantity), emoji=COALESCE($4,emoji),
			image_url=COALESCE($5,image_url), word_id=COALESCE($6,word_id), word_en=COALESCE($7,word_en), sentence_id=COALESCE($8,sentence_id),
			sentence_en=COALESCE($9,sentence_en), audio_text_id=COALESCE($10,audio_text_id), audio_text_en=COALESCE($11,audio_text_en),
			sort_order=COALESCE($12,sort_order), is_active=COALESCE($13,is_active), updated_at=now() WHERE id=$1`,
			id, req.Display, req.Quantity, req.Emoji, req.ImageURL, req.WordID, req.WordEN, req.SentenceID, req.SentenceEN,
			req.AudioTextID, req.AudioTextEN, req.SortOrder, req.IsActive)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return httpx.NotFound("Konten")
		}
		return audit(ctx, tx, me(c).ID, "LEARNING_CONTENT_UPDATED", "LEARNING_CONTENT", id.String(), nil)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateLearning(ctx)
	rows, _ := s.DB.Pool.Query(ctx, lcSelect+` WHERE lc.id=$1`, id)
	out, err := pgx.CollectExactlyOneRow(rows, scanLC)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func (s *Server) adminDeleteLearningContent(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		tag, err := tx.Exec(ctx, `DELETE FROM learning_contents WHERE id=$1`, id)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return httpx.NotFound("Konten")
		}
		return audit(ctx, tx, me(c).ID, "LEARNING_CONTENT_DELETED", "LEARNING_CONTENT", id.String(), nil)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateLearning(ctx)
	httpx.NoContent(c)
}

// ---------- subscription plans ----------

type PlanDTO struct {
	ID           uuid.UUID `json:"id"`
	Name         string    `json:"name"`
	Description  string    `json:"description"`
	Price        int64     `json:"price"`
	DurationDays int       `json:"duration_days"`
	Benefits     []string  `json:"benefits"`
	IsActive     bool      `json:"is_active"`
	// Access is what the plan opens (ADR 0024): MATERIALS, AI or ALL.
	Access string `json:"access"`
}

const planCols = `id, name, description, price, duration_days, benefits, is_active, access`

// planOrder lists plans by price, then materials, AI, all (equal prices stay in a fixed order).
const planOrder = `price, CASE access WHEN 'MATERIALS' THEN 0 WHEN 'AI' THEN 1 ELSE 2 END, created_at`

func scanPlan(r pgx.CollectableRow) (PlanDTO, error) {
	var p PlanDTO
	return p, r.Scan(&p.ID, &p.Name, &p.Description, &p.Price, &p.DurationDays, &p.Benefits, &p.IsActive, &p.Access)
}

func (s *Server) publicPlans(c *gin.Context) {
	ctx := c.Request.Context()
	out, err := platform.Remember(ctx, s.Cache, platform.KeyPlans(), platform.TTLPlans, func() ([]PlanDTO, error) {
		rows, err := s.DB.Pool.Query(ctx, `SELECT `+planCols+` FROM subscription_plans WHERE is_active ORDER BY `+planOrder)
		if err != nil {
			return nil, err
		}
		v, err := pgx.CollectRows(rows, scanPlan)
		if v == nil {
			v = []PlanDTO{}
		}
		return v, err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func (s *Server) adminPlans(c *gin.Context) {
	rows, err := s.DB.Pool.Query(c.Request.Context(), `SELECT `+planCols+` FROM subscription_plans ORDER BY is_active DESC, `+planOrder)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := pgx.CollectRows(rows, scanPlan)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

type planReq struct {
	Name         *string  `json:"name" binding:"omitempty,min=2,max=80"`
	Description  *string  `json:"description" binding:"omitempty,max=2000"`
	Price        *int64   `json:"price" binding:"omitempty,gte=1000,lte=10000000"`
	DurationDays *int     `json:"duration_days" binding:"omitempty,gte=1,lte=730"`
	Benefits     []string `json:"benefits" binding:"max=20,dive,min=2,max=200"`
	IsActive     *bool    `json:"is_active"`
	Access       *string  `json:"access" binding:"omitempty,oneof=MATERIALS AI ALL"`
}

func (s *Server) adminCreatePlan(c *gin.Context) {
	var req planReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if req.Name == nil || req.Price == nil || req.DurationDays == nil {
		httpx.Fail(c, httpx.Validation(map[string]string{"name": "wajib diisi", "price": "wajib diisi", "duration_days": "wajib diisi"}))
		return
	}
	if req.Benefits == nil {
		req.Benefits = []string{}
	}
	desc := ""
	if req.Description != nil {
		desc = *req.Description
	}
	active := req.IsActive == nil || *req.IsActive
	access := "MATERIALS"
	if req.Access != nil {
		access = *req.Access
	}
	ctx := c.Request.Context()
	var out PlanDTO
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		rows, err := tx.Query(ctx, `INSERT INTO subscription_plans (name, description, price, duration_days, benefits, is_active, access) VALUES ($1,$2,$3,$4,$5,$6,$7) RETURNING `+planCols,
			*req.Name, desc, *req.Price, *req.DurationDays, req.Benefits, active, access)
		if err != nil {
			return err
		}
		if out, err = pgx.CollectExactlyOneRow(rows, scanPlan); err != nil {
			return err
		}
		return audit(ctx, tx, me(c).ID, "PLAN_CREATED", "SUBSCRIPTION_PLAN", out.ID.String(), map[string]any{"price": out.Price, "access": out.Access})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeyPlans())
	httpx.Created(c, out)
}

func (s *Server) adminUpdatePlan(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var req planReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var out PlanDTO
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		rows, err := tx.Query(ctx, `UPDATE subscription_plans SET name=COALESCE($2,name), description=COALESCE($3,description), price=COALESCE($4,price),
			duration_days=COALESCE($5,duration_days), benefits=COALESCE($6,benefits), is_active=COALESCE($7,is_active), access=COALESCE($8,access), updated_at=now()
			WHERE id=$1 RETURNING `+planCols, id, req.Name, req.Description, req.Price, req.DurationDays, req.Benefits, req.IsActive, req.Access)
		if err != nil {
			return err
		}
		out, err = pgx.CollectExactlyOneRow(rows, scanPlan)
		if platform.IsNoRows(err) {
			return httpx.NotFound("Paket")
		}
		if err != nil {
			return err
		}
		return audit(ctx, tx, me(c).ID, "PLAN_UPDATED", "SUBSCRIPTION_PLAN", id.String(), map[string]any{"price": out.Price, "is_active": out.IsActive, "access": out.Access})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeyPlans())
	httpx.OK(c, out)
}

// ---------- platform settings ----------

var settingKeys = []string{"commission_rate_bps", "booking_hold_minutes", "gesture_simulation_enabled", "object_simulation_enabled"}

func (s *Server) loadSettings(ctx context.Context) (map[string]any, error) {
	rows, err := s.DB.Pool.Query(ctx, `SELECT key, value FROM platform_settings`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := map[string]any{}
	for rows.Next() {
		var k string
		var v json.RawMessage
		if err := rows.Scan(&k, &v); err != nil {
			return nil, err
		}
		var x any
		_ = json.Unmarshal(v, &x)
		out[k] = x
	}
	return out, rows.Err()
}

func (s *Server) adminGetSettings(c *gin.Context) {
	out, err := s.loadSettings(c.Request.Context())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func (s *Server) adminPutSettings(c *gin.Context) {
	var req struct {
		CommissionRateBps        *int  `json:"commission_rate_bps" binding:"omitempty,gte=0,lte=5000"`
		BookingHoldMinutes       *int  `json:"booking_hold_minutes" binding:"omitempty,gte=10,lte=1440"`
		GestureSimulationEnabled *bool `json:"gesture_simulation_enabled"`
		ObjectSimulationEnabled  *bool `json:"object_simulation_enabled"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	vals := map[string]any{}
	if req.CommissionRateBps != nil {
		vals["commission_rate_bps"] = *req.CommissionRateBps
	}
	if req.BookingHoldMinutes != nil {
		vals["booking_hold_minutes"] = *req.BookingHoldMinutes
	}
	if req.GestureSimulationEnabled != nil {
		vals["gesture_simulation_enabled"] = *req.GestureSimulationEnabled
	}
	if req.ObjectSimulationEnabled != nil {
		vals["object_simulation_enabled"] = *req.ObjectSimulationEnabled
	}
	ctx := c.Request.Context()
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		for k, v := range vals {
			b, _ := json.Marshal(v)
			if _, err := tx.Exec(ctx, `INSERT INTO platform_settings (key, value, updated_by, updated_at) VALUES ($1,$2,$3,now())
				ON CONFLICT (key) DO UPDATE SET value=EXCLUDED.value, updated_by=EXCLUDED.updated_by, updated_at=now()`, k, b, me(c).ID); err != nil {
				return err
			}
		}
		return audit(ctx, tx, me(c).ID, "SETTINGS_UPDATED", "SETTINGS", "platform", vals)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeySimConfig())
	s.adminGetSettings(c)
}

func (s *Server) adminIntegrations(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 2*time.Second)
	defer cancel()
	mongo := "not_configured"
	if s.Learning != nil {
		mongo = "up"
		if s.Learning.Ping(ctx) != nil {
			mongo = "down"
		}
	}
	redis := "not_configured"
	if s.Cache.Enabled() {
		redis = "up"
		if s.Cache.Ping(ctx) != nil {
			redis = "down"
		}
	}
	httpx.OK(c, gin.H{
		"midtrans": gin.H{"configured": s.Pay != nil && s.Pay.Configured(), "is_production": s.Pay != nil && s.Pay.IsProduction()},
		"fcm":      gin.H{"configured": s.Pusher != nil && s.Pusher.Configured()},
		"email":    gin.H{"configured": s.emailConfigured()}, // TT-034: SMTP configured (never returns credentials)
		"video":    gin.H{"configured": s.videoConfigured()}, // TT-048: LiveKit configured (never returns the key or secret)
		"redis":    redis,
		"mongo":    mongo,
	})
}
