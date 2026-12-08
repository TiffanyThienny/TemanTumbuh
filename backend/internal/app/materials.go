package app

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"strconv"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/platform"
)

type MaterialAccess struct {
	Owned           bool `json:"owned"`
	ViaSubscription bool `json:"via_subscription"`
	CanDownload     bool `json:"can_download"`
}

type teacherRef struct {
	ID       uuid.UUID `json:"id"`
	Name     string    `json:"name"`
	PhotoURL *string   `json:"photo_url"`
}

type MaterialDTO struct {
	ID                   uuid.UUID       `json:"id"`
	Teacher              teacherRef      `json:"teacher"`
	Category             CategoryDTO     `json:"category"`
	Title                string          `json:"title"`
	Description          string          `json:"description"`
	Language             string          `json:"language"`
	MaterialType         string          `json:"material_type"`
	Price                int64           `json:"price"`
	SubscriptionEligible bool            `json:"subscription_eligible"`
	Status               string          `json:"status"`
	Featured             bool            `json:"featured"`
	CoverURL             *string         `json:"cover_url"`
	HasPreview           bool            `json:"has_preview"`
	RejectionReason      *string         `json:"rejection_reason,omitempty"`
	SalesCount           int             `json:"sales_count"`
	CreatedAt            time.Time       `json:"created_at"`
	UpdatedAt            time.Time       `json:"updated_at"`
	Access               *MaterialAccess `json:"access,omitempty"`
}

const materialSelect = `SELECT m.id, m.teacher_id, u.name, tp.photo_key, c.id, c.type, c.code, c.name, c.slug, c.sort_order, c.is_active,
	m.title, m.description, m.language, m.material_type, m.price, m.subscription_eligible, m.status, m.featured,
	(SELECT storage_key FROM material_files f WHERE f.material_id=m.id AND f.kind='COVER'),
	EXISTS(SELECT 1 FROM material_files f WHERE f.material_id=m.id AND f.kind='PREVIEW'),
	m.rejection_reason, m.sales_count, m.created_at, m.updated_at
	FROM materials m JOIN users u ON u.id=m.teacher_id LEFT JOIN teacher_profiles tp ON tp.user_id=m.teacher_id
	JOIN categories c ON c.id=m.category_id`

func (s *Server) scanMaterial(r pgx.Row) (*MaterialDTO, error) {
	m := &MaterialDTO{}
	var photo, cover *string
	err := r.Scan(&m.ID, &m.Teacher.ID, &m.Teacher.Name, &photo, &m.Category.ID, &m.Category.Type, &m.Category.Code, &m.Category.Name,
		&m.Category.Slug, &m.Category.SortOrder, &m.Category.IsActive, &m.Title, &m.Description, &m.Language, &m.MaterialType, &m.Price,
		&m.SubscriptionEligible, &m.Status, &m.Featured, &cover, &m.HasPreview, &m.RejectionReason, &m.SalesCount, &m.CreatedAt, &m.UpdatedAt)
	m.Teacher.PhotoURL, m.CoverURL = s.publicURL(photo), s.publicURL(cover)
	return m, err
}

func (s *Server) queryMaterials(ctx context.Context, q platform.Querier, sql string, args ...any) ([]*MaterialDTO, error) {
	rows, err := q.Query(ctx, sql, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []*MaterialDTO{}
	for rows.Next() {
		m, err := s.scanMaterial(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, m)
	}
	return out, rows.Err()
}

func (s *Server) getMaterial(ctx context.Context, q platform.Querier, id uuid.UUID) (*MaterialDTO, error) {
	m, err := s.scanMaterial(q.QueryRow(ctx, materialSelect+` WHERE m.id=$1`, id))
	if platform.IsNoRows(err) {
		return nil, httpx.NotFound("Materi")
	}
	return m, err
}

// hasActiveSubscription reads PostgreSQL directly (never cache): subscription validity is authoritative.
// Any plan counts (used for the extra child profiles of ADR 0018).
func (s *Server) hasActiveSubscription(ctx context.Context, q platform.Querier, parentID uuid.UUID) (bool, error) {
	var ok bool
	err := q.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM subscriptions WHERE parent_id=$1 AND status='ACTIVE' AND starts_at<=now() AND ends_at>now())`, parentID).Scan(&ok)
	return ok, err
}

// hasPlanAccess reports an active subscription whose plan opens [access] ("MATERIALS" or "AI"); an
// ALL plan opens both (ADR 0024). Read from PostgreSQL, never cached.
func (s *Server) hasPlanAccess(ctx context.Context, q platform.Querier, parentID uuid.UUID, access string) (bool, error) {
	var ok bool
	err := q.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM subscriptions s JOIN subscription_plans p ON p.id=s.plan_id
		WHERE s.parent_id=$1 AND s.status='ACTIVE' AND s.starts_at<=now() AND s.ends_at>now() AND p.access IN ($2,'ALL'))`, parentID, access).Scan(&ok)
	return ok, err
}

