package app

import (
	"context"
	"sync"
	"testing"
	"time"

	"github.com/temantumbuh/backend/internal/auth"
)

type consultSetup struct {
	teacher acct
	service string
	slots   []any
}

func (e *env) consultation() consultSetup {
	e.t.Helper()
	tc := e.verifiedTeacher()
	svc := e.must(e.do("POST", "/teacher/services", tc.Token, map[string]any{"title": "Konsultasi Membaca", "duration_minutes": 30, "price": 50000}), 201)
	var rules []map[string]any
	for d := 0; d <= 6; d++ {
		rules = append(rules, map[string]any{"weekday": d, "start_time": "08:00", "end_time": "12:00"})
	}
	e.must(e.do("PUT", "/teacher/availability", tc.Token, map[string]any{"rules": rules}), 200)
	from := time.Now().In(jakarta).AddDate(0, 0, 3).Format("2006-01-02")
	sl := e.must(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+svc.data()["id"].(string)+"&from="+from+"&days=2", "", nil), 200)
	if len(sl.list()) < 8 {
		e.t.Fatalf("expected slots, got %d", len(sl.list()))
	}
	return consultSetup{teacher: tc, service: svc.data()["id"].(string), slots: sl.list()}
}

func TestBookingConcurrencyPreventsDoubleBooking(t *testing.T) {
	e := newEnv(t)
	cs := e.consultation()
	start := cs.slots[0].(map[string]any)["start_at"].(string)
	parents := make([]acct, 8)
	for i := range parents {
		parents[i] = e.register(auth.RoleParent)
	}
	var wg sync.WaitGroup
	codes := make([]int, len(parents))
	for i, p := range parents {
		wg.Add(1)
		go func(i int, tok string) {
			defer wg.Done()
			codes[i] = e.do("POST", "/bookings", tok, map[string]any{"service_id": cs.service, "start_at": start}).Code
		}(i, p.Token)
	}
	wg.Wait()
	created, conflict := 0, 0
	for _, c := range codes {
		switch c {
		case 201:
			created++
		case 409:
			conflict++
		}
	}
	if created != 1 || conflict != len(parents)-1 {
		t.Fatalf("created=%d conflict=%d codes=%v", created, conflict, codes)
	}
	// The taken slot disappears from the authoritative slot list.
	from := time.Now().In(jakarta).AddDate(0, 0, 3).Format("2006-01-02")
	sl := e.must(e.do("GET", "/teachers/"+cs.teacher.ID+"/slots?service_id="+cs.service+"&from="+from+"&days=2", "", nil), 200)
	for _, s := range sl.list() {
		if s.(map[string]any)["start_at"] == start {
			t.Fatal("booked slot still offered")
		}
	}
	// Times not generated from availability are rejected.
	odd, _ := time.Parse(time.RFC3339, start)
	e.must(e.do("POST", "/bookings", parents[1].Token, map[string]any{"service_id": cs.service, "start_at": odd.Add(7 * time.Minute)}), 409)
}

