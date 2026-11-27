// Package payment defines the provider-independent payment model and state machine.
package payment

import (
	"context"
	"errors"
	"strconv"
	"strings"
)

type Status string

const (
	Pending   Status = "PENDING"
	Paid      Status = "PAID"
	Failed    Status = "FAILED"
	Expired   Status = "EXPIRED"
	Cancelled Status = "CANCELLED"
	Refunded  Status = "REFUNDED"
)

type Item struct {
	ID    string
	Name  string
	Price int64
	Qty   int
}

type Customer struct{ Name, Email, Phone string }

type CreateRequest struct {
	OrderCode     string
	Amount        int64
	Items         []Item
	Customer      Customer
	ExpiryMinutes int
}

type Checkout struct {
	Token       string
	RedirectURL string
}

// TxStatus is a provider transaction status from a webhook or status query.
type TxStatus struct {
	OrderID           string `json:"order_id"`
	StatusCode        string `json:"status_code"`
	GrossAmount       string `json:"gross_amount"`
	SignatureKey      string `json:"signature_key"`
	TransactionStatus string `json:"transaction_status"`
	FraudStatus       string `json:"fraud_status"`
	TransactionID     string `json:"transaction_id"`
	PaymentType       string `json:"payment_type"`
	StatusMessage     string `json:"status_message"`
}

var (
	ErrNotConfigured = errors.New("payment provider not configured")
	ErrTxNotFound    = errors.New("transaction not found at provider")
)

// Provider is implemented by Midtrans (and a mock used only in tests).
type Provider interface {
	Name() string
	Configured() bool
	IsProduction() bool
	ClientKey() string
	Create(ctx context.Context, r CreateRequest) (Checkout, error)
	Status(ctx context.Context, orderCode string) (*TxStatus, error)
	Cancel(ctx context.Context, orderCode string) error
	VerifySignature(n *TxStatus) bool
}

// MapMidtrans maps Midtrans transaction_status + fraud_status to an internal status.
// Rules follow Midtrans "Transaction Status" docs: capture+accept and settlement are success,
// capture+challenge waits for review, deny/failure are failures.
func MapMidtrans(txStatus, fraud string) (Status, bool) {
	switch strings.ToLower(txStatus) {
	case "capture":
		switch strings.ToLower(fraud) {
		case "accept", "":
			return Paid, true
		case "challenge":
			return Pending, true
		case "deny":
			return Failed, true
		}
		return Pending, true
	case "settlement":
		return Paid, true
	case "pending", "authorize":
		return Pending, true
	case "deny", "failure":
		return Failed, true
	case "cancel":
		return Cancelled, true
	case "expire":
		return Expired, true
	case "refund", "chargeback":
		return Refunded, true
	case "partial_refund", "partial_chargeback":
		return Paid, true // money partially returned; order stays PAID, event is recorded
	}
	return "", false
}

// CanTransition implements a monotonic state machine: a confirmed PAID is never downgraded by a
// late/older notification; only a refund can follow PAID. A late success after a failure/expiry is
// accepted because the provider captured the money.
func CanTransition(from, to Status) bool {
	if from == to {
		return false
	}
	switch from {
	case Pending:
		return true
	case Failed, Expired, Cancelled:
		return to == Paid
	case Paid:
		return to == Refunded
	}
	return false
}

// AmountMatches compares Midtrans gross_amount ("150000.00") with an integer IDR amount.
func AmountMatches(gross string, amount int64) bool {
	whole, frac, _ := strings.Cut(strings.TrimSpace(gross), ".")
	if strings.Trim(frac, "0") != "" {
		return false
	}
	n, err := strconv.ParseInt(whole, 10, 64)
	return err == nil && n == amount
}
