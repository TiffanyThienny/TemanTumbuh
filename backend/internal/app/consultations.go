package app

import (
	"context"
	"fmt"
	"net/http"
	"slices"
	"strconv"
	"strings"
	"time"
	_ "time/tzdata" // Asia/Jakarta on hosts without zoneinfo (e.g. Windows)
	"unicode/utf8"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"github.com/jackc/pgx/v5"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/platform"
)

var jakarta = func() *time.Location {
	l, err := time.LoadLocation("Asia/Jakarta")
	if err != nil {
		return time.FixedZone("WIB", 7*3600)
	}
	return l
}()

const (
	bookingLeadTime      = 48 * time.Hour // earliest bookable start from now (H-2)
	parentChangeDeadline = 48 * time.Hour // parent cancel/reschedule must be ≥48h (H-2) before start
)

var activeBookingStatuses = []string{"PENDING_PAYMENT", "WAITING_CONFIRMATION", "CONFIRMED"}

// bookingMaxDate is the last bookable calendar day (TT-032): the Asia/Jakarta date of now plus one calendar
// month, clamped to the end of the target month (Jan 31 -> Feb 28/29, not Mar 3 as time.AddDate would give).
// It is returned as midnight Asia/Jakarta; a slot is allowed when its Jakarta start date is on or before it.
func bookingMaxDate(now time.Time) time.Time {
	y, m, d := now.In(jakarta).Date()
	first := time.Date(y, m, 1, 0, 0, 0, 0, jakarta).AddDate(0, 1, 0)
	if last := first.AddDate(0, 1, -1).Day(); d > last {
		d = last
	}
	return time.Date(first.Year(), first.Month(), d, 0, 0, 0, 0, jakarta)
}

// bookingCutoff is the first instant that is too far ahead to book: midnight Asia/Jakarta after bookingMaxDate.
func (s *Server) bookingCutoff() (cutoff time.Time, maxDate string) {
	m := bookingMaxDate(s.now())
	return m.AddDate(0, 0, 1), m.Format("2006-01-02")
}

// checkBookingHorizon refuses a start beyond the booking limit with 422 BOOKING_TOO_FAR (TT-032).
func (s *Server) checkBookingHorizon(start time.Time) error {
	cutoff, maxDate := s.bookingCutoff()
	if start.Before(cutoff) {
		return nil
	}
	return &httpx.Error{Status: http.StatusUnprocessableEntity, Code: "BOOKING_TOO_FAR",
		Message: "Jadwal hanya bisa dipesan paling lambat 1 bulan ke depan (sampai " + maxDate + ").",
		Details: map[string]string{"max_date": maxDate}}
}

// ---------- services ----------

type ServiceDTO struct {
	ID              uuid.UUID `json:"id"`
	TeacherID       uuid.UUID `json:"teacher_id"`
	Title           string    `json:"title"`
	Description     string    `json:"description"`
	DurationMinutes int       `json:"duration_minutes"`
	Price           int64     `json:"price"`
	Channel         string    `json:"channel"`
	IsActive        bool      `json:"is_active"`
	IsSuspended     bool      `json:"is_suspended"`
}

const serviceCols = `id, teacher_id, title, description, duration_minutes, price, channel, is_active, is_suspended`

func scanService(r pgx.CollectableRow) (*ServiceDTO, error) {
	v := &ServiceDTO{}
	return v, r.Scan(&v.ID, &v.TeacherID, &v.Title, &v.Description, &v.DurationMinutes, &v.Price, &v.Channel, &v.IsActive, &v.IsSuspended)
}

func (s *Server) listServices(ctx context.Context, q platform.Querier, teacherID uuid.UUID, publicOnly bool) ([]*ServiceDTO, error) {
	rows, err := q.Query(ctx, `SELECT `+serviceCols+` FROM consultation_services WHERE teacher_id=$1 AND (NOT $2 OR (is_active AND NOT is_suspended)) ORDER BY price`, teacherID, publicOnly)
	if err != nil {
		return nil, err
	}
	out, err := pgx.CollectRows(rows, scanService)
	if out == nil {
		out = []*ServiceDTO{}
	}
	return out, err
}

func (s *Server) teacherServices(c *gin.Context) {
	out, err := s.listServices(c.Request.Context(), s.DB.Pool, me(c).ID, false)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, out)
}

func (s *Server) requireVerifiedTeacher(ctx context.Context, q platform.Querier, id uuid.UUID) error {
	var st string
	if err := q.QueryRow(ctx, `SELECT verification_status FROM teacher_profiles WHERE user_id=$1`, id).Scan(&st); err != nil {
		return err
	}
	if st != "VERIFIED" {
		return httpx.ForbiddenCode("TEACHER_NOT_VERIFIED", "Akun guru harus diverifikasi admin terlebih dahulu")
	}
	return nil
}

func ensureDefaultOnlineServices(ctx context.Context, q platform.Querier, teacherID uuid.UUID) error {
	defaults := []struct {
		title, desc, channel string
		minutes              int
		price                int64
	}{
		{"Konsultasi Chat Online", "Sesi konsultasi online via chat di dalam aplikasi TemanTumbuh.", "CHAT", 30, 50000},
		{"Konsultasi Video Call (VC)", "Sesi konsultasi online via video call di dalam aplikasi TemanTumbuh.", "VIDEO_CALL", 60, 100000},
	}
	for _, d := range defaults {
		if _, err := q.Exec(ctx, `INSERT INTO consultation_services (teacher_id, title, description, duration_minutes, price, channel, is_active)
			VALUES ($1, $2, $3, $4, $5, $6, true)`, teacherID, d.title, d.desc, d.minutes, d.price, d.channel); err != nil {
			return err
		}
	}
	return nil
}