// hasMaterialsSubscription: subscription materials open only with a MATERIALS or ALL plan (ADR 0024).
func (s *Server) hasMaterialsSubscription(ctx context.Context, q platform.Querier, parentID uuid.UUID) (bool, error) {
	return s.hasPlanAccess(ctx, q, parentID, "MATERIALS")
}

// materialAccess computes entitlement from PostgreSQL for each material id.
func (s *Server) materialAccess(ctx context.Context, parentID uuid.UUID, ms []*MaterialDTO) error {
	if len(ms) == 0 {
		return nil
	}
	sub, err := s.hasMaterialsSubscription(ctx, s.DB.Pool, parentID)
	if err != nil {
		return err
	}
	ids := make([]uuid.UUID, len(ms))
	for i, m := range ms {
		ids[i] = m.ID
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT material_id FROM entitlements WHERE parent_id=$1 AND material_id = ANY($2) AND revoked_at IS NULL`, parentID, ids)
	if err != nil {
		return err
	}
	owned, err := pgx.CollectRows(rows, pgx.RowTo[uuid.UUID])
	if err != nil {
		return err
	}
	set := map[uuid.UUID]bool{}
	for _, id := range owned {
		set[id] = true
	}
	for _, m := range ms {
		a := &MaterialAccess{Owned: set[m.ID], ViaSubscription: sub && m.SubscriptionEligible && m.Status == "APPROVED"}
		a.CanDownload = a.Owned || a.ViaSubscription
		m.Access = a
	}
	return nil
}

// ---------- public catalog ----------

type catalogPage struct {
	Items []*MaterialDTO `json:"items"`
	Total int            `json:"total"`
}

func (s *Server) publicMaterials(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	q := strings.TrimSpace(c.Query("q"))
	cat, teacher := c.Query("category_id"), c.Query("teacher_id")
	for k, v := range map[string]string{"category_id": cat, "teacher_id": teacher} {
		if v != "" {
			if _, err := uuid.Parse(v); err != nil {
				httpx.Fail(c, httpx.Field(k, "ID tidak valid"))
				return
			}
		}
	}
	minP, _ := strconv.ParseInt(c.DefaultQuery("min_price", "0"), 10, 64)
	maxP, _ := strconv.ParseInt(c.DefaultQuery("max_price", "0"), 10, 64)
	subOnly := c.Query("subscription_eligible") == "true"
	featured := c.Query("featured") == "true"
	order := map[string]string{"newest": "m.published_at DESC NULLS LAST", "price_asc": "m.price ASC", "price_desc": "m.price DESC",
		"popular": "m.sales_count DESC"}[c.DefaultQuery("sort", "newest")]
	if order == "" {
		httpx.Fail(c, httpx.Field("sort", "harus newest, price_asc, price_desc, atau popular"))
		return
	}
	keyRaw := fmt.Sprintf("%s|%s|%s|%d|%d|%t|%t|%s|%d|%d", q, cat, teacher, minP, maxP, subOnly, featured, order, pg.Page, pg.Size)
	h := sha256.Sum256([]byte(keyRaw))
	key := platform.KeyCatalogPrefix() + hex.EncodeToString(h[:12])
	page, err := platform.Remember(ctx, s.Cache, key, platform.TTLCatalog, func() (*catalogPage, error) {
		where := ` WHERE m.status='APPROVED' AND u.status='ACTIVE' AND c.is_active
			AND ($1='' OR m.title ILIKE '%'||$1||'%' OR m.description ILIKE '%'||$1||'%')
			AND ($2='' OR m.category_id::text=$2) AND ($3='' OR m.teacher_id::text=$3)
			AND ($4=0 OR m.price >= $4) AND ($5=0 OR m.price <= $5) AND (NOT $6 OR m.subscription_eligible) AND (NOT $7 OR m.featured)`
		args := []any{q, cat, teacher, minP, maxP, subOnly, featured}
		var total int
		if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM materials m JOIN users u ON u.id=m.teacher_id JOIN categories c ON c.id=m.category_id`+where, args...).Scan(&total); err != nil {
			return nil, err
		}
		items, err := s.queryMaterials(ctx, s.DB.Pool, materialSelect+where+` ORDER BY `+order+`, m.id LIMIT $8 OFFSET $9`, append(args, pg.Size, pg.Offset())...)
		if err != nil {
			return nil, err
		}
		for _, m := range items {
			m.RejectionReason = nil
		}
		return &catalogPage{Items: items, Total: total}, nil
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if p := me(c); p != nil && p.Role == auth.RoleParent {
		if err := s.materialAccess(ctx, p.ID, page.Items); err != nil {
			httpx.Fail(c, err)
			return
		}
	}
	httpx.List(c, page.Items, pg, page.Total)
}

