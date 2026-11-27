package app

import (
	"context"
	"fmt"
	"testing"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/payment"
)

func orderCode(r resp) (id, code string) {
	d := r.data()
	return d["id"].(string), d["order_code"].(string)
}

func TestMaterialPurchaseWebhookIdempotentAndEntitlement(t *testing.T) {
	e := newEnv(t)
	tc := e.verifiedTeacher()
	mid := e.approvedMaterial(tc, 30000, false)
	p := e.register(auth.RoleParent)
	other := e.register(auth.RoleParent)

	// Client-submitted price is ignored; amount comes from the DB.
	r := e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": mid, "price": 1, "total_amount": 1}), 201)
	oid, code := orderCode(r)
	if r.data()["total_amount"].(float64) != 30000 || e.pay.Created[0].Amount != 30000 {
		t.Fatalf("amount not server-calculated: %v", r.data()["total_amount"])
	}
	pay := r.data()["payment"].(map[string]any)
	if pay["redirect_url"] == nil || pay["status"] != "PENDING" {
		t.Fatalf("checkout info missing: %v", pay)
	}
	// Same pending order is returned instead of creating duplicates.
	r2 := e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": mid}), 200)
	if id2, _ := orderCode(r2); id2 != oid {
		t.Fatal("duplicate pending order created")
	}
	e.must(e.do("GET", "/orders/"+oid, other.Token, nil), 404)
	e.must(e.do("GET", "/materials/"+mid+"/download", p.Token, nil), 403) // pending → no access

	// Invalid signature, wrong order, wrong amount.
	bad := payment.TxStatus{OrderID: code, StatusCode: "200", GrossAmount: "30000.00", TransactionStatus: "settlement", SignatureKey: "deadbeef"}
	e.must(e.do("POST", "/payments/midtrans/notification", "", bad), 403)
	e.must(e.notification("TT-UNKNOWN-ORDER", "settlement", "accept", "30000.00"), 404)
	e.must(e.notification(code, "settlement", "accept", "1.00"), 422)
	if e.count(`SELECT count(*) FROM entitlements WHERE parent_id=$1`, p.ID) != 0 {
		t.Fatal("entitlement granted on mismatched amount")
	}

	// Pending notification, then settlement, then duplicate settlement, then a stale pending.
	e.must(e.notification(code, "pending", "", "30000.00"), 200)
	e.must(e.notification(code, "settlement", "accept", "30000.00"), 200)
	e.must(e.notification(code, "settlement", "accept", "30000.00"), 200)
	e.must(e.notification(code, "pending", "", "30000.00"), 200) // out of order: must not downgrade
	o := e.must(e.do("GET", "/orders/"+oid, p.Token, nil), 200)
	if o.data()["status"] != "PAID" || o.data()["payment"].(map[string]any)["redirect_url"] != nil {
		t.Fatalf("order after webhooks: %v", o.data())
	}
	if n := e.count(`SELECT count(*) FROM entitlements WHERE parent_id=$1 AND material_id=$2`, p.ID, mid); n != 1 {
		t.Fatalf("entitlements=%d want exactly 1", n)
	}
	if n := e.count(`SELECT count(*) FROM commissions WHERE order_id=$1`, oid); n != 1 {
		t.Fatalf("commissions=%d", n)
	}
	if n := e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='PAYMENT_SUCCESS'`, p.ID); n != 1 {
		t.Fatalf("payment success notifications=%d want 1", n)
	}
	if n := e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='MATERIAL_SOLD'`, tc.ID); n != 1 {
		t.Fatalf("teacher sale notifications=%d", n)
	}
	// Commission math: 20% default of 30000.
	var comm, net int64
	_ = testDB.Pool.QueryRow(context.Background(), `SELECT commission_amount, net_amount FROM commissions WHERE order_id=$1`, oid).Scan(&comm, &net)
	if comm != 6000 || net != 24000 {
		t.Fatalf("commission=%d net=%d", comm, net)
	}
	sum := e.must(e.do("GET", "/teacher/earnings/summary", tc.Token, nil), 200)
	if sum.data()["net"].(float64) != 24000 || sum.data()["available"].(float64) != 24000 {
		t.Fatalf("earnings: %v", sum.data())
	}

	// Access: owner can download, other parent cannot; already owned blocks re-purchase.
	d := e.do("GET", "/materials/"+mid+"/download", p.Token, nil)
	if d.Code != 200 || string(d.Raw[:4]) != "%PDF" {
		t.Fatalf("download: %d", d.Code)
	}
	e.must(e.do("GET", "/materials/"+mid+"/download", other.Token, nil), 403)
	if r := e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": mid}); r.errCode() != "ALREADY_OWNED" {
		t.Fatalf("re-purchase: %s", r.Raw)
	}
	lib := e.must(e.do("GET", "/me/library", p.Token, nil), 200)
	if len(lib.list()) != 1 {
		t.Fatal("library should contain the material")
	}

	// Refund: request → admin approve → Midtrans reports refund → entitlement revoked, commission void.
	ref := e.must(e.do("POST", "/orders/"+oid+"/refund-request", p.Token, map[string]any{"reason": "Salah beli materi"}), 201)
	e.must(e.do("POST", "/orders/"+oid+"/refund-request", p.Token, map[string]any{"reason": "Salah beli lagi"}), 409)
	e.must(e.do("POST", "/admin/refunds/"+ref.data()["id"].(string)+"/approve", e.admin().Token, nil), 200)
	if e.count(`SELECT count(*) FROM orders WHERE id=$1 AND status='PAID'`, oid) != 1 {
		t.Fatal("approval alone must not mark refunded (no Midtrans confirmation yet)")
	}
	e.must(e.notification(code, "refund", "", "30000.00"), 200)
	e.must(e.notification(code, "settlement", "accept", "30000.00"), 200) // stale success after refund
	if e.count(`SELECT count(*) FROM orders WHERE id=$1 AND status='REFUNDED'`, oid) != 1 {
		t.Fatal("order not refunded / was re-upgraded")
	}
	e.must(e.do("GET", "/materials/"+mid+"/download", p.Token, nil), 403)
	if e.count(`SELECT count(*) FROM commissions WHERE order_id=$1 AND status='VOID'`, oid) != 1 {
		t.Fatal("commission not voided")
	}
	if e.count(`SELECT count(*) FROM refunds WHERE order_id=$1 AND status='COMPLETED'`, oid) != 1 {
		t.Fatal("refund not completed")
	}
}