func (s *Server) createService(c *gin.Context) {
	var req struct {
		Title           string `json:"title" binding:"required,min=3,max=150"`
		Description     string `json:"description" binding:"max=2000"`
		DurationMinutes int    `json:"duration_minutes" binding:"required,gte=15,lte=180"`
		Price           int64  `json:"price" binding:"required,gte=1000,lte=10000000"`
		Channel         string `json:"channel" binding:"omitempty,oneof=CHAT VIDEO_CALL BOTH"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	if req.Channel == "" {
		req.Channel = "CHAT"
	}
	ctx := c.Request.Context()
	if err := s.requireVerifiedTeacher(ctx, s.DB.Pool, me(c).ID); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, `INSERT INTO consultation_services (teacher_id, title, description, duration_minutes, price, channel) VALUES ($1,$2,$3,$4,$5,$6) RETURNING `+serviceCols,
		me(c).ID, req.Title, req.Description, req.DurationMinutes, req.Price, req.Channel)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := pgx.CollectExactlyOneRow(rows, scanService)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeyTeacher(me(c).ID.String()))
	httpx.Created(c, out)
}

func (s *Server) updateService(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	var req struct {
		Title           *string `json:"title" binding:"omitempty,min=3,max=150"`
		Description     *string `json:"description" binding:"omitempty,max=2000"`
		DurationMinutes *int    `json:"duration_minutes" binding:"omitempty,gte=15,lte=180"`
		Price           *int64  `json:"price" binding:"omitempty,gte=1000,lte=10000000"`
		Channel         *string `json:"channel" binding:"omitempty,oneof=CHAT VIDEO_CALL BOTH"`
		IsActive        *bool   `json:"is_active"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	rows, err := s.DB.Pool.Query(ctx, `UPDATE consultation_services SET title=COALESCE($3,title), description=COALESCE($4,description),
		duration_minutes=COALESCE($5,duration_minutes), price=COALESCE($6,price), channel=COALESCE($7,channel), is_active=COALESCE($8,is_active), updated_at=now()
		WHERE id=$1 AND teacher_id=$2 RETURNING `+serviceCols, id, me(c).ID, req.Title, req.Description, req.DurationMinutes, req.Price, req.Channel, req.IsActive)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	out, err := pgx.CollectExactlyOneRow(rows, scanService)
	if platform.IsNoRows(err) {
		httpx.Fail(c, httpx.NotFound("Layanan"))
		return
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeyTeacher(me(c).ID.String()))
	httpx.OK(c, out)
}

// ---------- availability ----------

type availabilityRule struct {
	Weekday      int     `json:"weekday" binding:"gte=0,lte=6"`
	SpecificDate *string `json:"specific_date,omitempty"`
	StartTime    string  `json:"start_time" binding:"required"`
	EndTime      string  `json:"end_time" binding:"required"`
	Channel      string  `json:"channel,omitempty"`
}

func parseHM(v string) (int, bool) {
	h, m, ok := strings.Cut(v, ":")
	if !ok || len(h) != 2 || len(m) != 2 {
		return 0, false
	}
	hh, e1 := strconv.Atoi(h)
	mm, e2 := strconv.Atoi(m)
	if e1 != nil || e2 != nil || hh < 0 || hh > 23 || mm < 0 || mm > 59 {
		return 0, false
	}
	return hh*60 + mm, true
}

func normalizeChannel(ch string) (string, bool) {
	if ch == "" {
		return "BOTH", true
	}
	return ch, ch == "CHAT" || ch == "VIDEO_CALL" || ch == "BOTH"
}

func ruleMatchesChannel(ruleCh, svcCh string) bool {
	if ruleCh == "" || ruleCh == "BOTH" || svcCh == "" || svcCh == "BOTH" {
		return true
	}
	return ruleCh == svcCh
}

func (s *Server) loadRules(ctx context.Context, teacherID uuid.UUID) ([]availabilityRule, error) {
	rows, err := s.DB.Pool.Query(ctx, `SELECT weekday, to_char(specific_date,'YYYY-MM-DD'), to_char(start_time,'HH24:MI'), to_char(end_time,'HH24:MI'), channel
		FROM teacher_availability WHERE teacher_id=$1 ORDER BY specific_date NULLS FIRST, weekday, start_time`, teacherID)
	if err != nil {
		return nil, err
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (availabilityRule, error) {
		var a availabilityRule
		return a, r.Scan(&a.Weekday, &a.SpecificDate, &a.StartTime, &a.EndTime, &a.Channel)
	})
	if out == nil {
		out = []availabilityRule{}
	}
	return out, err
}

func (s *Server) getAvailability(c *gin.Context) {
	out, err := s.loadRules(c.Request.Context(), me(c).ID)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, gin.H{"rules": out, "timezone": "Asia/Jakarta"})
}