func (s *Server) materialDetail(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	p := me(c)
	var m *MaterialDTO
	if p != nil && (p.Role == auth.RoleAdmin || p.Role == auth.RoleTeacher) {
		m, err = s.getMaterial(ctx, s.DB.Pool, id)
		if err == nil && m.Status != "APPROVED" && p.Role == auth.RoleTeacher && m.Teacher.ID != p.ID {
			err = httpx.NotFound("Materi")
		}
	} else {
		m, err = platform.Remember(ctx, s.Cache, platform.KeyMaterial(id.String()), platform.TTLCatalog, func() (*MaterialDTO, error) {
			m, err := s.getMaterial(ctx, s.DB.Pool, id)
			if err != nil {
				return nil, err
			}
			if m.Status != "APPROVED" {
				return nil, httpx.NotFound("Materi")
			}
			m.RejectionReason = nil
			return m, nil
		})
		if err == nil && p != nil && p.Role == auth.RoleParent {
			err = s.materialAccess(ctx, p.ID, []*MaterialDTO{m})
		}
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, m)
}

func (s *Server) materialPreview(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var key, mt, name string
	err = s.DB.Pool.QueryRow(c.Request.Context(), `SELECT f.storage_key, f.mime_type, f.original_name FROM material_files f JOIN materials m ON m.id=f.material_id
		WHERE m.id=$1 AND m.status='APPROVED' AND f.kind='PREVIEW'`, id).Scan(&key, &mt, &name)
	if err != nil {
		httpx.Fail(c, httpx.NotFound("Pratinjau"))
		return
	}
	s.streamFile(c, key, mt, name, true)
}

func (s *Server) materialDownload(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	p := me(c)
	var (
		key, mt, name, status string
		teacherID             uuid.UUID
		subEligible           bool
	)
	err = s.DB.Pool.QueryRow(ctx, `SELECT f.storage_key, f.mime_type, f.original_name, m.status, m.teacher_id, m.subscription_eligible
		FROM materials m JOIN material_files f ON f.material_id=m.id AND f.kind='MAIN' WHERE m.id=$1`, id).
		Scan(&key, &mt, &name, &status, &teacherID, &subEligible)
	if platform.IsNoRows(err) {
		httpx.Fail(c, httpx.NotFound("File materi"))
		return
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	allowed := false
	switch p.Role {
	case auth.RoleAdmin:
		allowed = true
	case auth.RoleTeacher:
		allowed = teacherID == p.ID
	case auth.RoleParent:
		var owned bool
		if err := s.DB.Pool.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM entitlements WHERE parent_id=$1 AND material_id=$2 AND revoked_at IS NULL)`, p.ID, id).Scan(&owned); err != nil {
			httpx.Fail(c, err)
			return
		}
		allowed = owned
		if !allowed && subEligible && status == "APPROVED" {
			if allowed, err = s.hasMaterialsSubscription(ctx, s.DB.Pool, p.ID); err != nil {
				httpx.Fail(c, err)
				return
			}
		}
	}
	if !allowed {
		httpx.Fail(c, httpx.Forbidden("Anda belum memiliki akses ke materi ini"))
		return
	}
	s.streamFile(c, key, mt, name, false)
}

func (s *Server) invalidateMaterial(ctx context.Context, id uuid.UUID) {
	s.Cache.Delete(ctx, platform.KeyMaterial(id.String()))
	s.Cache.DeletePrefix(ctx, platform.KeyCatalogPrefix())
}

// ---------- teacher ----------

func (s *Server) teacherMaterials(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	where := ` WHERE m.teacher_id=$1 AND ($2='' OR m.status=$2) AND ($3='' OR m.title ILIKE '%'||$3||'%')`
	args := []any{me(c).ID, c.Query("status"), c.Query("q")}
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM materials m`+where, args...).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	items, err := s.queryMaterials(ctx, s.DB.Pool, materialSelect+where+` ORDER BY m.updated_at DESC LIMIT $4 OFFSET $5`, append(args, pg.Size, pg.Offset())...)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, items, pg, total)
}

