package app

import (
	"context"
	"errors"
	"testing"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/payment"
)

// Review F-02: the webhook payload is only a trigger; the applied state comes from the Status API.
func TestWebhookNeverTrustsUnsignedPayloadFields(t *testing.T) {
	e := newEnv(t)
	tc := e.verifiedTeacher()
	mid := e.approvedMaterial(tc, 20000, false)
	p := e.register(auth.RoleParent)
	r := e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": mid}), 201)
	oid, code := orderCode(r)

	signed := func(tx string) payment.TxStatus {
		n := payment.TxStatus{OrderID: code, StatusCode: "200", GrossAmount: "20000.00", TransactionStatus: tx}
		n.SignatureKey = payment.Signature(n.OrderID, n.StatusCode, n.GrossAmount, testServerKey)
		return n
	}
	// Midtrans has no transaction: a correctly signed but edited "settlement" is ignored.
	e.must(e.do("POST", "/payments/midtrans/notification", "", signed("settlement")), 200)
	// Midtrans says pending: the payload's "settlement" is not applied.
	e.pay.SetStatus(&payment.TxStatus{OrderID: code, StatusCode: "201", GrossAmount: "20000.00", TransactionStatus: "pending"})
	e.must(e.do("POST", "/payments/midtrans/notification", "", signed("settlement")), 200)
	// Status API outage → 503 so Midtrans retries; nothing applied.
	e.pay.StatusErr = errors.New("timeout")
	e.must(e.do("POST", "/payments/midtrans/notification", "", signed("settlement")), 503)
	e.pay.StatusErr = nil
	if e.count(`SELECT count(*) FROM orders WHERE id=$1 AND status='PENDING'`, oid) != 1 {
		t.Fatal("order changed from unverified payload")
	}
	if e.count(`SELECT count(*) FROM entitlements WHERE order_id=$1`, oid) != 0 {
		t.Fatal("entitlement granted from unverified payload")
	}
}

// Review F-03: a payout never includes commissions voided by a refund after the payout was created.
func TestPayoutRecomputedAfterRefund(t *testing.T) {
	e := newEnv(t)
	tc := e.verifiedTeacher()
	admin := e.admin()
	p := e.register(auth.RoleParent)
	var codes []string
	for _, price := range []int64{10000, 30000} {
		mid := e.approvedMaterial(tc, price, false)
		r := e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": mid}), 201)
		_, code := orderCode(r)
		e.must(e.notification(code, "settlement", "", map[int64]string{10000: "10000.00", 30000: "30000.00"}[price]), 200)
		codes = append(codes, code)
	}
	po := e.must(e.do("POST", "/admin/payouts", admin.Token, map[string]any{"teacher_id": tc.ID}), 201)
	if po.data()["amount"].(float64) != 32000 { // 80% of 40000
		t.Fatalf("payout amount %v", po.data()["amount"])
	}
	// Refund the 30000 order (net 24000) before processing.
	e.must(e.notification(codes[1], "refund", "", "30000.00"), 200)
	done := e.must(e.do("POST", "/admin/payouts/"+po.data()["id"].(string)+"/mark-processed", admin.Token, nil), 200)
	if done.data()["amount"].(float64) != 8000 || done.data()["status"] != "PROCESSED_SIMULATED" {
		t.Fatalf("payout after refund: %v", done.data())
	}
	var sum int64
	_ = testDB.Pool.QueryRow(context.Background(), `SELECT COALESCE(sum(net_amount),0) FROM commissions WHERE payout_id=$1 AND status='PAID_OUT'`, po.data()["id"]).Scan(&sum)
	if sum != 8000 {
		t.Fatalf("PAID_OUT sum %d != payout amount", sum)
	}
}

// Review F-05: failed logins are throttled per account regardless of client IP.
func TestLoginThrottledPerAccount(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	got429 := false
	for i := 0; i < 12; i++ {
		r := e.do("POST", "/auth/login", "", map[string]any{"email": p.Email, "password": "wrongpass1"})
		if r.Code == 429 {
			got429 = true
			break
		}
	}
	if !got429 {
		t.Fatal("no per-account throttle after repeated failures")
	}
	// Other accounts are unaffected.
	q := e.register(auth.RoleParent)
	e.must(e.do("POST", "/auth/login", "", map[string]any{"email": q.Email, "password": testPassword}), 200)
}

// Review F-09: cancelling an unpaid booking also cancels its checkout.
func TestCancelUnpaidBookingCancelsOrder(t *testing.T) {
	e := newEnv(t)
	cs := e.consultation()
	p := e.register(auth.RoleParent)
	bk := e.must(e.do("POST", "/bookings", p.Token, map[string]any{"service_id": cs.service, "start_at": cs.slots[2].(map[string]any)["start_at"]}), 201)
	bid := bk.data()["id"].(string)
	o := e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "CONSULTATION", "booking_id": bid}), 201)
	oid, _ := orderCode(o)
	e.must(e.do("POST", "/bookings/"+bid+"/cancel", p.Token, map[string]any{"reason": "Tidak jadi"}), 200)
	if e.count(`SELECT count(*) FROM orders WHERE id=$1 AND status='CANCELLED'`, oid) != 1 {
		t.Fatal("pending order not cancelled with the booking")
	}
}
