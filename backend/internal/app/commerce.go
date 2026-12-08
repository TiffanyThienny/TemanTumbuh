package app

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/payment"
	"github.com/temantumbuh/backend/internal/platform"
)

type OrderItemDTO struct {
	ItemType   string     `json:"item_type"`
	Title      string     `json:"title"`
	UnitPrice  int64      `json:"unit_price"`
	Quantity   int        `json:"quantity"`
	MaterialID *uuid.UUID `json:"material_id"`
	PlanID     *uuid.UUID `json:"plan_id"`
	BookingID  *uuid.UUID `json:"booking_id"`
}

type PaymentDTO struct {
	Provider     string  `json:"provider"`
	Status       string  `json:"status"`
	SnapToken    *string `json:"snap_token"`
	RedirectURL  *string `json:"redirect_url"`
	PaymentType  *string `json:"payment_type"`
	ClientKey    string  `json:"client_key,omitempty"`
	IsProduction bool    `json:"is_production"`
}

type OrderDTO struct {
	ID          uuid.UUID      `json:"id"`
	OrderCode   string         `json:"order_code"`
	ParentID    uuid.UUID      `json:"-"`
	ParentName  string         `json:"parent_name,omitempty"`
	Type        string         `json:"type"`
	Status      string         `json:"status"`
	TotalAmount int64          `json:"total_amount"`
	Currency    string         `json:"currency"`
	Items       []OrderItemDTO `json:"items"`
	Payment     *PaymentDTO    `json:"payment"`
	ExpiresAt   time.Time      `json:"expires_at"`
	PaidAt      *time.Time     `json:"paid_at"`
	CreatedAt   time.Time      `json:"created_at"`
	UpdatedAt   time.Time      `json:"updated_at"`
}

const orderSelect = `SELECT o.id, o.order_code, o.parent_id, u.name, o.type, o.status, o.total_amount, o.currency, o.expires_at, o.paid_at,
	o.created_at, o.updated_at, p.provider, p.status, p.snap_token, p.redirect_url, p.payment_type
	FROM orders o JOIN users u ON u.id=o.parent_id JOIN payments p ON p.order_id=o.id`

func (s *Server) scanOrder(r pgx.Row) (*OrderDTO, error) {
	o := &OrderDTO{Payment: &PaymentDTO{}}
	err := r.Scan(&o.ID, &o.OrderCode, &o.ParentID, &o.ParentName, &o.Type, &o.Status, &o.TotalAmount, &o.Currency, &o.ExpiresAt, &o.PaidAt,
		&o.CreatedAt, &o.UpdatedAt, &o.Payment.Provider, &o.Payment.Status, &o.Payment.SnapToken, &o.Payment.RedirectURL, &o.Payment.PaymentType)
	return o, err
}

