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

// ---------- refunds ----------

// requestRefundTx opens a refund request (idempotent per order) and alerts Admins.
func (s *Server) requestRefundTx(ctx context.Context, tx pgx.Tx, orderID uuid.UUID, by *uuid.UUID, reason string) error {
	var amount int64
	var status string
	if err := tx.QueryRow(ctx, `SELECT total_amount, status FROM orders WHERE id=$1`, orderID).Scan(&amount, &status); err != nil {
		return err
	}
	if status != "PAID" {
		return nil
	}
	var id uuid.UUID
	err := tx.QueryRow(ctx, `INSERT INTO refunds (order_id, requested_by, reason, amount) VALUES ($1,$2,$3,$4)
		ON CONFLICT (order_id) WHERE status IN ('REQUESTED','APPROVED','COMPLETED') DO NOTHING RETURNING id`, orderID, by, reason, amount).Scan(&id)
	if platform.IsNoRows(err) {
		return nil
	}
	if err != nil {
		return err
	}
	return notify.SendToAdmins(ctx, tx, notify.Event{Type: "REFUND_REQUESTED", Category: "ADMIN", Title: "Permintaan pengembalian dana",
		Body: reason, DeepLink: "/admin/transactions?refund=" + id.String(), DedupeKey: "refund-req:" + id.String()})
}

func (s *Server) requestRefund(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var req reasonReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var owner uuid.UUID
		var status string
		err := tx.QueryRow(ctx, `SELECT parent_id, status FROM orders WHERE id=$1 FOR UPDATE`, id).Scan(&owner, &status)
		if platform.IsNoRows(err) || (err == nil && owner != me(c).ID) {
			return httpx.NotFound("Pesanan")
		}
		if err != nil {
			return err
		}
		if status != "PAID" {
			return httpx.Conflict("INVALID_TRANSITION", "Pengembalian dana hanya untuk pesanan yang sudah dibayar")
		}
		var exists bool
		if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM refunds WHERE order_id=$1 AND status IN ('REQUESTED','APPROVED','COMPLETED'))`, id).Scan(&exists); err != nil {
			return err
		}
		if exists {
			return httpx.Conflict("CONFLICT", "Permintaan pengembalian dana untuk pesanan ini sudah ada")
		}
		pid := me(c).ID
		return s.requestRefundTx(ctx, tx, id, &pid, req.Reason)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := s.queryRefunds(ctx, ` WHERE r.order_id=$1`, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.Created(c, out[0])
}

type RefundDTO struct {
	ID          uuid.UUID  `json:"id"`
	OrderID     uuid.UUID  `json:"order_id"`
	OrderCode   string     `json:"order_code"`
	Reason      string     `json:"reason"`
	Status      string     `json:"status"`
	Amount      int64      `json:"amount"`
	ReviewNote  *string    `json:"review_note"`
	ReviewedAt  *time.Time `json:"reviewed_at"`
	CompletedAt *time.Time `json:"completed_at"`
	CreatedAt   time.Time  `json:"created_at"`
}

const refundsFrom = ` FROM refunds r JOIN orders o ON o.id=r.order_id`

// queryRefunds returns every refund matching where (no limit); used for single-item and order-detail lookups.
func (s *Server) queryRefunds(ctx context.Context, where string, args ...any) ([]RefundDTO, error) {
	return s.selectRefunds(ctx, where+` ORDER BY r.created_at DESC, r.id DESC`, args...)
}

func (s *Server) selectRefunds(ctx context.Context, tail string, args ...any) ([]RefundDTO, error) {
	rows, err := s.DB.Pool.Query(ctx, `SELECT r.id, r.order_id, o.order_code, r.reason, r.status, r.amount, r.review_note, r.reviewed_at, r.completed_at, r.created_at`+
		refundsFrom+tail, args...)
	if err != nil {
		return nil, err
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (RefundDTO, error) {
		var v RefundDTO
		return v, r.Scan(&v.ID, &v.OrderID, &v.OrderCode, &v.Reason, &v.Status, &v.Amount, &v.ReviewNote, &v.ReviewedAt, &v.CompletedAt, &v.CreatedAt)
	})
	if out == nil {
		out = []RefundDTO{}
	}
	return out, err
}

// adminRefunds lists refunds newest first, paginated (TT-022), optionally filtered by status.
func (s *Server) adminRefunds(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	where := ` WHERE ($1='' OR r.status=$1)`
	status := c.Query("status")
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*)`+refundsFrom+where, status).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := s.selectRefunds(ctx, where+` ORDER BY r.created_at DESC, r.id DESC LIMIT $2 OFFSET $3`, status, pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) decideRefund(c *gin.Context, approve bool) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	note := ""
	if !approve {
		var req reasonReq
		if err := httpx.Bind(c, &req); err != nil {
			httpx.Fail(c, err)
			return
		}
		note = req.Reason
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var status string
		var orderID, parentID uuid.UUID
		err := tx.QueryRow(ctx, `SELECT r.status, r.order_id, o.parent_id FROM refunds r JOIN orders o ON o.id=r.order_id WHERE r.id=$1 FOR UPDATE OF r`, id).Scan(&status, &orderID, &parentID)
		if platform.IsNoRows(err) {
			return httpx.NotFound("Pengembalian dana")
		}
		if err != nil {
			return err
		}
		if status != "REQUESTED" {
			return httpx.Conflict("INVALID_TRANSITION", "Pengembalian dana sudah diputuskan")
		}
		to := "APPROVED"
		if !approve {
			to = "REJECTED"
		}
		if _, err := tx.Exec(ctx, `UPDATE refunds SET status=$2, reviewed_by=$3, reviewed_at=now(), review_note=NULLIF($4,''), updated_at=now() WHERE id=$1`, id, to, me(c).ID, note); err != nil {
			return err
		}
		if err := audit(ctx, tx, me(c).ID, "REFUND_"+to, "REFUND", id.String(), map[string]any{"note": note}); err != nil {
			return err
		}
		body := "Permintaan pengembalian dana disetujui. Dana akan dikembalikan oleh Midtrans; status pesanan berubah setelah Midtrans mengonfirmasi."
		if !approve {
			body = "Permintaan pengembalian dana ditolak: " + note
		}
		return notify.Send(ctx, tx, notify.Event{UserID: parentID, Type: "REFUND_" + to, Category: "PAYMENT", Title: "Status pengembalian dana", Body: body,
			DeepLink: "orders/" + orderID.String(), DedupeKey: "refund-decision:" + id.String()})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := s.queryRefunds(ctx, ` WHERE r.id=$1`, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out[0])
}