func TestPaymentExpiredCancelledAndFailed(t *testing.T) {
	e := newEnv(t)
	tc := e.verifiedTeacher()
	p := e.register(auth.RoleParent)
	for _, st := range []struct{ tx, fraud, want string }{{"expire", "", "EXPIRED"}, {"cancel", "", "CANCELLED"}, {"deny", "", "FAILED"}, {"capture", "deny", "FAILED"}} {
		mid := e.approvedMaterial(tc, 12000, false)
		r := e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": mid}), 201)
		oid, code := orderCode(r)
		e.must(e.notification(code, st.tx, st.fraud, "12000.00"), 200)
		o := e.must(e.do("GET", "/orders/"+oid, p.Token, nil), 200)
		if o.data()["status"] != st.want {
			t.Fatalf("%s/%s → %v want %s", st.tx, st.fraud, o.data()["status"], st.want)
		}
		if e.count(`SELECT count(*) FROM entitlements WHERE order_id=$1`, oid) != 0 {
			t.Fatalf("entitlement granted for %s", st.want)
		}
	}
	// Local cancel when Midtrans has no transaction yet.
	mid := e.approvedMaterial(tc, 13000, false)
	r := e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": mid}), 201)
	oid, _ := orderCode(r)
	c := e.must(e.do("POST", "/orders/"+oid+"/cancel", p.Token, nil), 200)
	if c.data()["status"] != "CANCELLED" {
		t.Fatalf("cancel: %v", c.data()["status"])
	}
	// Status refresh path (reconciliation) picks up a settlement without any webhook.
	mid = e.approvedMaterial(tc, 14000, false)
	r = e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": mid}), 201)
	oid, code := orderCode(r)
	e.pay.SetStatus(&payment.TxStatus{OrderID: code, StatusCode: "200", GrossAmount: "14000.00", TransactionStatus: "settlement"})
	rf := e.must(e.do("POST", "/orders/"+oid+"/refresh-status", p.Token, nil), 200)
	if rf.data()["status"] != "PAID" {
		t.Fatalf("refresh-status: %v", rf.data()["status"])
	}
	// Midtrans outage when creating checkout → 502 and order marked failed.
	mid = e.approvedMaterial(tc, 15000, false)
	e.pay.FailNext = fmt.Errorf("boom")
	e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": mid}), 502)
	if e.count(`SELECT count(*) FROM orders o JOIN order_items i ON i.order_id=o.id WHERE i.material_id=$1 AND o.status='FAILED'`, mid) != 1 {
		t.Fatal("failed checkout not recorded")
	}
}

