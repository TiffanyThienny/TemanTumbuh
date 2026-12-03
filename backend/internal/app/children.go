package app

// Child learning profiles (ADR 0007, ADR 0018, TT-030). A profile is Parent-owned data, never a user:
// it has no login, token or role and is only reachable through the owning Parent's routes.
//
// Limit (ADR 0018, amended by TT-033): creating any profile, including the first, needs an ACTIVE
// subscription at the time of the request; there is no free profile. When the subscription ends,
// every existing profile stays fully usable (read, edit, delete, learning sessions); only adding new
// profiles is refused. "locked" stays in the API shape for compatibility and is always false.

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/platform"
)

const (
	childLimitNoSub     = 1 // 1 free profile allowed without an ACTIVE subscription
	childMaxAge         = 7 // creation range is an estimated age of 0..7 (ADR 0007 Q1)
	childNoticeAge      = 8 // an existing profile at 8+ is kept with a notice (ADR 0007 Q1, R6)
	childNicknameMax    = 40
	childNeedsMaxItems  = 10
	childNeedMaxLength  = 60
	childBodyMaxBytes   = 16 << 10
	childLimitErrorCode = "CHILD_LIMIT_REACHED"
)

var (
	errChildNotFound = httpx.E(http.StatusNotFound, "CHILD_NOT_FOUND", "Profil anak tidak ditemukan")
	errChildLimit    = errors.New("child profile limit reached")
)

// learningStoreTimeout bounds every learning-store call made while a PostgreSQL transaction and row
// lock are open (child deletion, linked session creation). A timeout becomes the learning-unavailable 503.
var learningStoreTimeout = 5 * time.Second

// ChildProfileDTO is the API shape of a child learning profile.
type ChildProfileDTO struct {
	ID            uuid.UUID `json:"id"`
	Nickname      string    `json:"nickname"`
	BirthYear     int       `json:"birth_year"`
	LearningNeeds []string  `json:"learning_needs"`
	EstimatedAge  int       `json:"estimated_age"`
	AgeNotice     bool      `json:"age_notice"`
	Locked        bool      `json:"locked"` // always false since TT-033; kept for client compatibility
	CreatedAt     time.Time `json:"created_at"`
	UpdatedAt     time.Time `json:"updated_at"`
}

// currentYear is the server's current calendar year; the estimated age is only an estimate (ADR 0007).
func currentYear() int { return time.Now().Year() }

func estimatedAge(birthYear int) int { return currentYear() - birthYear }

func (d *ChildProfileDTO) finalize() *ChildProfileDTO {
	d.EstimatedAge = estimatedAge(d.BirthYear)
	d.AgeNotice = d.EstimatedAge >= childNoticeAge
	d.Locked = false
	if d.LearningNeeds == nil {
		d.LearningNeeds = []string{}
	}
	return d
}

const childCols = `c.id, c.nickname, c.birth_year, c.learning_needs, c.created_at, c.updated_at`

func scanChild(r pgx.Row, d *ChildProfileDTO, extra ...any) error {
	return r.Scan(append([]any{&d.ID, &d.Nickname, &d.BirthYear, &d.LearningNeeds, &d.CreatedAt, &d.UpdatedAt}, extra...)...)
}

// loadChild loads the Parent's profile childID; nil when it does not exist or belongs to someone
// else. lock is "" or a row-lock clause ("FOR SHARE", "FOR UPDATE").
func loadChild(ctx context.Context, q platform.Querier, parentID, childID uuid.UUID, lock string) (*ChildProfileDTO, error) {
	var d ChildProfileDTO
	err := scanChild(q.QueryRow(ctx, `SELECT `+childCols+` FROM child_profiles c WHERE c.id=$1 AND c.parent_id=$2 `+lock, childID, parentID), &d)
	if platform.IsNoRows(err) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return d.finalize(), nil
}

// ---------- input ----------

type childInput struct {
	Nickname      *string   `json:"nickname"`
	BirthYear     *int      `json:"birth_year"`
	LearningNeeds *[]string `json:"learning_needs"`
}

