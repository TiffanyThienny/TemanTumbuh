package app

import (
	"testing"
	"time"

	"github.com/temantumbuh/backend/internal/auth"
)

// TT-032: consultation bookings may be made at most 1 calendar month ahead (Asia/Jakarta), enforced by the
// backend on create, reschedule (Parent and Teacher) and the slot list. Driven by the injectable server clock.

func TestBookingMaxDateClampsMonthEnd(t *testing.T) {
	cases := []struct{ now, want string }{
		{"2027-01-31T10:00:00+07:00", "2027-02-28"},
		{"2028-01-31T10:00:00+07:00", "2028-02-29"}, // leap year
		{"2027-01-15T10:00:00+07:00", "2027-02-15"},
		{"2027-03-31T10:00:00+07:00", "2027-04-30"},
		{"2026-12-02T09:00:00+07:00", "2027-01-02"}, // year rollover
		{"2027-01-30T18:30:00Z", "2027-02-28"},      // 01:30 on Jan 31 in Jakarta: the Jakarta date counts
	}
	for _, c := range cases {
		now, err := time.Parse(time.RFC3339, c.now)
		if err != nil {
			t.Fatal(err)
		}
		if got := bookingMaxDate(now).Format("2006-01-02"); got != c.want {
			t.Errorf("bookingMaxDate(%s) = %s, want %s", c.now, got, c.want)
		}
	}
}

// limitSetup creates a verified Teacher with a 30-minute service available every day 08:00–12:00 and a
// Parent. Accounts are created before the clock is moved.
func (e *env) limitSetup() (tc, parent acct, service string) {
	e.t.Helper()
	tc = e.verifiedTeacher()
	svc := e.must(e.do("POST", "/teacher/services", tc.Token, map[string]any{"title": "Konsultasi Batas", "duration_minutes": 30, "price": 50000}), 201)
	var rules []map[string]any
	for d := 0; d <= 6; d++ {
		rules = append(rules, map[string]any{"weekday": d, "start_time": "08:00", "end_time": "12:00"})
	}
	e.must(e.do("PUT", "/teacher/availability", tc.Token, map[string]any{"rules": rules}), 200)
	return tc, e.register(auth.RoleParent), svc.data()["id"].(string)
}

func (e *env) setClock(now time.Time) {
	e.srv.Now = func() time.Time { return now }
	e.t.Cleanup(func() { e.srv.Now = nil })
}

func wib(date string, hh int) time.Time {
	d, _ := time.ParseInLocation("2006-01-02", date, jakarta)
	return d.Add(time.Duration(hh) * time.Hour)
}

func (e *env) wantTooFar(r resp, maxDate string) {
	e.t.Helper()
	e.wantErr(r, 422, "BOOKING_TOO_FAR")
	er, _ := r.Body["error"].(map[string]any)
	det, _ := er["details"].(map[string]any)
	if det["max_date"] != maxDate {
		e.t.Fatalf("want details.max_date %s: %s", maxDate, r.Raw)
	}
}

func slotDates(sl []any) map[string]int {
	out := map[string]int{}
	for _, s := range sl {
		st, _ := time.Parse(time.RFC3339, s.(map[string]any)["start_at"].(string))
		out[st.In(jakarta).Format("2006-01-02")]++
	}
	return out
}

func TestBookingLimitCreateAndSlots(t *testing.T) {
	e := newEnv(t)
	tc, p, svc := e.limitSetup()
	now := time.Now().In(jakarta)
	e.setClock(now)
	maxDate := bookingMaxDate(now).Format("2006-01-02")
	beyond := bookingMaxDate(now).AddDate(0, 0, 1).Format("2006-01-02")

	// Slots near the limit: the max date is offered, the next day is cut off.
	from := bookingMaxDate(now).AddDate(0, 0, -1).Format("2006-01-02")
	sl := e.must(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+svc+"&from="+from+"&days=3", "", nil), 200).list()
	dates := slotDates(sl)
	if dates[from] != 8 || dates[maxDate] != 8 || dates[beyond] != 0 || len(dates) != 2 {
		t.Fatalf("slots near the limit: %v", dates)
	}
	// A `from` beyond the limit is an empty list, not an error; days is still validated.
	if sl := e.must(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+svc+"&from="+beyond+"&days=14", "", nil), 200).list(); len(sl) != 0 {
		t.Fatalf("slots beyond the limit: %v", sl)
	}
	e.wantErr(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+svc+"&from="+beyond+"&days=15", "", nil), 422, "VALIDATION_ERROR")

	// Create at the limit date (last slot of the day) is allowed.
	e.must(e.do("POST", "/bookings", p.Token, map[string]any{"service_id": svc, "start_at": wib(maxDate, 11).Add(30 * time.Minute)}), 201)
	// One day beyond: 422 BOOKING_TOO_FAR, nothing inserted, even though the time matches the availability.
	before := e.count(`SELECT count(*) FROM consultation_bookings WHERE teacher_id=$1`, tc.ID)
	e.wantTooFar(e.do("POST", "/bookings", p.Token, map[string]any{"service_id": svc, "start_at": wib(beyond, 8)}), maxDate)
	// Also far beyond, and midnight right after the max date.
	e.wantTooFar(e.do("POST", "/bookings", p.Token, map[string]any{"service_id": svc, "start_at": wib(beyond, 0)}), maxDate)
	e.wantTooFar(e.do("POST", "/bookings", p.Token, map[string]any{"service_id": svc, "start_at": now.AddDate(1, 0, 0)}), maxDate)
	if after := e.count(`SELECT count(*) FROM consultation_bookings WHERE teacher_id=$1`, tc.ID); after != before {
		t.Fatalf("refused booking inserted a row: %d -> %d", before, after)
	}
}

