package app

import (
	"testing"

	"github.com/temantumbuh/backend/internal/auth"
)

func TestAuthRegisterLoginRefreshRotation(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	e.must(e.do("POST", "/auth/register/parent", "", map[string]any{"name": "Dup", "email": p.Email, "password": testPassword}), 409)
	if r := e.do("POST", "/auth/register/parent", "", map[string]any{"name": "X", "email": "bad", "password": "short"}); r.Code != 422 {
		t.Fatalf("validation: %d %s", r.Code, r.Raw)
	}
	if r := e.do("POST", "/auth/login", "", map[string]any{"email": p.Email, "password": "wrongpass1"}); r.Code != 401 || r.errCode() != "INVALID_CREDENTIALS" {
		t.Fatalf("wrong password: %d", r.Code)
	}
	me := e.must(e.do("GET", "/me", p.Token, nil), 200)
	if me.data()["user"].(map[string]any)["role"] != "PARENT" {
		t.Fatal("role")
	}
	// Refresh rotates; reusing the old token revokes the family.
	r := e.must(e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": p.Refresh}), 200)
	newRefresh := r.data()["tokens"].(map[string]any)["refresh_token"].(string)
	e.must(e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": p.Refresh}), 401)
	e.must(e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": newRefresh}), 401) // family revoked after reuse
}

func TestRoleAuthorizationIsServerSide(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	tc := e.register(auth.RoleTeacher)
	e.must(e.do("GET", "/teacher/dashboard", p.Token, nil), 403)
	e.must(e.do("GET", "/admin/dashboard", p.Token, nil), 403)
	e.must(e.do("GET", "/admin/users", tc.Token, nil), 403)
	e.must(e.do("POST", "/orders", tc.Token, map[string]any{"type": "SUBSCRIPTION"}), 403)
	e.must(e.do("GET", "/teacher/dashboard", "", nil), 401)
	e.must(e.do("GET", "/teacher/dashboard", "garbage", nil), 401)
	e.must(e.do("GET", "/teacher/dashboard", tc.Token, nil), 200)
	// There is no public admin registration endpoint.
	e.must(e.do("POST", "/auth/register/admin", "", map[string]any{"name": "x", "email": uniq("a"), "password": "secret123"}), 404)
}

func TestPasswordChangeAndSuspensionInvalidateTokens(t *testing.T) {
	e := newEnv(t)
	p := e.register(auth.RoleParent)
	e.must(e.do("POST", "/me/password", p.Token, map[string]any{"current_password": "nope12345", "new_password": "BaruLagi#2026"}), 422)
	e.must(e.do("POST", "/me/password", p.Token, map[string]any{"current_password": testPassword, "new_password": "BaruLagi#2026"}), 204)
	e.must(e.do("GET", "/me", p.Token, nil), 401) // old access token rejected (token_version bumped)
	e.must(e.do("POST", "/auth/refresh", "", map[string]any{"refresh_token": p.Refresh}), 401)
	r := e.must(e.do("POST", "/auth/login", "", map[string]any{"email": p.Email, "password": "BaruLagi#2026"}), 200)
	tok := r.data()["tokens"].(map[string]any)["access_token"].(string)

	admin := e.admin()
	e.must(e.do("POST", "/admin/users/"+p.ID+"/suspend", admin.Token, map[string]any{"reason": "uji coba"}), 200)
	e.must(e.do("GET", "/me", tok, nil), 401)
	if r := e.do("POST", "/auth/login", "", map[string]any{"email": p.Email, "password": "BaruLagi#2026"}); r.Code != 403 || r.errCode() != "ACCOUNT_SUSPENDED" {
		t.Fatalf("suspended login: %d %s", r.Code, r.Raw)
	}
	e.must(e.do("POST", "/admin/users/"+p.ID+"/activate", admin.Token, nil), 200)
	e.must(e.do("POST", "/auth/login", "", map[string]any{"email": p.Email, "password": "BaruLagi#2026"}), 200)
}

func TestLastAdminCannotBeSuspended(t *testing.T) {
	e := newEnv(t)
	admin := e.admin()
	if r := e.do("POST", "/admin/users/"+admin.ID+"/suspend", admin.Token, map[string]any{"reason": "self test"}); r.Code != 409 {
		t.Fatalf("self suspend: %d", r.Code)
	}
	if n := e.count(`SELECT count(*) FROM users WHERE role='ADMIN' AND status='ACTIVE'`); n < 1 {
		t.Fatal("no active admin left")
	}
}
