package platform

import (
	"context"
	"encoding/json"
	"errors"
	"log/slog"
	"sync/atomic"
	"time"

	"github.com/redis/go-redis/v9"
)

// Cache keys follow tt:v1:<domain>:<...>. Only public, non-authoritative data is cached.
const KeyPrefix = "tt:v1:"

// CacheStats counts cache outcomes for the readiness/metrics endpoint.
type CacheStats struct{ Hits, Misses, Errors, Sets, Deletes atomic.Int64 }

// Cache is a cache-aside helper over Redis. A nil client (Redis not configured) behaves as
// a permanent miss. Redis errors are logged and treated as misses; they never fail a request.
type Cache struct {
	rdb   *redis.Client
	log   *slog.Logger
	Stats CacheStats
}

func NewCache(rdb *redis.Client, log *slog.Logger) *Cache { return &Cache{rdb: rdb, log: log} }

func OpenRedis(ctx context.Context, url string) (*redis.Client, error) {
	opt, err := redis.ParseURL(url)
	if err != nil {
		return nil, err
	}
	opt.DialTimeout, opt.ReadTimeout, opt.WriteTimeout = 2*time.Second, time.Second, time.Second
	c := redis.NewClient(opt)
	if err := c.Ping(ctx).Err(); err != nil {
		_ = c.Close()
		return nil, err
	}
	return c, nil
}

func (c *Cache) Enabled() bool { return c != nil && c.rdb != nil }

func (c *Cache) Ping(ctx context.Context) error {
	if !c.Enabled() {
		return errors.New("redis not configured")
	}
	return c.rdb.Ping(ctx).Err()
}

// Get decodes a cached JSON value into dst; returns false on miss or error.
func (c *Cache) Get(ctx context.Context, key string, dst any) bool {
	if !c.Enabled() {
		return false
	}
	b, err := c.rdb.Get(ctx, key).Bytes()
	if errors.Is(err, redis.Nil) {
		c.Stats.Misses.Add(1)
		return false
	}
	if err != nil {
		c.Stats.Errors.Add(1)
		c.log.Warn("cache get failed", "key", key, "err", err)
		return false
	}
	if err := json.Unmarshal(b, dst); err != nil {
		c.Stats.Errors.Add(1)
		c.log.Warn("cache decode failed", "key", key, "err", err)
		_ = c.rdb.Del(ctx, key).Err()
		return false
	}
	c.Stats.Hits.Add(1)
	return true
}

// Set stores v as JSON with ttl. Returns an error so callers/tests can observe failures.
func (c *Cache) Set(ctx context.Context, key string, v any, ttl time.Duration) error {
	if !c.Enabled() {
		return errors.New("redis not configured")
	}
	b, err := json.Marshal(v)
	if err != nil {
		return err
	}
	if err := c.rdb.Set(ctx, key, b, ttl).Err(); err != nil {
		c.Stats.Errors.Add(1)
		c.log.Warn("cache set failed", "key", key, "err", err)
		return err
	}
	c.Stats.Sets.Add(1)
	return nil
}

// Delete removes exact keys.
func (c *Cache) Delete(ctx context.Context, keys ...string) {
	if !c.Enabled() || len(keys) == 0 {
		return
	}
	if err := c.rdb.Del(ctx, keys...).Err(); err != nil {
		c.Stats.Errors.Add(1)
		c.log.Error("cache invalidation failed", "keys", keys, "err", err)
		return
	}
	c.Stats.Deletes.Add(int64(len(keys)))
}

// DeletePrefix removes all keys with the given prefix (SCAN based, safe for production use).
func (c *Cache) DeletePrefix(ctx context.Context, prefix string) {
	if !c.Enabled() {
		return
	}
	iter := c.rdb.Scan(ctx, 0, prefix+"*", 200).Iterator()
	var batch []string
	for iter.Next(ctx) {
		batch = append(batch, iter.Val())
		if len(batch) == 200 {
			c.Delete(ctx, batch...)
			batch = batch[:0]
		}
	}
	if err := iter.Err(); err != nil {
		c.Stats.Errors.Add(1)
		c.log.Error("cache prefix scan failed", "prefix", prefix, "err", err)
	}
	c.Delete(ctx, batch...)
}

// Remember implements cache-aside: return cached value or load, cache, and return it.
func Remember[T any](ctx context.Context, c *Cache, key string, ttl time.Duration, load func() (T, error)) (T, error) {
	var v T
	if c.Get(ctx, key, &v) {
		return v, nil
	}
	v, err := load()
	if err != nil {
		return v, err
	}
	if c.Enabled() {
		_ = c.Set(ctx, key, v, ttl)
	}
	return v, nil
}

// Cache key builders and TTLs (documented in docs/database/cache.md).
const (
	TTLLearning   = 6 * time.Hour
	TTLCategories = 6 * time.Hour
	TTLPlans      = 1 * time.Hour
	TTLCatalog    = 5 * time.Minute
	TTLTeacher    = 10 * time.Minute
	TTLSimConfig  = 10 * time.Minute
)

func KeyLearningCategories() string      { return KeyPrefix + "learning:categories" }
func KeyLearningContents(cat string) string { return KeyPrefix + "learning:contents:" + cat }
func KeyCategories(typ string) string    { return KeyPrefix + "categories:" + typ }
func KeyPlans() string                   { return KeyPrefix + "plans:active" }
func KeyCatalogPrefix() string           { return KeyPrefix + "catalog:" }
func KeyMaterial(id string) string       { return KeyPrefix + "material:" + id }
func KeyTeacherPrefix() string           { return KeyPrefix + "teacher:" }
func KeyTeacher(id string) string        { return KeyPrefix + "teacher:" + id }
func KeySimConfig() string               { return KeyPrefix + "simulation:config" }