func (s *Server) fillItems(ctx context.Context, orders []*OrderDTO) error {
	if len(orders) == 0 {
		return nil
	}
	ids := make([]uuid.UUID, len(orders))
	idx := map[uuid.UUID]*OrderDTO{}
	for i, o := range orders {
		ids[i], idx[o.ID] = o.ID, o
		o.Items = []OrderItemDTO{}
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT order_id, item_type, title, unit_price, quantity, material_id, plan_id, booking_id FROM order_items WHERE order_id = ANY($1)`, ids)
	if err != nil {
		return err
	}
	defer rows.Close()
	for rows.Next() {
		var oid uuid.UUID
		var it OrderItemDTO
		if err := rows.Scan(&oid, &it.ItemType, &it.Title, &it.UnitPrice, &it.Quantity, &it.MaterialID, &it.PlanID, &it.BookingID); err != nil {
			return err
		}
		idx[oid].Items = append(idx[oid].Items, it)
	}
	return rows.Err()
}

// presentOrder hides checkout credentials unless the order is still payable.
func (s *Server) presentOrder(o *OrderDTO) *OrderDTO {
	if o.Payment.Status != "PENDING" {
		o.Payment.SnapToken, o.Payment.RedirectURL = nil, nil
	}
	if s.Pay != nil {
		o.Payment.ClientKey, o.Payment.IsProduction = s.Pay.ClientKey(), s.Pay.IsProduction()
	}
	return o
}

func (s *Server) loadOrder(ctx context.Context, id uuid.UUID, parentID *uuid.UUID) (*OrderDTO, error) {
	o, err := s.scanOrder(s.DB.Pool.QueryRow(ctx, orderSelect+` WHERE o.id=$1 AND ($2::uuid IS NULL OR o.parent_id=$2)`, id, parentID))
	if platform.IsNoRows(err) {
		return nil, httpx.NotFound("Pesanan")
	}
	if err != nil {
		return nil, err
	}
	if err := s.fillItems(ctx, []*OrderDTO{o}); err != nil {
		return nil, err
	}
	return s.presentOrder(o), nil
}

func newOrderCode(now time.Time) string {
	b := make([]byte, 4)
	_, _ = rand.Read(b)
	return "TT-" + now.In(jakarta).Format("060102150405") + "-" + strings.ToUpper(hex.EncodeToString(b))
}

type orderReq struct {
	Type       string     `json:"type" binding:"required,oneof=MATERIAL SUBSCRIPTION CONSULTATION"`
	MaterialID *uuid.UUID `json:"material_id"`
	PlanID     *uuid.UUID `json:"plan_id"`
	BookingID  *uuid.UUID `json:"booking_id"`
}

type pricedItem struct {
	itemType, title      string
	price                int64
	materialID, planID   *uuid.UUID
	bookingID, teacherID *uuid.UUID
	expiresAt            time.Time
	existingOrder        *uuid.UUID
}

// priceItem validates the product and reads its price from trusted DB records (never from the client).
func (s *Server) priceItem(ctx context.Context, tx pgx.Tx, parent uuid.UUID, req orderReq) (*pricedItem, error) {
	exp := s.now().Add(time.Duration(s.Cfg.PaymentExpiryMinutes) * time.Minute)
	switch req.Type {
	case "MATERIAL":
		if req.MaterialID == nil {
			return nil, httpx.Field("material_id", "wajib diisi")
		}
		var title, status, ustatus string
		var price int64
		var teacher uuid.UUID
		err := tx.QueryRow(ctx, `SELECT m.title, m.status, m.price, m.teacher_id, u.status FROM materials m JOIN users u ON u.id=m.teacher_id WHERE m.id=$1 FOR SHARE OF m`,
			*req.MaterialID).Scan(&title, &status, &price, &teacher, &ustatus)
		if platform.IsNoRows(err) || (err == nil && (status != "APPROVED" || ustatus != "ACTIVE")) {
			return nil, httpx.NotFound("Materi")
		}
		if err != nil {
			return nil, err
		}
		if price <= 0 {
			return nil, httpx.Conflict("NOT_FOR_SALE", "Materi ini hanya tersedia melalui langganan")
		}
		var owned bool
		if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM entitlements WHERE parent_id=$1 AND material_id=$2 AND revoked_at IS NULL)`, parent, *req.MaterialID).Scan(&owned); err != nil {
			return nil, err
		}
		if owned {
			return nil, httpx.Conflict("ALREADY_OWNED", "Anda sudah memiliki materi ini")
		}
		it := &pricedItem{itemType: "MATERIAL", title: title, price: price, materialID: req.MaterialID, teacherID: &teacher, expiresAt: exp}
		var existing uuid.UUID
		if err := tx.QueryRow(ctx, `SELECT o.id FROM orders o JOIN order_items i ON i.order_id=o.id WHERE o.parent_id=$1 AND i.material_id=$2
			AND o.status='PENDING' AND o.expires_at > now() ORDER BY o.created_at DESC LIMIT 1`, parent, *req.MaterialID).Scan(&existing); err == nil {
			it.existingOrder = &existing
		}
		return it, nil
	case "SUBSCRIPTION":
		if req.PlanID == nil {
			return nil, httpx.Field("plan_id", "wajib diisi")
		}
		var name string
		var price int64
		err := tx.QueryRow(ctx, `SELECT name, price FROM subscription_plans WHERE id=$1 AND is_active`, *req.PlanID).Scan(&name, &price)
		if platform.IsNoRows(err) {
			return nil, httpx.NotFound("Paket langganan")
		}
		if err != nil {
			return nil, err
		}
		it := &pricedItem{itemType: "SUBSCRIPTION", title: "Langganan " + name, price: price, planID: req.PlanID, expiresAt: exp}
		var existing uuid.UUID
		if err := tx.QueryRow(ctx, `SELECT o.id FROM orders o JOIN order_items i ON i.order_id=o.id WHERE o.parent_id=$1 AND i.plan_id=$2
			AND o.status='PENDING' AND o.expires_at > now() ORDER BY o.created_at DESC LIMIT 1`, parent, *req.PlanID).Scan(&existing); err == nil {
			it.existingOrder = &existing
		}
		return it, nil
	case "CONSULTATION":
		if req.BookingID == nil {
			return nil, httpx.Field("booking_id", "wajib diisi")
		}
		var status, title string
		var price int64
		var owner, teacher uuid.UUID
		var hold *time.Time
		var orderID *uuid.UUID
		err := tx.QueryRow(ctx, `SELECT b.status, b.price, b.parent_id, b.teacher_id, b.hold_expires_at, b.order_id, cs.title
			FROM consultation_bookings b JOIN consultation_services cs ON cs.id=b.service_id WHERE b.id=$1 FOR UPDATE OF b`, *req.BookingID).
			Scan(&status, &price, &owner, &teacher, &hold, &orderID, &title)
		if platform.IsNoRows(err) || (err == nil && owner != parent) {
			return nil, httpx.NotFound("Booking")
		}
		if err != nil {
			return nil, err
		}
		if status != "PENDING_PAYMENT" || hold == nil || !hold.After(s.now()) {
			return nil, httpx.Conflict("SLOT_UNAVAILABLE", "Waktu penahanan jadwal habis atau booking tidak menunggu pembayaran. Buat booking baru.")
		}
		it := &pricedItem{itemType: "CONSULTATION", title: "Konsultasi: " + title, price: price, bookingID: req.BookingID, teacherID: &teacher, expiresAt: *hold}
		if orderID != nil {
			var st string
			if err := tx.QueryRow(ctx, `SELECT status FROM orders WHERE id=$1`, *orderID).Scan(&st); err == nil && st == "PENDING" {
				it.existingOrder = orderID
			}
		}
		return it, nil
	}
	return nil, httpx.Field("type", "tidak valid")
}