func (s *Server) putAvailability(c *gin.Context) {
	var req struct {
		Rules []availabilityRule `json:"rules" binding:"max=500,dive"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	type span struct {
		dateKey string
		d, a, b int
	}
	var spans []span
	for i := range req.Rules {
		r := &req.Rules[i]
		a, ok1 := parseHM(r.StartTime)
		b, ok2 := parseHM(r.EndTime)
		if !ok1 || !ok2 || b <= a {
			httpx.Fail(c, httpx.Field(fmt.Sprintf("rules[%d]", i), "jam tidak valid (format HH:MM, selesai setelah mulai)"))
			return
		}
		ch, okCh := normalizeChannel(r.Channel)
		if !okCh {
			httpx.Fail(c, httpx.Field(fmt.Sprintf("rules[%d].channel", i), "kanal harus CHAT, VIDEO_CALL, atau BOTH"))
			return
		}
		r.Channel = ch
		dateKey := ""
		if r.SpecificDate != nil && *r.SpecificDate != "" {
			parsed, err := time.ParseInLocation("2006-01-02", *r.SpecificDate, jakarta)
			if err != nil {
				httpx.Fail(c, httpx.Field(fmt.Sprintf("rules[%d].specific_date", i), "tanggal harus format YYYY-MM-DD"))
				return
			}
			norm := parsed.Format("2006-01-02")
			r.SpecificDate = &norm
			r.Weekday = int(parsed.Weekday())
			dateKey = norm
		} else {
			r.SpecificDate = nil
		}
		for _, x := range spans {
			if x.dateKey == dateKey && (dateKey != "" || x.d == r.Weekday) && a < x.b && x.a < b {
				httpx.Fail(c, httpx.Field(fmt.Sprintf("rules[%d]", i), "jadwal bertumpuk dengan jadwal lain di hari yang sama"))
				return
			}
		}
		spans = append(spans, span{dateKey, r.Weekday, a, b})
	}
	ctx := c.Request.Context()
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		if _, err := tx.Exec(ctx, `DELETE FROM teacher_availability WHERE teacher_id=$1`, me(c).ID); err != nil {
			return err
		}
		for _, r := range req.Rules {
			if _, err := tx.Exec(ctx, `INSERT INTO teacher_availability (teacher_id, weekday, specific_date, start_time, end_time, channel) VALUES ($1,$2,$3::date,$4::time,$5::time,$6)`,
				me(c).ID, r.Weekday, r.SpecificDate, r.StartTime, r.EndTime, r.Channel); err != nil {
				return err
			}
		}
		// Ensure a verified teacher who sets availability has at least one active online service
		// so parents can immediately book a consultation without a separate service-creation step.
		if len(req.Rules) > 0 {
			var verStatus string
			if err := tx.QueryRow(ctx, `SELECT verification_status FROM teacher_profiles WHERE user_id=$1`, me(c).ID).Scan(&verStatus); err != nil {
				return err
			}
			if verStatus == "VERIFIED" {
				var hasService bool
				if err := tx.QueryRow(ctx, `SELECT EXISTS(SELECT 1 FROM consultation_services WHERE teacher_id=$1)`, me(c).ID).Scan(&hasService); err != nil {
					return err
				}
				if !hasService {
					if err := ensureDefaultOnlineServices(ctx, tx, me(c).ID); err != nil {
						return err
					}
				}
			}
		}
		return nil
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeyTeacher(me(c).ID.String()))
	s.getAvailability(c)
}

// ---------- slots ----------

type Slot struct {
	StartAt time.Time `json:"start_at"`
	EndAt   time.Time `json:"end_at"`
}

// computeSlots derives free slots from availability rules minus active bookings (authoritative DB read).
func (s *Server) computeSlots(ctx context.Context, q platform.Querier, teacherID uuid.UUID, duration int, channel string, from time.Time, days int, exclude *uuid.UUID) ([]Slot, error) {
	rules, err := s.loadRules(ctx, teacherID)
	if err != nil {
		return nil, err
	}
	end := from.AddDate(0, 0, days)
	rows, err := q.Query(ctx, `SELECT start_at, end_at FROM consultation_bookings WHERE teacher_id=$1 AND status = ANY($2)
		AND (status <> 'PENDING_PAYMENT' OR hold_expires_at > now()) AND start_at < $4 AND end_at > $3 AND ($5::uuid IS NULL OR id <> $5)`,
		teacherID, activeBookingStatuses, from, end, exclude)
	if err != nil {
		return nil, err
	}
	busy, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (Slot, error) {
		var b Slot
		return b, r.Scan(&b.StartAt, &b.EndAt)
	})
	if err != nil {
		return nil, err
	}
	earliest := s.now().Add(bookingLeadTime)
	cutoff, _ := s.bookingCutoff() // TT-032: never offer a slot beyond the booking limit
	out := []Slot{}
	for d := 0; d < days; d++ {
		day := from.AddDate(0, 0, d)
		dateStr := day.Format("2006-01-02")
		var dayRules []availabilityRule
		for _, r := range rules {
			if r.SpecificDate != nil && *r.SpecificDate == dateStr {
				dayRules = append(dayRules, r)
			}
		}
		if len(dayRules) == 0 {
			for _, r := range rules {
				if r.SpecificDate == nil && r.Weekday == int(day.Weekday()) {
					dayRules = append(dayRules, r)
				}
			}
		}
		for _, r := range dayRules {
			if !ruleMatchesChannel(r.Channel, channel) {
				continue
			}
			a, _ := parseHM(r.StartTime)
			b, _ := parseHM(r.EndTime)
			for m := a; m+duration <= b; m += duration {
				st := time.Date(day.Year(), day.Month(), day.Day(), m/60, m%60, 0, 0, jakarta)
				sl := Slot{StartAt: st.UTC(), EndAt: st.Add(time.Duration(duration) * time.Minute).UTC()}
				if sl.StartAt.Before(earliest) || !sl.StartAt.Before(cutoff) {
					continue
				}
				free := true
				for _, bz := range busy {
					if sl.StartAt.Before(bz.EndAt) && bz.StartAt.Before(sl.EndAt) {
						free = false
						break
					}
				}
				if free {
					out = append(out, sl)
				}
			}
		}
	}
	slices.SortFunc(out, func(x, y Slot) int { return x.StartAt.Compare(y.StartAt) })
	return out, nil
}

func (s *Server) loadPublicService(ctx context.Context, q platform.Querier, id uuid.UUID) (*ServiceDTO, error) {
	rows, err := q.Query(ctx, `SELECT `+prefixed("cs.", serviceCols)+` FROM consultation_services cs JOIN teacher_profiles tp ON tp.user_id=cs.teacher_id
		JOIN users u ON u.id=cs.teacher_id WHERE cs.id=$1 AND cs.is_active AND NOT cs.is_suspended AND tp.verification_status='VERIFIED' AND u.status='ACTIVE'`, id)
	if err != nil {
		return nil, err
	}
	v, err := pgx.CollectExactlyOneRow(rows, scanService)
	if platform.IsNoRows(err) {
		return nil, httpx.NotFound("Layanan konsultasi")
	}
	return v, err
}

func prefixed(p, cols string) string {
	parts := strings.Split(cols, ",")
	for i, c := range parts {
		parts[i] = p + strings.TrimSpace(c)
	}
	return strings.Join(parts, ", ")
}

func (s *Server) teacherSlots(c *gin.Context) {
	tid, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	sid, err := uuid.Parse(c.Query("service_id"))
	if err != nil {
		httpx.Fail(c, httpx.Field("service_id", "wajib diisi"))
		return
	}
	days, _ := strconv.Atoi(c.DefaultQuery("days", "7"))
	if days < 1 || days > 14 {
		httpx.Fail(c, httpx.Field("days", "1 sampai 14"))
		return
	}
	from := s.now().In(jakarta)
	if f := c.Query("from"); f != "" {
		if from, err = time.ParseInLocation("2006-01-02", f, jakarta); err != nil {
			httpx.Fail(c, httpx.Field("from", "format YYYY-MM-DD"))
			return
		}
	}
	from = time.Date(from.Year(), from.Month(), from.Day(), 0, 0, 0, 0, jakarta)
	ctx := c.Request.Context()
	svc, err := s.loadPublicService(ctx, s.DB.Pool, sid)
	if err == nil && svc.TeacherID != tid {
		err = httpx.NotFound("Layanan konsultasi")
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	slots, err := s.computeSlots(ctx, s.DB.Pool, tid, svc.DurationMinutes, svc.Channel, from, days, nil)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	c.Header("Cache-Control", "no-store")
	httpx.OK(c, slots)
}

// slotIsOffered checks that start matches a slot generated from the teacher's availability.
func (s *Server) slotIsOffered(ctx context.Context, q platform.Querier, teacherID uuid.UUID, duration int, channel string, start time.Time, exclude *uuid.UUID) (bool, error) {
	day := start.In(jakarta)
	from := time.Date(day.Year(), day.Month(), day.Day(), 0, 0, 0, 0, jakarta)
	slots, err := s.computeSlots(ctx, q, teacherID, duration, channel, from, 1, exclude)
	if err != nil {
		return false, err
	}
	for _, sl := range slots {
		if sl.StartAt.Equal(start.UTC()) {
			return true, nil
		}
	}
	return false, nil
}

// ---------- bookings ----------

// BookingDTO is the booking for every role. It has no `meeting_url`: consultations happen only in the in-app
// chat (TT-031, ADR 0019). The column is kept; the API never reads or writes it.
type BookingDTO struct {
	ID      uuid.UUID   `json:"id"`
	Service *ServiceDTO `json:"service"`
	Teacher teacherRef  `json:"teacher"`
	Parent  struct {
		ID   uuid.UUID `json:"id"`
		Name string    `json:"name"`
	} `json:"parent"`
	StartAt       time.Time  `json:"start_at"`
	EndAt         time.Time  `json:"end_at"`
	Price         int64      `json:"price"`
	Status        string     `json:"status"`
	TopicNote     string     `json:"topic_note"`
	TeacherNotes  *string    `json:"teacher_notes"`
	CancelReason  *string    `json:"cancel_reason"`
	HoldExpiresAt *time.Time `json:"hold_expires_at"`
	OrderID       *uuid.UUID `json:"order_id"`
	PaymentStatus *string    `json:"payment_status"`
	Review        *ReviewDTO `json:"review"`
	CreatedAt     time.Time  `json:"created_at"`
}

const bookingSelect = `SELECT b.id, ` + "cs.id, cs.teacher_id, cs.title, cs.description, cs.duration_minutes, cs.price, cs.channel, cs.is_active, cs.is_suspended" + `,
	t.id, t.name, tp.photo_key, p.id, p.name, b.start_at, b.end_at, b.price, b.status, b.topic_note, b.teacher_notes,
	b.cancel_reason, b.hold_expires_at, b.order_id, o.status, r.id, r.rating, r.comment, r.created_at, b.created_at
	FROM consultation_bookings b JOIN consultation_services cs ON cs.id=b.service_id JOIN users t ON t.id=b.teacher_id
	LEFT JOIN teacher_profiles tp ON tp.user_id=b.teacher_id JOIN users p ON p.id=b.parent_id
	LEFT JOIN orders o ON o.id=b.order_id LEFT JOIN reviews r ON r.booking_id=b.id`

func (s *Server) scanBooking(r pgx.Row) (*BookingDTO, error) {
	b := &BookingDTO{Service: &ServiceDTO{}}
	var photo *string
	var rid *uuid.UUID
	var rating *int
	var comment *string
	var rcreated *time.Time
	sv := b.Service
	err := r.Scan(&b.ID, &sv.ID, &sv.TeacherID, &sv.Title, &sv.Description, &sv.DurationMinutes, &sv.Price, &sv.Channel, &sv.IsActive, &sv.IsSuspended,
		&b.Teacher.ID, &b.Teacher.Name, &photo, &b.Parent.ID, &b.Parent.Name, &b.StartAt, &b.EndAt, &b.Price, &b.Status, &b.TopicNote,
		&b.TeacherNotes, &b.CancelReason, &b.HoldExpiresAt, &b.OrderID, &b.PaymentStatus, &rid, &rating, &comment, &rcreated, &b.CreatedAt)
	b.Teacher.PhotoURL = s.publicURL(photo)
	if rid != nil {
		b.Review = &ReviewDTO{ID: *rid, BookingID: b.ID, Rating: *rating, Comment: *comment, ParentName: b.Parent.Name, CreatedAt: *rcreated}
	}
	return b, err
}

func (s *Server) loadBooking(ctx context.Context, q platform.Querier, id uuid.UUID) (*BookingDTO, error) {
	b, err := s.scanBooking(q.QueryRow(ctx, bookingSelect+` WHERE b.id=$1`, id))
	if platform.IsNoRows(err) {
		return nil, httpx.NotFound("Booking")
	}
	return b, err
}

func (s *Server) listBookings(c *gin.Context, field string, ownerID *uuid.UUID) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	scope := c.Query("scope")
	where := ` WHERE ($1::uuid IS NULL OR b.` + field + `=$1) AND ($2='' OR b.status=$2)
		AND ($3='' OR ($3='upcoming' AND b.end_at > now()) OR ($3='past' AND b.end_at <= now()))
		AND ($4='' OR b.teacher_id::text=$4)`
	order := ` ORDER BY b.start_at DESC`
	if scope == "upcoming" {
		order = ` ORDER BY b.start_at ASC`
	}
	tid := c.Query("teacher_id")
	if tid != "" {
		if _, err := uuid.Parse(tid); err != nil {
			httpx.Fail(c, httpx.Field("teacher_id", "ID tidak valid"))
			return
		}
	}
	args := []any{ownerID, c.Query("status"), scope, tid}
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM consultation_bookings b`+where, args...).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, bookingSelect+where+order+` LIMIT $5 OFFSET $6`, append(args, pg.Size, pg.Offset())...)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	defer rows.Close()
	out := []*BookingDTO{}
	for rows.Next() {
		b, err := s.scanBooking(rows)
		if err != nil {
			httpx.Fail(c, err)
			return
		}
		out = append(out, b)
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) myBookings(c *gin.Context) { id := me(c).ID; s.listBookings(c, "parent_id", &id) }
func (s *Server) teacherBookings(c *gin.Context) {
	id := me(c).ID
	s.listBookings(c, "teacher_id", &id)
}
func (s *Server) adminBookings(c *gin.Context) { s.listBookings(c, "parent_id", nil) }