// bindChild decodes a strict JSON object: unknown fields (photo, date of birth, ...) are refused.
func bindChild(c *gin.Context) (*childInput, error) {
	raw, err := c.GetRawData()
	if err != nil || len(raw) > childBodyMaxBytes {
		return nil, httpx.BadRequest("JSON tidak valid")
	}
	dec := json.NewDecoder(bytes.NewReader(raw))
	dec.DisallowUnknownFields()
	var in childInput
	if err := dec.Decode(&in); err != nil {
		var te *json.UnmarshalTypeError
		if errors.As(err, &te) {
			return nil, httpx.Field(te.Field, "tipe data salah")
		}
		if f, ok := strings.CutPrefix(err.Error(), "json: unknown field "); ok {
			return nil, httpx.Field(strings.Trim(f, `"`), "field tidak diizinkan")
		}
		return nil, httpx.BadRequest("JSON tidak valid")
	}
	if dec.More() {
		return nil, httpx.BadRequest("JSON tidak valid")
	}
	return &in, nil
}

func normalizeNickname(v string) (string, error) {
	v = strings.TrimSpace(v)
	if n := utf8.RuneCountInString(v); n < 1 || n > childNicknameMax {
		return "", httpx.Field("nickname", "harus 1 sampai 40 karakter")
	}
	return v, nil
}

func normalizeNeeds(in []string) ([]string, error) {
	if len(in) > childNeedsMaxItems {
		return nil, httpx.Field("learning_needs", "maksimal 10 item")
	}
	out := make([]string, 0, len(in))
	seen := map[string]bool{}
	for _, v := range in {
		v = strings.TrimSpace(v)
		if n := utf8.RuneCountInString(v); n < 1 || n > childNeedMaxLength {
			return nil, httpx.Field("learning_needs", "setiap item harus 1 sampai 60 karakter")
		}
		if !seen[v] {
			seen[v] = true
			out = append(out, v)
		}
	}
	return out, nil
}

func checkCreationAge(birthYear int) error {
	if a := estimatedAge(birthYear); a < 0 || a > childMaxAge {
		e := httpx.E(http.StatusUnprocessableEntity, "CHILD_AGE_OUT_OF_RANGE", "Perkiraan usia anak harus 0 sampai 7 tahun")
		e.Details = map[string]string{"birth_year": "perkiraan usia harus 0 sampai 7 tahun"}
		return e
	}
	return nil
}

// failChild renders errChildLimit with numeric details; everything else goes through httpx.Fail.
func failChild(c *gin.Context, err error) {
	if errors.Is(err, errChildLimit) {
		c.AbortWithStatusJSON(http.StatusPaymentRequired, gin.H{"error": gin.H{"code": childLimitErrorCode,
			"message": "Profil anak membutuhkan langganan Premium yang aktif",
			"details": gin.H{"limit": childLimitNoSub, "requires": "SUBSCRIPTION"}}})
		return
	}
	httpx.Fail(c, err)
}

// ---------- handlers ----------

