package app

import (
	"fmt"
	"testing"

	"github.com/temantumbuh/backend/internal/auth"
)

// contentsByKey fetches public learning contents for a category, in API order, plus a key index.
func (e *env) contentsByKey(category string) ([]map[string]any, map[string]map[string]any) {
	e.t.Helper()
	r := e.must(e.do("GET", "/learning/contents?category="+category, "", nil), 200)
	var items []map[string]any
	byKey := map[string]map[string]any{}
	for _, x := range r.list() {
		m := x.(map[string]any)
		items = append(items, m)
		byKey[m["key"].(string)] = m
	}
	return items, byKey
}

func TestReferenceSeedValues(t *testing.T) {
	e := newEnv(t)

	// (a) A monthly and a yearly plan per access level (ADR 0024, amended by TT-042); the legacy "Tahunan" stays out.
	want := map[string][3]any{
		"Pustaka Ceria": {59000.0, "MATERIALS", 30.0}, "Main Ajaib": {69000.0, "AI", 30.0}, "Tumbuh Lengkap": {99000.0, "ALL", 30.0},
		"Pustaka Ceria Tahunan": {590000.0, "MATERIALS", 365.0}, "Main Ajaib Tahunan": {690000.0, "AI", 365.0}, "Tumbuh Lengkap Tahunan": {990000.0, "ALL", 365.0},
	}
	found := map[string]bool{}
	for _, x := range e.must(e.do("GET", "/subscription-plans", "", nil), 200).list() {
		p := x.(map[string]any)
		if p["name"] == "Tahunan" {
			t.Fatalf("legacy annual plan seeded: %v", p)
		}
		if w, ok := want[p["name"].(string)]; ok && p["price"] == w[0] && p["access"] == w[1] && p["duration_days"] == w[2] {
			found[p["name"].(string)] = true
		}
	}
	if len(found) != 6 {
		t.Fatalf("reference plans found: %v", found)
	}
	if n := e.count(`SELECT count(*) FROM subscription_plans WHERE is_active`); n != 6 {
		t.Fatalf("active plans: %d", n)
	}

	// (b) Numbers come back ordered 0..10.
	nums, _ := e.contentsByKey("NUMBER")
	if len(nums) < 11 {
		t.Fatalf("numbers: %d", len(nums))
	}
	for i := 0; i <= 10; i++ {
		if k := nums[i]["key"]; k != fmt.Sprint(i) {
			t.Fatalf("number position %d has key %v", i, k)
		}
	}

	// (c) Letters match the approved table and sentence pattern.
	letterTable := []struct{ l, wid, wen, emoji, sid, sen string }{
		{"A", "Apel", "Apple", "🍎", "apel", "apple"}, {"B", "Bola", "Ball", "⚽", "bola", "ball"},
		{"C", "Ceri", "Cherry", "🍒", "ceri", "cherry"}, {"D", "Dadu", "Dice", "🎲", "dadu", "dice"},
		{"E", "Elang", "Eagle", "🦅", "elang", "eagle"}, {"F", "Flamingo", "Flamingo", "🦩", "flamingo", "flamingo"},
		{"G", "Gitar", "Guitar", "🎸", "gitar", "guitar"}, {"H", "Helikopter", "Helicopter", "🚁", "helikopter", "helicopter"},
		{"I", "Iguana", "Iguana", "🦎", "iguana", "iguana"}, {"J", "Jaket", "Jacket", "🧥", "jaket", "jacket"},
		{"K", "Kanguru", "Kangaroo", "🦘", "kanguru", "kangaroo"}, {"L", "Lemon", "Lemon", "🍋", "lemon", "lemon"},
		{"M", "Monyet", "Monkey", "🐒", "monyet", "monkey"}, {"N", "Not", "Note", "🎵", "not", "note"},
		{"O", "Orang utan", "Orangutan", "🦧", "orang utan", "orangutan"}, {"P", "Pinguin", "Penguin", "🐧", "pinguin", "penguin"},
		{"Q", "Quran", "Quran", "📖", "Quran", "Quran"}, {"R", "Robot", "Robot", "🤖", "robot", "robot"},
		{"S", "Siput", "Snail", "🐌", "siput", "snail"}, {"T", "Tomat", "Tomato", "🍅", "tomat", "tomato"},
		{"U", "Unikorn", "Unicorn", "🦄", "unikorn", "unicorn"}, {"V", "Vas", "Vase", "🏺", "vas", "vase"},
		{"W", "Wafel", "Waffle", "🧇", "wafel", "waffle"}, {"X", "Xilofon", "Xylophone", "🎼", "xilofon", "xylophone"},
		{"Y", "Yoyo", "Yo-yo", "🪀", "yoyo", "yo-yo"}, {"Z", "Zebra", "Zebra", "🦓", "zebra", "zebra"},
	}
	_, letters := e.contentsByKey("LETTER")
	for _, w := range letterTable {
		got, ok := letters[w.l]
		if !ok {
			t.Fatalf("letter %s missing", w.l)
		}
		want := map[string]string{
			"display": w.l, "word_id": w.wid, "word_en": w.wen, "emoji": w.emoji,
			"sentence_id": w.l + " untuk " + w.sid, "sentence_en": w.l + " is for " + w.sen,
			"audio_text_id": w.l + ". " + w.l + " untuk " + w.sid + ".", "audio_text_en": w.l + ". " + w.l + " is for " + w.sen + ".",
		}
		for f, v := range want {
			if got[f] != v {
				t.Errorf("letter %s %s = %q, want %q", w.l, f, got[f], v)
			}
		}
	}
	// Sort orders: numbers 0..10, other categories unchanged (letters 11–36, vocabulary 37–44, objects 45–50).
	for i := 0; i <= 10; i++ {
		if so := nums[i]["sort_order"].(float64); so != float64(i) {
			t.Errorf("number %d sort_order %v", i, so)
		}
	}
	for i, w := range letterTable {
		if so := letters[w.l]["sort_order"].(float64); so != float64(11+i) {
			t.Errorf("letter %s sort_order %v", w.l, so)
		}
	}
	if c := letters["C"]; c["sentence_id"] != "C untuk ceri" || c["audio_text_en"] != "C. C is for cherry." {
		t.Errorf("letter C example: %v", c)
	}

	// (d) Object sentences: lower-case nouns and correct a/an.
	_, objs := e.contentsByKey("OBJECT")
	objWant := map[string][4]string{
		"apple":    {"Ini apel", "This is an apple", "Ini apel!", "This is an apple!"},
		"car":      {"Ini mobil", "This is a car", "Ini mobil!", "This is a car!"},
		"ball":     {"Ini bola", "This is a ball", "Ini bola!", "This is a ball!"},
		"cat":      {"Ini kucing", "This is a cat", "Ini kucing!", "This is a cat!"},
		"elephant": {"Ini gajah", "This is an elephant", "Ini gajah!", "This is an elephant!"},
		"book":     {"Ini buku", "This is a book", "Ini buku!", "This is a book!"},
	}
	for k, w := range objWant {
		o, ok := objs[k]
		if !ok {
			t.Fatalf("object %s missing", k)
		}
		if o["sentence_id"] != w[0] || o["sentence_en"] != w[1] || o["audio_text_id"] != w[2] || o["audio_text_en"] != w[3] {
			t.Errorf("object %s: %v", k, o)
		}
	}
	if objs["apple"]["word_id"] != "Apel" || objs["apple"]["word_en"] != "Apple" || objs["apple"]["display"] != "Apel" {
		t.Errorf("apple words changed: %v", objs["apple"])
	}

	// (e) The "makan" vocabulary sentence.
	_, vocab := e.contentsByKey("VOCABULARY")
	m := vocab["makan"]
	if m == nil || m["sentence_id"] != "Aku makan nasi." || m["sentence_en"] != "I eat rice." || m["audio_text_id"] != "Makan. Aku makan nasi." {
		t.Errorf("makan: %v", m)
	}
	if m != nil && m["sort_order"].(float64) != 37 {
		t.Errorf("makan sort_order %v", m["sort_order"])
	}
	if so := objs["apple"]["sort_order"].(float64); so != 45 {
		t.Errorf("apple sort_order %v", so)
	}
	if so := objs["book"]["sort_order"].(float64); so != 50 {
		t.Errorf("book sort_order %v", so)
	}

	// (f) Simulation labels kept: GESTURE 0..5 and the 6 OBJECT labels.
	p := e.register(auth.RoleParent)
	cfg := e.must(e.do("GET", "/simulation/config", p.Token, nil), 200).data()
	gest := map[string]bool{}
	for _, x := range cfg["gesture_labels"].([]any) {
		gest[x.(map[string]any)["label"].(string)] = true
	}
	for i := 0; i <= 5; i++ {
		if !gest[fmt.Sprint(i)] {
			t.Errorf("gesture label %d missing", i)
		}
	}
	obj := map[string]bool{}
	for _, x := range cfg["object_labels"].([]any) {
		obj[x.(map[string]any)["label"].(string)] = true
	}
	for _, k := range []string{"apple", "car", "ball", "cat", "elephant", "book"} {
		if !obj[k] {
			t.Errorf("object label %s missing", k)
		}
	}
}