func (s *Server) adminApproveRefund(c *gin.Context) { s.decideRefund(c, true) }
func (s *Server) adminRejectRefund(c *gin.Context)  { s.decideRefund(c, false) }

// ---------- earnings ----------

func parseRange(c *gin.Context) (*time.Time, *time.Time, error) {
	var from, to *time.Time
	if v := c.Query("from"); v != "" {
		t, err := time.ParseInLocation("2006-01-02", v, jakarta)
		if err != nil {
			return nil, nil, httpx.Field("from", "format YYYY-MM-DD")
		}
		from = &t
	}
	if v := c.Query("to"); v != "" {
		t, err := time.ParseInLocation("2006-01-02", v, jakarta)
		if err != nil {
			return nil, nil, httpx.Field("to", "format YYYY-MM-DD")
		}
		t = t.AddDate(0, 0, 1)
		to = &t
	}
	return from, to, nil
}

func (s *Server) earningsSummary(c *gin.Context) {
	from, to, err := parseRange(c)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var gross, comm, net, available, pending, paidOut int64
	err = s.DB.Pool.QueryRow(c.Request.Context(), `SELECT
		COALESCE(sum(gross_amount) FILTER (WHERE status<>'VOID'),0), COALESCE(sum(commission_amount) FILTER (WHERE status<>'VOID'),0),
		COALESCE(sum(net_amount) FILTER (WHERE status<>'VOID'),0),
		COALESCE(sum(net_amount) FILTER (WHERE status='EARNED' AND payout_id IS NULL),0),
		COALESCE(sum(net_amount) FILTER (WHERE status='PENDING' OR (status='EARNED' AND payout_id IS NOT NULL)),0),
		COALESCE(sum(net_amount) FILTER (WHERE status='PAID_OUT'),0)
		FROM commissions WHERE teacher_id=$1 AND ($2::timestamptz IS NULL OR created_at >= $2) AND ($3::timestamptz IS NULL OR created_at < $3)`,
		me(c).ID, from, to).Scan(&gross, &comm, &net, &available, &pending, &paidOut)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"gross": gross, "commission": comm, "net": net, "available": available, "pending": pending, "paid_out": paidOut})
}

