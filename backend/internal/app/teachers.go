package app

import (
	"context"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/platform"
)

type TeacherProfileDTO struct {
	UserID             uuid.UUID  `json:"user_id"`
	Name               string     `json:"name"`
	Bio                string     `json:"bio"`
	Expertise          []string   `json:"expertise"`
	Languages          []string   `json:"languages"`
	Qualifications     string     `json:"qualifications"`
	PhotoURL           *string    `json:"photo_url"`
	VerificationStatus string     `json:"verification_status"`
	VerifiedAt         *time.Time `json:"verified_at"`
	RejectionReason    *string    `json:"rejection_reason"`
	RatingAvg          float64    `json:"rating_avg"`
	RatingCount        int        `json:"rating_count"`
}

const teacherSelect = `SELECT u.id, u.name, tp.bio, tp.expertise, tp.languages, tp.qualifications, tp.photo_key,
	tp.verification_status, tp.verified_at, tp.rejection_reason,
	COALESCE((SELECT round(avg(rating)::numeric, 2)::float8 FROM reviews r WHERE r.teacher_id=u.id), 0),
	(SELECT count(*) FROM reviews r WHERE r.teacher_id=u.id)
	FROM users u JOIN teacher_profiles tp ON tp.user_id=u.id`

func (s *Server) scanTeacher(r pgx.Row) (*TeacherProfileDTO, error) {
	t := &TeacherProfileDTO{}
	var photo *string
	err := r.Scan(&t.UserID, &t.Name, &t.Bio, &t.Expertise, &t.Languages, &t.Qualifications, &photo,
		&t.VerificationStatus, &t.VerifiedAt, &t.RejectionReason, &t.RatingAvg, &t.RatingCount)
	t.PhotoURL = s.publicURL(photo)
	return t, err
}

func (s *Server) loadTeacherProfile(ctx context.Context, q platform.Querier, id uuid.UUID) (*TeacherProfileDTO, error) {
	return s.scanTeacher(q.QueryRow(ctx, teacherSelect+` WHERE u.id=$1`, id))
}

func (s *Server) invalidateTeacher(ctx context.Context, id uuid.UUID) {
	s.Cache.Delete(ctx, platform.KeyTeacher(id.String()))
	s.Cache.DeletePrefix(ctx, platform.KeyCatalogPrefix()) // catalog entries embed teacher name/photo
}

// ---------- public ----------

func (s *Server) publicTeachers(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	where := ` WHERE tp.verification_status='VERIFIED' AND u.status='ACTIVE'
		AND ($1='' OR u.name ILIKE '%'||$1||'%' OR tp.bio ILIKE '%'||$1||'%')
		AND ($2='' OR $2 = ANY(tp.expertise))`
	q, exp := c.Query("q"), c.Query("expertise")
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM users u JOIN teacher_profiles tp ON tp.user_id=u.id`+where, q, exp).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, teacherSelect+where+` ORDER BY u.name LIMIT $3 OFFSET $4`, q, exp, pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	defer rows.Close()
	var out []*TeacherProfileDTO
	for rows.Next() {
		t, err := s.scanTeacher(rows)
		if err != nil {
			httpx.Fail(c, err)
			return
		}
		out = append(out, t)
	}
	httpx.List(c, out, pg, total)
}

type publicTeacherDTO struct {
	Profile     *TeacherProfileDTO `json:"profile"`
	Services    []*ServiceDTO      `json:"services"`
	RatingAvg   float64            `json:"rating_avg"`
	RatingCount int                `json:"rating_count"`
}

func (s *Server) publicTeacher(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	out, err := platform.Remember(ctx, s.Cache, platform.KeyTeacher(id.String()), platform.TTLTeacher, func() (*publicTeacherDTO, error) {
		t, err := s.scanTeacher(s.DB.Pool.QueryRow(ctx, teacherSelect+` WHERE u.id=$1 AND tp.verification_status='VERIFIED' AND u.status='ACTIVE'`, id))
		if platform.IsNoRows(err) {
			return nil, httpx.NotFound("Guru")
		}
		if err != nil {
			return nil, err
		}
		svcs, err := s.listServices(ctx, s.DB.Pool, id, true)
		if err != nil {
			return nil, err
		}
		if len(svcs) == 0 {
			var hasAvail, hasAnySvc bool
			if err := s.DB.Pool.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM teacher_availability WHERE teacher_id=$1), EXISTS(SELECT 1 FROM consultation_services WHERE teacher_id=$1)`, id).Scan(&hasAvail, &hasAnySvc); err == nil && hasAvail && !hasAnySvc {
				if err := ensureDefaultOnlineServices(ctx, s.DB.Pool, id); err == nil {
					if reloaded, err := s.listServices(ctx, s.DB.Pool, id, true); err == nil {
						svcs = reloaded
					}
				}
			}
		}
		t.RejectionReason = nil
		return &publicTeacherDTO{Profile: t, Services: svcs, RatingAvg: t.RatingAvg, RatingCount: t.RatingCount}, nil
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