func (s *Server) createOrder(c *gin.Context) {
	var req orderReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if s.Pay == nil || !s.Pay.Configured() {
		httpx.Fail(c, httpx.E(503, "PAYMENT_NOT_CONFIGURED", "Pembayaran belum dikonfigurasi di server (Midtrans)"))
		return
	}
	ctx := c.Request.Context()
	parent := me(c)
	var orderID uuid.UUID
	var it *pricedItem
	var code string
	needCreate := true
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var err error
		if it, err = s.priceItem(ctx, tx, parent.ID, req); err != nil {
			return err
		}
		if it.existingOrder != nil {
			orderID = *it.existingOrder
			var token *string
			if err := tx.QueryRow(ctx, `SELECT o.order_code, p.snap_token FROM orders o JOIN payments p ON p.order_id=o.id WHERE o.id=$1`, orderID).Scan(&code, &token); err != nil {
				return err
			}
			needCreate = token == nil
			return nil
		}
		code = newOrderCode(s.now())
		if err := tx.QueryRow(ctx, `INSERT INTO orders (order_code, parent_id, type, total_amount, expires_at) VALUES ($1,$2,$3,$4,$5) RETURNING id`,
			code, parent.ID, req.Type, it.price, it.expiresAt).Scan(&orderID); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `INSERT INTO order_items (order_id, item_type, title, unit_price, material_id, plan_id, booking_id, teacher_id) VALUES ($1,$2,$3,$4,$5,$6,$7,$8)`,
			orderID, it.itemType, it.title, it.price, it.materialID, it.planID, it.bookingID, it.teacherID); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `INSERT INTO payments (order_id, provider, gross_amount) VALUES ($1,$2,$3)`, orderID, s.Pay.Name(), it.price); err != nil {
			return err
		}
		if it.bookingID != nil {
			if _, err := tx.Exec(ctx, `UPDATE consultation_bookings SET order_id=$2, updated_at=now() WHERE id=$1`, *it.bookingID, orderID); err != nil {
				return err
			}
		}
		return nil
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if needCreate {
		var email, phone string
		_ = s.DB.Pool.QueryRow(ctx, `SELECT email, COALESCE(phone,'') FROM users WHERE id=$1`, parent.ID).Scan(&email, &phone)
		minutes := int(time.Until(it.expiresAt).Minutes())
		if minutes < 1 {
			minutes = 1
		}
		itemID := "ITEM"
		for _, p := range []*uuid.UUID{it.materialID, it.planID, it.bookingID} {
			if p != nil {
				itemID = p.String()[:8]
			}
		}
		co, err := s.Pay.Create(ctx, payment.CreateRequest{OrderCode: code, Amount: it.price, ExpiryMinutes: minutes,
			Items:    []payment.Item{{ID: itemID, Name: it.title, Price: it.price, Qty: 1}},
			Customer: payment.Customer{Name: parent.Name, Email: email, Phone: phone}})
		if err != nil {
			s.Log.Error("midtrans create failed", "order_code", code, "err", err)
			_ = s.DB.Tx(ctx, func(tx pgx.Tx) error {
				_, err := tx.Exec(ctx, `UPDATE payments SET status='FAILED', provider_status='create_failed', updated_at=now() WHERE order_id=$1 AND status='PENDING'`, orderID)
				if err == nil {
					_, err = tx.Exec(ctx, `UPDATE orders SET status='FAILED', updated_at=now() WHERE id=$1 AND status='PENDING'`, orderID)
				}
				if err == nil {
					_, err = tx.Exec(ctx, `UPDATE consultation_bookings SET order_id=NULL WHERE order_id=$1 AND status='PENDING_PAYMENT'`, orderID)
				}
				return err
			})
			httpx.Fail(c, httpx.E(502, "PAYMENT_PROVIDER_ERROR", "Gagal membuat transaksi Midtrans. Coba lagi."))
			return
		}
		err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
			if _, err := tx.Exec(ctx, `UPDATE payments SET snap_token=$2, redirect_url=$3, updated_at=now() WHERE order_id=$1`, orderID, co.Token, co.RedirectURL); err != nil {
				return err
			}
			if _, err := tx.Exec(ctx, `INSERT INTO payment_events (payment_id, source, resulting_status, applied, dedupe_key)
				SELECT id, 'CREATE', 'PENDING', true, 'CREATE:'||$2 FROM payments WHERE order_id=$1 ON CONFLICT (dedupe_key) DO NOTHING`, orderID, code); err != nil {
				return err
			}
			return notify.Send(ctx, tx, notify.Event{UserID: parent.ID, Type: "PAYMENT_PENDING", Category: "PAYMENT", Title: "Menunggu pembayaran",
				Body: "Selesaikan pembayaran " + it.title + " sebelum " + fmtWIB(it.expiresAt) + ".", DeepLink: "orders/" + orderID.String(),
				DedupeKey: "payment-pending:" + orderID.String()})
		})
		if err != nil {
			httpx.Fail(c, err)
			return
		}
	}
	o, err := s.loadOrder(ctx, orderID, &parent.ID)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if needCreate {
		httpx.Created(c, o)
		return
	}
	httpx.OK(c, o)
}

func (s *Server) getOrder(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	pid := me(c).ID
	o, err := s.loadOrder(c.Request.Context(), id, &pid)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	c.Header("Cache-Control", "no-store")
	httpx.OK(c, o)
}