// ownedMaterial locks and returns a teacher's material row (status) for a state change.
func ownedMaterialStatus(ctx context.Context, tx pgx.Tx, id, teacherID uuid.UUID) (string, error) {
	var status string
	var owner uuid.UUID
	err := tx.QueryRow(ctx, `SELECT status, teacher_id FROM materials WHERE id=$1 FOR UPDATE`, id).Scan(&status, &owner)
	if platform.IsNoRows(err) || (err == nil && owner != teacherID) {
		return "", httpx.NotFound("Materi")
	}
	return status, err
}

var editableStatuses = map[string]bool{"DRAFT": true, "REJECTED": true, "UNPUBLISHED": true}

type materialReq struct {
	Title                *string    `json:"title" binding:"omitempty,min=3,max=150"`
	Description          *string    `json:"description" binding:"omitempty,max=5000"`
	CategoryID           *uuid.UUID `json:"category_id"`
	Language             *string    `json:"language" binding:"omitempty,oneof=id en"`
	MaterialType         *string    `json:"material_type" binding:"omitempty,oneof=PDF VIDEO AUDIO IMAGE WORKSHEET"`
	Price                *int64     `json:"price" binding:"omitempty,gte=0,lte=10000000"`
	SubscriptionEligible *bool      `json:"subscription_eligible"`
}