type ReviewDTO struct {
	ID         uuid.UUID `json:"id"`
	BookingID  uuid.UUID `json:"booking_id"`
	Rating     int       `json:"rating"`
	Comment    string    `json:"comment"`
	ParentName string    `json:"parent_name"`
	CreatedAt  time.Time `json:"created_at"`
}

func (s *Server) listReviews(c *gin.Context, teacherID uuid.UUID) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM reviews WHERE teacher_id=$1`, teacherID).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT r.id, r.booking_id, r.rating, r.comment, split_part(u.name,' ',1), r.created_at
		FROM reviews r JOIN users u ON u.id=r.parent_id WHERE r.teacher_id=$1 ORDER BY r.created_at DESC LIMIT $2 OFFSET $3`, teacherID, pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (ReviewDTO, error) {
		var v ReviewDTO
		return v, r.Scan(&v.ID, &v.BookingID, &v.Rating, &v.Comment, &v.ParentName, &v.CreatedAt)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) teacherReviews(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.listReviews(c, id)
}

func (s *Server) teacherOwnReviews(c *gin.Context) { s.listReviews(c, me(c).ID) }

// ---------- teacher self-service ----------

func (s *Server) teacherProfile(c *gin.Context) {
	tp, err := s.loadTeacherProfile(c.Request.Context(), s.DB.Pool, me(c).ID)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, tp)
}

