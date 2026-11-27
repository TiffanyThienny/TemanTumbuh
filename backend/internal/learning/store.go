// Package learning stores flexible learning activity (sessions, events, simulated results) in MongoDB.
// Mongo documents reference PostgreSQL ids only; no business records live here.
package learning

import (
	"context"
	"errors"
	"slices"
	"sync"
	"time"

	"github.com/google/uuid"
	"go.mongodb.org/mongo-driver/v2/bson"
	"go.mongodb.org/mongo-driver/v2/mongo"
	"go.mongodb.org/mongo-driver/v2/mongo/options"
)

type Session struct {
	ID              string     `bson:"_id" json:"id"`
	ParentID        string     `bson:"parent_id" json:"-"`
	CategoryCodes   []string   `bson:"category_codes" json:"category_codes"`
	Attempted       []string   `bson:"attempted" json:"-"`
	Completed       []string   `bson:"completed" json:"-"`
	SimulatedEvents int        `bson:"simulated_events" json:"simulated_events"`
	StartedAt       time.Time  `bson:"started_at" json:"started_at"`
	EndedAt         *time.Time `bson:"ended_at,omitempty" json:"ended_at"`
	// Computed for JSON:
	ActivitiesAttempted int `bson:"-" json:"activities_attempted"`
	ActivitiesCompleted int `bson:"-" json:"activities_completed"`
	DurationSeconds     *int `bson:"-" json:"duration_seconds"`
}

func (s *Session) Finalize() *Session {
	s.ActivitiesAttempted, s.ActivitiesCompleted = len(s.Attempted), len(s.Completed)
	if s.EndedAt != nil {
		d := int(s.EndedAt.Sub(s.StartedAt).Seconds())
		s.DurationSeconds = &d
	}
	if s.CategoryCodes == nil {
		s.CategoryCodes = []string{}
	}
	return s
}

type Event struct {
	ID           string    `bson:"_id"`
	SessionID    string    `bson:"session_id,omitempty"`
	ParentID     string    `bson:"parent_id"`
	Type         string    `bson:"type"` // ITEM_VIEWED | ITEM_COMPLETED | AUDIO_PLAYED | SIMULATION_RESULT
	ContentID    string    `bson:"content_id,omitempty"`
	CategoryCode string    `bson:"category_code,omitempty"`
	SimKind      string    `bson:"sim_kind,omitempty"`
	SimLabel     string    `bson:"sim_label,omitempty"`
	Mode         string    `bson:"mode,omitempty"` // always SIMULATED for simulation events
	CreatedAt    time.Time `bson:"created_at"`
}

var ErrNotFound = errors.New("session not found")

type Store interface {
	Ping(ctx context.Context) error
	CreateSession(ctx context.Context, parentID, category string) (*Session, error)
	AddEvent(ctx context.Context, e Event) error
	Complete(ctx context.Context, parentID, id string) (*Session, error)
	Get(ctx context.Context, parentID, id string) (*Session, error)
	List(ctx context.Context, parentID string, offset, limit int) ([]*Session, int, error)
	SimulationStats(ctx context.Context) (map[string]map[string]int, int, error)
}

// ---- MongoDB implementation ----

type Mongo struct {
	client   *mongo.Client
	sessions *mongo.Collection
	events   *mongo.Collection
}

func OpenMongo(ctx context.Context, uri, db string) (*Mongo, error) {
	c, err := mongo.Connect(options.Client().ApplyURI(uri).SetServerSelectionTimeout(3 * time.Second))
	if err != nil {
		return nil, err
	}
	if err := c.Ping(ctx, nil); err != nil {
		_ = c.Disconnect(ctx)
		return nil, err
	}
	m := &Mongo{client: c, sessions: c.Database(db).Collection("learning_sessions"), events: c.Database(db).Collection("learning_events")}
	_, err = m.sessions.Indexes().CreateOne(ctx, mongo.IndexModel{Keys: bson.D{{Key: "parent_id", Value: 1}, {Key: "started_at", Value: -1}}})
	if err == nil {
		_, err = m.events.Indexes().CreateMany(ctx, []mongo.IndexModel{
			{Keys: bson.D{{Key: "session_id", Value: 1}, {Key: "created_at", Value: 1}}},
			{Keys: bson.D{{Key: "type", Value: 1}, {Key: "sim_kind", Value: 1}, {Key: "sim_label", Value: 1}}},
			// Telemetry retention: raw events expire after 365 days; session summaries are kept.
			{Keys: bson.D{{Key: "created_at", Value: 1}}, Options: options.Index().SetExpireAfterSeconds(365 * 24 * 3600)},
		})
	}
	return m, err
}