func checkMarketplaceCategory(ctx context.Context, q platform.Querier, id *uuid.UUID) error {
	if id == nil {
		return nil
	}
	var ok bool
	if err := q.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM categories WHERE id=$1 AND type='MARKETPLACE' AND is_active)`, *id).Scan(&ok); err != nil {
		return err
	}
	if !ok {
		return httpx.Field("category_id", "kategori tidak ditemukan atau tidak aktif")
	}
	return nil
}

// A paid material must cost at least Rp 1.000 (Midtrans minimum); price 0 means subscription-only.
func checkPrice(price int64, subEligible bool) error {
	if price == 0 && !subEligible {
		return httpx.Field("price", "materi gratis tidak didukung; aktifkan akses langganan atau isi harga minimal 1000")
	}
	if price > 0 && price < 1000 {
		return httpx.Field("price", "harga minimal Rp 1.000")
	}
	return nil
}

func (s *Server) createMaterial(c *gin.Context) {
	var req materialReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	missing := map[string]string{}
	if req.Title == nil {
		missing["title"] = "wajib diisi"
	}
	if req.CategoryID == nil {
		missing["category_id"] = "wajib diisi"
	}
	if req.Language == nil {
		missing["language"] = "wajib diisi"
	}
	if req.MaterialType == nil {
		missing["material_type"] = "wajib diisi"
	}
	if req.Price == nil {
		missing["price"] = "wajib diisi"
	}
	if len(missing) > 0 {
		httpx.Fail(c, httpx.Validation(missing))
		return
	}
	sub := req.SubscriptionEligible != nil && *req.SubscriptionEligible
	if err := checkPrice(*req.Price, sub); err != nil {
		httpx.Fail(c, err)
		return
	}
	desc := ""
	if req.Description != nil {
		desc = *req.Description
	}
	ctx := c.Request.Context()
	if err := checkMarketplaceCategory(ctx, s.DB.Pool, req.CategoryID); err != nil {
		httpx.Fail(c, err)
		return
	}
	var id uuid.UUID
	if err := s.DB.Pool.QueryRow(ctx, `INSERT INTO materials (teacher_id, category_id, title, description, language, material_type, price, subscription_eligible)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8) RETURNING id`, me(c).ID, *req.CategoryID, strings.TrimSpace(*req.Title), desc, *req.Language,
		*req.MaterialType, *req.Price, sub).Scan(&id); err != nil {
		httpx.Fail(c, err)
		return
	}
	m, err := s.getMaterial(ctx, s.DB.Pool, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.Created(c, m)
}

func (s *Server) teacherMaterial(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	m, err := s.getMaterial(ctx, s.DB.Pool, id)
	if err == nil && m.Teacher.ID != me(c).ID {
		err = httpx.NotFound("Materi")
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	files, err := s.materialFiles(ctx, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"material": m, "files": files})
}

func (s *Server) updateMaterial(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var req materialReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		status, err := ownedMaterialStatus(ctx, tx, id, me(c).ID)
		if err != nil {
			return err
		}
		if !editableStatuses[status] {
			return httpx.Conflict("INVALID_TRANSITION", "Materi hanya dapat diubah saat berstatus DRAFT, REJECTED, atau UNPUBLISHED")
		}
		if err := checkMarketplaceCategory(ctx, tx, req.CategoryID); err != nil {
			return err
		}
		var price int64
		var sub bool
		if err := tx.QueryRow(ctx, `UPDATE materials SET title=COALESCE($2,title), description=COALESCE($3,description), category_id=COALESCE($4,category_id),
			language=COALESCE($5,language), material_type=COALESCE($6,material_type), price=COALESCE($7,price),
			subscription_eligible=COALESCE($8,subscription_eligible), updated_at=now() WHERE id=$1 RETURNING price, subscription_eligible`,
			id, req.Title, req.Description, req.CategoryID, req.Language, req.MaterialType, req.Price, req.SubscriptionEligible).Scan(&price, &sub); err != nil {
			return err
		}
		if err := checkPrice(price, sub); err != nil {
			return err
		}
		return recordModeration(ctx, tx, id, me(c).ID, "EDITED", status, status, "")
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateMaterial(ctx, id)
	s.teacherMaterial(c)
}

func (s *Server) deleteMaterial(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var keys []string
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		status, err := ownedMaterialStatus(ctx, tx, id, me(c).ID)
		if err != nil {
			return err
		}
		if status != "DRAFT" {
			return httpx.Conflict("INVALID_TRANSITION", "Hanya materi DRAFT yang dapat dihapus")
		}
		rows, err := tx.Query(ctx, `SELECT storage_key FROM material_files WHERE material_id=$1`, id)
		if err != nil {
			return err
		}
		if keys, err = pgx.CollectRows(rows, pgx.RowTo[string]); err != nil {
			return err
		}
		_, err = tx.Exec(ctx, `DELETE FROM materials WHERE id=$1`, id)
		if platform.IsForeignKeyViolation(err) {
			return httpx.Conflict("CONFLICT", "Materi sudah memiliki transaksi dan tidak dapat dihapus")
		}
		return err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	for _, k := range keys {
		_ = s.Storage.Delete(ctx, k)
	}
	httpx.NoContent(c)
}

type MaterialFileDTO struct {
	ID           uuid.UUID `json:"id"`
	Kind         string    `json:"kind"`
	OriginalName string    `json:"original_name"`
	MimeType     string    `json:"mime_type"`
	SizeBytes    int64     `json:"size_bytes"`
	CreatedAt    time.Time `json:"created_at"`
}

func (s *Server) materialFiles(ctx context.Context, id uuid.UUID) ([]MaterialFileDTO, error) {
	rows, err := s.DB.Pool.Query(ctx, `SELECT id, kind, original_name, mime_type, size_bytes, created_at FROM material_files WHERE material_id=$1 ORDER BY kind`, id)
	if err != nil {
		return nil, err
	}
	return pgx.CollectRows(rows, func(r pgx.CollectableRow) (MaterialFileDTO, error) {
		var f MaterialFileDTO
		return f, r.Scan(&f.ID, &f.Kind, &f.OriginalName, &f.MimeType, &f.SizeBytes, &f.CreatedAt)
	})
}

func (s *Server) uploadMaterialFile(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	kind := c.PostForm("kind")
	spec, area := specMain, "private"
	switch kind {
	case "MAIN":
	case "PREVIEW":
		spec = specPreview
	case "COVER":
		spec, area = specCover, "public"
	default:
		httpx.Fail(c, httpx.Field("kind", "harus MAIN, PREVIEW, atau COVER"))
		return
	}
	ctx := c.Request.Context()
	// Check ownership/status before accepting the upload body into storage.
	var status string
	var owner uuid.UUID
	if err := s.DB.Pool.QueryRow(ctx, `SELECT status, teacher_id FROM materials WHERE id=$1`, id).Scan(&status, &owner); err != nil || owner != me(c).ID {
		httpx.Fail(c, httpx.NotFound("Materi"))
		return
	}
	if !editableStatuses[status] {
		httpx.Fail(c, httpx.Conflict("INVALID_TRANSITION", "File hanya dapat diubah saat materi berstatus DRAFT, REJECTED, atau UNPUBLISHED"))
		return
	}
	f, err := s.saveUpload(c, "file", area, spec)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var old *string
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		status, err := ownedMaterialStatus(ctx, tx, id, me(c).ID)
		if err != nil {
			return err
		}
		if !editableStatuses[status] {
			return httpx.Conflict("INVALID_TRANSITION", "Status materi berubah; unggah ulang tidak diizinkan")
		}
		var prev string
		if err := tx.QueryRow(ctx, `SELECT storage_key FROM material_files WHERE material_id=$1 AND kind=$2`, id, kind).Scan(&prev); err == nil {
			old = &prev
		} else if !platform.IsNoRows(err) {
			return err
		}
		if _, err := tx.Exec(ctx, `INSERT INTO material_files (material_id, kind, storage_key, original_name, mime_type, size_bytes) VALUES ($1,$2,$3,$4,$5,$6)
			ON CONFLICT (material_id, kind) DO UPDATE SET storage_key=EXCLUDED.storage_key, original_name=EXCLUDED.original_name,
			mime_type=EXCLUDED.mime_type, size_bytes=EXCLUDED.size_bytes, created_at=now()`, id, kind, f.Key, f.OriginalName, f.Mime, f.Size); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `UPDATE materials SET updated_at=now() WHERE id=$1`, id); err != nil {
			return err
		}
		return recordModeration(ctx, tx, id, me(c).ID, "EDITED", status, status, "file "+kind)
	})
	if err != nil {
		_ = s.Storage.Delete(ctx, f.Key)
		httpx.Fail(c, err)
		return
	}
	if old != nil {
		_ = s.Storage.Delete(ctx, *old)
	}
	s.invalidateMaterial(ctx, id)
	s.teacherMaterial(c)
}

func (s *Server) deleteMaterialFile(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	fid, err := idParam(c, "fileId")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var key string
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		status, err := ownedMaterialStatus(ctx, tx, id, me(c).ID)
		if err != nil {
			return err
		}
		if !editableStatuses[status] {
			return httpx.Conflict("INVALID_TRANSITION", "File hanya dapat dihapus saat materi dapat diubah")
		}
		err = tx.QueryRow(ctx, `DELETE FROM material_files WHERE id=$1 AND material_id=$2 RETURNING storage_key`, fid, id).Scan(&key)
		if platform.IsNoRows(err) {
			return httpx.NotFound("File")
		}
		return err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	_ = s.Storage.Delete(ctx, key)
	s.invalidateMaterial(ctx, id)
	httpx.NoContent(c)
}

func (s *Server) fileContent(c *gin.Context, ownerCheck bool) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	fid, err := idParam(c, "fileId")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var key, mt, name string
	var owner uuid.UUID
	err = s.DB.Pool.QueryRow(c.Request.Context(), `SELECT f.storage_key, f.mime_type, f.original_name, m.teacher_id FROM material_files f
		JOIN materials m ON m.id=f.material_id WHERE f.id=$1 AND m.id=$2`, fid, id).Scan(&key, &mt, &name, &owner)
	if err != nil || (ownerCheck && owner != me(c).ID) {
		httpx.Fail(c, httpx.NotFound("File"))
		return
	}
	s.streamFile(c, key, mt, name, true)
}

func (s *Server) teacherFileContent(c *gin.Context) { s.fileContent(c, true) }
func (s *Server) adminFileContent(c *gin.Context)   { s.fileContent(c, false) }

func recordModeration(ctx context.Context, q platform.Querier, materialID, actor uuid.UUID, action, from, to, reason string) error {
	_, err := q.Exec(ctx, `INSERT INTO moderation_records (material_id, actor_id, action, from_status, to_status, reason) VALUES ($1,$2,$3,$4,$5,NULLIF($6,''))`,
		materialID, actor, action, from, to, reason)
	return err
}

// transition applies a validated status change for a teacher-owned material.
func (s *Server) teacherTransition(c *gin.Context, action string, allowedFrom map[string]bool, to string) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		status, err := ownedMaterialStatus(ctx, tx, id, me(c).ID)
		if err != nil {
			return err
		}
		if !allowedFrom[status] {
			return httpx.Conflict("INVALID_TRANSITION", fmt.Sprintf("Tidak dapat %s dari status %s", strings.ToLower(action), status))
		}
		if to == "PENDING" {
			var verified, hasMain bool
			if err := tx.QueryRow(ctx, `SELECT (SELECT verification_status='VERIFIED' FROM teacher_profiles WHERE user_id=$1),
				EXISTS(SELECT 1 FROM material_files WHERE material_id=$2 AND kind='MAIN')`, me(c).ID, id).Scan(&verified, &hasMain); err != nil {
				return err
			}
			if !verified {
				return httpx.ForbiddenCode("TEACHER_NOT_VERIFIED", "Akun guru harus diverifikasi admin sebelum mengajukan materi")
			}
			if !hasMain {
				return httpx.Field("files", "unggah file utama (MAIN) sebelum mengajukan review")
			}
		}
		if _, err := tx.Exec(ctx, `UPDATE materials SET status=$2, updated_at=now() WHERE id=$1`, id, to); err != nil {
			return err
		}
		if err := recordModeration(ctx, tx, id, me(c).ID, action, status, to, ""); err != nil {
			return err
		}
		if to == "PENDING" {
			var title string
			_ = tx.QueryRow(ctx, `SELECT title FROM materials WHERE id=$1`, id).Scan(&title)
			return notify.SendToAdmins(ctx, tx, notify.Event{Type: "MATERIAL_PENDING_REVIEW", Category: "ADMIN", Title: "Materi menunggu moderasi",
				Body: "\"" + title + "\" diajukan untuk review.", DeepLink: "/admin/materials/" + id.String(),
				DedupeKey: "material-pending:" + id.String() + ":" + uuid.NewString()})
		}
		return nil
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateMaterial(ctx, id)
	s.teacherMaterial(c)
}

func (s *Server) submitMaterial(c *gin.Context) {
	s.teacherTransition(c, "SUBMITTED", editableStatuses, "PENDING")
}
func (s *Server) withdrawMaterial(c *gin.Context) {
	s.teacherTransition(c, "WITHDRAWN", map[string]bool{"PENDING": true}, "DRAFT")
}
func (s *Server) teacherUnpublishMaterial(c *gin.Context) {
	s.teacherTransition(c, "TEACHER_UNPUBLISHED", map[string]bool{"APPROVED": true}, "UNPUBLISHED")
}

type moderationDTO struct {
	Action     string    `json:"action"`
	FromStatus string    `json:"from_status"`
	ToStatus   string    `json:"to_status"`
	Reason     *string   `json:"reason"`
	ActorName  string    `json:"actor_name"`
	ActorRole  string    `json:"actor_role"`
	CreatedAt  time.Time `json:"created_at"`
}

func (s *Server) moderationHistory(ctx context.Context, id uuid.UUID) ([]moderationDTO, error) {
	rows, err := s.DB.Pool.Query(ctx, `SELECT r.action, r.from_status, r.to_status, r.reason, u.name, u.role, r.created_at
		FROM moderation_records r JOIN users u ON u.id=r.actor_id WHERE r.material_id=$1 ORDER BY r.created_at`, id)
	if err != nil {
		return nil, err
	}
	return pgx.CollectRows(rows, func(r pgx.CollectableRow) (moderationDTO, error) {
		var m moderationDTO
		return m, r.Scan(&m.Action, &m.FromStatus, &m.ToStatus, &m.Reason, &m.ActorName, &m.ActorRole, &m.CreatedAt)
	})
}

func (s *Server) teacherModerationHistory(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var owner uuid.UUID
	if err := s.DB.Pool.QueryRow(ctx, `SELECT teacher_id FROM materials WHERE id=$1`, id).Scan(&owner); err != nil || owner != me(c).ID {
		httpx.Fail(c, httpx.NotFound("Materi"))
		return
	}
	h, err := s.moderationHistory(ctx, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, h)
}

// ---------- admin moderation ----------

func (s *Server) adminMaterials(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	tid := c.Query("teacher_id")
	if tid != "" {
		if _, err := uuid.Parse(tid); err != nil {
			httpx.Fail(c, httpx.Field("teacher_id", "ID tidak valid"))
			return
		}
	}
	where := ` WHERE ($1='' OR m.status=$1) AND ($2='' OR m.title ILIKE '%'||$2||'%') AND ($3='' OR m.teacher_id::text=$3)`
	args := []any{c.Query("status"), c.Query("q"), tid}
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM materials m`+where, args...).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	items, err := s.queryMaterials(ctx, s.DB.Pool, materialSelect+where+` ORDER BY (m.status='PENDING') DESC, m.updated_at ASC LIMIT $4 OFFSET $5`,
		append(args, pg.Size, pg.Offset())...)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, items, pg, total)
}