func (s *Server) listOrders(c *gin.Context, parentID *uuid.UUID) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	where := ` WHERE ($1::uuid IS NULL OR o.parent_id=$1) AND ($2='' OR o.status=$2) AND ($3='' OR o.type=$3)
		AND ($4='' OR o.created_at >= $4::date) AND ($5='' OR o.created_at < $5::date + 1) AND ($6='' OR o.order_code ILIKE '%'||$6||'%' OR u.email ILIKE '%'||$6||'%')`
	from, to := c.Query("from"), c.Query("to")
	for k, v := range map[string]string{"from": from, "to": to} {
		if v != "" {
			if _, err := time.Parse("2006-01-02", v); err != nil {
				httpx.Fail(c, httpx.Field(k, "format YYYY-MM-DD"))
				return
			}
		}
	}
	args := []any{parentID, c.Query("status"), c.Query("type"), from, to, c.Query("q")}
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM orders o JOIN users u ON u.id=o.parent_id`+where, args...).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, orderSelect+where+` ORDER BY o.created_at DESC LIMIT $7 OFFSET $8`, append(args, pg.Size, pg.Offset())...)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var out []*OrderDTO
	for rows.Next() {
		o, err := s.scanOrder(rows)
		if err != nil {
			rows.Close()
			httpx.Fail(c, err)
			return
		}
		out = append(out, s.presentOrder(o))
	}
	rows.Close()
	if err := s.fillItems(ctx, out); err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) myOrders(c *gin.Context)    { id := me(c).ID; s.listOrders(c, &id) }
func (s *Server) adminOrders(c *gin.Context) { s.listOrders(c, nil) }

// ---------- payment state machine ----------

var errUnknownOrder = errors.New("unknown order")

type amountMismatchError struct{ got string }

func (e amountMismatchError) Error() string { return "gross amount mismatch: " + e.got }

// applyStatus applies a verified provider status to an order. It is idempotent (dedupe key per
// distinct provider status) and monotonic (see payment.CanTransition). Fulfilment, entitlements,
// commissions, refunds, and notifications happen in the same transaction.
func (s *Server) applyStatus(ctx context.Context, st *payment.TxStatus, source string) (applied bool, err error) {
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		var (
			orderID, paymentID, parentID uuid.UUID
			orderType, cur               string
			amount                       int64
		)
		err := tx.QueryRow(ctx, `SELECT o.id, p.id, o.parent_id, o.type, p.status, o.total_amount FROM orders o JOIN payments p ON p.order_id=o.id
			WHERE o.order_code=$1 FOR UPDATE OF o, p`, st.OrderID).Scan(&orderID, &paymentID, &parentID, &orderType, &cur, &amount)
		if platform.IsNoRows(err) {
			return errUnknownOrder
		}
		if err != nil {
			return err
		}
		payload, _ := json.Marshal(map[string]string{"order_id": st.OrderID, "transaction_status": st.TransactionStatus, "fraud_status": st.FraudStatus,
			"status_code": st.StatusCode, "gross_amount": st.GrossAmount, "payment_type": st.PaymentType, "transaction_id": st.TransactionID})
		if !payment.AmountMatches(st.GrossAmount, amount) {
			key := source + ":MISMATCH:" + st.OrderID + ":" + st.GrossAmount + ":" + st.TransactionStatus
			if _, err := tx.Exec(ctx, `INSERT INTO payment_events (payment_id, source, transaction_status, fraud_status, status_code, resulting_status, applied, dedupe_key, payload)
				VALUES ($1,$2,$3,$4,$5,$6,false,$7,$8) ON CONFLICT (dedupe_key) DO NOTHING`, paymentID, source, st.TransactionStatus, st.FraudStatus, st.StatusCode, cur, key, payload); err != nil {
				return err
			}
			if err := notify.SendToAdmins(ctx, tx, notify.Event{Type: "PAYMENT_DISCREPANCY", Category: "ADMIN", Title: "Selisih nominal pembayaran",
				Body: "Order " + st.OrderID + " menerima nominal " + st.GrossAmount + " yang tidak sesuai.", DeepLink: "/admin/transactions?order=" + orderID.String(),
				DedupeKey: "mismatch:" + key}); err != nil {
				return err
			}
			return amountMismatchError{st.GrossAmount}
		}
		next, known := payment.MapMidtrans(st.TransactionStatus, st.FraudStatus)
		if !known {
			next = payment.Status(cur)
		}
		key := fmt.Sprintf("%s:%s:%s:%s:%s:%s", source, st.OrderID, st.TransactionID, st.TransactionStatus, st.FraudStatus, st.StatusCode)
		ok := known && payment.CanTransition(payment.Status(cur), next)
		tag, err := tx.Exec(ctx, `INSERT INTO payment_events (payment_id, source, transaction_status, fraud_status, status_code, resulting_status, applied, dedupe_key, payload)
			VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9) ON CONFLICT (dedupe_key) DO NOTHING`, paymentID, source, st.TransactionStatus, st.FraudStatus, st.StatusCode,
			string(map[bool]payment.Status{true: next, false: payment.Status(cur)}[ok]), ok, key, payload)
		if err != nil {
			return err
		}
		if tag.RowsAffected() == 0 || !ok {
			return nil // duplicate notification, or a stale/out-of-order status that must not downgrade state
		}
		applied = true
		if _, err := tx.Exec(ctx, `UPDATE payments SET status=$2, provider_status=$3, fraud_status=NULLIF($4,''), payment_type=COALESCE(NULLIF($5,''), payment_type),
			provider_txn_id=COALESCE(NULLIF($6,''), provider_txn_id), paid_at=CASE WHEN $2='PAID' THEN COALESCE(paid_at, now()) ELSE paid_at END, updated_at=now() WHERE id=$1`,
			paymentID, string(next), st.TransactionStatus, st.FraudStatus, st.PaymentType, st.TransactionID); err != nil {
			return err
		}
		if _, err := tx.Exec(ctx, `UPDATE orders SET status=$2, paid_at=CASE WHEN $2='PAID' THEN COALESCE(paid_at, now()) ELSE paid_at END, updated_at=now() WHERE id=$1`,
			orderID, string(next)); err != nil {
			return err
		}
		return s.onTransition(ctx, tx, orderID, parentID, orderType, payment.Status(cur), next)
	})
	return applied, err
}

type itemRow struct {
	Title                         string
	Price                         int64
	MaterialID, PlanID, BookingID *uuid.UUID
	TeacherID                     *uuid.UUID
}

func (s *Server) onTransition(ctx context.Context, tx pgx.Tx, orderID, parentID uuid.UUID, orderType string, from, to payment.Status) error {
	var it itemRow
	if err := tx.QueryRow(ctx, `SELECT title, unit_price, material_id, plan_id, booking_id, teacher_id FROM order_items WHERE order_id=$1`, orderID).
		Scan(&it.Title, &it.Price, &it.MaterialID, &it.PlanID, &it.BookingID, &it.TeacherID); err != nil {
		return err
	}
	oid := orderID.String()
	parentEvt := func(typ, title, body, link string) error {
		return notify.Send(ctx, tx, notify.Event{UserID: parentID, Type: typ, Category: "PAYMENT", Title: title, Body: body, DeepLink: link,
			DedupeKey: strings.ToLower(typ) + ":" + oid})
	}
	switch to {
	case payment.Paid:
		if err := parentEvt("PAYMENT_SUCCESS", "Pembayaran berhasil", "Pembayaran "+it.Title+" telah dikonfirmasi Midtrans.", "orders/"+oid); err != nil {
			return err
		}
		switch orderType {
		case "MATERIAL":
			return s.fulfilMaterial(ctx, tx, orderID, parentID, it)
		case "SUBSCRIPTION":
			return s.fulfilSubscription(ctx, tx, orderID, parentID, it)
		case "CONSULTATION":
			return s.fulfilConsultation(ctx, tx, orderID, parentID, it)
		}
	case payment.Failed, payment.Expired, payment.Cancelled:
		labels := map[payment.Status][2]string{payment.Failed: {"PAYMENT_FAILED", "Pembayaran gagal"}, payment.Expired: {"PAYMENT_EXPIRED", "Pembayaran kedaluwarsa"},
			payment.Cancelled: {"PAYMENT_CANCELLED", "Pembayaran dibatalkan"}}[to]
		if err := parentEvt(labels[0], labels[1], labels[1]+" untuk "+it.Title+". Anda dapat membuat pesanan baru.", "orders/"+oid); err != nil {
			return err
		}
		if it.BookingID != nil {
			bst := map[payment.Status]string{payment.Expired: "EXPIRED"}[to]
			if bst == "" {
				bst = "CANCELLED"
			}
			if _, err := tx.Exec(ctx, `UPDATE consultation_bookings SET status=$2, hold_expires_at=NULL, cancel_reason=COALESCE(cancel_reason,'Pembayaran tidak selesai'), updated_at=now()
				WHERE id=$1 AND status='PENDING_PAYMENT'`, *it.BookingID, bst); err != nil {
				return err
			}
		}
		if to == payment.Failed {
			return notify.SendToAdmins(ctx, tx, notify.Event{Type: "PAYMENT_FAILED", Category: "ADMIN", Title: "Pembayaran gagal",
				Body: "Pembayaran order ditolak/gagal di Midtrans.", DeepLink: "/admin/transactions?order=" + oid, DedupeKey: "admin-payment-failed:" + oid})
		}
	case payment.Refunded:
		return s.onRefunded(ctx, tx, orderID, parentID, orderType, it)
	}
	return nil
}

func (s *Server) earnCommission(ctx context.Context, tx pgx.Tx, orderID uuid.UUID, it itemRow, source, status string) error {
	if it.TeacherID == nil {
		return nil
	}
	rate := s.settingInt(ctx, tx, "commission_rate_bps", 2000)
	comm := it.Price * int64(rate) / 10000
	_, err := tx.Exec(ctx, `INSERT INTO commissions (order_id, teacher_id, source_type, title, gross_amount, rate_bps, commission_amount, net_amount, status)
		VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9) ON CONFLICT (order_id) DO NOTHING`, orderID, *it.TeacherID, source, it.Title, it.Price, rate, comm, it.Price-comm, status)
	return err
}

func (s *Server) fulfilMaterial(ctx context.Context, tx pgx.Tx, orderID, parentID uuid.UUID, it itemRow) error {
	var granted uuid.UUID
	err := tx.QueryRow(ctx, `INSERT INTO entitlements (parent_id, material_id, order_id) VALUES ($1,$2,$3)
		ON CONFLICT (parent_id, material_id) DO UPDATE SET revoked_at=NULL, order_id=EXCLUDED.order_id, granted_at=now() WHERE entitlements.revoked_at IS NOT NULL
		RETURNING id`, parentID, *it.MaterialID, orderID).Scan(&granted)
	if platform.IsNoRows(err) {
		// Already entitled through another paid order (two checkouts paid): refund this one.
		return s.requestRefundTx(ctx, tx, orderID, nil, "Pembelian ganda: materi sudah dimiliki")
	}
	if err != nil {
		return err
	}
	if _, err := tx.Exec(ctx, `UPDATE materials SET sales_count=sales_count+1 WHERE id=$1`, *it.MaterialID); err != nil {
		return err
	}
	if err := s.earnCommission(ctx, tx, orderID, it, "MATERIAL", "EARNED"); err != nil {
		return err
	}
	if err := notify.Send(ctx, tx, notify.Event{UserID: parentID, Type: "MATERIAL_ACCESS_GRANTED", Category: "MATERIAL", Title: "Akses materi diberikan",
		Body: it.Title + " sudah tersedia di Materi Saya.", DeepLink: "materials/" + it.MaterialID.String(), DedupeKey: "access:" + orderID.String()}); err != nil {
		return err
	}
	return notify.Send(ctx, tx, notify.Event{UserID: *it.TeacherID, Type: "MATERIAL_SOLD", Category: "EARNINGS", Title: "Materi terjual",
		Body: "\"" + it.Title + "\" baru saja dibeli.", DeepLink: "/teacher/earnings", DedupeKey: "sold:" + orderID.String()})
}

func (s *Server) fulfilSubscription(ctx context.Context, tx pgx.Tx, orderID, parentID uuid.UUID, it itemRow) error {
	var days int
	var access string
	if err := tx.QueryRow(ctx, `SELECT duration_days, access FROM subscription_plans WHERE id=$1`, *it.PlanID).Scan(&days, &access); err != nil {
		return err
	}
	// Serialise per parent so two simultaneously paid plans stack instead of overlapping (review F-10).
	if _, err := tx.Exec(ctx, `SELECT 1 FROM users WHERE id=$1 FOR UPDATE`, parentID); err != nil {
		return err
	}
	// Renewals stack after the current active period of a plan with the same access (ADR 0024) instead of
	// overlapping it; a plan with a different access starts now.
	var start time.Time
	if err := tx.QueryRow(ctx, `SELECT GREATEST(now(), COALESCE(max(s.ends_at), now())) FROM subscriptions s JOIN subscription_plans p ON p.id=s.plan_id
		WHERE s.parent_id=$1 AND s.status='ACTIVE' AND s.ends_at > now() AND p.access=$2`, parentID, access).Scan(&start); err != nil {
		return err
	}
	end := start.AddDate(0, 0, days)
	tag, err := tx.Exec(ctx, `INSERT INTO subscriptions (parent_id, plan_id, order_id, status, starts_at, ends_at) VALUES ($1,$2,$3,'ACTIVE',$4,$5) ON CONFLICT (order_id) DO NOTHING`,
		parentID, *it.PlanID, orderID, start, end)
	if err != nil || tag.RowsAffected() == 0 {
		return err
	}
	return notify.Send(ctx, tx, notify.Event{UserID: parentID, Type: "SUBSCRIPTION_ACTIVATED", Category: "PAYMENT", Title: "Langganan aktif",
		Body: it.Title + " aktif sampai " + fmtWIB(end) + ".", DeepLink: "subscription", DedupeKey: "sub-active:" + orderID.String()})
}

func (s *Server) fulfilConsultation(ctx context.Context, tx pgx.Tx, orderID, parentID uuid.UUID, it itemRow) error {
	b, err := lockBooking(ctx, tx, *it.BookingID)
	if err != nil {
		return err
	}
	reactivate := b.Status == "PENDING_PAYMENT" || b.Status == "EXPIRED"
	slotOK := reactivate && b.StartAt.After(s.now())
	if slotOK {
		// Savepoint: the exclusion constraint rejects the update if the slot was taken meanwhile.
		sp, err := tx.Begin(ctx)
		if err != nil {
			return err
		}
		_, err = sp.Exec(ctx, `UPDATE consultation_bookings SET status='CONFIRMED', hold_expires_at=NULL, cancel_reason=NULL, order_id=$2, updated_at=now() WHERE id=$1`, b.ID, orderID)
		if platform.IsExclusionViolation(err) {
			_ = sp.Rollback(ctx)
			slotOK = false
		} else if err != nil {
			_ = sp.Rollback(ctx)
			return err
		} else if err := sp.Commit(ctx); err != nil {
			return err
		}
	}
	if !slotOK {
		// Documented rule (ADR 0004): slot no longer available after payment → cancel and refund.
		if _, err := tx.Exec(ctx, `UPDATE consultation_bookings SET status='CANCELLED', cancel_reason='SLOT_UNAVAILABLE', hold_expires_at=NULL, updated_at=now()
			WHERE id=$1 AND status IN ('PENDING_PAYMENT','EXPIRED')`, b.ID); err != nil {
			return err
		}
		if err := s.requestRefundTx(ctx, tx, orderID, nil, "Jadwal tidak lagi tersedia saat pembayaran dikonfirmasi"); err != nil {
			return err
		}
		return notify.Send(ctx, tx, notify.Event{UserID: parentID, Type: "BOOKING_SLOT_UNAVAILABLE", Category: "CONSULTATION", Title: "Jadwal tidak tersedia",
			Body:     "Pembayaran diterima, tetapi jadwal konsultasi sudah tidak tersedia. Dana akan dikembalikan setelah diproses admin.",
			DeepLink: "orders/" + orderID.String(), DedupeKey: "slot-unavailable:" + orderID.String()})
	}
	if err := s.earnCommission(ctx, tx, orderID, it, "CONSULTATION", "PENDING"); err != nil {
		return err
	}
	if err := notify.Send(ctx, tx, notify.Event{UserID: parentID, Type: "BOOKING_PAID", Category: "CONSULTATION", Title: "Booking menunggu konfirmasi guru",
		Body: "Pembayaran konsultasi " + fmtWIB(b.StartAt) + " berhasil. Guru akan mengonfirmasi jadwal.", DeepLink: "bookings/" + b.ID.String(),
		DedupeKey: "booking-paid:" + orderID.String()}); err != nil {
		return err
	}
	return notify.Send(ctx, tx, notify.Event{UserID: b.TeacherID, Type: "BOOKING_NEW", Category: "CONSULTATION", Title: "Booking konsultasi baru",
		Body: "Booking baru " + fmtWIB(b.StartAt) + " menunggu konfirmasi Anda.", DeepLink: "/teacher/consultations?booking=" + b.ID.String(),
		DedupeKey: "booking-new:" + orderID.String()})
}

func (s *Server) onRefunded(ctx context.Context, tx pgx.Tx, orderID, parentID uuid.UUID, orderType string, it itemRow) error {
	switch orderType {
	case "MATERIAL":
		tag, err := tx.Exec(ctx, `UPDATE entitlements SET revoked_at=now() WHERE order_id=$1 AND revoked_at IS NULL`, orderID)
		if err != nil {
			return err
		}
		if tag.RowsAffected() > 0 {
			if _, err := tx.Exec(ctx, `UPDATE materials SET sales_count=GREATEST(sales_count-1,0) WHERE id=$1`, *it.MaterialID); err != nil {
				return err
			}
		}
	case "SUBSCRIPTION":
		if _, err := tx.Exec(ctx, `UPDATE subscriptions SET status='CANCELLED', updated_at=now() WHERE order_id=$1`, orderID); err != nil {
			return err
		}
	case "CONSULTATION":
		if _, err := tx.Exec(ctx, `UPDATE consultation_bookings SET status='CANCELLED', cancel_reason=COALESCE(cancel_reason,'Dana dikembalikan'), updated_at=now()
			WHERE id=$1 AND status IN ('PENDING_PAYMENT','WAITING_CONFIRMATION','CONFIRMED')`, *it.BookingID); err != nil {
			return err
		}
	}
	tag, err := tx.Exec(ctx, `UPDATE commissions SET status='VOID', updated_at=now() WHERE order_id=$1 AND status IN ('PENDING','EARNED')`, orderID)
	if err != nil {
		return err
	}
	var paidOut bool
	_ = tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM commissions WHERE order_id=$1 AND status='PAID_OUT')`, orderID).Scan(&paidOut)
	if paidOut {
		if err := notify.SendToAdmins(ctx, tx, notify.Event{Type: "REFUND_AFTER_PAYOUT", Category: "ADMIN", Title: "Pengembalian dana setelah pencairan",
			Body: "Komisi guru untuk pesanan ini sudah dicairkan sebelum dana dikembalikan; perlu penyesuaian manual.", DeepLink: "/admin/transactions?order=" + orderID.String(),
			DedupeKey: "refund-after-payout:" + orderID.String()}); err != nil {
			return err
		}
	}
	_ = tag
	// Complete the open refund request, or record one if the refund was initiated directly in Midtrans.
	tag, err = tx.Exec(ctx, `UPDATE refunds SET status='COMPLETED', completed_at=now(), updated_at=now() WHERE order_id=$1 AND status IN ('REQUESTED','APPROVED')`, orderID)
	if err != nil {
		return err
	}
	if tag.RowsAffected() == 0 {
		if _, err := tx.Exec(ctx, `INSERT INTO refunds (order_id, reason, status, amount, completed_at) VALUES ($1,'Pengembalian dana tercatat dari Midtrans','COMPLETED',$2,now())
			ON CONFLICT (order_id) WHERE status IN ('REQUESTED','APPROVED','COMPLETED') DO NOTHING`, orderID, it.Price); err != nil {
			return err
		}
	}
	if it.TeacherID != nil {
		if err := notify.Send(ctx, tx, notify.Event{UserID: *it.TeacherID, Type: "ORDER_REFUNDED", Category: "EARNINGS", Title: "Transaksi dikembalikan",
			Body: "Dana untuk \"" + it.Title + "\" dikembalikan ke pembeli; pendapatan terkait dibatalkan.", DeepLink: "/teacher/earnings",
			DedupeKey: "refunded-teacher:" + orderID.String()}); err != nil {
			return err
		}
	}
	return notify.Send(ctx, tx, notify.Event{UserID: parentID, Type: "PAYMENT_REFUNDED", Category: "PAYMENT", Title: "Dana dikembalikan",
		Body: "Midtrans mengonfirmasi pengembalian dana untuk " + it.Title + ".", DeepLink: "orders/" + orderID.String(), DedupeKey: "refunded:" + orderID.String()})
}

