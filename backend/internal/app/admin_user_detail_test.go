package app

import (
	"testing"

	"github.com/temantumbuh/backend/internal/auth"
)

// TT-022 (B-B): GET /admin/users/{id} exposes suspended_reason (null unless suspended).
func TestAdminUserDetailSuspendedReason(t *testing.T) {
	e := newEnv(t)
	adm := e.admin()
	u := e.register(auth.RoleParent)

	check := func(r resp, want any) {
		t.Helper()
		d := r.data()
		v, present := d["suspended_reason"]
		if !present {
			t.Fatalf("suspended_reason key missing: %s", string(r.Raw))
		}
		if v != want {
			t.Fatalf("suspended_reason = %v, want %v", v, want)
		}
		if d["user"].(map[string]any)["id"] != u.ID {
			t.Fatalf("wrong user: %v", d["user"])
		}
		counts := d["counts"].(map[string]any)
		if len(counts) != 3 {
			t.Fatalf("counts keys changed: %v", counts)
		}
		for _, k := range []string{"orders", "bookings", "materials"} {
			if _, ok := counts[k]; !ok {
				t.Fatalf("counts.%s missing: %v", k, counts)
			}
		}
	}

	check(e.must(e.do("GET", "/admin/users/"+u.ID, adm.Token, nil), 200), nil)

	reason := "Pelanggaran ketentuan (tes)"
	check(e.must(e.do("POST", "/admin/users/"+u.ID+"/suspend", adm.Token, map[string]any{"reason": reason}), 200), reason)
	check(e.must(e.do("GET", "/admin/users/"+u.ID, adm.Token, nil), 200), reason)

	check(e.must(e.do("POST", "/admin/users/"+u.ID+"/activate", adm.Token, nil), 200), nil)
	check(e.must(e.do("GET", "/admin/users/"+u.ID, adm.Token, nil), 200), nil)

	// Authorization unchanged: a parent cannot read user details.
	e.must(e.do("GET", "/admin/users/"+u.ID, e.register(auth.RoleParent).Token, nil), 403)
}