func (m *Mongo) Close(ctx context.Context) error { return m.client.Disconnect(ctx) }

func (m *Mongo) Ping(ctx context.Context) error { return m.client.Ping(ctx, nil) }

func (m *Mongo) CreateSession(ctx context.Context, parentID, category string) (*Session, error) {
	s := &Session{ID: uuid.NewString(), ParentID: parentID, CategoryCodes: []string{category}, Attempted: []string{}, Completed: []string{}, StartedAt: time.Now().UTC()}
	if _, err := m.sessions.InsertOne(ctx, s); err != nil {
		return nil, err
	}
	return s.Finalize(), nil
}

func (m *Mongo) AddEvent(ctx context.Context, e Event) error {
	e.ID, e.CreatedAt = uuid.NewString(), time.Now().UTC()
	if e.SessionID != "" {
		upd := bson.M{}
		add := bson.M{}
		if e.CategoryCode != "" {
			add["category_codes"] = e.CategoryCode
		}
		switch e.Type {
		case "ITEM_VIEWED", "AUDIO_PLAYED":
			if e.ContentID != "" {
				add["attempted"] = e.ContentID
			}
		case "ITEM_COMPLETED":
			if e.ContentID != "" {
				add["attempted"] = e.ContentID
				add["completed"] = e.ContentID
			}
		case "SIMULATION_RESULT":
			upd["$inc"] = bson.M{"simulated_events": 1}
		}
		if len(add) > 0 {
			upd["$addToSet"] = add
		}
		if len(upd) > 0 {
			res, err := m.sessions.UpdateOne(ctx, bson.M{"_id": e.SessionID, "parent_id": e.ParentID, "ended_at": bson.M{"$exists": false}}, upd)
			if err != nil {
				return err
			}
			if res.MatchedCount == 0 {
				return ErrNotFound
			}
		}
	}
	_, err := m.events.InsertOne(ctx, e)
	return err
}

func (m *Mongo) Get(ctx context.Context, parentID, id string) (*Session, error) {
	var s Session
	err := m.sessions.FindOne(ctx, bson.M{"_id": id, "parent_id": parentID}).Decode(&s)
	if errors.Is(err, mongo.ErrNoDocuments) {
		return nil, ErrNotFound
	}
	if err != nil {
		return nil, err
	}
	return s.Finalize(), nil
}

func (m *Mongo) Complete(ctx context.Context, parentID, id string) (*Session, error) {
	_, err := m.sessions.UpdateOne(ctx, bson.M{"_id": id, "parent_id": parentID, "ended_at": bson.M{"$exists": false}},
		bson.M{"$set": bson.M{"ended_at": time.Now().UTC()}})
	if err != nil {
		return nil, err
	}
	return m.Get(ctx, parentID, id)
}

func (m *Mongo) List(ctx context.Context, parentID string, offset, limit int) ([]*Session, int, error) {
	f := bson.M{"parent_id": parentID}
	total, err := m.sessions.CountDocuments(ctx, f)
	if err != nil {
		return nil, 0, err
	}
	cur, err := m.sessions.Find(ctx, f, options.Find().SetSort(bson.D{{Key: "started_at", Value: -1}}).SetSkip(int64(offset)).SetLimit(int64(limit)))
	if err != nil {
		return nil, 0, err
	}
	var out []*Session
	if err := cur.All(ctx, &out); err != nil {
		return nil, 0, err
	}
	for _, s := range out {
		s.Finalize()
	}
	return out, int(total), nil
}