// ---------- webhook / status checks ----------

func (s *Server) midtransNotification(c *gin.Context) {
	var n payment.TxStatus
	if err := c.ShouldBindJSON(&n); err != nil || n.OrderID == "" {
		httpx.Fail(c, httpx.BadRequest("payload notifikasi tidak valid"))
		return
	}
	if s.Pay == nil || !s.Pay.VerifySignature(&n) {
		s.Log.Warn("midtrans notification rejected: invalid signature", "order_code", n.OrderID)
		httpx.Fail(c, httpx.Forbidden("signature tidak valid"))
		return
	}
	ctx := c.Request.Context()
	// The signature does not cover transaction_status, so the payload is only a trigger: the state
	// that is applied always comes from Midtrans's Get Status API (review F-02).
	st, err := s.Pay.Status(ctx, n.OrderID)
	switch {
	case errors.Is(err, payment.ErrTxNotFound):
		s.Log.Warn("midtrans notification for a transaction Midtrans does not know; ignored", "order_code", n.OrderID)
		c.JSON(200, gin.H{"status": "ignored", "applied": false})
		return
	case err != nil:
		// Non-2xx makes Midtrans retry; the reconciliation worker also re-checks pending orders.
		s.Log.Warn("midtrans status re-check failed; asking Midtrans to retry", "order_code", n.OrderID, "err", err)
		httpx.Fail(c, httpx.E(503, "PAYMENT_PROVIDER_ERROR", "Status Midtrans tidak dapat diverifikasi, coba lagi"))
		return
	case st.OrderID != n.OrderID:
		httpx.Fail(c, httpx.BadRequest("order_id tidak cocok"))
		return
	}
	applied, err := s.applyStatus(ctx, st, "WEBHOOK")
	var mm amountMismatchError
	switch {
	case errors.Is(err, errUnknownOrder):
		httpx.Fail(c, httpx.NotFound("Order"))
	case errors.As(err, &mm):
		httpx.Fail(c, httpx.Validation(map[string]string{"gross_amount": "tidak sesuai"}))
	case err != nil:
		httpx.Fail(c, err)
	default:
		c.JSON(200, gin.H{"status": "ok", "applied": applied})
	}
}