func (s *Server) updateTeacherProfile(c *gin.Context) {
	var req struct {
		Bio            string   `json:"bio" binding:"max=2000"`
		Expertise      []string `json:"expertise" binding:"max=10,dive,min=2,max=50"`
		Languages      []string `json:"languages" binding:"max=5,dive,min=2,max=30"`
		Qualifications string   `json:"qualifications" binding:"max=2000"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if req.Expertise == nil {
		req.Expertise = []string{}
	}
	if req.Languages == nil {
		req.Languages = []string{}
	}
	ctx := c.Request.Context()
	if _, err := s.DB.Pool.Exec(ctx, `UPDATE teacher_profiles SET bio=$2, expertise=$3, languages=$4, qualifications=$5, updated_at=now() WHERE user_id=$1`,
		me(c).ID, req.Bio, req.Expertise, req.Languages, req.Qualifications); err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateTeacher(ctx, me(c).ID)
	s.teacherProfile(c)
}

func (s *Server) uploadTeacherPhoto(c *gin.Context) {
	f, err := s.saveUpload(c, "file", "public", specPhoto)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var old *string
	if err := s.DB.Pool.QueryRow(ctx, `UPDATE teacher_profiles tp SET photo_key=$2, updated_at=now()
		FROM (SELECT photo_key FROM teacher_profiles WHERE user_id=$1) prev WHERE tp.user_id=$1 RETURNING prev.photo_key`, me(c).ID, f.Key).Scan(&old); err != nil {
		_ = s.Storage.Delete(ctx, f.Key)
		httpx.Fail(c, err)
		return
	}
	if old != nil {
		_ = s.Storage.Delete(ctx, *old)
	}
	s.invalidateTeacher(ctx, me(c).ID)
	s.teacherProfile(c)
}

func (s *Server) submitVerification(c *gin.Context) {
	note := c.PostForm("note")
	if len(note) > 2000 {
		httpx.Fail(c, httpx.Field("note", "maksimal 2000 karakter"))
		return
	}
	ctx := c.Request.Context()
	var doc *savedFile
	if _, err := c.FormFile("document"); err == nil {
		d, err := s.saveUpload(c, "document", "private", specDocument)
		if err != nil {
			httpx.Fail(c, err)
			return
		}
		doc = d
	}
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var status, name string
		if err := tx.QueryRow(ctx, `SELECT tp.verification_status, u.name FROM teacher_profiles tp JOIN users u ON u.id=tp.user_id WHERE tp.user_id=$1 FOR UPDATE OF tp`, me(c).ID).Scan(&status, &name); err != nil {
			return err
		}
		if status == "VERIFIED" {
			return httpx.Conflict("INVALID_TRANSITION", "Akun sudah terverifikasi")
		}
		if status == "PENDING" {
			// Allow attaching documents while pending: update the latest pending request.
			var key, mt *string
			if doc != nil {
				key, mt = &doc.Key, &doc.Mime
			}
			_, err := tx.Exec(ctx, `UPDATE teacher_verifications SET note=CASE WHEN $2='' THEN note ELSE $2 END,
				document_key=COALESCE($3, document_key), document_mime=COALESCE($4, document_mime)
				WHERE id=(SELECT id FROM teacher_verifications WHERE teacher_id=$1 AND status='PENDING' ORDER BY created_at DESC LIMIT 1)`,
				me(c).ID, note, key, mt)
			return err
		}
		var key, mt *string
		if doc != nil {
			key, mt = &doc.Key, &doc.Mime
		}
		if _, err := tx.Exec(ctx, `INSERT INTO teacher_verifications (teacher_id, note, document_key, document_mime) VALUES ($1,$2,$3,$4)`, me(c).ID, note, key, mt); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `UPDATE teacher_profiles SET verification_status='PENDING', rejection_reason=NULL, updated_at=now() WHERE user_id=$1`, me(c).ID); err != nil {
			return err
		}
		vid := uuid.NewString()
		return notify.SendToAdmins(ctx, tx, notify.Event{Type: "TEACHER_VERIFICATION_REQUESTED", Category: "ADMIN",
			Title: "Pengajuan ulang verifikasi guru", Body: name + " mengajukan ulang verifikasi.",
			DeepLink: "/admin/teachers/" + me(c).ID.String(), DedupeKey: "teacher-verif-req:" + vid})
	})
	if err != nil {
		if doc != nil {
			_ = s.Storage.Delete(ctx, doc.Key)
		}
		httpx.Fail(c, err)
		return
	}
	s.teacherProfile(c)
}

// ---------- admin ----------

func (s *Server) adminTeachers(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	where := ` WHERE ($1='' OR tp.verification_status=$1) AND ($2='' OR u.name ILIKE '%'||$2||'%' OR u.email ILIKE '%'||$2||'%')`
	st, q := c.Query("verification_status"), c.Query("q")
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM users u JOIN teacher_profiles tp ON tp.user_id=u.id`+where, st, q).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, teacherSelect+where+` ORDER BY tp.updated_at DESC LIMIT $3 OFFSET $4`, st, q, pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	defer rows.Close()
	var out []*TeacherProfileDTO
	for rows.Next() {
		t, err := s.scanTeacher(rows)
		if err != nil {
			httpx.Fail(c, err)
			return
		}
		out = append(out, t)
	}
	httpx.List(c, out, pg, total)
}

type verificationDTO struct {
	ID          uuid.UUID  `json:"id"`
	Note        string     `json:"note"`
	HasDocument bool       `json:"has_document"`
	Status      string     `json:"status"`
	Reason      *string    `json:"reason"`
	ReviewedAt  *time.Time `json:"reviewed_at"`
	CreatedAt   time.Time  `json:"created_at"`
}

