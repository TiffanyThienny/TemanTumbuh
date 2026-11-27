package notify

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"strings"
	"time"

	"golang.org/x/oauth2"
	"golang.org/x/oauth2/google"
)

// FCM sends pushes through the FCM HTTP v1 API using a service-account credential file that is
// kept outside source control (FCM_CREDENTIALS_FILE).
type FCM struct {
	projectID string
	ts        oauth2.TokenSource
	HTTP      *http.Client
	Endpoint  string
}

// NewFCM returns (nil, nil) when FCM is not configured.
func NewFCM(ctx context.Context, credentialsFile, projectID string) (*FCM, error) {
	if credentialsFile == "" {
		return nil, nil
	}
	b, err := os.ReadFile(credentialsFile)
	if err != nil {
		return nil, fmt.Errorf("read FCM credentials: %w", err)
	}
	creds, err := google.CredentialsFromJSONWithType(ctx, b, google.ServiceAccount, "https://www.googleapis.com/auth/firebase.messaging")
	if err != nil {
		return nil, fmt.Errorf("parse FCM credentials: %w", err)
	}
	if projectID == "" {
		projectID = creds.ProjectID
	}
	if projectID == "" {
		return nil, fmt.Errorf("FCM project id missing")
	}
	return &FCM{projectID: projectID, ts: creds.TokenSource, HTTP: &http.Client{Timeout: 10 * time.Second},
		Endpoint: "https://fcm.googleapis.com/v1/projects/" + projectID + "/messages:send"}, nil
}

func (f *FCM) Configured() bool { return f != nil && f.ts != nil }

func (f *FCM) Send(ctx context.Context, token string, m PushMessage) error {
	tok, err := f.ts.Token()
	if err != nil {
		return fmt.Errorf("fcm oauth: %w", err)
	}
	body := map[string]any{"message": map[string]any{
		"token":        token,
		"notification": map[string]string{"title": m.Title, "body": m.Body},
		"data":         map[string]string{"deep_link": m.DeepLink, "notification_id": m.NotificationID, "category": m.Category},
		"android":      map[string]any{"priority": "HIGH", "notification": map[string]string{"channel_id": "temantumbuh_default"}},
	}}
	b, _ := json.Marshal(body)
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, f.Endpoint, bytes.NewReader(b))
	if err != nil {
		return err
	}
	req.Header.Set("Authorization", "Bearer "+tok.AccessToken)
	req.Header.Set("Content-Type", "application/json")
	resp, err := f.HTTP.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 64<<10))
	return classifyFCM(resp.StatusCode, raw)
}

// classifyFCM maps FCM v1 responses: UNREGISTERED / invalid token → ErrInvalidToken.
func classifyFCM(status int, raw []byte) error {
	if status == http.StatusOK {
		return nil
	}
	s := string(raw)
	if status == http.StatusNotFound || strings.Contains(s, "UNREGISTERED") ||
		(status == http.StatusBadRequest && strings.Contains(s, "registration token")) {
		return ErrInvalidToken
	}
	return fmt.Errorf("fcm http %d", status)
}
