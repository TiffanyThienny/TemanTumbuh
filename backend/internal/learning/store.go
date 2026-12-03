// Package learning stores flexible learning activity (sessions, events, simulated results) in MongoDB.
// Mongo documents reference PostgreSQL ids only; no business records live here.
package learning

import (
	"context"
	"errors"
	"log/slog"
	"slices"
	"sync"
	"time"

	"github.com/google/uuid"
	"go.mongodb.org/mongo-driver/v2/bson"
	"go.mongodb.org/mongo-driver/v2/mongo"
	"go.mongodb.org/mongo-driver/v2/mongo/options"
)

type Session struct {
	ID       string `bson:"_id" json:"id"`
	ParentID string `bson:"parent_id" json:"-"`
	// ChildID optionally links the session to one child profile (PostgreSQL child_profiles.id) of the
	// same Parent (ADR 0007 O8, ADR 0018). Nil when the session is not linked; JSON null.
	ChildID         *string    `bson:"child_id,omitempty" json:"child_id"`
	CategoryCodes   []string   `bson:"category_codes" json:"category_codes"`
	Attempted       []string   `bson:"attempted" json:"-"`
	Completed       []string   `bson:"completed" json:"-"`
	SimulatedEvents int        `bson:"simulated_events" json:"simulated_events"`
	StartedAt       time.Time  `bson:"started_at" json:"started_at"`
	EndedAt         *time.Time `bson:"ended_at,omitempty" json:"ended_at"`
	// Computed for JSON:
	ActivitiesAttempted int  `bson:"-" json:"activities_attempted"`
	ActivitiesCompleted int  `bson:"-" json:"activities_completed"`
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
	ID        string `bson:"_id"`
	SessionID string `bson:"session_id,omitempty"`
	ParentID  string `bson:"parent_id"`
	// ChildID is copied from the event's session when that session is linked to a child profile, so
	// DeleteByChild can find every event of the child even after its sessions are gone (ADR 0007 Q3).
	ChildID      string    `bson:"child_id,omitempty"`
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
	// CreateSession starts a session; childID is "" when the session is not linked to a child profile.
	CreateSession(ctx context.Context, parentID, category, childID string) (*Session, error)
	AddEvent(ctx context.Context, e Event) error
	Complete(ctx context.Context, parentID, id string) (*Session, error)
	Get(ctx context.Context, parentID, id string) (*Session, error)
	List(ctx context.Context, parentID string, offset, limit int) ([]*Session, int, error)
	SimulationStats(ctx context.Context) (map[string]map[string]int, int, error)
	// DeleteByChild deletes every session of parentID linked to childID and every event of the child
	// (ADR 0007 Q3). It returns the number of sessions deleted. It is retry-safe: events are deleted
	// before their sessions and swept again afterwards, so a failure at any step leaves something a
	// retry still finds, and a successful return means nothing linked to the child is left.
	DeleteByChild(ctx context.Context, parentID, childID string) (int, error)
}

func optionalID(id string) *string {
	if id == "" {
		return nil
	}
	return &id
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
		// DeleteByChild (child profile deletion, ADR 0007 Q3): only sessions linked to a child.
		ensureIndexTolerant(ctx, m.sessions, mongo.IndexModel{Keys: bson.D{{Key: "parent_id", Value: 1}, {Key: "child_id", Value: 1}},
			Options: options.Index().SetName(childIndexName).SetPartialFilterExpression(bson.M{"child_id": bson.M{"$exists": true}})})
		ensureIndexTolerant(ctx, m.events, mongo.IndexModel{Keys: bson.D{{Key: "parent_id", Value: 1}, {Key: "child_id", Value: 1}},
			Options: options.Index().SetName(childIndexName).SetPartialFilterExpression(bson.M{"child_id": bson.M{"$exists": true}})})
	}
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

// childIndexName names the partial {parent_id, child_id} indexes on sessions and events.
const childIndexName = "parent_child_partial"

// ensureIndexTolerant creates an index; an existing index with the same name or keys but other
// options (IndexOptionsConflict 85, IndexKeySpecsConflict 86) is logged and left alone, so startup
// never fails on it. Other errors are logged too: the index only speeds up child deletion.
func ensureIndexTolerant(ctx context.Context, c *mongo.Collection, model mongo.IndexModel) {
	if _, err := c.Indexes().CreateOne(ctx, model); err != nil {
		var ce mongo.CommandError
		if errors.As(err, &ce) && (ce.Code == 85 || ce.Code == 86) {
			slog.Warn("mongo index exists with other options; kept as is", "collection", c.Name(), "index", childIndexName, "err", err)
			return
		}
		slog.Warn("mongo index not created", "collection", c.Name(), "index", childIndexName, "err", err)
	}
}

func (m *Mongo) Close(ctx context.Context) error { return m.client.Disconnect(ctx) }

func (m *Mongo) Ping(ctx context.Context) error { return m.client.Ping(ctx, nil) }

