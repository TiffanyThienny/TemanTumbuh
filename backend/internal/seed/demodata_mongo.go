package seed

import (
	"context"
	"fmt"
	"time"

	"go.mongodb.org/mongo-driver/v2/bson"
	"go.mongodb.org/mongo-driver/v2/mongo"
	"go.mongodb.org/mongo-driver/v2/mongo/options"

	"github.com/temantumbuh/backend/internal/learning"
	"github.com/temantumbuh/backend/internal/platform"
)

// LearningWriter inserts demo learning documents only when their _id does not exist yet. An existing
// document is never changed, so a second run leaves MongoDB as it is.
type LearningWriter interface {
	InsertSessionIfMissing(ctx context.Context, s *learning.Session) (inserted bool, err error)
	InsertEventIfMissing(ctx context.Context, e *learning.Event) (inserted bool, err error)
}

// MongoLearning writes to the learning_sessions and learning_events collections of the demo database
// (the same collections internal/learning reads).
type MongoLearning struct {
	client           *mongo.Client
	sessions, events *mongo.Collection
}

// OpenMongoLearning connects to MongoDB and refuses any database other than temantumbuh_demo.
func OpenMongoLearning(ctx context.Context, uri, db string) (*MongoLearning, error) {
	if db != platform.DemoDatabase {
		return nil, &platform.GateError{Reason: fmt.Sprintf("MONGO_DB is %q; demo data is written only to MongoDB database %s", db, platform.DemoDatabase)}
	}
	c, err := mongo.Connect(options.Client().ApplyURI(uri).SetServerSelectionTimeout(5 * time.Second))
	if err != nil {
		return nil, fmt.Errorf("mongo connect: %w", err)
	}
	if err := c.Ping(ctx, nil); err != nil {
		_ = c.Disconnect(ctx)
		return nil, fmt.Errorf("mongo ping: %w", err)
	}
	return &MongoLearning{client: c, sessions: c.Database(db).Collection("learning_sessions"), events: c.Database(db).Collection("learning_events")}, nil
}

func (m *MongoLearning) Close(ctx context.Context) error { return m.client.Disconnect(ctx) }

func insertIfMissing(ctx context.Context, coll *mongo.Collection, id string, doc any) (bool, error) {
	raw, err := bson.Marshal(doc)
	if err != nil {
		return false, err
	}
	var fields bson.M
	if err := bson.Unmarshal(raw, &fields); err != nil {
		return false, err
	}
	delete(fields, "_id")
	res, err := coll.UpdateOne(ctx, bson.M{"_id": id}, bson.M{"$setOnInsert": fields}, options.UpdateOne().SetUpsert(true))
	if err != nil {
		return false, err
	}
	return res.UpsertedCount == 1, nil
}

func (m *MongoLearning) InsertSessionIfMissing(ctx context.Context, s *learning.Session) (bool, error) {
	return insertIfMissing(ctx, m.sessions, s.ID, s)
}

func (m *MongoLearning) InsertEventIfMissing(ctx context.Context, e *learning.Event) (bool, error) {
	return insertIfMissing(ctx, m.events, e.ID, e)
}

// WriteDemoLearning writes the learning documents prepared by DemoData. Run it only after the
// PostgreSQL transaction committed: the documents reference the demo parents and learning contents.
func WriteDemoLearning(ctx context.Context, w LearningWriter, l *DemoLearning) (sessions, events int, err error) {
	for i := range l.Sessions {
		ok, err := w.InsertSessionIfMissing(ctx, &l.Sessions[i])
		if err != nil {
			return sessions, events, fmt.Errorf("learning session %s: %w", l.Sessions[i].ID, err)
		}
		if ok {
			sessions++
		}
	}
	for i := range l.Events {
		ok, err := w.InsertEventIfMissing(ctx, &l.Events[i])
		if err != nil {
			return sessions, events, fmt.Errorf("learning event %s: %w", l.Events[i].ID, err)
		}
		if ok {
			events++
		}
	}
	return sessions, events, nil
}
