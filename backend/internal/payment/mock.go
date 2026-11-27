package payment

import (
	"context"
	"sync"
)

// Mock is a test-only provider. It is never wired in cmd/api.
type Mock struct {
	Key      string
	mu       sync.Mutex
	Statuses map[string]*TxStatus
	Created  []CreateRequest
	FailNext error
	// StatusErr makes Status fail (simulates a Status API outage).
	StatusErr error
}

func NewMock(serverKey string) *Mock { return &Mock{Key: serverKey, Statuses: map[string]*TxStatus{}} }

func (m *Mock) Name() string       { return "MIDTRANS" }
func (m *Mock) Configured() bool   { return true }
func (m *Mock) IsProduction() bool { return false }
func (m *Mock) ClientKey() string  { return "SB-Mid-client-test" }

func (m *Mock) Create(_ context.Context, r CreateRequest) (Checkout, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.FailNext != nil {
		err := m.FailNext
		m.FailNext = nil
		return Checkout{}, err
	}
	m.Created = append(m.Created, r)
	return Checkout{Token: "snap-" + r.OrderCode, RedirectURL: "https://app.sandbox.midtrans.com/snap/v4/redirection/snap-" + r.OrderCode}, nil
}

func (m *Mock) SetStatus(s *TxStatus) {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.Statuses[s.OrderID] = s
}

func (m *Mock) Status(_ context.Context, orderCode string) (*TxStatus, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.StatusErr != nil {
		return nil, m.StatusErr
	}
	s, ok := m.Statuses[orderCode]
	if !ok {
		return nil, ErrTxNotFound
	}
	c := *s
	return &c, nil
}

func (m *Mock) Cancel(_ context.Context, orderCode string) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	if s, ok := m.Statuses[orderCode]; ok {
		s.TransactionStatus = "cancel"
		return nil
	}
	return ErrTxNotFound
}

func (m *Mock) VerifySignature(n *TxStatus) bool {
	return n.SignatureKey != "" && n.SignatureKey == Signature(n.OrderID, n.StatusCode, n.GrossAmount, m.Key)
}