func (m *Mongo) CreateSession(ctx context.Context, parentID, category, childID string) (*Session, error) {
	s := &Session{ID: uuid.NewString(), ParentID: parentID, ChildID: optionalID(childID), CategoryCodes: []string{category}, Attempted: []string{}, Completed: []string{}, StartedAt: time.Now().UTC()}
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
		// The session must exist, belong to the Parent and be open, also when nothing is updated.
		filter := bson.M{"_id": e.SessionID, "parent_id": e.ParentID, "ended_at": bson.M{"$exists": false}}
		proj := bson.M{"child_id": 1}
		var sess struct {
			ChildID *string `bson:"child_id"`
		}
		var err error
		if len(upd) > 0 {
			err = m.sessions.FindOneAndUpdate(ctx, filter, upd, options.FindOneAndUpdate().SetProjection(proj)).Decode(&sess)
		} else {
			err = m.sessions.FindOne(ctx, filter, options.FindOne().SetProjection(proj)).Decode(&sess)
		}
		if errors.Is(err, mongo.ErrNoDocuments) {
			return ErrNotFound
		}
		if err != nil {
			return err
		}
		if sess.ChildID != nil {
			e.ChildID = *sess.ChildID
		}
	}
	if _, err := m.events.InsertOne(ctx, e); err != nil {
		return err
	}
	if e.ChildID != "" {
		// Race with DeleteByChild (deletes sessions, then sweeps the child's events): if the session
		// is gone now, this event may have missed the sweep, so remove it here. Either the sweep or
		// this check sees the event.
		n, err := m.sessions.CountDocuments(ctx, bson.M{"_id": e.SessionID})
		if err != nil {
			return err
		}
		if n == 0 {
			if _, err := m.events.DeleteOne(ctx, bson.M{"_id": e.ID}); err != nil {
				return err
			}
			return ErrNotFound
		}
	}
	return nil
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

// DeleteByChild removes the child's sessions first (so AddEvent can no longer match them), then the
// events of those sessions. The caller holds the child profile row locked, so no new session for the
// child can be created meanwhile.
func (m *Mongo) DeleteByChild(ctx context.Context, parentID, childID string) (int, error) {
	cur, err := m.sessions.Find(ctx, bson.M{"parent_id": parentID, "child_id": childID}, options.Find().SetProjection(bson.M{"_id": 1}))
	if err != nil {
		return 0, err
	}
	var rows []struct {
		ID string `bson:"_id"`
	}
	if err := cur.All(ctx, &rows); err != nil {
		return 0, err
	}
	ids := make([]string, len(rows))
	for i, r := range rows {
		ids[i] = r.ID
	}
	// Events are matched by child_id and, for safety, by the child's session ids.
	events := bson.M{"parent_id": parentID, "$or": bson.A{bson.M{"child_id": childID}, bson.M{"session_id": bson.M{"$in": ids}}}}
	// 1. Events first: if a later step fails, the sessions still exist and a retry finds everything.
	if _, err := m.events.DeleteMany(ctx, events); err != nil {
		return 0, err
	}
	// 2. Sessions.
	res, err := m.sessions.DeleteMany(ctx, bson.M{"parent_id": parentID, "child_id": childID})
	if err != nil {
		return 0, err
	}
	// 3. Sweep events written while steps 1-2 ran. If this fails, a retry still matches by child_id.
	if _, err := m.events.DeleteMany(ctx, events); err != nil {
		return 0, err
	}
	return int(res.DeletedCount), nil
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
	// DeleteFault, when set, is called before each DeleteByChild step ("events", "sessions", "sweep");
	// a non-nil error stops the delete there, after the earlier steps were applied (fault injection).
	DeleteFault func(step string) error
	// DeleteDelay makes DeleteByChild wait (or fail when ctx ends first), to test store timeouts.
	DeleteDelay time.Duration
}

func NewMemory() *Memory { return &Memory{sessions: map[string]*Session{}} }

var errDown = errors.New("mongo unavailable")

func (m *Memory) Ping(context.Context) error {
	if m.Down {
		return errDown
	}
	return nil
}

func (m *Memory) CreateSession(_ context.Context, parentID, category, childID string) (*Session, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.Down {
		return nil, errDown
	}
	s := &Session{ID: uuid.NewString(), ParentID: parentID, ChildID: optionalID(childID), CategoryCodes: []string{category}, StartedAt: time.Now().UTC()}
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
		if s.ChildID != nil {
			e.ChildID = *s.ChildID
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

// DeleteByChild follows the Mongo order: events, sessions, sweep of events.
func (m *Memory) DeleteByChild(ctx context.Context, parentID, childID string) (int, error) {
	if m.DeleteDelay > 0 {
		select {
		case <-ctx.Done():
			return 0, ctx.Err()
		case <-time.After(m.DeleteDelay):
		}
	}
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.Down {
		return 0, errDown
	}
	ids := map[string]bool{}
	for id, s := range m.sessions {
		if s.ParentID == parentID && s.ChildID != nil && *s.ChildID == childID {
			ids[id] = true
		}
	}
	deleteEvents := func() {
		kept := m.Events[:0]
		for _, e := range m.Events {
			if !(e.ParentID == parentID && (e.ChildID == childID || ids[e.SessionID])) {
				kept = append(kept, e)
			}
		}
		m.Events = kept
	}
	step := func(name string) error {
		if m.DeleteFault != nil {
			return m.DeleteFault(name)
		}
		return nil
	}
	if err := step("events"); err != nil {
		return 0, err
	}
	deleteEvents()
	if err := step("sessions"); err != nil {
		return 0, err
	}
	for id := range ids {
		delete(m.sessions, id)
	}
	if err := step("sweep"); err != nil {
		return 0, err
	}
	deleteEvents()
	return len(ids), nil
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