func (s *Server) adminTeacher(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	tp, err := s.loadTeacherProfile(ctx, s.DB.Pool, id)
	if platform.IsNoRows(err) {
		httpx.Fail(c, httpx.NotFound("Guru"))
		return
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	u, err := scanUser(s.DB.Pool.QueryRow(ctx, `SELECT `+userCols+` FROM users WHERE id=$1`, id))
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT id, note, document_key IS NOT NULL, status, reason, reviewed_at, created_at FROM teacher_verifications WHERE teacher_id=$1 ORDER BY created_at DESC`, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	hist, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (verificationDTO, error) {
		var v verificationDTO
		return v, r.Scan(&v.ID, &v.Note, &v.HasDocument, &v.Status, &v.Reason, &v.ReviewedAt, &v.CreatedAt)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"user": u, "profile": tp, "verifications": hist})
}

func (s *Server) adminVerificationDocument(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var key, mt string
	err = s.DB.Pool.QueryRow(c.Request.Context(), `SELECT document_key, document_mime FROM teacher_verifications
		WHERE teacher_id=$1 AND document_key IS NOT NULL ORDER BY created_at DESC LIMIT 1`, id).Scan(&key, &mt)
	if err != nil {
		httpx.Fail(c, httpx.NotFound("Dokumen"))
		return
	}
	s.streamFile(c, key, mt, "dokumen-verifikasi", true)
}

func (s *Server) decideTeacher(c *gin.Context, approve bool) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var reason string
	if !approve {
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
		var status string
		if err := tx.QueryRow(ctx, `SELECT verification_status FROM teacher_profiles WHERE user_id=$1 FOR UPDATE`, id).Scan(&status); err != nil {
			if platform.IsNoRows(err) {
				return httpx.NotFound("Guru")
			}
			return err
		}
		if status != "PENDING" {
			return httpx.Conflict("INVALID_TRANSITION", "Hanya pengajuan berstatus PENDING yang dapat diputuskan")
		}
		to, title, body := "VERIFIED", "Akun guru terverifikasi", "Selamat! Akun Anda telah diverifikasi. Anda sekarang dapat mengajukan materi dan layanan konsultasi."
		if !approve {
			to, title, body = "REJECTED", "Verifikasi guru ditolak", "Verifikasi ditolak: "+reason
		}
		if approve {
			_, err = tx.Exec(ctx, `UPDATE teacher_profiles SET verification_status='VERIFIED', verified_at=now(), verified_by=$2, rejection_reason=NULL, updated_at=now() WHERE user_id=$1`, id, admin)
		} else {
			_, err = tx.Exec(ctx, `UPDATE teacher_profiles SET verification_status='REJECTED', rejection_reason=$2, updated_at=now() WHERE user_id=$1`, id, reason)
		}
		if err != nil {
			return err
		}
		var vid uuid.UUID
		err := tx.QueryRow(ctx, `UPDATE teacher_verifications SET status=$2, reviewed_by=$3, reviewed_at=now(), reason=NULLIF($4,'')
			WHERE id=(SELECT id FROM teacher_verifications WHERE teacher_id=$1 AND status='PENDING' ORDER BY created_at DESC LIMIT 1) RETURNING id`,
			id, to, admin, reason).Scan(&vid)
		if platform.IsNoRows(err) {
			vid = uuid.New()
		} else if err != nil {
			return err
		}
		if err := audit(ctx, tx, admin, "TEACHER_"+to, "TEACHER", id.String(), map[string]any{"reason": reason}); err != nil {
			return err
		}
		return notify.Send(ctx, tx, notify.Event{UserID: id, Type: "TEACHER_VERIFICATION_" + to, Category: "ACCOUNT", Title: title, Body: body,
			DeepLink: "/teacher/profile", DedupeKey: "teacher-verif:" + vid.String()})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.invalidateTeacher(ctx, id)
	s.adminTeacher(c)
}

func (s *Server) adminApproveTeacher(c *gin.Context) { s.decideTeacher(c, true) }
func (s *Server) adminRejectTeacher(c *gin.Context)  { s.decideTeacher(c, false) }