func (m *Mongo) SimulationStats(ctx context.Context) (map[string]map[string]int, int, error) {
	cur, err := m.events.Aggregate(ctx, mongo.Pipeline{
		{{Key: "$match", Value: bson.M{"type": "SIMULATION_RESULT"}}},
		{{Key: "$group", Value: bson.M{"_id": bson.M{"k": "$sim_kind", "l": "$sim_label"}, "n": bson.M{"$sum": 1}}}},
	})
	if err != nil {
		return nil, 0, err
	}
	var rows []struct {
		ID struct{ K, L string } `bson:"_id"`
		N  int                   `bson:"n"`
	}
	if err := cur.All(ctx, &rows); err != nil {
		return nil, 0, err
	}
	out := map[string]map[string]int{"GESTURE": {}, "OBJECT": {}}
	total := 0
	for _, r := range rows {
		if out[r.ID.K] == nil {
			out[r.ID.K] = map[string]int{}
		}
		out[r.ID.K][r.ID.L] += r.N
		total += r.N
	}
	return out, total, nil
}

// ---- In-memory implementation (tests only) ----

type Memory struct {
	mu       sync.Mutex
	sessions map[string]*Session
	Events   []Event
	Down     bool
}

func NewMemory() *Memory { return &Memory{sessions: map[string]*Session{}} }

var errDown = errors.New("mongo unavailable")

func (m *Memory) Ping(context.Context) error {
	if m.Down {
		return errDown
	}
	return nil
}

func (m *Memory) CreateSession(_ context.Context, parentID, category string) (*Session, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.Down {
		return nil, errDown
	}
	s := &Session{ID: uuid.NewString(), ParentID: parentID, CategoryCodes: []string{category}, StartedAt: time.Now().UTC()}
	m.sessions[s.ID] = s
	c := *s
	return c.Finalize(), nil
}

func addUnique(xs []string, x string) []string {
	if x == "" || slices.Contains(xs, x) {
		return xs
	}
	return append(xs, x)
}

func (m *Memory) AddEvent(_ context.Context, e Event) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.Down {
		return errDown
	}
	if e.SessionID != "" {
		s, ok := m.sessions[e.SessionID]
		if !ok || s.ParentID != e.ParentID || s.EndedAt != nil {
			return ErrNotFound
		}
		s.CategoryCodes = addUnique(s.CategoryCodes, e.CategoryCode)
		switch e.Type {
		case "ITEM_VIEWED", "AUDIO_PLAYED":
			s.Attempted = addUnique(s.Attempted, e.ContentID)
		case "ITEM_COMPLETED":
			s.Attempted = addUnique(s.Attempted, e.ContentID)
			s.Completed = addUnique(s.Completed, e.ContentID)
		case "SIMULATION_RESULT":
			s.SimulatedEvents++
		}
	}
	m.Events = append(m.Events, e)
	return nil
}

func (m *Memory) Get(_ context.Context, parentID, id string) (*Session, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	s, ok := m.sessions[id]
	if !ok || s.ParentID != parentID {
		return nil, ErrNotFound
	}
	c := *s
	return c.Finalize(), nil
}

func (m *Memory) Complete(ctx context.Context, parentID, id string) (*Session, error) {
	m.mu.Lock()
	if s, ok := m.sessions[id]; ok && s.ParentID == parentID && s.EndedAt == nil {
		t := time.Now().UTC()
		s.EndedAt = &t
	}
	m.mu.Unlock()
	return m.Get(ctx, parentID, id)
}

func (m *Memory) List(_ context.Context, parentID string, offset, limit int) ([]*Session, int, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	var all []*Session
	for _, s := range m.sessions {
		if s.ParentID == parentID {
			c := *s
			all = append(all, c.Finalize())
		}
	}
	slices.SortFunc(all, func(a, b *Session) int { return b.StartedAt.Compare(a.StartedAt) })
	total := len(all)
	if offset > total {
		offset = total
	}
	return all[offset:min(total, offset+limit)], total, nil
}

func (m *Memory) SimulationStats(context.Context) (map[string]map[string]int, int, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	out := map[string]map[string]int{"GESTURE": {}, "OBJECT": {}}
	n := 0
	for _, e := range m.Events {
		if e.Type == "SIMULATION_RESULT" {
			out[e.SimKind][e.SimLabel]++
			n++
		}
	}
	return out, n, nil
}