func (s *Server) getBooking(c *gin.Context) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	b, err := s.loadBooking(c.Request.Context(), s.DB.Pool, id)
	if err == nil {
		p := me(c)
		if !(p.Role == auth.RoleAdmin || (p.Role == auth.RoleParent && b.Parent.ID == p.ID) || (p.Role == auth.RoleTeacher && b.Teacher.ID == p.ID)) {
			err = httpx.NotFound("Booking")
		}
	}
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, b)
}

func (s *Server) teacherBooking(c *gin.Context) { s.getBooking(c) }

func (s *Server) createBooking(c *gin.Context) {
	var req struct {
		ServiceID uuid.UUID `json:"service_id" binding:"required"`
		StartAt   time.Time `json:"start_at" binding:"required"`
		TopicNote string    `json:"topic_note" binding:"max=500"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	// TT-032: refuse a start beyond the booking limit before any hold, insert or order.
	if err := s.checkBookingHorizon(req.StartAt); err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var id uuid.UUID
	err := s.DB.Tx(ctx, func(tx pgx.Tx) error {
		svc, err := s.loadPublicService(ctx, tx, req.ServiceID)
		if err != nil {
			return err
		}
		// Release expired holds first so they do not block the exclusion constraint.
		if _, err := tx.Exec(ctx, `UPDATE consultation_bookings SET status='EXPIRED', updated_at=now()
			WHERE teacher_id=$1 AND status='PENDING_PAYMENT' AND hold_expires_at <= now()`, svc.TeacherID); err != nil {
			return err
		}
		ok, err := s.slotIsOffered(ctx, tx, svc.TeacherID, svc.DurationMinutes, svc.Channel, req.StartAt, nil)
		if err != nil {
			return err
		}
		if !ok {
			return httpx.Conflict("SLOT_UNAVAILABLE", "Jadwal ini tidak tersedia. Pilih jadwal lain.")
		}
		hold := s.settingInt(ctx, tx, "booking_hold_minutes", 30)
		start := req.StartAt.UTC()
		err = tx.QueryRow(ctx, `INSERT INTO consultation_bookings (service_id, teacher_id, parent_id, start_at, end_at, price, topic_note, hold_expires_at)
			VALUES ($1,$2,$3,$4,$5,$6,$7, now() + make_interval(mins => $8)) RETURNING id`,
			svc.ID, svc.TeacherID, me(c).ID, start, start.Add(time.Duration(svc.DurationMinutes)*time.Minute), svc.Price, req.TopicNote, hold).Scan(&id)
		if platform.IsExclusionViolation(err) {
			return httpx.Conflict("SLOT_UNAVAILABLE", "Jadwal ini baru saja terisi. Pilih jadwal lain.")
		}
		return err
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	b, err := s.loadBooking(ctx, s.DB.Pool, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.Created(c, b)
}

// lockBooking loads a booking row for update.
type bookingRow struct {
	ID, ServiceID, TeacherID, ParentID uuid.UUID
	Status                             string
	StartAt, EndAt                     time.Time
	OrderID                            *uuid.UUID
	Duration                           int
	Channel                            string
}

func lockBooking(ctx context.Context, tx pgx.Tx, id uuid.UUID) (*bookingRow, error) {
	b := &bookingRow{}
	err := tx.QueryRow(ctx, `SELECT b.id, b.service_id, b.teacher_id, b.parent_id, b.status, b.start_at, b.end_at, b.order_id, cs.duration_minutes, cs.channel
		FROM consultation_bookings b JOIN consultation_services cs ON cs.id=b.service_id WHERE b.id=$1 FOR UPDATE OF b`, id).
		Scan(&b.ID, &b.ServiceID, &b.TeacherID, &b.ParentID, &b.Status, &b.StartAt, &b.EndAt, &b.OrderID, &b.Duration, &b.Channel)
	if platform.IsNoRows(err) {
		return nil, httpx.NotFound("Booking")
	}
	return b, err
}

func fmtWIB(t time.Time) string { return t.In(jakarta).Format("02 Jan 2006 15:04") + " WIB" }

// cancelBookingTx cancels/rejects a booking; when it was paid, it requests a refund and voids the commission.
func (s *Server) cancelBookingTx(ctx context.Context, tx pgx.Tx, b *bookingRow, to, reason string, actor uuid.UUID, actorRole string) error {
	if _, err := tx.Exec(ctx, `UPDATE consultation_bookings SET status=$2, cancel_reason=$3, hold_expires_at=NULL, updated_at=now() WHERE id=$1`, b.ID, to, reason); err != nil {
		return err
	}
	paid := false
	if b.OrderID != nil {
		var st string
		if err := tx.QueryRow(ctx, `SELECT status FROM orders WHERE id=$1`, *b.OrderID).Scan(&st); err != nil {
			return err
		}
		paid = st == "PAID"
		if paid {
			if _, err := tx.Exec(ctx, `UPDATE commissions SET status='VOID', updated_at=now() WHERE order_id=$1 AND status IN ('PENDING','EARNED')`, *b.OrderID); err != nil {
				return err
			}
			if err := s.requestRefundTx(ctx, tx, *b.OrderID, &actor, "Booking "+strings.ToLower(to)+": "+reason); err != nil {
				return err
			}
		}
	}
	key := "booking-" + strings.ToLower(to) + ":" + b.ID.String()
	label := map[string]string{"CANCELLED": "dibatalkan", "REJECTED": "ditolak"}[to]
	body := "Konsultasi " + fmtWIB(b.StartAt) + " " + label + ". Alasan: " + reason
	if paid {
		body += " Pengembalian dana sedang diproses admin."
	}
	if actorRole != auth.RoleParent {
		if err := notify.Send(ctx, tx, notify.Event{UserID: b.ParentID, Type: "BOOKING_" + to, Category: "CONSULTATION", Title: "Konsultasi " + label,
			Body: body, DeepLink: "bookings/" + b.ID.String(), DedupeKey: key}); err != nil {
			return err
		}
	}
	if actorRole != auth.RoleTeacher {
		if err := notify.Send(ctx, tx, notify.Event{UserID: b.TeacherID, Type: "BOOKING_" + to, Category: "CONSULTATION", Title: "Konsultasi " + label,
			Body: body, DeepLink: "/teacher/consultations?booking=" + b.ID.String(), DedupeKey: key}); err != nil {
			return err
		}
	}
	return nil
}

func (s *Server) bookingAction(c *gin.Context, role string, fn func(ctx context.Context, tx pgx.Tx, b *bookingRow) error, after ...func(ctx context.Context)) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		b, err := lockBooking(ctx, tx, id)
		if err != nil {
			return err
		}
		p := me(c)
		if (role == auth.RoleParent && b.ParentID != p.ID) || (role == auth.RoleTeacher && b.TeacherID != p.ID) {
			return httpx.NotFound("Booking")
		}
		return fn(ctx, tx, b)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	for _, f := range after {
		f(ctx)
	}
	b, err := s.loadBooking(ctx, s.DB.Pool, id)
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.OK(c, b)
}

func invalid(status string) error {
	return httpx.Conflict("INVALID_TRANSITION", "Aksi tidak tersedia untuk booking berstatus "+status)
}

func (s *Server) parentCancelBooking(c *gin.Context) {
	var req reasonReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	var pendingOrder *uuid.UUID
	s.bookingAction(c, auth.RoleParent, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		switch b.Status {
		case "PENDING_PAYMENT":
			if _, err := tx.Exec(ctx, `UPDATE consultation_bookings SET status='CANCELLED', cancel_reason=$2, hold_expires_at=NULL, updated_at=now() WHERE id=$1`, b.ID, req.Reason); err != nil {
				return err
			}
			pendingOrder = b.OrderID
			return nil
		case "WAITING_CONFIRMATION", "CONFIRMED":
			if b.StartAt.Sub(s.now()) < parentChangeDeadline {
				return httpx.Conflict("INVALID_TRANSITION", "Pembatalan hanya bisa dilakukan paling lambat 48 jam (H-2) sebelum jadwal")
			}
			return s.cancelBookingTx(ctx, tx, b, "CANCELLED", req.Reason, me(c).ID, auth.RoleParent)
		}
		return invalid(b.Status)
	}, func(ctx context.Context) {
		// Close the Snap checkout too so the parent cannot pay for a cancelled booking (review F-09).
		if pendingOrder != nil {
			s.cancelPendingOrder(ctx, *pendingOrder)
		}
	})
}

func (s *Server) rescheduleTx(ctx context.Context, tx pgx.Tx, b *bookingRow, start time.Time, actorRole string) error {
	if err := s.checkBookingHorizon(start); err != nil { // TT-032, before any write
		return err
	}
	ok, err := s.slotIsOffered(ctx, tx, b.TeacherID, b.Duration, b.Channel, start, &b.ID)
	if err != nil {
		return err
	}
	if !ok {
		return httpx.Conflict("SLOT_UNAVAILABLE", "Jadwal baru tidak tersedia")
	}
	newStatus := b.Status
	if actorRole == auth.RoleParent && b.Status == "CONFIRMED" {
		newStatus = "WAITING_CONFIRMATION" // teacher must reconfirm the new time
	}
	sp, err := tx.Begin(ctx)
	if err != nil {
		return err
	}
	_, err = sp.Exec(ctx, `UPDATE consultation_bookings SET start_at=$2, end_at=$3, status=$4, reminder_sent_at=NULL, updated_at=now() WHERE id=$1`,
		b.ID, start.UTC(), start.UTC().Add(time.Duration(b.Duration)*time.Minute), newStatus)
	if platform.IsExclusionViolation(err) {
		_ = sp.Rollback(ctx)
		return httpx.Conflict("SLOT_UNAVAILABLE", "Jadwal baru baru saja terisi")
	}
	if err != nil {
		_ = sp.Rollback(ctx)
		return err
	}
	if err := sp.Commit(ctx); err != nil {
		return err
	}
	key := "booking-resched:" + b.ID.String() + ":" + start.UTC().Format(time.RFC3339)
	body := "Jadwal konsultasi dipindah dari " + fmtWIB(b.StartAt) + " ke " + fmtWIB(start) + "."
	target, link := b.ParentID, "bookings/"+b.ID.String()
	if actorRole == auth.RoleParent {
		target, link = b.TeacherID, "/teacher/consultations?booking="+b.ID.String()
	}
	return notify.Send(ctx, tx, notify.Event{UserID: target, Type: "BOOKING_RESCHEDULED", Category: "CONSULTATION", Title: "Jadwal konsultasi diubah",
		Body: body, DeepLink: link, DedupeKey: key})
}

type rescheduleReq struct {
	StartAt time.Time `json:"start_at" binding:"required"`
}

func (s *Server) parentRescheduleBooking(c *gin.Context) {
	var req rescheduleReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	s.bookingAction(c, auth.RoleParent, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		if b.Status != "WAITING_CONFIRMATION" && b.Status != "CONFIRMED" {
			return invalid(b.Status)
		}
		if b.StartAt.Sub(s.now()) < parentChangeDeadline {
			return httpx.Conflict("INVALID_TRANSITION", "Perubahan jadwal hanya bisa dilakukan paling lambat 48 jam (H-2) sebelum jadwal")
		}
		return s.rescheduleTx(ctx, tx, b, req.StartAt, auth.RoleParent)
	})
}

func (s *Server) teacherRescheduleBooking(c *gin.Context) {
	var req rescheduleReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	s.bookingAction(c, auth.RoleTeacher, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		if b.Status != "WAITING_CONFIRMATION" && b.Status != "CONFIRMED" {
			return invalid(b.Status)
		}
		return s.rescheduleTx(ctx, tx, b, req.StartAt, auth.RoleTeacher)
	})
}

// teacherAcceptBooking confirms a booking. The body is empty or `{}`: there is no meeting link any more
// (TT-031, ADR 0019), and any field, including `meeting_url`, is refused with 422.
func (s *Server) teacherAcceptBooking(c *gin.Context) {
	var req struct{}
	if err := bindStrict(c, &req, true); err != nil {
		httpx.Fail(c, err)
		return
	}
	s.bookingAction(c, auth.RoleTeacher, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		if b.Status != "WAITING_CONFIRMATION" {
			return invalid(b.Status)
		}
		if _, err := tx.Exec(ctx, `UPDATE consultation_bookings SET status='CONFIRMED', updated_at=now() WHERE id=$1`, b.ID); err != nil {
			return err
		}
		return notify.Send(ctx, tx, notify.Event{UserID: b.ParentID, Type: "BOOKING_CONFIRMED", Category: "CONSULTATION", Title: "Konsultasi dikonfirmasi",
			Body:     "Guru mengonfirmasi konsultasi " + fmtWIB(b.StartAt) + ". Sesi chat dibuka di aplikasi mulai 10 menit sebelum jadwal.",
			DeepLink: "bookings/" + b.ID.String(), DedupeKey: "booking-confirmed:" + b.ID.String() + ":" + b.StartAt.Format(time.RFC3339)})
	})
}

func (s *Server) teacherRejectBooking(c *gin.Context) {
	var req reasonReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	s.bookingAction(c, auth.RoleTeacher, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		if b.Status != "WAITING_CONFIRMATION" {
			return invalid(b.Status)
		}
		return s.cancelBookingTx(ctx, tx, b, "REJECTED", req.Reason, me(c).ID, auth.RoleTeacher)
	})
}

func (s *Server) teacherCancelBooking(c *gin.Context) {
	var req reasonReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	s.bookingAction(c, auth.RoleTeacher, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		if b.Status != "CONFIRMED" {
			return invalid(b.Status)
		}
		return s.cancelBookingTx(ctx, tx, b, "CANCELLED", req.Reason, me(c).ID, auth.RoleTeacher)
	})
}

func (s *Server) adminCancelBooking(c *gin.Context) {
	var req reasonReq
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	s.bookingAction(c, auth.RoleAdmin, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		if !slices.Contains(activeBookingStatuses, b.Status) {
			return invalid(b.Status)
		}
		if err := audit(ctx, tx, me(c).ID, "BOOKING_CANCELLED", "BOOKING", b.ID.String(), map[string]any{"reason": req.Reason}); err != nil {
			return err
		}
		return s.cancelBookingTx(ctx, tx, b, "CANCELLED", req.Reason, me(c).ID, auth.RoleAdmin)
	})
}

func (s *Server) finishBooking(c *gin.Context, to string) {
	var req struct {
		TeacherNotes *string `json:"teacher_notes" binding:"omitempty,max=2000"`
	}
	if c.Request.ContentLength > 0 {
		if err := httpx.Bind(c, &req); err != nil {
			httpx.Fail(c, err)
			return
		}
	}
	s.bookingAction(c, auth.RoleTeacher, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		if b.Status != "CONFIRMED" {
			return invalid(b.Status)
		}
		if to == "COMPLETED" && s.now().Before(b.StartAt) {
			return httpx.Conflict("INVALID_TRANSITION", "Konsultasi belum dimulai")
		}
		if to == "NO_SHOW" && s.now().Before(b.EndAt) {
			return httpx.Conflict("INVALID_TRANSITION", "Tandai tidak hadir setelah jadwal berakhir")
		}
		if _, err := tx.Exec(ctx, `UPDATE consultation_bookings SET status=$2, teacher_notes=COALESCE($3, teacher_notes), updated_at=now() WHERE id=$1`, b.ID, to, req.TeacherNotes); err != nil {
			return err
		}
		// COMPLETED earns immediately. NO_SHOW is decided by the teacher alone, so the commission stays
		// PENDING for a dispute window (ADR 0005, review F-08) and Admins are told.
		if b.OrderID != nil && to == "COMPLETED" {
			if _, err := tx.Exec(ctx, `UPDATE commissions SET status='EARNED', updated_at=now() WHERE order_id=$1 AND status='PENDING'`, *b.OrderID); err != nil {
				return err
			}
		}
		if to == "NO_SHOW" {
			if err := notify.SendToAdmins(ctx, tx, notify.Event{Type: "BOOKING_NO_SHOW", Category: "ADMIN", Title: "Konsultasi ditandai tidak hadir",
				Body:     "Guru menandai orang tua tidak hadir (" + fmtWIB(b.StartAt) + "). Pendapatan ditahan 72 jam untuk masa sanggah.",
				DeepLink: "/admin/consultations?booking=" + b.ID.String(), DedupeKey: "noshow-admin:" + b.ID.String()}); err != nil {
				return err
			}
		}
		title, body := "Konsultasi selesai", "Konsultasi "+fmtWIB(b.StartAt)+" telah selesai. Bagikan ulasan Anda untuk guru."
		if to == "NO_SHOW" {
			title, body = "Konsultasi ditandai tidak hadir", "Guru menandai Anda tidak hadir pada konsultasi "+fmtWIB(b.StartAt)+". Laporkan ke admin jika tidak sesuai."
		}
		return notify.Send(ctx, tx, notify.Event{UserID: b.ParentID, Type: "BOOKING_" + to, Category: "CONSULTATION", Title: title, Body: body,
			DeepLink: "bookings/" + b.ID.String(), DedupeKey: "booking-" + strings.ToLower(to) + ":" + b.ID.String()})
	})
}

func (s *Server) teacherCompleteBooking(c *gin.Context) { s.finishBooking(c, "COMPLETED") }
func (s *Server) teacherNoShowBooking(c *gin.Context)   { s.finishBooking(c, "NO_SHOW") }

func (s *Server) teacherPatchBooking(c *gin.Context) {
	// Only teacher_notes (TT-031): `meeting_url` and any other field are refused with 422.
	var req struct {
		TeacherNotes *string `json:"teacher_notes"`
	}
	if err := bindStrict(c, &req, false); err != nil {
		httpx.Fail(c, err)
		return
	}
	if req.TeacherNotes != nil && utf8.RuneCountInString(*req.TeacherNotes) > 2000 {
		httpx.Fail(c, httpx.Field("teacher_notes", "maksimal 2000"))
		return
	}
	s.bookingAction(c, auth.RoleTeacher, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		_, err := tx.Exec(ctx, `UPDATE consultation_bookings SET teacher_notes=COALESCE($2,teacher_notes), updated_at=now() WHERE id=$1`,
			b.ID, req.TeacherNotes)
		return err
	})
}

func (s *Server) reviewBooking(c *gin.Context) {
	var req struct {
		Rating  int    `json:"rating" binding:"required,gte=1,lte=5"`
		Comment string `json:"comment" binding:"max=1000"`
	}
	if err := httpx.Bind(c, &req); err != nil {
		httpx.Fail(c, err)
		return
	}
	var teacher uuid.UUID
	s.bookingAction(c, auth.RoleParent, func(ctx context.Context, tx pgx.Tx, b *bookingRow) error {
		if b.Status != "COMPLETED" {
			return httpx.Conflict("INVALID_TRANSITION", "Ulasan hanya untuk konsultasi yang sudah selesai")
		}
		teacher = b.TeacherID
		_, err := tx.Exec(ctx, `INSERT INTO reviews (booking_id, parent_id, teacher_id, rating, comment) VALUES ($1,$2,$3,$4,$5)`,
			b.ID, b.ParentID, b.TeacherID, req.Rating, req.Comment)
		if platform.IsUniqueViolation(err, "") {
			return httpx.Conflict("CONFLICT", "Ulasan sudah diberikan")
		}
		return err
	})
	if teacher != uuid.Nil {
		s.invalidateTeacher(c.Request.Context(), teacher)
	}
}

// ---------- admin services ----------

func (s *Server) adminServices(c *gin.Context) {
	pg := httpx.ParsePage(c)
	ctx := c.Request.Context()
	var total int
	if err := s.DB.Pool.QueryRow(ctx, `SELECT count(*) FROM consultation_services`).Scan(&total); err != nil {
		httpx.Fail(c, err)
		return
	}
	rows, err := s.DB.Pool.Query(ctx, `SELECT `+prefixed("cs.", serviceCols)+`, u.name FROM consultation_services cs JOIN users u ON u.id=cs.teacher_id
		ORDER BY cs.created_at DESC LIMIT $1 OFFSET $2`, pg.Size, pg.Offset())
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	type row struct {
		*ServiceDTO
		TeacherName string `json:"teacher_name"`
	}
	out, err := pgx.CollectRows(rows, func(r pgx.CollectableRow) (row, error) {
		v := row{ServiceDTO: &ServiceDTO{}}
		x := v.ServiceDTO
		return v, r.Scan(&x.ID, &x.TeacherID, &x.Title, &x.Description, &x.DurationMinutes, &x.Price, &x.Channel, &x.IsActive, &x.IsSuspended, &v.TeacherName)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	httpx.List(c, out, pg, total)
}

func (s *Server) adminSetServiceSuspended(c *gin.Context, suspended bool) {
	id, err := idParam(c, "id")
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	ctx := c.Request.Context()
	var teacher uuid.UUID
	err = s.DB.Tx(ctx, func(tx pgx.Tx) error {
		err := tx.QueryRow(ctx, `UPDATE consultation_services SET is_suspended=$2, updated_at=now() WHERE id=$1 RETURNING teacher_id`, id, suspended).Scan(&teacher)
		if platform.IsNoRows(err) {
			return httpx.NotFound("Layanan")
		}
		if err != nil {
			return err
		}
		return audit(ctx, tx, me(c).ID, map[bool]string{true: "SERVICE_SUSPENDED", false: "SERVICE_ACTIVATED"}[suspended], "SERVICE", id.String(), nil)
	})
	if err != nil {
		httpx.Fail(c, err)
		return
	}
	s.Cache.Delete(ctx, platform.KeyTeacher(teacher.String()))
	httpx.NoContent(c)
}

func (s *Server) adminSuspendService(c *gin.Context)  { s.adminSetServiceSuspended(c, true) }
func (s *Server) adminActivateService(c *gin.Context) { s.adminSetServiceSuspended(c, false) }
