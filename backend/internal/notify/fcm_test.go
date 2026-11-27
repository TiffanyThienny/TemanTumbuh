package notify

import (
	"errors"
	"testing"
)

func TestClassifyFCM(t *testing.T) {
	if classifyFCM(200, nil) != nil {
		t.Fatal("200 is success")
	}
	if !errors.Is(classifyFCM(404, []byte(`{"error":{"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}`)), ErrInvalidToken) {
		t.Fatal("UNREGISTERED must be invalid token")
	}
	if !errors.Is(classifyFCM(400, []byte(`{"error":{"message":"The registration token is not a valid FCM registration token"}}`)), ErrInvalidToken) {
		t.Fatal("invalid registration token must be invalid token")
	}
	if err := classifyFCM(503, nil); err == nil || errors.Is(err, ErrInvalidToken) {
		t.Fatal("503 is transient")
	}
	var f *FCM
	if f.Configured() {
		t.Fatal("nil FCM is not configured")
	}
}