func (s *Server) adminMaterial(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	m, err := s.getMaterial(ctx, s.DB.Pool, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	files, err := s.materialFiles(ctx, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	h, err := s.moderationHistory(ctx, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"material": m, "files": files, "moderation": h})
}

func (s *Server) adminTransition(c *gin.Context, action, from, to string, needReason bool) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	reason := ""
	if needReason {
		var req reasonReq
		if err := httpx.Bind(c, &req); err != nil {
			httpx.Fail(c, err)
			return
		}
		reason = req.Reason
	}
	ctx := c.Request.Context()
	admin := me(c).ID
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var status, title string
		var teacher uuid.UUID
		err := tx.QueryRow(ctx, `SELECT status, title, teacher_id FROM materials WHERE id=$1 FOR UPDATE`, id).Scan(&status, &title, &teacher)
		if platform.IsNoRows(err) {
			return httpx.NotFound("Materi")
		}
		if err != nil {
			return err
		}
		if status != from {
			return httpx.Conflict("INVALID_TRANSITION", fmt.Sprintf("Materi berstatus %s, bukan %s", status, from))
		}
		if action == "ADMIN_REPUBLISHED" {
			var last string
			_ = tx.QueryRow(ctx, `SELECT action FROM moderation_records WHERE material_id=$1 ORDER BY created_at DESC LIMIT 1`, id).Scan(&last)
			if last != "ADMIN_UNPUBLISHED" {
				return httpx.Conflict("INVALID_TRANSITION", "Materi telah diubah atau ditarik oleh guru; guru harus mengajukan review ulang")
			}
		}
		switch to {
		case "APPROVED":
			_, err = tx.Exec(ctx, `UPDATE materials SET status='APPROVED', rejection_reason=NULL, published_at=COALESCE(published_at, now()), updated_at=now() WHERE id=$1`, id)
		case "REJECTED":
			_, err = tx.Exec(ctx, `UPDATE materials SET status='REJECTED', rejection_reason=$2, updated_at=now() WHERE id=$1`, id, reason)
		default:
			_, err = tx.Exec(ctx, `UPDATE materials SET status=$2, rejection_reason=NULLIF($3,''), updated_at=now() WHERE id=$1`, id, to, reason)
		}
		if err != nil {
			return err
		}
		if err := recordModeration(ctx, tx, id, admin, action, status, to, reason); err != nil {
			return err
		}
		if err := audit(ctx, tx, admin, "MATERIAL_"+action, "MATERIAL", id.String(), map[string]any{"reason": reason, "from": status, "to": to}); err != nil {
			return err
		}
		msgs := map[string][2]string{
			"APPROVED":    {"Materi disetujui", "\"" + title + "\" disetujui dan tayang di marketplace."},
			"REJECTED":    {"Materi ditolak", "\"" + title + "\" ditolak: " + reason},
			"UNPUBLISHED": {"Materi diturunkan", "\"" + title + "\" diturunkan oleh admin: " + reason},
		}
		msg, ok := msgs[to]
		if !ok {
			return nil
		}
		var recID uuid.UUID
		_ = tx.QueryRow(ctx, `SELECT id FROM moderation_records WHERE material_id=$1 ORDER BY created_at DESC LIMIT 1`, id).Scan(&recID)
		return notify.Send(ctx, tx, notify.Event{UserID: teacher, Type: "MATERIAL_" + to, Category: "MATERIAL", Title: msg[0], Body: msg[1],
			DeepLink: "/teacher/materials/" + id.String(), DedupeKey: "moderation:" + recID.String()})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateMaterial(ctx, id)
	s.adminMaterial(c)
}

