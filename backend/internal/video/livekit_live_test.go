package video

import (
	"context"
	"errors"
	"io"
	"net/http"
	"net/url"
	"os"
	"slices"
	"testing"
	"time"
)

// TestLiveKitServer runs only against a real LiveKit server (opt-in):
//
//	TT_LIVEKIT_TEST_URL=ws://127.0.0.1:7890 TT_LIVEKIT_TEST_KEY=... TT_LIVEKIT_TEST_SECRET=... go test ./internal/video -run LiveKitServer
//
// It checks the RoomService calls and that a join token for a room the backend did not create is refused
// (the server must run with room.auto_create: false, ADR 0025).
func TestLiveKitServer(t *testing.T) {
	u := os.Getenv("TT_LIVEKIT_TEST_URL")
	if u == "" {
		t.Skip("TT_LIVEKIT_TEST_URL not set")
	}
	lk := &LiveKit{URL: u, Key: os.Getenv("TT_LIVEKIT_TEST_KEY"), Secret: os.Getenv("TT_LIVEKIT_TEST_SECRET")}
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()

	room := "tt-live-test-" + time.Now().Format("150405")
	if err := lk.CreateRoom(ctx, room, 2, time.Minute); err != nil {
		t.Fatalf("create: %v", err)
	}
	names, err := lk.ListRooms(ctx)
	if err != nil || !slices.Contains(names, room) {
		t.Fatalf("list: %v %v", names, err)
	}
	if code := validate(t, lk, room); code != http.StatusOK {
		t.Fatalf("token for an existing room: validate %d", code)
	}
	if err := lk.DeleteRoom(ctx, room); err != nil {
		t.Fatalf("delete: %v", err)
	}
	if err := lk.DeleteRoom(ctx, room); !errors.Is(err, ErrRoomNotFound) {
		t.Fatalf("second delete: %v", err)
	}
	// auto_create is off: a valid token for the deleted room does not bring it back.
	if code := validate(t, lk, room); code == http.StatusOK {
		t.Fatal("a token reopened a deleted room (auto_create must be false)")
	}
	if names, _ := lk.ListRooms(ctx); slices.Contains(names, room) {
		t.Fatal("room exists again after validate")
	}
	// A wrong secret is refused by the server.
	bad := &LiveKit{URL: u, Key: lk.Key, Secret: "wrong-secret-wrong-secret-wrong-secret"}
	if _, err := bad.ListRooms(ctx); err == nil {
		t.Fatal("wrong secret accepted")
	}
}

func validate(t *testing.T, lk *LiveKit, room string) int {
	t.Helper()
	tok, _, err := lk.JoinToken(room, "parent-test", "Test", time.Minute)
	if err != nil {
		t.Fatal(err)
	}
	res, err := http.Get(lk.apiBase() + "/rtc/validate?access_token=" + url.QueryEscape(tok))
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	body, _ := io.ReadAll(res.Body)
	t.Logf("validate %s: %d %s", room, res.StatusCode, body)
	return res.StatusCode
}
