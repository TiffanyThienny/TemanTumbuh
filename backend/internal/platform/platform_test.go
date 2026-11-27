package platform

import (
	"bytes"
	"context"
	"io"
	"log/slog"
	"strings"
	"testing"
	"time"

	"github.com/alicebob/miniredis/v2"
	"github.com/redis/go-redis/v9"
)

func newCache(t *testing.T) (*Cache, *miniredis.Miniredis) {
	mr := miniredis.RunT(t)
	rdb := redis.NewClient(&redis.Options{Addr: mr.Addr(), MaxRetries: -1, DialTimeout: 200 * time.Millisecond})
	t.Cleanup(func() { _ = rdb.Close() })
	return NewCache(rdb, slog.New(slog.NewTextHandler(io.Discard, nil))), mr
}

func TestCacheHitMissTTLInvalidation(t *testing.T) {
	c, mr := newCache(t)
	ctx := context.Background()
	loads := 0
	load := func() (string, error) { loads++; return "v" + string(rune('0'+loads)), nil }
	v, _ := Remember(ctx, c, KeyPlans(), time.Minute, load)
	v2, _ := Remember(ctx, c, KeyPlans(), time.Minute, load)
	if v != "v1" || v2 != "v1" || loads != 1 {
		t.Fatalf("expected miss then hit, got %s %s loads=%d", v, v2, loads)
	}
	if c.Stats.Hits.Load() != 1 || c.Stats.Misses.Load() != 1 {
		t.Fatalf("stats hits=%d misses=%d", c.Stats.Hits.Load(), c.Stats.Misses.Load())
	}
	mr.FastForward(2 * time.Minute) // TTL expiry
	v3, _ := Remember(ctx, c, KeyPlans(), time.Minute, load)
	if v3 != "v2" {
		t.Fatalf("expected reload after TTL, got %s", v3)
	}
	_ = c.Set(ctx, KeyCatalogPrefix()+"a", 1, time.Minute)
	_ = c.Set(ctx, KeyCatalogPrefix()+"b", 2, time.Minute)
	c.DeletePrefix(ctx, KeyCatalogPrefix())
	if mr.Exists(KeyCatalogPrefix()+"a") || mr.Exists(KeyCatalogPrefix()+"b") {
		t.Fatal("prefix invalidation failed")
	}
	c.Delete(ctx, KeyPlans())
	v4, _ := Remember(ctx, c, KeyPlans(), time.Minute, load)
	if v4 != "v3" {
		t.Fatalf("expected reload after delete, got %s", v4)
	}
}

func TestCacheRedisDownFallsBackToLoader(t *testing.T) {
	c, mr := newCache(t)
	mr.Close()
	ctx := context.Background()
	v, err := Remember(ctx, c, KeyPlans(), time.Minute, func() (int, error) { return 42, nil })
	if err != nil || v != 42 {
		t.Fatalf("redis down must fall back to loader: %v %v", v, err)
	}
	if err := c.Set(ctx, "k", 1, time.Minute); err == nil {
		t.Fatal("Set must report failure when Redis is down (no fake success)")
	}
	if c.Stats.Errors.Load() == 0 {
		t.Fatal("errors should be counted")
	}
	var nilCache = NewCache(nil, slog.New(slog.NewTextHandler(io.Discard, nil)))
	if nilCache.Get(ctx, "x", new(int)) {
		t.Fatal("disabled cache must miss")
	}
}

func TestStorageKeysRejectTraversal(t *testing.T) {
	s, err := NewLocalStorage(t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	key, n, err := s.Put(context.Background(), "private", "pdf", bytes.NewReader([]byte("%PDF-1.4 hi")))
	if err != nil || n != 11 || !strings.HasPrefix(key, "private/") {
		t.Fatalf("put: %v %d %s", err, n, key)
	}
	rc, err := s.Open(context.Background(), key)
	if err != nil {
		t.Fatal(err)
	}
	_ = rc.Close()
	for _, bad := range []string{"../etc/passwd", "private/../../x.pdf", "public/abc.pdf", "private/" + strings.Repeat("a", 32) + ".PDF", "/abs/x"} {
		if ValidKey(bad) {
			t.Errorf("%q must be rejected", bad)
		}
		if _, err := s.Open(context.Background(), bad); err == nil {
			t.Errorf("open %q must fail", bad)
		}
	}
	if _, _, err := s.Put(context.Background(), "../x", "pdf", bytes.NewReader(nil)); err == nil {
		t.Fatal("invalid area accepted")
	}
}