func (s *Server) adminApproveMaterial(c *gin.Context) {
	s.adminTransition(c, "ADMIN_APPROVED", "PENDING", "APPROVED", false)
}
func (s *Server) adminRejectMaterial(c *gin.Context) {
	s.adminTransition(c, "ADMIN_REJECTED", "PENDING", "REJECTED", true)
}
func (s *Server) adminUnpublishMaterial(c *gin.Context) {
	s.adminTransition(c, "ADMIN_UNPUBLISHED", "APPROVED", "UNPUBLISHED", true)
}
func (s *Server) adminRepublishMaterial(c *gin.Context) {
	s.adminTransition(c, "ADMIN_REPUBLISHED", "UNPUBLISHED", "APPROVED", false)
}

func (s *Server) adminFeatureMaterial(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var req struct {
		Featured *bool `json:"featured" binding:"required"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		tag, err := tx.Exec(ctx, `UPDATE materials SET featured=$2, updated_at=now() WHERE id=$1`, id, *req.Featured)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return httpx.NotFound("Materi")
		}
		return audit(ctx, tx, me(c).ID, "MATERIAL_FEATURED", "MATERIAL", id.String(), map[string]any{"featured": *req.Featured})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateMaterial(ctx, id)
	s.adminMaterial(c)
}
