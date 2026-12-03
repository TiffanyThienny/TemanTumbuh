package app

import (
	"context"
	"errors"
	"strings"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/learning"
	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/simulation"
)

type simLabelDTO struct {
	ID       uuid.UUID           `json:"id"`
	Kind     string              `json:"kind"`
	Label    string              `json:"label"`
	IsActive bool                `json:"is_active"`
	Content  *LearningContentDTO `json:"content"`
}

type simConfigDTO struct {
	Mode           string        `json:"mode"`
	GestureEnabled bool          `json:"gesture_enabled"`
	ObjectEnabled  bool          `json:"object_enabled"`
	GestureLabels  []simLabelDTO `json:"gesture_labels"`
	ObjectLabels   []simLabelDTO `json:"object_labels"`
	Disclaimer     string        `json:"disclaimer"`
}

func (s *Server) loadSimLabels(ctx context.Context, activeOnly bool) ([]simLabelDTO, error) {
	rows, err := s.DB.Pool.Query(ctx, `SELECT sl.id, sl.kind, sl.label, sl.is_active, lc.id FROM simulation_labels sl
		LEFT JOIN learning_contents lc ON lc.id=sl.learning_content_id WHERE (NOT $1 OR sl.is_active) ORDER BY sl.kind, sl.label`, activeOnly)
	if err != nil {
		return nil, err
	}
	type row struct {
		l   simLabelDTO
		cid *uuid.UUID
	}
	rs, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (row, error) {
		var x row
		return x, r.Scan(&x.l.ID, &x.l.Kind, &x.l.Label, &x.l.IsActive, &x.cid)
	})
	if err != nil {
		return nil, err
	}
	all, err := s.loadLearningContents(ctx, "", false)
	if err != nil {
		return nil, err
	}
	byID := map[uuid.UUID]LearningContentDTO{}
	for _, c := range all {
		byID[c.ID] = c
	}
	out := make([]simLabelDTO, 0, len(rs))
	for _, x := range rs {
		if x.cid != nil {
			if c, ok := byID[*x.cid]; ok {
				cc := c
				x.l.Content = &cc
			}
		}
		out = append(out, x.l)
	}
	return out, nil
}

func (s *Server) simConfig(ctx context.Context) (*simConfigDTO, error) {
	return platform.Remember(ctx, s.Cache, platform.KeySimConfig(), platform.TTLSimConfig, func() (*simConfigDTO, error) {
		labels, err := s.loadSimLabels(ctx, true)
		if err != nil {
			return nil, err
		}
		cfg := &simConfigDTO{Mode: simulation.Mode, Disclaimer: simulation.Disclaimer, GestureLabels: []simLabelDTO{}, ObjectLabels: []simLabelDTO{},
			GestureEnabled: s.settingBool(ctx, s.DB.Pool, "gesture_simulation_enabled", true),
			ObjectEnabled:  s.settingBool(ctx, s.DB.Pool, "object_simulation_enabled", true)}
		for _, l := range labels {
			if l.Kind == simulation.KindGesture {
				cfg.GestureLabels = append(cfg.GestureLabels, l)
			} else {
				cfg.ObjectLabels = append(cfg.ObjectLabels, l)
			}
		}
		return cfg, nil
	})
}

func (s *Server) simulationConfig(c *gin.Context) {
	cfg, err := s.simConfig(c.Request.Context())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, cfg)
}

type simulateReq struct {
	SelectedLabel string `json:"selected_label" binding:"required,max=50"`
	SessionID     string `json:"session_id" binding:"omitempty,uuid"`
}