// syncOrder re-checks one order at Midtrans; if Midtrans has no transaction and the order expired,
// it is expired locally (no money can have been captured).
func (s *Server) syncOrder(ctx context.Context, orderCode string) error {
	st, err := s.Pay.Status(ctx, orderCode)
	if errors.Is(err, payment.ErrTxNotFound) {
		var exp time.Time
		var amount int64
		if err := s.DB.Pool.QueryRow(ctx, `SELECT expires_at, total_amount FROM orders WHERE order_code=$1 AND status='PENDING'`, orderCode).Scan(&exp, &amount); err != nil {
			return nil
		}
		if s.now().After(exp.Add(5 * time.Minute)) {
			_, err := s.applyStatus(ctx, &payment.TxStatus{OrderID: orderCode, TransactionStatus: "expire", StatusCode: "local", GrossAmount: fmt.Sprintf("%d.00", amount)}, "STATUS_CHECK")
			return err
		}
		return nil
	}
	if err != nil {
		return err
	}
	_, err = s.applyStatus(ctx, st, "STATUS_CHECK")
	return err
}

func (s *Server) refreshOrder(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	pid := me(c).ID
	o, err := s.loadOrder(ctx, id, &pid)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if s.Pay == nil || !s.Pay.Configured() {
		httpx.Fail(c, httpx.E(503, "PAYMENT_NOT_CONFIGURED", "Pembayaran belum dikonfigurasi"))
		return
	}
	if err := s.syncOrder(ctx, o.OrderCode); err != nil {
		var mm amountMismatchError
		if !errors.As(err, &mm) {
			s.Log.Warn("refresh status failed", "order_code", o.OrderCode, "err", err)
			httpx.Fail(c, httpx.E(502, "PAYMENT_PROVIDER_ERROR", "Tidak dapat memeriksa status ke Midtrans. Coba lagi."))
			return
		}
	}
	s.getOrder(c)
}