func TestBookingLimitReschedule(t *testing.T) {
	e := newEnv(t)
	tc, p, svc := e.limitSetup()
	now := time.Now().In(jakarta)
	e.setClock(now)
	maxDate := bookingMaxDate(now).Format("2006-01-02")
	beyond := bookingMaxDate(now).AddDate(0, 0, 1).Format("2006-01-02")
	day3 := now.AddDate(0, 0, 3).Format("2006-01-02")

	bk := e.must(e.do("POST", "/bookings", p.Token, map[string]any{"service_id": svc, "start_at": wib(day3, 9)}), 201).data()["id"].(string)
	e.sqlExec(`UPDATE consultation_bookings SET status='CONFIRMED', hold_expires_at=NULL WHERE id=$1`, bk)

	// Parent and Teacher reschedule beyond the limit: 422, the booking keeps its time.
	e.wantTooFar(e.do("POST", "/bookings/"+bk+"/reschedule", p.Token, map[string]any{"start_at": wib(beyond, 9)}), maxDate)
	e.wantTooFar(e.do("POST", "/teacher/bookings/"+bk+"/reschedule", tc.Token, map[string]any{"start_at": wib(beyond, 10)}), maxDate)
	g := e.must(e.do("GET", "/bookings/"+bk, p.Token, nil), 200).data()
	if st, _ := time.Parse(time.RFC3339, g["start_at"].(string)); !st.Equal(wib(day3, 9)) || g["status"] != "CONFIRMED" {
		t.Fatalf("refused reschedule changed the booking: %v %v", g["start_at"], g["status"])
	}
	// Ownership still comes first: another Parent gets 404, not the limit error.
	other := e.register(auth.RoleParent)
	e.must(e.do("POST", "/bookings/"+bk+"/reschedule", other.Token, map[string]any{"start_at": wib(beyond, 9)}), 404)

	// Rescheduling to the limit date is allowed.
	g = e.must(e.do("POST", "/bookings/"+bk+"/reschedule", p.Token, map[string]any{"start_at": wib(maxDate, 9)}), 200).data()
	if st, _ := time.Parse(time.RFC3339, g["start_at"].(string)); !st.Equal(wib(maxDate, 9)) {
		t.Fatalf("reschedule to the limit: %v", g["start_at"])
	}
}

// Month-end edge: with the server clock on Jan 31 (Jakarta) the limit is Feb 28, not Mar 3.
func TestBookingLimitMonthEnd(t *testing.T) {
	e := newEnv(t)
	tc, p, svc := e.limitSetup()
	y := time.Now().In(jakarta).Year() + 1
	for !(time.Date(y, 2, 29, 0, 0, 0, 0, jakarta).Day() == 1) { // pick a non-leap year so the limit is Feb 28
		y++
	}
	e.setClock(time.Date(y, 1, 31, 10, 0, 0, 0, jakarta))
	maxDate := time.Date(y, 2, 28, 0, 0, 0, 0, jakarta).Format("2006-01-02")
	mar1 := time.Date(y, 3, 1, 0, 0, 0, 0, jakarta).Format("2006-01-02")

	from := time.Date(y, 2, 27, 0, 0, 0, 0, jakarta).Format("2006-01-02")
	dates := slotDates(e.must(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+svc+"&from="+from+"&days=7", "", nil), 200).list())
	if dates[from] != 8 || dates[maxDate] != 8 || len(dates) != 2 {
		t.Fatalf("month-end slots: %v", dates)
	}
	e.wantTooFar(e.do("POST", "/bookings", p.Token, map[string]any{"service_id": svc, "start_at": wib(mar1, 8)}), maxDate)
	e.must(e.do("POST", "/bookings", p.Token, map[string]any{"service_id": svc, "start_at": wib(maxDate, 8)}), 201)
}
