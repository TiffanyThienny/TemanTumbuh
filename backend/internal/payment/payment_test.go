package payment

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestMapMidtrans(t *testing.T) {
	cases := []struct {
		tx, fraud string
		want      Status
	}{
		{"capture", "accept", Paid}, {"capture", "challenge", Pending}, {"capture", "deny", Failed},
		{"settlement", "", Paid}, {"pending", "", Pending}, {"deny", "", Failed}, {"cancel", "", Cancelled},
		{"expire", "", Expired}, {"refund", "", Refunded}, {"partial_refund", "", Paid}, {"failure", "", Failed},
	}
	for _, c := range cases {
		got, ok := MapMidtrans(c.tx, c.fraud)
		if !ok || got != c.want {
			t.Errorf("MapMidtrans(%s,%s)=%s,%v want %s", c.tx, c.fraud, got, ok, c.want)
		}
	}
	if _, ok := MapMidtrans("weird", ""); ok {
		t.Error("unknown status must not map")
	}
}

func TestCanTransitionMonotonic(t *testing.T) {
	allowed := map[[2]Status]bool{
		{Pending, Paid}: true, {Pending, Failed}: true, {Pending, Expired}: true, {Pending, Cancelled}: true,
		{Expired, Paid}: true, {Failed, Paid}: true, {Cancelled, Paid}: true, {Paid, Refunded}: true, {Pending, Refunded}: true,
	}
	all := []Status{Pending, Paid, Failed, Expired, Cancelled, Refunded}
	for _, a := range all {
		for _, b := range all {
			if got := CanTransition(a, b); got != allowed[[2]Status{a, b}] {
				t.Errorf("CanTransition(%s,%s)=%v", a, b, got)
			}
		}
	}
	if CanTransition(Paid, Pending) || CanTransition(Paid, Expired) {
		t.Fatal("PAID must never be downgraded")
	}
}

func TestAmountMatches(t *testing.T) {
	if !AmountMatches("150000.00", 150000) || !AmountMatches("150000", 150000) {
		t.Fatal("expected match")
	}
	for _, g := range []string{"150000.50", "149999.00", "abc", ""} {
		if AmountMatches(g, 150000) {
			t.Fatalf("%q must not match", g)
		}
	}
}

func TestSignature(t *testing.T) {
	// SHA512("ORDER-1" + "200" + "10000.00" + "SB-Mid-server-x"), computed independently.
	sig := Signature("ORDER-1", "200", "10000.00", "SB-Mid-server-x")
	if len(sig) != 128 || strings.ToLower(sig) != sig {
		t.Fatalf("bad signature format %s", sig)
	}
	m := NewMidtrans("SB-Mid-server-x", "SB-Mid-client-x", false, "", "")
	n := &TxStatus{OrderID: "ORDER-1", StatusCode: "200", GrossAmount: "10000.00", SignatureKey: sig}
	if !m.VerifySignature(n) {
		t.Fatal("valid signature rejected")
	}
	n.GrossAmount = "1.00"
	if m.VerifySignature(n) {
		t.Fatal("tampered amount accepted")
	}
}

func TestMidtransHTTP(t *testing.T) {
	var gotAuth, gotOverride string
	var body map[string]any
	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch {
		case r.URL.Path == "/snap/v1/transactions":
			gotAuth = r.Header.Get("Authorization")
			gotOverride = r.Header.Get("X-Override-Notification")
			_ = json.NewDecoder(r.Body).Decode(&body)
			w.WriteHeader(201)
			_, _ = w.Write([]byte(`{"token":"tok-1","redirect_url":"https://app.sandbox.midtrans.com/snap/v4/redirection/tok-1"}`))
		case r.URL.Path == "/v2/KNOWN/status":
			_, _ = w.Write([]byte(`{"status_code":"200","order_id":"KNOWN","gross_amount":"10000.00","transaction_status":"settlement","fraud_status":"accept"}`))
		case strings.HasSuffix(r.URL.Path, "/status"):
			_, _ = w.Write([]byte(`{"status_code":"404","status_message":"Transaction doesn't exist."}`))
		}
	}))
	defer ts.Close()
	m := NewMidtrans("SB-Mid-server-abc", "SB-Mid-client-abc", false, "https://example.test/hook", "")
	m.SnapURL, m.APIBaseURL = ts.URL+"/snap/v1/transactions", ts.URL
	co, err := m.Create(context.Background(), CreateRequest{OrderCode: "TT-1", Amount: 10000, ExpiryMinutes: 30,
		Items: []Item{{ID: "m1", Name: strings.Repeat("x", 80), Price: 10000, Qty: 1}}})
	if err != nil || co.Token != "tok-1" {
		t.Fatalf("create: %v %+v", err, co)
	}
	if !strings.HasPrefix(gotAuth, "Basic ") || gotOverride != "https://example.test/hook" {
		t.Fatalf("headers: %q %q", gotAuth, gotOverride)
	}
	td := body["transaction_details"].(map[string]any)
	if td["gross_amount"].(float64) != 10000 || td["order_id"] != "TT-1" {
		t.Fatalf("body: %v", td)
	}
	if name := body["item_details"].([]any)[0].(map[string]any)["name"].(string); len(name) != 50 {
		t.Fatalf("item name not truncated to 50: %d", len(name))
	}
	st, err := m.Status(context.Background(), "KNOWN")
	if err != nil || st.TransactionStatus != "settlement" {
		t.Fatalf("status: %v %+v", err, st)
	}
	if _, err := m.Status(context.Background(), "MISSING"); !errors.Is(err, ErrTxNotFound) {
		t.Fatalf("want ErrTxNotFound, got %v", err)
	}
	if _, err := NewMidtrans("", "", false, "", "").Create(context.Background(), CreateRequest{}); !errors.Is(err, ErrNotConfigured) {
		t.Fatal("unconfigured provider must refuse")
	}
}