func (s *Server) earningsTransactions(c *gin.Context) {
	from, to, err := parseRange(c)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	where := ` WHERE cm.teacher_id=$1 AND ($2::timestamptz IS NULL OR cm.created_at >= $2) AND ($3::timestamptz IS NULL OR cm.created_at < $3)`
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM commissions cm`+where, me(c).ID, from, to).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT cm.id, o.order_code, cm.source_type, cm.title, cm.gross_amount, cm.rate_bps, cm.commission_amount, cm.net_amount, cm.status, cm.created_at
		FROM commissions cm JOIN orders o ON o.id=cm.order_id`+where+` ORDER BY cm.created_at DESC LIMIT $4 OFFSET $5`, me(c).ID, from, to, pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	type tr struct {
		ID         uuid.UUID `json:"id"`
		OrderCode  string    `json:"order_code"`
		SourceType string    `json:"source_type"`
		Title      string    `json:"title"`
		Gross      int64     `json:"gross_amount"`
		RateBps    int       `json:"rate_bps"`
		Commission int64     `json:"commission_amount"`
		Net        int64     `json:"net_amount"`
		Status     string    `json:"status"`
		CreatedAt  time.Time `json:"created_at"`
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (tr, error) {
		var v tr
		return v, r.Scan(&v.ID, &v.OrderCode, &v.SourceType, &v.Title, &v.Gross, &v.RateBps, &v.Commission, &v.Net, &v.Status, &v.CreatedAt)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}

// ---------- payouts (simulated processing) ----------

type PayoutDTO struct {
	ID          uuid.UUID  `json:"id"`
	TeacherID   uuid.UUID  `json:"teacher_id"`
	TeacherName string     `json:"teacher_name"`
	Amount      int64      `json:"amount"`
	Status      string     `json:"status"`
	Note        *string    `json:"note"`
	Simulated   bool       `json:"simulated"`
	CreatedAt   time.Time  `json:"created_at"`
	ProcessedAt *time.Time `json:"processed_at"`
}

const payoutsFrom = ` FROM payouts p JOIN users u ON u.id=p.teacher_id`

// queryPayouts returns every payout matching where (no limit); used for single-item lookups.
func (s *Server) queryPayouts(ctx context.Context, where string, args ...any) ([]PayoutDTO, error) {
	return s.selectPayouts(ctx, where+` ORDER BY p.created_at DESC, p.id DESC`, args...)
}

func (s *Server) selectPayouts(ctx context.Context, tail string, args ...any) ([]PayoutDTO, error) {
	rows, err := s.DB.Pool.Query(ctx, `SELECT p.id, p.teacher_id, u.name, p.amount, p.status, p.note, p.created_at, p.processed_at`+
		payoutsFrom+tail, args...)
	if err != nil {
		return nil, err
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (PayoutDTO, error) {
		v := PayoutDTO{Simulated: true}
		return v, r.Scan(&v.ID, &v.TeacherID, &v.TeacherName, &v.Amount, &v.Status, &v.Note, &v.CreatedAt, &v.ProcessedAt)
	})
	if out == nil {
		out = []PayoutDTO{}
	}
	return out, err
}

// pagedPayouts serves a paginated payout list (TT-022): count and page use the same WHERE, with
// one bound argument ($1) and a deterministic newest-first order so pages never overlap.
func (s *Server) pagedPayouts(c *gin.Context, where string, arg any) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*)`+payoutsFrom+where, arg).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := s.selectPayouts(ctx, where+` ORDER BY p.created_at DESC, p.id DESC LIMIT $2 OFFSET $3`, arg, pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) teacherPayouts(c *gin.Context) {
	s.pagedPayouts(c, ` WHERE p.teacher_id=$1`, me(c).ID)
}

func (s *Server) adminPayouts(c *gin.Context) {
	s.pagedPayouts(c, ` WHERE ($1='' OR p.status=$1)`, c.Query("status"))
}

func (s *Server) adminCreatePayout(c *gin.Context) {
	var req struct {
		TeacherID uuid.UUID `json:"teacher_id" binding:"required"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var id uuid.UUID
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		// Lock the teacher's available commissions so concurrent payouts cannot claim them twice.
		rows, err := tx.Query(ctx, `SELECT id, net_amount FROM commissions WHERE teacher_id=$1 AND status='EARNED' AND payout_id IS NULL FOR UPDATE`, req.TeacherID)
		if err != nil {
			return err
		}
		type cm struct {
			id  uuid.UUID
			net int64
		}
		cms, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (cm, error) {
			var v cm
			return v, r.Scan(&v.id, &v.net)
		})
		if err != nil {
			return err
		}
		var total int64
		ids := make([]uuid.UUID, 0, len(cms))
		for _, x := range cms {
			total += x.net
			ids = append(ids, x.id)
		}
		if total <= 0 {
			return httpx.Conflict("CONFLICT", "Tidak ada pendapatan yang dapat dibayarkan")
		}
		if err := tx.QueryRow(ctx, `INSERT INTO payouts (teacher_id, amount, created_by, note) VALUES ($1,$2,$3,'Simulasi pencairan: tidak ada dana yang ditransfer') RETURNING id`,
			req.TeacherID, total, me(c).ID).Scan(&id); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `UPDATE commissions SET payout_id=$2, updated_at=now() WHERE id = ANY($1)`, ids, id); err != nil {
			return err
		}
		return audit(ctx, tx, me(c).ID, "PAYOUT_CREATED", "PAYOUT", id.String(), map[string]any{"amount": total, "teacher_id": req.TeacherID})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := s.queryPayouts(ctx, ` WHERE p.id=$1`, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.Created(c, out[0])
}

