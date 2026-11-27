package app

import (
	"encoding/json"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/platform"
)

// ---------- dashboards (all metrics derived from persisted records) ----------

func (s *Server) teacherDashboard(c *gin.Context) {
	ctx := c.Request.Context()
	id := me(c).ID
	var published, pending, sales, upcoming int
	var gross, net int64
	err := s.DB.Pool.QueryRow(ctx, `SELECT
		(SELECT count(*) FROM materials WHERE teacher_id=$1 AND status='APPROVED'),
		(SELECT count(*) FROM materials WHERE teacher_id=$1 AND status='PENDING'),
		(SELECT count(*) FROM commissions WHERE teacher_id=$1 AND source_type='MATERIAL' AND status<>'VOID'),
		(SELECT COALESCE(sum(gross_amount),0) FROM commissions WHERE teacher_id=$1 AND status<>'VOID'),
		(SELECT COALESCE(sum(net_amount),0) FROM commissions WHERE teacher_id=$1 AND status<>'VOID'),
		(SELECT count(*) FROM consultation_bookings WHERE teacher_id=$1 AND status IN ('WAITING_CONFIRMATION','CONFIRMED') AND end_at > now())`, id).
		Scan(&published, &pending, &sales, &gross, &net, &upcoming)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT type, title, created_at FROM notifications WHERE user_id=$1 ORDER BY created_at DESC LIMIT 8`, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	type act struct {
		Type      string    `json:"type"`
		Title     string    `json:"title"`
		CreatedAt time.Time `json:"created_at"`
	}
	recent, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (act, error) {
		var a act
		return a, r.Scan(&a.Type, &a.Title, &a.CreatedAt)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if recent == nil {
		recent = []act{}
	}
	httpx.OK(c, gin.H{"published_materials": published, "pending_materials": pending, "sales_count": sales, "gross_sales": gross,
		"net_earnings": net, "upcoming_bookings": upcoming, "recent_activity": recent})
}

func groupCount(c *gin.Context, q platform.Querier, sql string) (map[string]int, error) {
	rows, err := q.Query(c.Request.Context(), sql)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := map[string]int{}
	for rows.Next() {
		var k string
		var n int
		if err := rows.Scan(&k, &n); err != nil {
			return nil, err
		}
		out[k] = n
	}
	return out, rows.Err()
}

func (s *Server) adminDashboard(c *gin.Context) {
	ctx := c.Request.Context()
	var parents, teachers, pv, pm, activeSubs int
	var revenue, commission int64
	err := s.DB.Pool.QueryRow(ctx, `SELECT
		(SELECT count(*) FROM users WHERE role='PARENT'), (SELECT count(*) FROM users WHERE role='TEACHER'),
		(SELECT count(*) FROM teacher_profiles WHERE verification_status='PENDING'), (SELECT count(*) FROM materials WHERE status='PENDING'),
		(SELECT count(*) FROM subscriptions WHERE status='ACTIVE' AND ends_at > now()),
		(SELECT COALESCE(sum(total_amount),0) FROM orders WHERE status='PAID'),
		(SELECT COALESCE(sum(commission_amount),0) FROM commissions WHERE status IN ('EARNED','PAID_OUT'))`).
		Scan(&parents, &teachers, &pv, &pm, &activeSubs, &revenue, &commission)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	orders, err := groupCount(c, s.DB.Pool, `SELECT status, count(*) FROM orders GROUP BY status`)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	bookings, err := groupCount(c, s.DB.Pool, `SELECT status, count(*) FROM consultation_bookings GROUP BY status`)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	logs, err := s.queryAudit(c, ` ORDER BY a.created_at DESC LIMIT 10`)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"parents": parents, "teachers": teachers, "pending_verifications": pv, "pending_materials": pm, "orders_by_status": orders,
		"active_subscriptions": activeSubs, "bookings_by_status": bookings, "revenue_total": revenue, "commission_total": commission, "recent_audit": logs})
}

// ---------- users ----------

func (s *Server) adminUsers(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	where := ` WHERE ($1='' OR role=$1) AND ($2='' OR status=$2) AND ($3='' OR name ILIKE '%'||$3||'%' OR email ILIKE '%'||$3||'%')`
	args := []any{c.Query("role"), c.Query("status"), c.Query("q")}
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM users`+where, args...).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT `+userCols+` FROM users`+where+` ORDER BY created_at DESC LIMIT $4 OFFSET $5`, append(args, pg.Size, pg.Offset())...)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	defer rows.Close()
	var out []*UserDTO
	for rows.Next() {
		u, err := scanUser(rows)
		if err != nil {
			httpx.Fail(c, err)
			return
		}
		out = append(out, u)
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) adminUser(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	u, err := scanUser(s.DB.Pool.QueryRow(ctx, `SELECT `+userCols+` FROM users WHERE id=$1`, id))
	if platform.IsNoRows(err) {
		httpx.Fail(c, httpx.NotFound("Pengguna"))
		return
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var reason *string
	_ = s.DB.Pool.QueryRow(ctx, `SELECT suspended_reason FROM users WHERE id=$1`, id).Scan(&reason)
	// Counts only: Admins do not get unrestricted access to private parent learning activity.
	var orders, bookings, materials int
	_ = s.DB.Pool.QueryRow(ctx, `SELECT (SELECT count(*) FROM orders WHERE parent_id=$1), (SELECT count(*) FROM consultation_bookings WHERE parent_id=$1 OR teacher_id=$1),
		(SELECT count(*) FROM materials WHERE teacher_id=$1)`, id).Scan(&orders, &bookings, &materials)
	out := gin.H{"user": u, "suspended_reason": reason, "counts": gin.H{"orders": orders, "bookings": bookings, "materials": materials}}
	if u.Role == auth.RoleTeacher {
		if tp, err := s.loadTeacherProfile(ctx, s.DB.Pool, id); err == nil {
			out["teacher_profile"] = tp
		}
	}
	httpx.OK(c, out)
}

func (s *Server) adminSetUserStatus(c *gin.Context, suspend bool) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	reason := ""
	if suspend {
		var req reasonReq
		if err := httpx.Bind(c, &req); err != nil {
			httpx.Fail(c, err)
			return
		}
		reason = req.Reason
		if id == me(c).ID {
			httpx.Fail(c, httpx.Conflict("CONFLICT", "Anda tidak dapat menangguhkan akun sendiri"))
			return
		}
	}
	ctx := c.Request.Context()
	var role string
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		// Serialise admin-status changes so two admins cannot suspend each other concurrently.
		if _, err := tx.Exec(ctx, `SELECT pg_advisory_xact_lock(4242)`); err != nil {
			return err
		}
		var status string
		err := tx.QueryRow(ctx, `SELECT role, status FROM users WHERE id=$1 FOR UPDATE`, id).Scan(&role, &status)
		if platform.IsNoRows(err) {
			return httpx.NotFound("Pengguna")
		}
		if err != nil {
			return err
		}
		if suspend && role == auth.RoleAdmin {
			var others int
			if err := tx.QueryRow(ctx, `SELECT count(*) FROM users WHERE role='ADMIN' AND status='ACTIVE' AND id<>$1`, id).Scan(&others); err != nil {
				return err
			}
			if others == 0 {
				return httpx.Conflict("LAST_ADMIN", "Tidak dapat menangguhkan admin aktif terakhir")
			}
		}
		if suspend {
			_, err = tx.Exec(ctx, `UPDATE users SET status='SUSPENDED', suspended_reason=$2, token_version=token_version+1, updated_at=now() WHERE id=$1`, id, reason)
			if err == nil {
				_, err = tx.Exec(ctx, `UPDATE refresh_tokens SET revoked_at=now() WHERE user_id=$1 AND revoked_at IS NULL`, id)
			}
		} else {
			_, err = tx.Exec(ctx, `UPDATE users SET status='ACTIVE', suspended_reason=NULL, updated_at=now() WHERE id=$1`, id)
		}
		if err != nil {
			return err
		}
		action := "USER_ACTIVATED"
		if suspend {
			action = "USER_SUSPENDED"
		}
		return audit(ctx, tx, me(c).ID, action, "USER", id.String(), map[string]any{"reason": reason})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if role == auth.RoleTeacher {
		s.invalidateTeacher(ctx, id)
	}
	s.adminUser(c)
}

func (s *Server) adminSuspendUser(c *gin.Context)  { s.adminSetUserStatus(c, true) }
func (s *Server) adminActivateUser(c *gin.Context) { s.adminSetUserStatus(c, false) }

// ---------- reports ----------

func (s *Server) adminReports(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	where := ` WHERE ($1='' OR r.status=$1) AND ($2='' OR r.target_type=$2)`
	args := []any{c.Query("status"), c.Query("target_type")}
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM user_reports r`+where, args...).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT r.id, u.name, u.role, r.target_type, r.target_id, r.reason, r.status, r.resolution, r.resolved_at, r.created_at
		FROM user_reports r JOIN users u ON u.id=r.reporter_id`+where+` ORDER BY r.created_at DESC LIMIT $3 OFFSET $4`, append(args, pg.Size, pg.Offset())...)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	type rep struct {
		ID           uuid.UUID  `json:"id"`
		ReporterName string     `json:"reporter_name"`
		ReporterRole string     `json:"reporter_role"`
		TargetType   string     `json:"target_type"`
		TargetID     *uuid.UUID `json:"target_id"`
		Reason       string     `json:"reason"`
		Status       string     `json:"status"`
		Resolution   *string    `json:"resolution"`
		ResolvedAt   *time.Time `json:"resolved_at"`
		CreatedAt    time.Time  `json:"created_at"`
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (rep, error) {
		var v rep
		return v, r.Scan(&v.ID, &v.ReporterName, &v.ReporterRole, &v.TargetType, &v.TargetID, &v.Reason, &v.Status, &v.Resolution, &v.ResolvedAt, &v.CreatedAt)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) adminResolveReport(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var req struct {
		Status     string `json:"status" binding:"required,oneof=RESOLVED DISMISSED"`
		Resolution string `json:"resolution" binding:"required,min=3,max=1000"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		tag, err := tx.Exec(ctx, `UPDATE user_reports SET status=$2, resolution=$3, resolved_by=$4, resolved_at=now() WHERE id=$1 AND status='OPEN'`, id, req.Status, req.Resolution, me(c).ID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 {
			return httpx.Conflict("INVALID_TRANSITION", "Laporan tidak ditemukan atau sudah ditutup")
		}
		return audit(ctx, tx, me(c).ID, "REPORT_"+req.Status, "REPORT", id.String(), map[string]any{"resolution": req.Resolution})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.NoContent(c)
}