func TestConsultationPaymentFlowAndLatePaymentRefund(t *testing.T) {
	e := newEnv(t)
	cs := e.consultation()
	start := cs.slots[1].(map[string]any)["start_at"].(string)
	a := e.register(auth.RoleParent)
	b := e.register(auth.RoleParent)

	bk := e.must(e.do("POST", "/bookings", a.Token, map[string]any{"service_id": cs.service, "start_at": start, "topic_note": "Anak sulit fokus"}), 201)
	bookingA := bk.data()["id"].(string)
	o := e.must(e.do("POST", "/orders", a.Token, map[string]any{"type": "CONSULTATION", "booking_id": bookingA}), 201)
	_, codeA := orderCode(o)
	if o.data()["total_amount"].(float64) != 50000 {
		t.Fatal("consultation price must come from service")
	}
	// Hold lapses before A pays; B takes the slot and pays.
	if _, err := testDB.Pool.Exec(context.Background(), `UPDATE consultation_bookings SET hold_expires_at=now()-interval '1 minute' WHERE id=$1`, bookingA); err != nil {
		t.Fatal(err)
	}
	bk2 := e.must(e.do("POST", "/bookings", b.Token, map[string]any{"service_id": cs.service, "start_at": start}), 201)
	bookingB := bk2.data()["id"].(string)
	o2 := e.must(e.do("POST", "/orders", b.Token, map[string]any{"type": "CONSULTATION", "booking_id": bookingB}), 201)
	_, codeB := orderCode(o2)
	e.must(e.notification(codeB, "settlement", "", "50000.00"), 200)
	gb := e.must(e.do("GET", "/bookings/"+bookingB, b.Token, nil), 200)
	if gb.data()["status"] != "CONFIRMED" {
		t.Fatalf("B booking: %v", gb.data()["status"])
	}
	e.must(e.do("GET", "/bookings/"+bookingB, a.Token, nil), 404) // cross-user access denied
	if e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='BOOKING_NEW'`, cs.teacher.ID) != 1 {
		t.Fatal("teacher not notified of new booking")
	}

	// A's payment arrives late: the slot is gone → cancelled with a refund request, never double-booked.
	e.must(e.notification(codeA, "settlement", "", "50000.00"), 200)
	ga := e.must(e.do("GET", "/bookings/"+bookingA, a.Token, nil), 200)
	if ga.data()["status"] != "CANCELLED" || ga.data()["cancel_reason"] != "SLOT_UNAVAILABLE" {
		t.Fatalf("A booking: %v %v", ga.data()["status"], ga.data()["cancel_reason"])
	}
	if e.count(`SELECT count(*) FROM refunds r JOIN orders o ON o.id=r.order_id WHERE o.order_code=$1 AND r.status='REQUESTED'`, codeA) != 1 {
		t.Fatal("no refund request for late payment")
	}
	if e.count(`SELECT count(*) FROM consultation_bookings WHERE teacher_id=$1 AND start_at=$2 AND status IN ('PENDING_PAYMENT','WAITING_CONFIRMATION','CONFIRMED')`, cs.teacher.ID, start) != 1 {
		t.Fatal("double booking")
	}

	// Legacy /accept endpoint still rejects meeting_url and other teachers (tested on WAITING_CONFIRMATION in consultation_sessions_test.go).
	e.must(e.do("POST", "/teacher/bookings/"+bookingB+"/accept", cs.teacher.Token, map[string]any{"meeting_url": "https://meet.example/abc"}), 422)
	other := e.verifiedTeacher()
	e.must(e.do("POST", "/teacher/bookings/"+bookingB+"/accept", other.Token, nil), 404)
	e.must(e.do("POST", "/teacher/bookings/"+bookingB+"/complete", cs.teacher.Token, nil), 409) // not started yet
	e.must(e.do("POST", "/bookings/"+bookingB+"/review", b.Token, map[string]any{"rating": 5}), 409)
	// Commission stays PENDING until the consultation is completed.
	if e.count(`SELECT count(*) FROM commissions c JOIN orders o ON o.id=c.order_id WHERE o.order_code=$1 AND c.status='PENDING'`, codeB) != 1 {
		t.Fatal("consultation commission should be pending")
	}
	// Parent cancels ≥24h before → refund requested, commission void.
	e.must(e.do("POST", "/bookings/"+bookingB+"/cancel", b.Token, map[string]any{"reason": "Anak sakit"}), 200)
	if e.count(`SELECT count(*) FROM commissions c JOIN orders o ON o.id=c.order_id WHERE o.order_code=$1 AND c.status='VOID'`, codeB) != 1 {
		t.Fatal("commission not voided on cancel")
	}
	if e.count(`SELECT count(*) FROM notifications WHERE user_id=$1 AND type='BOOKING_CANCELLED'`, cs.teacher.ID) != 1 {
		t.Fatal("teacher not notified of cancellation")
	}
}

func TestAvailabilityAutoCreatesDefaultService(t *testing.T) {
	e := newEnv(t)
	tc := e.verifiedTeacher()
	// Warm public teacher cache while teacher still has 0 services.
	before := e.must(e.do("GET", "/teachers/"+tc.ID, "", nil), 200)
	if len(before.data()["services"].([]any)) != 0 {
		t.Fatalf("expected 0 services initially, got %v", before.data()["services"])
	}
	// Setting availability automatically provisions a default active online service and clears cache.
	targetDay := time.Now().In(jakarta).AddDate(0, 0, 3)
	e.must(e.do("PUT", "/teacher/availability", tc.Token, map[string]any{
		"rules": []map[string]any{{"weekday": int(targetDay.Weekday()), "start_time": "09:00", "end_time": "11:00"}},
	}), 200)
	after := e.must(e.do("GET", "/teachers/"+tc.ID, "", nil), 200)
	svcs := after.data()["services"].([]any)
	if len(svcs) != 2 {
		t.Fatalf("expected 2 auto-created services (Chat & VC), got %d", len(svcs))
	}
	svcID := svcs[0].(map[string]any)["id"].(string)
	sl := e.must(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+svcID+"&days=7", "", nil), 200)
	if len(sl.list()) == 0 {
		t.Fatal("expected slots to be generated for auto-created service")
	}
}

func TestDateSpecificChannelSlotsAndMutualExclusion(t *testing.T) {
	e := newEnv(t)
	tc := e.verifiedTeacher()
	chatSvc := e.must(e.do("POST", "/teacher/services", tc.Token, map[string]any{
		"title": "Konsultasi Chat", "duration_minutes": 30, "price": 50000, "channel": "CHAT",
	}), 201).data()["id"].(string)
	vcSvc := e.must(e.do("POST", "/teacher/services", tc.Token, map[string]any{
		"title": "Konsultasi VC", "duration_minutes": 30, "price": 80000, "channel": "VIDEO_CALL",
	}), 201).data()["id"].(string)

	day1 := time.Now().In(jakarta).AddDate(0, 0, 3).Format("2006-01-02")
	day2 := time.Now().In(jakarta).AddDate(0, 0, 4).Format("2006-01-02")
	// day1: 09:00-10:00 BOTH, 10:00-11:00 VIDEO_CALL only. day2: 11:00-12:00 CHAT only.
	e.must(e.do("PUT", "/teacher/availability", tc.Token, map[string]any{
		"rules": []map[string]any{
			{"weekday": 0, "specific_date": day1, "start_time": "09:00", "end_time": "10:00", "channel": "BOTH"},
			{"weekday": 0, "specific_date": day1, "start_time": "10:00", "end_time": "11:00", "channel": "VIDEO_CALL"},
			{"weekday": 0, "specific_date": day2, "start_time": "11:00", "end_time": "12:00", "channel": "CHAT"},
		},
	}), 200)

	// VC on day1 gets 4 slots (09:00, 09:30, 10:00, 10:30); Chat on day1 gets only 2 (09:00, 09:30).
	vcSlotsDay1 := e.must(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+vcSvc+"&from="+day1+"&days=1", "", nil), 200).list()
	chatSlotsDay1 := e.must(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+chatSvc+"&from="+day1+"&days=1", "", nil), 200).list()
	if len(vcSlotsDay1) != 4 || len(chatSlotsDay1) != 2 {
		t.Fatalf("unexpected slot counts: vc=%d chat=%d", len(vcSlotsDay1), len(chatSlotsDay1))
	}
	// VC on day2 gets 0 slots (day2 is CHAT only).
	vcSlotsDay2 := e.must(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+vcSvc+"&from="+day2+"&days=1", "", nil), 200).list()
	if len(vcSlotsDay2) != 0 {
		t.Fatalf("expected 0 VC slots on chat-only date, got %d", len(vcSlotsDay2))
	}

	// Booking the 09:00 BOTH slot via VC blocks 09:00 for Chat too.
	parent := e.register(auth.RoleParent)
	slot0900 := vcSlotsDay1[0].(map[string]any)["start_at"].(string)
	e.must(e.do("POST", "/bookings", parent.Token, map[string]any{
		"service_id": vcSvc, "start_at": slot0900, "topic_note": "Booking VC",
	}), 201)
	chatSlotsAfter := e.must(e.do("GET", "/teachers/"+tc.ID+"/slots?service_id="+chatSvc+"&from="+day1+"&days=1", "", nil), 200).list()
	if len(chatSlotsAfter) != 1 {
		t.Fatalf("expected Chat slots on day1 to drop from 2 to 1 after VC booking, got %d", len(chatSlotsAfter))
	}
}
