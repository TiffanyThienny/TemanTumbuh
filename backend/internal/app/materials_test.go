package app

import (
	"strings"
	"testing"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/platform"
)

func TestMaterialModerationWorkflowAndOwnership(t *testing.T) {
	e := newEnv(t)
	admin := e.admin()
	tc := e.register(auth.RoleTeacher)
	cat := e.marketplaceCategory()
	r := e.must(e.do("POST", "/teacher/materials", tc.Token, map[string]any{"title": "Huruf Vokal", "category_id": cat, "language": "id",
		"material_type": "PDF", "price": 25000, "subscription_eligible": false}), 201)
	id := r.data()["id"].(string)
	if r.data()["status"] != "DRAFT" {
		t.Fatal("new material must be DRAFT")
	}
	// Uploads are validated by sniffed content, not by the client-declared name.
	if r := e.upload("/teacher/materials/"+id+"/files", tc.Token, map[string]string{"kind": "MAIN"}, "file", "evil.pdf", []byte("MZ\x90\x00 not a pdf")); r.Code != 415 {
		t.Fatalf("exe disguised as pdf: %d %s", r.Code, r.Raw)
	}
	e.must(e.upload("/teacher/materials/"+id+"/files", tc.Token, map[string]string{"kind": "MAIN"}, "file", "../../materi.pdf", pdfBytes), 200)
	// Unverified teacher cannot submit.
	if r := e.do("POST", "/teacher/materials/"+id+"/submit", tc.Token, nil); r.Code != 403 || r.errCode() != "TEACHER_NOT_VERIFIED" {
		t.Fatalf("unverified submit: %d %s", r.Code, r.Raw)
	}
	e.must(e.do("POST", "/admin/teachers/"+tc.ID+"/approve", admin.Token, nil), 200)
	e.must(e.do("POST", "/admin/teachers/"+tc.ID+"/approve", admin.Token, nil), 409) // already decided

	// Another teacher cannot see or modify it.
	other := e.verifiedTeacher()
	e.must(e.do("PATCH", "/teacher/materials/"+id, other.Token, map[string]any{"title": "Hijacked"}), 404)
	e.must(e.do("POST", "/teacher/materials/"+id+"/submit", other.Token, nil), 404)

	e.must(e.do("POST", "/teacher/materials/"+id+"/submit", tc.Token, nil), 200)
	e.must(e.do("PATCH", "/teacher/materials/"+id, tc.Token, map[string]any{"title": "Edit saat pending"}), 409)
	e.must(e.do("POST", "/admin/materials/"+id+"/reject", admin.Token, map[string]any{}), 422) // reason required
	e.must(e.do("POST", "/admin/materials/"+id+"/reject", admin.Token, map[string]any{"reason": "Gambar kurang jelas"}), 200)
	tm := e.must(e.do("GET", "/teacher/materials/"+id, tc.Token, nil), 200)
	if tm.data()["material"].(map[string]any)["rejection_reason"] != "Gambar kurang jelas" {
		t.Fatal("rejection reason not visible to teacher")
	}
	if e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='MATERIAL_REJECTED'`, tc.ID) != 1 {
		t.Fatal("teacher not notified of rejection")
	}
	// Not public while rejected.
	e.must(e.do("GET", "/materials/"+id, "", nil), 404)
	e.must(e.do("POST", "/teacher/materials/"+id+"/submit", tc.Token, nil), 200)
	e.must(e.do("POST", "/admin/materials/"+id+"/approve", admin.Token, nil), 200)
	pub := e.must(e.do("GET", "/materials/"+id, "", nil), 200)
	if pub.data()["status"] != "APPROVED" || pub.data()["rejection_reason"] != nil {
		t.Fatalf("public detail: %v", pub.data())
	}
	hist := e.must(e.do("GET", "/teacher/materials/"+id+"/moderation", tc.Token, nil), 200)
	if len(hist.list()) < 5 {
		t.Fatalf("moderation history too short: %d", len(hist.list()))
	}
	if e.count(`SELECT count(*) FROM administrative_audit_logs WHERE target_id=$1`, id) < 2 {
		t.Fatal("moderation not audited")
	}
}

func TestCatalogCacheInvalidationOnUnpublish(t *testing.T) {
	e := newEnv(t)
	tc := e.verifiedTeacher()
	id := e.approvedMaterial(tc, 15000, false)
	r := e.must(e.do("GET", "/materials?teacher_id="+tc.ID, "", nil), 200)
	if len(r.list()) != 1 {
		t.Fatalf("expected 1 approved material, got %d", len(r.list()))
	}
	keys := testMR.Keys()
	found := false
	for _, k := range keys {
		if strings.HasPrefix(k, platform.KeyCatalogPrefix()) {
			found = true
		}
	}
	if !found {
		t.Fatal("catalog page was not cached in Redis")
	}
	e.must(e.do("GET", "/materials?teacher_id="+tc.ID, "", nil), 200) // served from cache
	e.must(e.do("POST", "/admin/materials/"+id+"/unpublish", e.admin().Token, map[string]any{"reason": "Hak cipta"}), 200)
	r = e.must(e.do("GET", "/materials?teacher_id="+tc.ID, "", nil), 200)
	if len(r.list()) != 0 {
		t.Fatal("unpublished material still served after invalidation")
	}
	e.must(e.do("GET", "/materials/"+id, "", nil), 404)
}

func TestLearningContentCacheAndRedisOutage(t *testing.T) {
	e := newEnv(t)
	r := e.must(e.do("GET", "/learning/contents?category=NUMBER", "", nil), 200)
	if len(r.list()) < 10 {
		t.Fatalf("expected seeded numbers, got %d", len(r.list()))
	}
	first := r.list()[0].(map[string]any)
	if first["audio_text_id"] == "" {
		t.Fatal("missing audio text")
	}
	// Admin edits content -> cache invalidated -> clients see the update.
	var oneID string
	for _, it := range r.list() {
		m := it.(map[string]any)
		if m["key"] == "1" {
			oneID = m["id"].(string)
		}
	}
	e.must(e.do("PATCH", "/admin/learning/contents/"+oneID, e.admin().Token, map[string]any{"audio_text_id": "Satu gajah besar!"}), 200)
	r = e.must(e.do("GET", "/learning/contents?category=NUMBER", "", nil), 200)
	ok := false
	for _, it := range r.list() {
		if m := it.(map[string]any); m["key"] == "1" && m["audio_text_id"] == "Satu gajah besar!" {
			ok = true
		}
	}
	if !ok {
		t.Fatal("updated content not visible after invalidation")
	}
	// Redis outage: requests still succeed from PostgreSQL.
	e2 := newEnv(t)
	e2.srv.Cache = platform.NewCache(nil, e2.srv.Log)
	e2.h = e2.srv.Router()
	e2.must(e2.do("GET", "/learning/contents?category=LETTER", "", nil), 200)
	e2.must(e2.do("GET", "/subscription-plans", "", nil), 200)
}
