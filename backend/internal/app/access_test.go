package app

import (
	"fmt"
	"testing"

	"github.com/temantumbuh/backend/internal/auth"
)

// buyPlan pays the active plan with [access] for p through a verified (mock) Midtrans webhook.
func (e *env) buyPlan(p acct, access string) {
	e.t.Helper()
	var plan map[string]any
	for _, x := range e.must(e.do("GET", "/subscription-plans", "", nil), 200).list() {
		if m := x.(map[string]any); m["access"] == access {
			plan = m
			break
		}
	}
	if plan == nil {
		e.t.Fatalf("no %s plan", access)
	}
	r := e.do("POST", "/orders", p.Token, map[string]any{"type": "SUBSCRIPTION", "plan_id": plan["id"]})
	if r.Code != 201 && r.Code != 200 {
		e.t.Fatalf("order: %d %s", r.Code, r.Raw)
	}
	_, code := orderCode(r)
	e.must(e.notification(code, "settlement", "", fmt.Sprintf("%.0f.00", plan["price"].(float64))), 200)
}

func (e *env) access(p acct) map[string]any {
	e.t.Helper()
	return e.must(e.do("GET", "/me/access", p.Token, nil), 200).data()
}

func TestPlanAccessMaterialsAIAndAll(t *testing.T) {
	e := newEnv(t)
	tc := e.verifiedTeacher()
	subMat := e.approvedMaterial(tc, 0, true)

	// No plan: nothing open, the trial is still available.
	p := e.register(auth.RoleParent)
	a := e.access(p)
	if a["materials"] != false || a["ai"] != false || a["ai_trial_available"] != true || a["ai_source"] != nil {
		t.Fatalf("fresh access: %v", a)
	}

	// AI plan: AI open, subscription materials stay closed.
	ai := e.register(auth.RoleParent)
	e.buyPlan(ai, "AI")
	a = e.access(ai)
	if a["ai"] != true || a["ai_source"] != "SUBSCRIPTION" || a["materials"] != false {
		t.Fatalf("AI plan access: %v", a)
	}
	e.must(e.do("GET", "/materials/"+subMat+"/download", ai.Token, nil), 403)

	// Materials plan: materials open, AI closed.
	m := e.register(auth.RoleParent)
	e.buyPlan(m, "MATERIALS")
	a = e.access(m)
	if a["materials"] != true || a["ai"] != false {
		t.Fatalf("materials plan access: %v", a)
	}
	e.must(e.do("GET", "/materials/"+subMat+"/download", m.Token, nil), 200)

	// ALL plan: both.
	all := e.register(auth.RoleParent)
	e.buyPlan(all, "ALL")
	a = e.access(all)
	if a["materials"] != true || a["ai"] != true || len(a["subscriptions"].([]any)) != 1 {
		t.Fatalf("all plan access: %v", a)
	}
	e.must(e.do("GET", "/materials/"+subMat+"/download", all.Token, nil), 200)

	// A second plan with another access starts now, not after the first one.
	e.buyPlan(m, "AI")
	a = e.access(m)
	if a["materials"] != true || a["ai"] != true || len(a["subscriptions"].([]any)) != 2 {
		t.Fatalf("materials + AI access: %v", a)
	}

	// Expired plans open nothing.
	e.endSubscriptions(all)
	if a = e.access(all); a["materials"] != false || a["ai"] != false {
		t.Fatalf("expired access: %v", a)
	}

	// Teachers have no access endpoint.
	e.must(e.do("GET", "/me/access", tc.Token, nil), 403)
}

func TestAITrialOncePerAccount(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	a := e.must(e.do("POST", "/me/ai-trial", p.Token, nil), 200).data()
	if a["ai"] != true || a["ai_source"] != "TRIAL" || a["ai_trial_available"] != false || a["ai_trial_ends_at"] == nil || a["materials"] != false {
		t.Fatalf("trial access: %v", a)
	}
	if n := e.count(`SELECT count(*) FROM users WHERE id=$1 AND ai_trial_ends_at BETWEEN now()+interval '71 hours' AND now()+interval '73 hours'`, p.ID); n != 1 {
		t.Fatal("trial is not 3 days")
	}
	if r := e.do("POST", "/me/ai-trial", p.Token, nil); r.Code != 409 || r.errCode() != "TRIAL_USED" {
		t.Fatalf("second trial: %d %s", r.Code, r.Raw)
	}
	// After the trial ends AI closes, and it cannot be started again.
	e.sqlExec(`UPDATE users SET ai_trial_ends_at=now()-interval '1 minute' WHERE id=$1`, p.ID)
	if a = e.access(p); a["ai"] != false || a["ai_trial_available"] != false {
		t.Fatalf("ended trial: %v", a)
	}
	if r := e.do("POST", "/me/ai-trial", p.Token, nil); r.errCode() != "TRIAL_USED" {
		t.Fatalf("restart after end: %s", r.Raw)
	}
	// A plan still opens AI after the trial.
	e.buyPlan(p, "AI")
	if a = e.access(p); a["ai"] != true || a["ai_source"] != "SUBSCRIPTION" {
		t.Fatalf("plan after trial: %v", a)
	}
	e.must(e.do("POST", "/me/ai-trial", "", nil), 401)
}

func TestAdminPlanAccessField(t *testing.T) {
	e := newEnv(t)
	ad := e.admin()
	r := e.must(e.do("POST", "/admin/subscription-plans", ad.Token, map[string]any{"name": "Coba AI", "price": 10000, "duration_days": 7, "access": "AI", "is_active": false}), 201)
	if r.data()["access"] != "AI" {
		t.Fatalf("created: %s", r.Raw)
	}
	id := r.data()["id"].(string)
	if r := e.do("PATCH", "/admin/subscription-plans/"+id, ad.Token, map[string]any{"access": "EVERYTHING"}); r.Code != 422 {
		t.Fatalf("bad access accepted: %d %s", r.Code, r.Raw)
	}
	if r := e.must(e.do("PATCH", "/admin/subscription-plans/"+id, ad.Token, map[string]any{"access": "ALL"}), 200); r.data()["access"] != "ALL" {
		t.Fatalf("updated: %s", r.Raw)
	}
	def := e.must(e.do("POST", "/admin/subscription-plans", ad.Token, map[string]any{"name": "Default", "price": 10000, "duration_days": 7, "is_active": false}), 201)
	if def.data()["access"] != "MATERIALS" {
		t.Fatalf("default access: %s", def.Raw)
	}
}