func (s *Server) cancelOrder(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	pid := me(c).ID
	o, err := s.loadOrder(ctx, id, &pid)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	if o.Status != "PENDING" {
		httpx.Fail(c, httpx.Conflict("INVALID_TRANSITION", "Hanya pesanan yang menunggu pembayaran yang dapat dibatalkan"))
		return
	}
	if err := s.cancelAtProvider(ctx, o.OrderCode, o.TotalAmount); err != nil {
		httpx.Fail(c, err)
		return
	}
	s.getOrder(c)
}

// cancelAtProvider cancels a PENDING order at Midtrans (or locally when Midtrans has no transaction).
func (s *Server) cancelAtProvider(ctx context.Context, code string, amount int64) error {
	if s.Pay == nil || !s.Pay.Configured() {
		return httpx.E(503, "PAYMENT_NOT_CONFIGURED", "Pembayaran belum dikonfigurasi")
	}
	err := s.Pay.Cancel(ctx, code)
	switch {
	case err == nil:
		return s.syncOrder(ctx, code)
	case errors.Is(err, payment.ErrTxNotFound):
		// No payment method chosen yet at Midtrans: nothing can be captured, cancel locally.
		_, err = s.applyStatus(ctx, &payment.TxStatus{OrderID: code, TransactionStatus: "cancel", StatusCode: "local",
			GrossAmount: fmt.Sprintf("%d.00", amount)}, "CANCEL")
		return err
	default:
		_ = s.syncOrder(ctx, code)
		return httpx.Conflict("INVALID_TRANSITION", "Midtrans menolak pembatalan; status pesanan telah diperbarui")
	}
}

// cancelPendingOrder is a best-effort cancel used after a booking is cancelled while unpaid.
func (s *Server) cancelPendingOrder(ctx context.Context, orderID uuid.UUID) {
	var code, status string
	var amount int64
	if err := s.DB.Pool.QueryRow(ctx, `SELECT order_code, status, total_amount FROM orders WHERE id=$1`, orderID).Scan(&code, &status, &amount); err != nil || status != "PENDING" {
		return
	}
	if err := s.cancelAtProvider(ctx, code, amount); err != nil {
		s.Log.Warn("could not cancel pending order after booking cancellation", "order_code", code, "err", err)
	}
}