func (s *Server) decidePayout(c *gin.Context, process bool) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	reason := ""
	if !process {
		var req reasonReq
		if err := httpx.Bind(c, &req); err != nil {
			httpx.Fail(c, err)
			return
		}
		reason = req.Reason
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var status string
		var teacher uuid.UUID
		var amount int64
		err := tx.QueryRow(ctx, `SELECT status, teacher_id, amount FROM payouts WHERE id=$1 FOR UPDATE`, id).Scan(&status, &teacher, &amount)
		if platform.IsNoRows(err) {
			return httpx.NotFound("Pencairan")
		}
		if err != nil {
			return err
		}
		if status != "PENDING" {
			return httpx.Conflict("INVALID_TRANSITION", "Pencairan sudah diproses")
		}
		if process {
			// Recompute from commissions still EARNED under lock: refunds since creation void
			// commissions, and a payout must never include them (review F-03).
			if err := tx.QueryRow(ctx, `SELECT COALESCE(sum(net_amount),0) FROM (SELECT net_amount FROM commissions
				WHERE payout_id=$1 AND status='EARNED' FOR UPDATE) x`, id).Scan(&amount); err != nil {
				return err
			}
			if _, err := tx.Exec(ctx, `UPDATE commissions SET payout_id=NULL, updated_at=now() WHERE payout_id=$1 AND status<>'EARNED'`, id); err != nil {
				return err
			}
			if amount <= 0 {
				return httpx.Conflict("CONFLICT", "Semua pendapatan dalam pencairan ini sudah dibatalkan; tolak pencairan ini")
			}
			if _, err := tx.Exec(ctx, `UPDATE payouts SET amount=$2 WHERE id=$1`, id, amount); err != nil {
				return err
			}
		}
		title, body, typ := "Pencairan disimulasikan", "Pencairan Rp "+formatIDR(amount)+" ditandai diproses (SIMULASI: tidak ada dana yang ditransfer).", "PAYOUT_PROCESSED_SIMULATED"
		if process {
			if _, err := tx.Exec(ctx, `UPDATE payouts SET status='PROCESSED_SIMULATED', processed_at=now(), updated_at=now() WHERE id=$1`, id); err != nil {
				return err
			}
			if _, err := tx.Exec(ctx, `UPDATE commissions SET status='PAID_OUT', updated_at=now() WHERE payout_id=$1 AND status='EARNED'`, id); err != nil {
				return err
			}
		} else {
			title, body, typ = "Pencairan ditolak", "Pencairan ditolak: "+reason, "PAYOUT_REJECTED"
			if _, err := tx.Exec(ctx, `UPDATE payouts SET status='REJECTED', note=$2, updated_at=now() WHERE id=$1`, id, reason); err != nil {
				return err
			}
			if _, err := tx.Exec(ctx, `UPDATE commissions SET payout_id=NULL, updated_at=now() WHERE payout_id=$1`, id); err != nil {
				return err
			}
		}
		if err := audit(ctx, tx, me(c).ID, typ, "PAYOUT", id.String(), map[string]any{"reason": reason}); err != nil {
			return err
		}
		return notify.Send(ctx, tx, notify.Event{UserID: teacher, Type: typ, Category: "EARNINGS", Title: title, Body: body,
			DeepLink: "/teacher/earnings", DedupeKey: "payout:" + id.String()})
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := s.queryPayouts(ctx, ` WHERE p.id=$1`, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out[0])
}

func (s *Server) adminProcessPayout(c *gin.Context) { s.decidePayout(c, true) }
func (s *Server) adminRejectPayout(c *gin.Context)  { s.decidePayout(c, false) }

func formatIDR(n int64) string {
	s := []byte{}
	str := []byte(itoa(n))
	for i, ch := range str {
		if i > 0 && (len(str)-i)%3 == 0 {
			s = append(s, '.')
		}
		s = append(s, ch)
	}
	return string(s)
}

func itoa(n int64) string {
	if n == 0 {
		return "0"
	}
	neg := n < 0
	if neg {
		n = -n
	}
	var b []byte
	for n > 0 {
		b = append([]byte{byte('0' + n%10)}, b...)
		n /= 10
	}
	if neg {
		b = append([]byte{'-'}, b...)
	}
	return string(b)
}