func (s *Server) listChildren(c *gin.Context) {
	ctx := c.Request.Context()
	pid := me(c).ID
	rows, err := s.DB.Pool.Query(ctx, `SELECT `+childCols+` FROM child_profiles c WHERE c.parent_id=$1 ORDER BY c.created_at, c.id`, pid)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (*ChildProfileDTO, error) {
		var d ChildProfileDTO
		return &d, scanChild(r, &d)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	for _, d := range out {
		d.finalize()
	}
	if out == nil {
		out = []*ChildProfileDTO{}
	}
	httpx.OK(c, out)
}

func (s *Server) createChild(c *gin.Context) {
	in, err := bindChild(c)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	details := map[string]string{}
	if in.Nickname == nil {
		details["nickname"] = "wajib diisi"
	}
	if in.BirthYear == nil {
		details["birth_year"] = "wajib diisi"
	}
	if len(details) > 0 {
		httpx.Fail(c, httpx.Validation(details))
		return
	}
	nick, err := normalizeNickname(*in.Nickname)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	needs := []string{}
	if in.LearningNeeds != nil {
		if needs, err = normalizeNeeds(*in.LearningNeeds); err != nil {
			httpx.Fail(c, err)
			return
		}
	}
	if err := checkCreationAge(*in.BirthYear); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	pid := me(c).ID
	var out *ChildProfileDTO
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		// Serialises concurrent creates of the same Parent; the subscription check and the insert run
		// in this one transaction under the user row lock (ADR 0018).
		if _, err := tx.Exec(ctx, `SELECT 1 FROM users WHERE id=$1 FOR UPDATE`, pid); err != nil {
			return err
		}
		sub, err := s.hasActiveSubscription(ctx, tx, pid)
		if err != nil {
			return err
		}
		if !sub {
			var count int
			if err := tx.QueryRow(ctx, `SELECT count(*) FROM child_profiles WHERE parent_id=$1`, pid).Scan(&count); err != nil {
				return err
			}
			if count >= childLimitNoSub {
				return errChildLimit
			}
		}
		var d ChildProfileDTO
		if err := scanChild(tx.QueryRow(ctx, `INSERT INTO child_profiles AS c (parent_id, nickname, birth_year, learning_needs)
			VALUES ($1,$2,$3,$4) RETURNING `+childCols, pid, nick, *in.BirthYear, needs), &d); err != nil {
			return err
		}
		out = d.finalize()
		return nil
	})
	if err != nil {
		failChild(c, err)
		return
	}
	httpx.Created(c, out)
}

func (s *Server) updateChild(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	in, err := bindChild(c)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var nick *string
	if in.Nickname != nil {
		v, err := normalizeNickname(*in.Nickname)
		if err != nil {
			httpx.Fail(c, err)
			return
		}
		nick = &v
	}
	var needs []string
	if in.LearningNeeds != nil {
		if needs, err = normalizeNeeds(*in.LearningNeeds); err != nil {
			httpx.Fail(c, err)
			return
		}
	}
	ctx := c.Request.Context()
	pid := me(c).ID
	var out *ChildProfileDTO
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		cur, err := loadChild(ctx, tx, pid, id, "FOR UPDATE")
		if err != nil {
			return err
		}
		if cur == nil {
			return httpx.NotFound("Profil anak")
		}
		// A changed birth year must stay in the creation range; an unchanged older profile stays editable.
		if in.BirthYear != nil && *in.BirthYear != cur.BirthYear {
			if err := checkCreationAge(*in.BirthYear); err != nil {
				return err
			}
		}
		var d ChildProfileDTO
		if err := scanChild(tx.QueryRow(ctx, `UPDATE child_profiles AS c SET nickname=COALESCE($3, c.nickname), birth_year=COALESCE($4, c.birth_year),
			learning_needs=COALESCE($5, c.learning_needs), updated_at=now() WHERE c.id=$1 AND c.parent_id=$2 RETURNING `+childCols,
			id, pid, nick, in.BirthYear, needs), &d); err != nil {
			return err
		}
		out = d.finalize()
		return nil
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func (s *Server) deleteChild(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	pid := me(c).ID
	var storeErr error
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		// The row lock blocks new sessions for this child (createSession holds FOR SHARE) until commit.
		cur, err := loadChild(ctx, tx, pid, id, "FOR UPDATE")
		if err != nil {
			return err
		}
		if cur == nil {
			return httpx.NotFound("Profil anak")
		}
		if s.Learning == nil {
			storeErr = errors.New("learning store not configured")
			return storeErr
		}
		// Learning data first (ADR 0007 Q3); if it fails the profile row is kept.
		sctx, cancel := context.WithTimeout(ctx, learningStoreTimeout)
		defer cancel()
		n, err := s.Learning.DeleteByChild(sctx, pid.String(), id.String())
		if err != nil {
			storeErr = err
			return err
		}
		if _, err := tx.Exec(ctx, `DELETE FROM child_profiles WHERE id=$1 AND parent_id=$2`, id, pid); err != nil {
			return err
		}
		s.Log.Info("child profile deleted", "sessions_deleted", n)
		return nil
	})
	if storeErr != nil {
		s.Log.Error("learning store", "err", storeErr)
		httpx.Fail(c, httpx.Unavailable("Penyimpanan aktivitas belajar (MongoDB) tidak tersedia"))
		return
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.NoContent(c)
}