func (s *Server) adminOrder(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	o, err := s.loadOrder(ctx, id, nil)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	o.Payment.SnapToken, o.Payment.RedirectURL = nil, nil
	rows, err := s.DB.Pool.Query(ctx, `SELECT e.source, e.transaction_status, e.fraud_status, e.status_code, e.resulting_status, e.applied, e.created_at
		FROM payment_events e JOIN payments p ON p.id=e.payment_id WHERE p.order_id=$1 ORDER BY e.created_at`, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	type ev struct {
		Source            string    `json:"source"`
		TransactionStatus *string   `json:"transaction_status"`
		FraudStatus       *string   `json:"fraud_status"`
		StatusCode        *string   `json:"status_code"`
		ResultingStatus   string    `json:"resulting_status"`
		Applied           bool      `json:"applied"`
		CreatedAt         time.Time `json:"created_at"`
	}
	events, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (ev, error) {
		var e ev
		return e, r.Scan(&e.Source, &e.TransactionStatus, &e.FraudStatus, &e.StatusCode, &e.ResultingStatus, &e.Applied, &e.CreatedAt)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	refunds, err := s.queryRefunds(ctx, ` WHERE r.order_id=$1`, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"order": o, "payment_events": events, "refunds": refunds})
}

func (s *Server) adminReconcileOrder(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var code string
	if err := s.DB.Pool.QueryRow(ctx, `SELECT order_code FROM orders WHERE id=$1`, id).Scan(&code); err != nil {
		httpx.Fail(c, httpx.NotFound("Pesanan"))
		return
	}
	if s.Pay == nil || !s.Pay.Configured() {
		httpx.Fail(c, httpx.E(503, "PAYMENT_NOT_CONFIGURED", "Pembayaran belum dikonfigurasi"))
		return
	}
	if err := s.syncOrder(ctx, code); err != nil {
		var mm amountMismatchError
		if !errors.As(err, &mm) {
			httpx.Fail(c, httpx.E(502, "PAYMENT_PROVIDER_ERROR", "Gagal memeriksa status ke Midtrans"))
			return
		}
	}
	_ = audit(ctx, s.DB.Pool, me(c).ID, "ORDER_RECONCILED", "ORDER", id.String(), nil)
	s.adminOrder(c)
}

// ---------- library & subscriptions ----------

func (s *Server) myLibrary(c *gin.Context) {
	ctx := c.Request.Context()
	pid := me(c).ID
	sub, err := s.hasMaterialsSubscription(ctx, s.DB.Pool, pid)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	type entry struct {
		Material  *MaterialDTO `json:"material"`
		Source    string       `json:"source"`
		GrantedAt *time.Time   `json:"granted_at"`
	}
	var out []entry
	rows, err := s.DB.Pool.Query(ctx, materialSelect+`, entitlements e WHERE e.material_id=m.id AND e.parent_id=$1 AND e.revoked_at IS NULL ORDER BY e.granted_at DESC`, pid)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	seen := map[uuid.UUID]bool{}
	for rows.Next() {
		m, err := s.scanMaterial(rows)
		if err != nil {
			rows.Close()
			httpx.Fail(c, err)
			return
		}
		m.RejectionReason = nil
		m.Access = &MaterialAccess{Owned: true, ViaSubscription: sub && m.SubscriptionEligible, CanDownload: true}
		seen[m.ID] = true
		out = append(out, entry{Material: m, Source: "PURCHASE"})
	}
	rows.Close()
	if sub {
		ms, err := s.queryMaterials(ctx, s.DB.Pool, materialSelect+` WHERE m.status='APPROVED' AND m.subscription_eligible ORDER BY m.published_at DESC LIMIT 200`)
		if err != nil {
			httpx.Fail(c, err)
			return
		}
		for _, m := range ms {
			if !seen[m.ID] {
				m.RejectionReason = nil
				m.Access = &MaterialAccess{ViaSubscription: true, CanDownload: true}
				out = append(out, entry{Material: m, Source: "SUBSCRIPTION"})
			}
		}
	}
	if out == nil {
		out = []entry{}
	}
	c.Header("Cache-Control", "no-store")
	httpx.OK(c, out)
}

type SubscriptionDTO struct {
	ID        uuid.UUID `json:"id"`
	Plan      PlanDTO   `json:"plan"`
	Status    string    `json:"status"`
	StartsAt  time.Time `json:"starts_at"`
	EndsAt    time.Time `json:"ends_at"`
	OrderID   uuid.UUID `json:"order_id"`
	ParentID  uuid.UUID `json:"parent_id,omitempty"`
	CreatedAt time.Time `json:"created_at"`
}

const subSelect = `SELECT s.id, ` + "p.id, p.name, p.description, p.price, p.duration_days, p.benefits, p.is_active, p.access" + `, s.status, s.starts_at, s.ends_at, s.order_id, s.parent_id, s.created_at
	FROM subscriptions s JOIN subscription_plans p ON p.id=s.plan_id`

func scanSub(r pgx.CollectableRow) (SubscriptionDTO, error) {
	var v SubscriptionDTO
	p := &v.Plan
	return v, r.Scan(&v.ID, &p.ID, &p.Name, &p.Description, &p.Price, &p.DurationDays, &p.Benefits, &p.IsActive, &p.Access, &v.Status, &v.StartsAt, &v.EndsAt, &v.OrderID, &v.ParentID, &v.CreatedAt)
}

func (s *Server) mySubscription(c *gin.Context) {
	// Validity is evaluated against now() in PostgreSQL, so an expired row is never reported active
	// even if the expiry worker has not run yet.
	rows, err := s.DB.Pool.Query(c.Request.Context(), subSelect+` WHERE s.parent_id=$1 AND s.status='ACTIVE' AND s.starts_at<=now() AND s.ends_at>now() ORDER BY s.ends_at DESC LIMIT 1`, me(c).ID)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	subs, err := pgx.CollectRows(rows, scanSub)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	c.Header("Cache-Control", "no-store")
	if len(subs) == 0 {
		httpx.OK(c, nil)
		return
	}
	httpx.OK(c, subs[0])
}

func (s *Server) listSubs(c *gin.Context, parent *uuid.UUID) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	where := ` WHERE ($1::uuid IS NULL OR s.parent_id=$1) AND ($2='' OR s.status=$2)`
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM subscriptions s`+where, parent, c.Query("status")).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, subSelect+where+` ORDER BY s.created_at DESC LIMIT $3 OFFSET $4`, parent, c.Query("status"), pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := pgx.CollectRows(rows, scanSub)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) mySubscriptions(c *gin.Context)    { id := me(c).ID; s.listSubs(c, &id) }
func (s *Server) adminSubscriptions(c *gin.Context) { s.listSubs(c, nil) }