func (s *Server) simulate(c *gin.Context, kind string) {
	var req simulateReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	// Enabled flags are read from the DB (not cache) so an Admin switch-off applies immediately.
	enabledKey := "gesture_simulation_enabled"
	if kind == simulation.KindObject {
		enabledKey = "object_simulation_enabled"
	}
	if !s.settingBool(ctx, s.DB.Pool, enabledKey, true) {
		httpx.Fail(c, httpx.Conflict("SIMULATION_DISABLED", "Simulasi sedang dinonaktifkan oleh admin"))
		return
	}
	cfg, err := s.simConfig(ctx)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	labels := cfg.GestureLabels
	if kind == simulation.KindObject {
		labels = cfg.ObjectLabels
	}
	allowed := map[string]bool{}
	byLabel := map[string]simLabelDTO{}
	for _, l := range labels {
		allowed[l.Label] = true
		byLabel[l.Label] = l
	}
	label := strings.ToLower(strings.TrimSpace(req.SelectedLabel))
	var res simulation.Result
	in := simulation.Input{SelectedLabel: label}
	if kind == simulation.KindGesture {
		res, err = simulation.SimulatedGesture{Allowed: allowed}.Recognize(ctx, in)
	} else {
		res, err = simulation.SimulatedObject{Allowed: allowed}.Recognize(ctx, in)
	}
	if errors.Is(err, simulation.ErrUnknownLabel) {
		httpx.Fail(c, httpx.Field("selected_label", "label simulasi tidak dikenal"))
		return
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	recorded := false
	if s.Learning != nil {
		e := learning.Event{SessionID: req.SessionID, ParentID: me(c).ID.String(), Type: "SIMULATION_RESULT", SimKind: kind, SimLabel: label, Mode: simulation.Mode}
		if l := byLabel[label]; l.Content != nil {
			e.ContentID, e.CategoryCode = l.Content.ID.String(), l.Content.CategoryCode
		}
		if err := s.Learning.AddEvent(ctx, e); err == nil {
			recorded = true
		} else if errors.Is(err, learning.ErrNotFound) {
			httpx.Fail(c, httpx.NotFound("Sesi belajar"))
			return
		} else {
			s.Log.Warn("simulation event not recorded", "err", err)
		}
	}
	httpx.OK(c, gin.H{"mode": res.Mode, "kind": res.Kind, "label": res.Label, "finger_count": res.FingerCount,
		"content": byLabel[label].Content, "disclaimer": simulation.Disclaimer, "event_recorded": recorded})
}

func (s *Server) simulateGesture(c *gin.Context) { s.simulate(c, simulation.KindGesture) }
func (s *Server) simulateObject(c *gin.Context)  { s.simulate(c, simulation.KindObject) }

// ---------- admin simulation labels ----------

func (s *Server) adminSimLabels(c *gin.Context) {
	out, err := s.loadSimLabels(c.Request.Context(), false)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func (s *Server) adminCreateSimLabel(c *gin.Context) {
	var req struct {
		Kind              string     `json:"kind" binding:"required,oneof=GESTURE OBJECT"`
		Label             string     `json:"label" binding:"required,min=1,max=50"`
		LearningContentID *uuid.UUID `json:"learning_content_id"`
		IsActive          *bool      `json:"is_active"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	label := strings.ToLower(strings.TrimSpace(req.Label))
	if req.Kind == simulation.KindGesture {
		if _, err := (simulation.SimulatedGesture{Allowed: map[string]bool{label: true}}).Recognize(c, simulation.Input{SelectedLabel: label}); err != nil {
			httpx.Fail(c, httpx.Field("label", "label gestur harus angka 0 sampai 5"))
			return
		}
	}
	active := req.IsActive == nil || *req.IsActive
	ctx := c.Request.Context()
	var id uuid.UUID
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		err := tx.QueryRow(ctx, `INSERT INTO simulation_labels (kind, label, learning_content_id, is_active) VALUES ($1,$2,$3,$4) RETURNING id`,
			req.Kind, label, req.LearningContentID, active).Scan(&id)
		if platform.IsUniqueViolation(err, "") {
			return httpx.Conflict("CONFLICT", "Label sudah ada")
		}
		if platform.IsForeignKeyViolation(err) {
			return httpx.Field("learning_content_id", "konten tidak ditemukan")
		}
		if err != nil {
			return err
		}
		return audit(ctx, tx, me(c).ID, "SIM_LABEL_CREATED", "SIMULATION_LABEL", id.String(), map[string]any{"kind": req.Kind, "label": label})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeySimConfig())
	httpx.Created(c, gin.H{"id": id})
}

func (s *Server) adminUpdateSimLabel(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var req struct {
		LearningContentID *uuid.UUID `json:"learning_content_id"`
		IsActive          *bool      `json:"is_active"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		tag, err := tx.Exec(ctx, `UPDATE simulation_labels SET learning_content_id=COALESCE($2, learning_content_id), is_active=COALESCE($3,is_active) WHERE id=$1`,
			id, req.LearningContentID, req.IsActive)
		if platform.IsForeignKeyViolation(err) {
			return httpx.Field("learning_content_id", "konten tidak ditemukan")
		}
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return httpx.NotFound("Label")
		}
		return audit(ctx, tx, me(c).ID, "SIM_LABEL_UPDATED", "SIMULATION_LABEL", id.String(), nil)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeySimConfig())
	httpx.NoContent(c)
}

func (s *Server) adminDeleteSimLabel(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		tag, err := tx.Exec(ctx, `DELETE FROM simulation_labels WHERE id=$1`, id)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return httpx.NotFound("Label")
		}
		return audit(ctx, tx, me(c).ID, "SIM_LABEL_DELETED", "SIMULATION_LABEL", id.String(), nil)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeySimConfig())
	httpx.NoContent(c)
}