// ---------- analytics, audit, broadcast ----------

func (s *Server) adminRevenue(c *gin.Context) {
	from, to, err := parseRange(c)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if from == nil {
		t := s.now().In(jakarta).AddDate(0, 0, -30)
		from = &t
	}
	rows, err := s.DB.Pool.Query(c.Request.Context(), `SELECT to_char(date_trunc('day', o.paid_at AT TIME ZONE 'Asia/Jakarta'),'YYYY-MM-DD') d,
		sum(o.total_amount), COALESCE(sum(cm.commission_amount) FILTER (WHERE cm.status<>'VOID'),0), count(*)
		FROM orders o LEFT JOIN commissions cm ON cm.order_id=o.id WHERE o.status='PAID' AND o.paid_at >= $1 AND ($2::timestamptz IS NULL OR o.paid_at < $2)
		GROUP BY d ORDER BY d`, *from, to)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	type day struct {
		Date       string `json:"date"`
		Gross      int64  `json:"gross"`
		Commission int64  `json:"commission"`
		Orders     int    `json:"orders"`
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (day, error) {
		var d day
		return d, r.Scan(&d.Date, &d.Gross, &d.Commission, &d.Orders)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if out == nil {
		out = []day{}
	}
	httpx.OK(c, out)
}

type auditDTO struct {
	ID         uuid.UUID       `json:"id"`
	ActorName  *string         `json:"actor_name"`
	Action     string          `json:"action"`
	TargetType string          `json:"target_type"`
	TargetID   *string         `json:"target_id"`
	Details    json.RawMessage `json:"details"`
	CreatedAt  time.Time       `json:"created_at"`
}

func (s *Server) queryAudit(c *gin.Context, tail string, args ...any) ([]auditDTO, error) {
	rows, err := s.DB.Pool.Query(c.Request.Context(), `SELECT a.id, u.name, a.action, a.target_type, a.target_id, a.details, a.created_at
		FROM administrative_audit_logs a LEFT JOIN users u ON u.id=a.actor_id`+tail, args...)
	if err != nil {
		return nil, err
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (auditDTO, error) {
		var a auditDTO
		return a, r.Scan(&a.ID, &a.ActorName, &a.Action, &a.TargetType, &a.TargetID, &a.Details, &a.CreatedAt)
	})
	if out == nil {
		out = []auditDTO{}
	}
	return out, err
}

func (s *Server) adminAuditLogs(c *gin.Context) {
	pg := httpx.ParsePage(c)
	actor := c.Query("actor_id")
	if actor != "" {
		if _, err := uuid.Parse(actor); err != nil {
			httpx.Fail(c, httpx.Field("actor_id", "ID tidak valid"))
			return
		}
	}
	where := ` WHERE ($1='' OR a.actor_id::text=$1) AND ($2='' OR a.action ILIKE '%'||$2||'%')`
	var total int
	if err := s.DB.Pool.QueryRow(c.Request.Context(), `SELECT count(*) FROM administrative_audit_logs a`+where, actor, c.Query("action")).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := s.queryAudit(c, where+` ORDER BY a.created_at DESC LIMIT $3 OFFSET $4`, actor, c.Query("action"), pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) adminBroadcast(c *gin.Context) {
	var req struct {
		Audience string `json:"audience" binding:"required,oneof=PARENT TEACHER ALL"`
		Title    string `json:"title" binding:"required,min=3,max=120"`
		Body     string `json:"body" binding:"required,min=3,max=1000"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	bid := uuid.NewString()
	var n int
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		rows, err := tx.Query(ctx, `SELECT id, role FROM users WHERE status='ACTIVE' AND role<>'ADMIN' AND ($1='ALL' OR role=$1)`, req.Audience)
		if err != nil {
			return err
		}
		type r struct {
			id   uuid.UUID
			role string
		}
		us, err := pgx.CollectRows(rows, func(x pgx.CollectableRow) (r, error) {
			var v r
			return v, x.Scan(&v.id, &v.role)
		})
		if err != nil {
			return err
		}
		for _, u := range us {
			link := "notifications"
			if u.role == auth.RoleTeacher {
				link = "/teacher/notifications"
			}
			if err := notify.Send(ctx, tx, notify.Event{UserID: u.id, Type: "ANNOUNCEMENT", Category: "ANNOUNCEMENT", Title: req.Title, Body: req.Body,
				DeepLink: link, DedupeKey: "broadcast:" + bid}); err != nil {
				return err
			}
		}
		n = len(us)
		return audit(ctx, tx, me(c).ID, "BROADCAST_SENT", "NOTIFICATION", bid, map[string]any{"audience": req.Audience, "recipients": n, "title": req.Title})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"recipients": n, "note": "Notifikasi dalam aplikasi tersimpan. Push hanya terkirim bila FCM dikonfigurasi."})
}