func TestSubscriptionActivationAndExpiry(t *testing.T) {
	e := newEnv(t)
	tc := e.verifiedTeacher()
	subMat := e.approvedMaterial(tc, 0, true) // subscription-only material
	p := e.register(auth.RoleParent)
	e.must(e.do("GET", "/materials/"+subMat+"/download", p.Token, nil), 403)
	if r := e.do("POST", "/orders", p.Token, map[string]any{"type": "MATERIAL", "material_id": subMat}); r.errCode() != "NOT_FOR_SALE" {
		t.Fatalf("subscription-only material sold directly: %s", r.Raw)
	}
	plans := e.must(e.do("GET", "/subscription-plans", "", nil), 200).list()
	plan := plans[0].(map[string]any)
	r := e.must(e.do("POST", "/orders", p.Token, map[string]any{"type": "SUBSCRIPTION", "plan_id": plan["id"]}), 201)
	oid, code := orderCode(r)
	if r.data()["total_amount"].(float64) != plan["price"].(float64) {
		t.Fatal("plan price not from DB")
	}
	if s := e.must(e.do("GET", "/me/subscription", p.Token, nil), 200); s.Body["data"] != nil {
		t.Fatal("subscription active before payment")
	}
	e.must(e.notification(code, "capture", "challenge", fmt.Sprintf("%.0f.00", plan["price"].(float64))), 200)
	if s := e.must(e.do("GET", "/me/subscription", p.Token, nil), 200); s.Body["data"] != nil {
		t.Fatal("challenge must not activate")
	}
	e.must(e.notification(code, "capture", "accept", fmt.Sprintf("%.0f.00", plan["price"].(float64))), 200)
	s := e.must(e.do("GET", "/me/subscription", p.Token, nil), 200)
	if s.data()["status"] != "ACTIVE" || s.data()["order_id"] != oid {
		t.Fatalf("subscription: %v", s.Body)
	}
	e.must(e.do("GET", "/materials/"+subMat+"/download", p.Token, nil), 200)
	// Expire it: access is lost immediately (validity checked against now() in PostgreSQL).
	if _, err := testDB.Pool.Exec(context.Background(), `UPDATE subscriptions SET starts_at=now()-interval '40 days', ends_at=now()-interval '1 minute' WHERE order_id=$1`, oid); err != nil {
		t.Fatal(err)
	}
	e.must(e.do("GET", "/materials/"+subMat+"/download", p.Token, nil), 403)
	if s := e.must(e.do("GET", "/me/subscription", p.Token, nil), 200); s.Body["data"] != nil {
		t.Fatal("expired subscription still reported")
	}
	if err := e.srv.ExpireSubscriptions(context.Background()); err != nil {
		t.Fatal(err)
	}
	if e.count(`SELECT count(*) FROM subscriptions WHERE order_id=$1 AND status='EXPIRED'`, oid) != 1 {
		t.Fatal("worker did not expire")
	}
	if e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='SUBSCRIPTION_EXPIRED'`, p.ID) != 1 {
		t.Fatal("no expiry notification")
	}
}
