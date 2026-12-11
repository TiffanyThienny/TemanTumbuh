// Package video talks to a LiveKit server for in-app Video Call consultations (ADR 0025).
//
// It signs LiveKit access tokens (HS256 JWT with a "video" grant) and calls the LiveKit Twirp RoomService
// over plain HTTP, so no LiveKit Go SDK is needed. The API secret never leaves this package: it is not
// logged and never part of an error message.
package video

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"
	"time"

	"github.com/golang-jwt/jwt/v5"
)

// LiveKit is a configured LiveKit server. The zero value (or nil) is "not configured".
type LiveKit struct {
	URL    string // what clients connect to, e.g. ws://192.168.1.10:7880 or wss://x.livekit.cloud
	APIURL string // server-side HTTP base for the RoomService; derived from URL when empty
	Key    string
	Secret string
	HTTP   *http.Client
	Now    func() time.Time
}

// Configured reports whether URL, key and secret are all set.
func (l *LiveKit) Configured() bool {
	return l != nil && l.URL != "" && l.Key != "" && l.Secret != ""
}

func (l *LiveKit) now() time.Time {
	if l.Now != nil {
		return l.Now()
	}
	return time.Now()
}

func (l *LiveKit) apiBase() string {
	base := l.APIURL
	if base == "" {
		base = l.URL
		switch {
		case strings.HasPrefix(base, "wss://"):
			base = "https://" + strings.TrimPrefix(base, "wss://")
		case strings.HasPrefix(base, "ws://"):
			base = "http://" + strings.TrimPrefix(base, "ws://")
		}
	}
	return strings.TrimRight(base, "/")
}

// Grant is the LiveKit "video" claim.
type Grant struct {
	Room           string `json:"room,omitempty"`
	RoomJoin       bool   `json:"roomJoin,omitempty"`
	RoomCreate     bool   `json:"roomCreate,omitempty"`
	RoomList       bool   `json:"roomList,omitempty"`
	RoomAdmin      bool   `json:"roomAdmin,omitempty"`
	CanPublish     *bool  `json:"canPublish,omitempty"`
	CanSubscribe   *bool  `json:"canSubscribe,omitempty"`
	CanPublishData *bool  `json:"canPublishData,omitempty"`
}

func boolp(v bool) *bool { return &v }

func (l *LiveKit) sign(identity, name string, g Grant, ttl time.Duration) (string, time.Time, error) {
	if !l.Configured() {
		return "", time.Time{}, errors.New("livekit not configured")
	}
	now := l.now()
	exp := now.Add(ttl)
	claims := jwt.MapClaims{
		"iss":   l.Key,
		"nbf":   now.Add(-5 * time.Second).Unix(),
		"exp":   exp.Unix(),
		"video": g,
	}
	if identity != "" {
		claims["sub"] = identity
		claims["jti"] = identity
	}
	if name != "" {
		claims["name"] = name
	}
	tok, err := jwt.NewWithClaims(jwt.SigningMethodHS256, claims).SignedString([]byte(l.Secret))
	if err != nil {
		return "", time.Time{}, errors.New("livekit token signing failed")
	}
	return tok, exp, nil
}

// JoinToken is a participant token for one room: publish camera and microphone, subscribe, no data channel.
func (l *LiveKit) JoinToken(room, identity, name string, ttl time.Duration) (string, time.Time, error) {
	return l.sign(identity, name, Grant{Room: room, RoomJoin: true, CanPublish: boolp(true), CanSubscribe: boolp(true), CanPublishData: boolp(false)}, ttl)
}

// ErrRoomNotFound is returned by DeleteRoom when the room does not exist (callers usually ignore it).
var ErrRoomNotFound = errors.New("livekit room not found")

func (l *LiveKit) twirp(ctx context.Context, method string, body any, out any) error {
	tok, _, err := l.sign("", "", Grant{RoomCreate: true, RoomList: true, RoomAdmin: true}, time.Minute)
	if err != nil {
		return err
	}
	b, _ := json.Marshal(body)
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, l.apiBase()+"/twirp/livekit.RoomService/"+method, bytes.NewReader(b))
	if err != nil {
		return fmt.Errorf("livekit %s: bad request", method)
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Authorization", "Bearer "+tok)
	hc := l.HTTP
	if hc == nil {
		hc = &http.Client{Timeout: 5 * time.Second}
	}
	res, err := hc.Do(req)
	if err != nil {
		return fmt.Errorf("livekit %s: unreachable", method)
	}
	defer res.Body.Close()
	raw, _ := io.ReadAll(io.LimitReader(res.Body, 1<<20))
	if res.StatusCode == http.StatusNotFound || (res.StatusCode >= 400 && bytes.Contains(raw, []byte(`"not_found"`))) {
		return ErrRoomNotFound
	}
	if res.StatusCode != http.StatusOK {
		return fmt.Errorf("livekit %s: status %d", method, res.StatusCode)
	}
	if out != nil {
		if err := json.Unmarshal(raw, out); err != nil {
			return fmt.Errorf("livekit %s: bad response", method)
		}
	}
	return nil
}

// CreateRoom creates (or returns the existing) room with at most maxParticipants and an empty timeout.
func (l *LiveKit) CreateRoom(ctx context.Context, room string, maxParticipants int, emptyTimeout time.Duration) error {
	return l.twirp(ctx, "CreateRoom", map[string]any{
		"name": room, "max_participants": maxParticipants, "empty_timeout": int(emptyTimeout.Seconds()),
	}, nil)
}

// DeleteRoom disconnects everyone and removes the room. ErrRoomNotFound when it does not exist.
func (l *LiveKit) DeleteRoom(ctx context.Context, room string) error {
	return l.twirp(ctx, "DeleteRoom", map[string]any{"room": room}, nil)
}

// ListRooms returns the names of the open rooms.
func (l *LiveKit) ListRooms(ctx context.Context) ([]string, error) {
	var out struct {
		Rooms []struct {
			Name string `json:"name"`
		} `json:"rooms"`
	}
	if err := l.twirp(ctx, "ListRooms", map[string]any{}, &out); err != nil {
		return nil, err
	}
	names := make([]string, 0, len(out.Rooms))
	for _, r := range out.Rooms {
		names = append(names, r.Name)
	}
	return names, nil
}