func (s *Server) adminSimStats(c *gin.Context) {
	if s.Learning == nil {
		httpx.Fail(c, httpx.Unavailable("MongoDB tidak tersedia"))
		return
	}
	stats, total, err := s.Learning.SimulationStats(c.Request.Context())
	if err != nil {
		httpx.Fail(c, httpx.Unavailable("MongoDB tidak tersedia"))
		return
	}
	httpx.OK(c, gin.H{"mode": simulation.Mode, "gesture": stats["GESTURE"], "object": stats["OBJECT"], "total": total})
}

// ---------- learning sessions (MongoDB) ----------

func (s *Server) requireLearning(c *gin.Context) bool {
	if s.Learning == nil {
		httpx.Fail(c, httpx.Unavailable("Penyimpanan aktivitas belajar (MongoDB) tidak tersedia"))
		return false
	}
	return true
}

func (s *Server) learningErr(c *gin.Context, err error) {
	if errors.Is(err, learning.ErrNotFound) {
		httpx.Fail(c, httpx.NotFound("Sesi belajar"))
		return
	}
	s.Log.Error("learning store", "err", err)
	httpx.Fail(c, httpx.Unavailable("Penyimpanan aktivitas belajar (MongoDB) tidak tersedia"))
}

func (s *Server) createSession(c *gin.Context) {
	var req struct {
		CategoryCode string `json:"category_code" binding:"required,oneof=NUMBER LETTER VOCABULARY OBJECT GESTURE"`
		// ChildID optionally links the session to one of the Parent's child profiles (ADR 0007 O8, ADR 0018).
		ChildID string `json:"child_id" binding:"omitempty,uuid"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if !s.requireLearning(c) {
		return
	}
	ctx := c.Request.Context()
	parentID := me(c).ID
	if req.ChildID == "" {
		sess, err := s.Learning.CreateSession(ctx, parentID.String(), req.CategoryCode, "")
		if err != nil {
			s.learningErr(c, err)
			return
		}
		httpx.Created(c, sess)
		return
	}
	childID := uuid.MustParse(req.ChildID) // validated by the uuid binding above
	var sess *learning.Session
	var storeErr error
	// The child row is held FOR SHARE while the session is created, so a concurrent DELETE of the
	// profile (which takes FOR UPDATE and then deletes the child's sessions) cannot miss this session.
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		st, err := loadChild(ctx, tx, parentID, childID, "FOR SHARE")
		if err != nil {
			return err
		}
		if st == nil {
			return errChildNotFound
		}
		sctx, cancel := context.WithTimeout(ctx, learningStoreTimeout)
		defer cancel()
		sess, storeErr = s.Learning.CreateSession(sctx, parentID.String(), req.CategoryCode, childID.String())
		return storeErr
	})
	if storeErr != nil {
		s.learningErr(c, storeErr)
		return
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.Created(c, sess)
}

func (s *Server) addSessionEvent(c *gin.Context) {
	var req struct {
		Type         string `json:"type" binding:"required,oneof=ITEM_VIEWED ITEM_COMPLETED AUDIO_PLAYED"`
		ContentID    string `json:"content_id" binding:"omitempty,uuid"`
		CategoryCode string `json:"category_code" binding:"omitempty,oneof=NUMBER LETTER VOCABULARY OBJECT GESTURE"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if !s.requireLearning(c) {
		return
	}
	err = s.Learning.AddEvent(c.Request.Context(), learning.Event{SessionID: id.String(), ParentID: me(c).ID.String(), Type: req.Type,
		ContentID: req.ContentID, CategoryCode: req.CategoryCode})
	if err != nil {
		s.learningErr(c, err)
		return
	}
	httpx.NoContent(c)
}

func (s *Server) completeSession(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if !s.requireLearning(c) {
		return
	}
	sess, err := s.Learning.Complete(c.Request.Context(), me(c).ID.String(), id.String())
	if err != nil {
		s.learningErr(c, err)
		return
	}
	httpx.OK(c, sess)
}

func (s *Server) getSession(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if !s.requireLearning(c) {
		return
	}
	sess, err := s.Learning.Get(c.Request.Context(), me(c).ID.String(), id.String())
	if err != nil {
		s.learningErr(c, err)
		return
	}
	httpx.OK(c, sess)
}

func (s *Server) listSessions(c *gin.Context) {
	if !s.requireLearning(c) {
		return
	}
	pg := httpx.ParsePage(c)
	out, total, err := s.Learning.List(c.Request.Context(), me(c).ID.String(), pg.Offset(), pg.Size)
	if err != nil {
		s.learningErr(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}
