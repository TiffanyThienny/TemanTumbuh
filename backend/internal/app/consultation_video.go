package app

// In-app Video Call for consultations (TT-048, ADR 0025). A video call is part of an ADR 0019 consultation
// session: a LiveKit token is issued only to the booking's Parent or Teacher, only while the session is
// ACTIVE, and only for a VIDEO_CALL or BOTH booking. One room per session ("tt-<session id>"), created by
// the backend (the LiveKit server must not auto-create rooms) and closed when the session ends. No meeting
// link is ever returned. The LiveKit secret stays in config and never reaches a response or a log.

import (
	"context"
	"errors"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/video"
)

// Package variables so tests can shorten them.
var (
	videoTokenTTL     = 10 * time.Minute // a join token is valid this long (never past the session's closes_at)
	videoEmptyTimeout = 2 * time.Minute  // LiveKit closes a room that stays empty this long
)

const (
	videoRoomPrefix      = "tt-"
	videoMaxParticipants = 2
)

type ConsultationVideoDTO struct {
	URL       string    `json:"url"`
	Room      string    `json:"room"`
	Token     string    `json:"token"`
	ExpiresAt time.Time `json:"expires_at"`
}

func videoRoomName(sessionID uuid.UUID) string { return videoRoomPrefix + sessionID.String() }

// initVideo builds the LiveKit client from the configuration when none was injected.
func (s *Server) initVideo() {
	if s.Video != nil || s.Cfg == nil || !s.Cfg.LiveKitConfigured() {
		if s.Video == nil && s.Log != nil {
			s.Log.Info("LiveKit not configured; video calls return 503 VIDEO_NOT_CONFIGURED")
		}
		return
	}
	s.Video = &video.LiveKit{URL: s.Cfg.LiveKitURL, APIURL: s.Cfg.LiveKitAPIURL, Key: s.Cfg.LiveKitAPIKey, Secret: s.Cfg.LiveKitAPISecret}
}

func (s *Server) videoConfigured() bool { return s.Video.Configured() }

// consultationVideo returns a LiveKit join token for the caller's ACTIVE session of a video booking.
func (s *Server) consultationVideo(c *gin.Context) {
	if err := bindStrict(c, &struct{}{}, true); err != nil {
		httpx.Fail(c, err)
		return
	}
	if !s.videoConfigured() {
		httpx.Fail(c, httpx.E(503, "VIDEO_NOT_CONFIGURED", "Video call belum tersedia di server ini"))
		return
	}
	var name, role string
	r, err := s.sessionTx(c, func(ctx context.Context, tx pgx.Tx, r *sessionRow, rl string, now time.Time) (error, error) {
		if r.dto.Status != sessionActive {
			return errSessionEnded(), nil
		}
		var channel string
		if err := tx.QueryRow(ctx, `SELECT cs.channel FROM consultation_bookings b JOIN consultation_services cs ON cs.id = b.service_id
			WHERE b.id=$1`, r.dto.BookingID).Scan(&channel); err != nil {
			return nil, err
		}
		if channel != "VIDEO_CALL" && channel != "BOTH" {
			return httpx.Conflict("VIDEO_NOT_AVAILABLE", "Booking ini konsultasi Chat, bukan Video Call"), nil
		}
		if err := tx.QueryRow(ctx, `SELECT name FROM users WHERE id=$1`, me(c).ID).Scan(&name); err != nil {
			return nil, err
		}
		role = rl
		// Asking for the call counts as presence, like a heartbeat.
		return nil, markPresentTx(ctx, tx, r, rl, now)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	room := videoRoomName(r.dto.ID)
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()
	if err := s.Video.CreateRoom(ctx, room, videoMaxParticipants, videoEmptyTimeout); err != nil {
		s.Log.Error("video room create failed", "session", r.dto.ID, "err", err)
		httpx.Fail(c, httpx.E(503, "VIDEO_UNAVAILABLE", "Server video call sedang tidak bisa dihubungi. Coba lagi sebentar lagi."))
		return
	}
	ttl := videoTokenTTL
	if left := r.dto.ClosesAt.Sub(s.now()); left < ttl {
		ttl = left
	}
	if ttl < time.Minute {
		ttl = time.Minute
	}
	identity := strings.ToLower(role) + "-" + me(c).ID.String()
	if role == auth.RoleParent && name == "" {
		name = "Orang tua"
	}
	tok, exp, err := s.Video.JoinToken(room, identity, name, ttl)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, ConsultationVideoDTO{URL: s.Video.URL, Room: room, Token: tok, ExpiresAt: exp})
}

// closeVideoRooms deletes the rooms of sessions that just ended, best effort, without blocking the request.
func (s *Server) closeVideoRooms(ids []uuid.UUID) {
	if len(ids) == 0 || !s.videoConfigured() {
		return
	}
	lk := s.Video
	go func() {
		for _, id := range ids {
			ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
			if err := lk.DeleteRoom(ctx, videoRoomName(id)); err != nil && !errors.Is(err, video.ErrRoomNotFound) && s.Log != nil {
				s.Log.Warn("video room close failed", "session", id, "err", err)
			}
			cancel()
		}
	}()
}

// CloseEndedVideoRooms is the cleanup worker: for every open TemanTumbuh room it applies the session
// expiry rules (so a session nobody polls still ends on time) and deletes the room unless its session is
// ACTIVE afterwards. Rooms of unknown sessions are deleted too.
func (s *Server) CloseEndedVideoRooms(ctx context.Context) error {
	if !s.videoConfigured() {
		return nil
	}
	lctx, cancel := context.WithTimeout(ctx, 5*time.Second)
	rooms, err := s.Video.ListRooms(lctx)
	cancel()
	if err != nil {
		return err
	}
	now := s.now()
	for _, room := range rooms {
		raw, ok := strings.CutPrefix(room, videoRoomPrefix)
		if !ok {
			continue // not ours
		}
		id, err := uuid.Parse(raw)
		active := false
		if err == nil {
			err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
				r, err := scanSessionRow(tx.QueryRow(ctx, sessionSelect+` WHERE s.id=$1 FOR UPDATE OF s`, id))
				if platform.IsNoRows(err) {
					return nil
				}
				if err != nil {
					return err
				}
				if err := expireSessionTx(ctx, tx, r, now); err != nil {
					return err
				}
				active = r.dto.Status == sessionActive
				return nil
			})
			if err != nil {
				return err
			}
		}
		if active {
			continue
		}
		dctx, cancel := context.WithTimeout(ctx, 5*time.Second)
		if err := s.Video.DeleteRoom(dctx, room); err != nil && !errors.Is(err, video.ErrRoomNotFound) {
			cancel()
			return err
		}
		cancel()
	}
	return nil
}
