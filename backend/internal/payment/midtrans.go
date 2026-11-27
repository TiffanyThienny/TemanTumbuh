package payment

import (
	"bytes"
	"context"
	"crypto/sha512"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"time"
	"unicode/utf8"
)

// Midtrans implements Provider using the Snap API (create) and Core API (status, cancel).
// Docs: https://docs.midtrans.com/reference/backend-integration ,
// https://docs.midtrans.com/reference/get-transaction-status ,
// https://docs.midtrans.com/reference/handle-notifications
type Midtrans struct {
	serverKey       string
	clientKey       string
	production      bool
	notificationURL string
	finishURL       string
	SnapURL         string // overridable in tests
	APIBaseURL      string
	HTTP            *http.Client
}

func NewMidtrans(serverKey, clientKey string, production bool, notificationURL, finishURL string) *Midtrans {
	m := &Midtrans{serverKey: serverKey, clientKey: clientKey, production: production,
		notificationURL: notificationURL, finishURL: finishURL, HTTP: &http.Client{Timeout: 15 * time.Second}}
	if production {
		m.SnapURL, m.APIBaseURL = "https://app.midtrans.com/snap/v1/transactions", "https://api.midtrans.com"
	} else {
		m.SnapURL, m.APIBaseURL = "https://app.sandbox.midtrans.com/snap/v1/transactions", "https://api.sandbox.midtrans.com"
	}
	return m
}

func (m *Midtrans) Name() string       { return "MIDTRANS" }
func (m *Midtrans) Configured() bool   { return m.serverKey != "" && m.clientKey != "" }
func (m *Midtrans) IsProduction() bool { return m.production }
func (m *Midtrans) ClientKey() string  { return m.clientKey }

func (m *Midtrans) do(ctx context.Context, method, u string, body any, out any) (int, error) {
	var rd io.Reader
	if body != nil {
		b, err := json.Marshal(body)
		if err != nil {
			return 0, err
		}
		rd = bytes.NewReader(b)
	}
	req, err := http.NewRequestWithContext(ctx, method, u, rd)
	if err != nil {
		return 0, err
	}
	req.SetBasicAuth(m.serverKey, "")
	req.Header.Set("Accept", "application/json")
	req.Header.Set("Content-Type", "application/json")
	if m.notificationURL != "" && method == http.MethodPost && u == m.SnapURL {
		req.Header.Set("X-Override-Notification", m.notificationURL)
	}
	resp, err := m.HTTP.Do(req)
	if err != nil {
		return 0, fmt.Errorf("midtrans request: %w", err)
	}
	defer resp.Body.Close()
	raw, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return resp.StatusCode, err
	}
	if out != nil && len(raw) > 0 {
		if err := json.Unmarshal(raw, out); err != nil {
			return resp.StatusCode, fmt.Errorf("midtrans decode (http %d): %w", resp.StatusCode, err)
		}
	}
	return resp.StatusCode, nil
}

func truncate(s string, n int) string {
	if utf8.RuneCountInString(s) <= n {
		return s
	}
	r := []rune(s)
	return string(r[:n])
}

func (m *Midtrans) Create(ctx context.Context, r CreateRequest) (Checkout, error) {
	if !m.Configured() {
		return Checkout{}, ErrNotConfigured
	}
	items := make([]map[string]any, 0, len(r.Items))
	for _, it := range r.Items {
		items = append(items, map[string]any{"id": truncate(it.ID, 50), "price": it.Price, "quantity": it.Qty, "name": truncate(it.Name, 50)})
	}
	body := map[string]any{
		"transaction_details": map[string]any{"order_id": r.OrderCode, "gross_amount": r.Amount},
		"item_details":        items,
		"customer_details":    map[string]any{"first_name": truncate(r.Customer.Name, 50), "email": r.Customer.Email, "phone": r.Customer.Phone},
		"expiry":              map[string]any{"unit": "minutes", "duration": r.ExpiryMinutes},
	}
	if m.finishURL != "" {
		body["callbacks"] = map[string]any{"finish": m.finishURL}
	}
	var out struct {
		Token         string   `json:"token"`
		RedirectURL   string   `json:"redirect_url"`
		ErrorMessages []string `json:"error_messages"`
	}
	code, err := m.do(ctx, http.MethodPost, m.SnapURL, body, &out)
	if err != nil {
		return Checkout{}, err
	}
	if code != http.StatusCreated && code != http.StatusOK || out.Token == "" {
		return Checkout{}, fmt.Errorf("midtrans snap http %d: %v", code, out.ErrorMessages)
	}
	return Checkout{Token: out.Token, RedirectURL: out.RedirectURL}, nil
}

func (m *Midtrans) Status(ctx context.Context, orderCode string) (*TxStatus, error) {
	if !m.Configured() {
		return nil, ErrNotConfigured
	}
	var out TxStatus
	code, err := m.do(ctx, http.MethodGet, m.APIBaseURL+"/v2/"+url.PathEscape(orderCode)+"/status", nil, &out)
	if err != nil {
		return nil, err
	}
	if code == http.StatusNotFound || out.StatusCode == "404" {
		return nil, ErrTxNotFound
	}
	if code >= 300 || out.TransactionStatus == "" {
		return nil, fmt.Errorf("midtrans status http %d status_code %s: %s", code, out.StatusCode, out.StatusMessage)
	}
	return &out, nil
}

func (m *Midtrans) Cancel(ctx context.Context, orderCode string) error {
	if !m.Configured() {
		return ErrNotConfigured
	}
	var out TxStatus
	code, err := m.do(ctx, http.MethodPost, m.APIBaseURL+"/v2/"+url.PathEscape(orderCode)+"/cancel", nil, &out)
	if err != nil {
		return err
	}
	if code == http.StatusNotFound || out.StatusCode == "404" {
		return ErrTxNotFound // customer never selected a payment method; nothing to cancel remotely
	}
	if code >= 300 || (out.StatusCode != "200" && out.StatusCode != "") {
		return fmt.Errorf("midtrans cancel http %d status_code %s: %s", code, out.StatusCode, out.StatusMessage)
	}
	return nil
}

// Signature computes SHA512(order_id + status_code + gross_amount + server_key).
func Signature(orderID, statusCode, grossAmount, serverKey string) string {
	h := sha512.Sum512([]byte(orderID + statusCode + grossAmount + serverKey))
	return hex.EncodeToString(h[:])
}

func (m *Midtrans) VerifySignature(n *TxStatus) bool {
	if m.serverKey == "" || n.SignatureKey == "" {
		return false
	}
	want := Signature(n.OrderID, n.StatusCode, n.GrossAmount, m.serverKey)
	return subtle.ConstantTimeCompare([]byte(want), []byte(n.SignatureKey)) == 1
}
