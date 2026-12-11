// Package app wires HTTP handlers and business services. Each module file contains its handlers
// (HTTP binding, validation, response mapping) and service methods (business rules, transactions,
// SQL). Cross-cutting infrastructure lives in internal/platform, internal/auth, internal/notify,
// internal/payment, internal/simulation, and internal/learning.
package app

import (
	"context"
	"crypto/subtle"
	"encoding/json"
	"log/slog"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"golang.org/x/time/rate"

	"github.com/temantumbuh/backend/internal/auth"
	"github.com/temantumbuh/backend/internal/config"
	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/learning"
	"github.com/temantumbuh/backend/internal/mail"
	"github.com/temantumbuh/backend/internal/notify"
	"github.com/temantumbuh/backend/internal/payment"
	"github.com/temantumbuh/backend/internal/platform"
	"github.com/temantumbuh/backend/internal/video"
)

type Server struct {
	Cfg      *config.Config
	DB       *platform.DB
	Cache    *platform.Cache
	Storage  platform.Storage
	Learning learning.Store // nil when MongoDB is not configured/reachable
	Pay      payment.Provider
	Pusher   notify.Pusher
	// Mailer sends verification email (TT-034). nil: built from Cfg by Router when SMTP is configured;
	// still nil (or not Configured) means email is not configured.
	Mailer mail.Sender
	// Video is the LiveKit server for in-app video calls (TT-048, ADR 0025). nil: built from Cfg by Router
	// when configured; still nil means video is not configured (503 VIDEO_NOT_CONFIGURED).
	Video  *video.LiveKit
	Issuer *auth.Issuer
	Log    *slog.Logger
	Now    func() time.Time

	loginFails *ipLimiter
	mailWG     sync.WaitGroup // asynchronous verification emails in flight (tests wait on it)
}

func (s *Server) now() time.Time {
	if s.Now != nil {
		return s.Now()
	}
	return time.Now()
}

// Router builds the Gin engine with all /api/v1 routes.
func (s *Server) Router() *gin.Engine {
	if s.Cfg.Env != "development" {
		gin.SetMode(gin.ReleaseMode)
	}
	r := gin.New()
	_ = r.SetTrustedProxies(nil)
	r.Use(gin.CustomRecovery(func(c *gin.Context, err any) {
		s.Log.Error("panic", "err", err, "path", c.FullPath())
		httpx.Fail(c, httpx.E(500, "INTERNAL", "Terjadi kesalahan pada server"))
	}))
	r.Use(s.requestLog(), securityHeaders(), s.cors(), bodyLimit())
	r.NoRoute(func(c *gin.Context) { httpx.Fail(c, httpx.E(404, "NOT_FOUND", "Endpoint tidak ditemukan")) })
	s.initMailer()
	s.initVideo()

	mw := &auth.Middleware{Issuer: s.Issuer, DB: s.DB.Pool}
	// Per-client buckets (client = real IP forwarded by the authenticated BFF, else RemoteAddr).
	authLimiter := newLimiter(rate.Every(6*time.Second), 10, s.clientKey)
	refreshLimiter := newLimiter(rate.Every(time.Second), 60, s.clientKey)
	webhookLimiter := newLimiter(rate.Every(100*time.Millisecond), 50, s.clientKey)
	// Per-account failed-login limiter (in-memory, per replica).
	s.loginFails = newLimiter(rate.Every(time.Minute), 10, nil)

	v1 := r.Group("/api/v1")
	v1.GET("/health", func(c *gin.Context) { c.JSON(200, gin.H{"status": "ok"}) })
	v1.GET("/health/ready", s.ready)

	// Auth
	a := v1.Group("/auth")
	a.POST("/register/parent", authLimiter.middleware(), s.registerParent)
	a.POST("/register/teacher", authLimiter.middleware(), s.registerTeacher)
	a.POST("/login", authLimiter.middleware(), s.login)
	a.POST("/verify-email", authLimiter.middleware(), s.verifyEmail)
	a.POST("/verify-email/resend", authLimiter.middleware(), s.resendVerification)
	a.POST("/forgot-password", authLimiter.middleware(), s.forgotPassword)
	a.POST("/reset-password", authLimiter.middleware(), s.resetPassword)
	a.POST("/refresh", refreshLimiter.middleware(), s.refresh)
	a.POST("/logout", refreshLimiter.middleware(), s.logout)

	// Public catalog
	opt := v1.Group("", mw.Optional())
	opt.GET("/learning/categories", s.learningCategories)
	opt.GET("/learning/contents", s.learningContents)
	opt.GET("/categories", s.publicCategories)
	opt.GET("/materials", s.publicMaterials)
	opt.GET("/materials/:id", s.materialDetail)
	opt.GET("/materials/:id/preview", s.materialPreview)
	opt.GET("/teachers", s.publicTeachers)
	opt.GET("/teachers/:id", s.publicTeacher)
	opt.GET("/teachers/:id/reviews", s.teacherReviews)
	opt.GET("/teachers/:id/slots", s.teacherSlots)
	opt.GET("/subscription-plans", s.publicPlans)
	opt.GET("/files/public/:name", s.publicFile)

	// Midtrans webhook (authenticated by signature, not by user token)
	v1.POST("/payments/midtrans/notification", webhookLimiter.middleware(), s.midtransNotification)

	// Any authenticated role
	any := v1.Group("", mw.Required())
	any.GET("/me", s.me)
	any.PATCH("/me", s.updateMe)
	any.POST("/me/password", s.changePassword)
	any.GET("/materials/:id/download", s.materialDownload)
	any.GET("/bookings/:id", s.getBooking)
	any.GET("/notifications", s.listNotifications)
	any.GET("/notifications/unread-count", s.unreadCount)
	any.POST("/notifications/read-all", s.readAll)
	any.POST("/notifications/:id/read", s.readNotification)
	any.GET("/notifications/preferences", s.getPreferences)
	any.PUT("/notifications/preferences", s.putPreferences)
	any.POST("/devices", s.registerDevice)
	any.DELETE("/devices/:token", s.deleteDevice)
	any.POST("/reports", s.createReport)
	// In-app consultation chat sessions (TT-031, ADR 0019): the booking's Parent or Teacher only, else 404.
	any.GET("/consultation-sessions/:id", s.getConsultationSession)
	any.POST("/consultation-sessions/:id/heartbeat", s.heartbeatConsultationSession)
	any.POST("/consultation-sessions/:id/end", s.endConsultationSession)
	any.GET("/consultation-sessions/:id/messages", s.listConsultationMessages)
	any.POST("/consultation-sessions/:id/messages", s.sendConsultationMessage)
	any.POST("/consultation-sessions/:id/video", s.consultationVideo)

	// Parent
	p := v1.Group("", mw.Required(), auth.RequireRole(auth.RoleParent))
	p.GET("/simulation/config", s.simulationConfig)
	p.POST("/simulation/gesture", s.simulateGesture)
	p.POST("/simulation/object", s.simulateObject)
	p.POST("/learning/sessions", s.createSession)
	p.GET("/learning/sessions", s.listSessions)
	p.GET("/learning/sessions/:id", s.getSession)
	p.POST("/learning/sessions/:id/events", s.addSessionEvent)
	p.POST("/learning/sessions/:id/complete", s.completeSession)
	p.POST("/orders", s.createOrder)
	p.GET("/orders/:id", s.getOrder)
	p.POST("/orders/:id/refresh-status", s.refreshOrder)
	p.POST("/orders/:id/cancel", s.cancelOrder)
	p.POST("/orders/:id/refund-request", s.requestRefund)
	p.GET("/me/orders", s.myOrders)
	p.GET("/me/library", s.myLibrary)
	p.GET("/me/subscription", s.mySubscription)
	p.GET("/me/subscriptions", s.mySubscriptions)
	p.GET("/me/access", s.myAccess)
	p.POST("/me/ai-trial", s.startAITrial)
	p.GET("/me/children", s.listChildren)
	p.POST("/me/children", s.createChild)
	p.PATCH("/me/children/:id", s.updateChild)
	p.DELETE("/me/children/:id", s.deleteChild)
	p.POST("/bookings", s.createBooking)
	p.GET("/me/bookings", s.myBookings)
	p.POST("/bookings/:id/cancel", s.parentCancelBooking)
	p.POST("/bookings/:id/reschedule", s.parentRescheduleBooking)
	p.POST("/bookings/:id/review", s.reviewBooking)
	p.POST("/bookings/:id/sessions", s.parentStartSession)
	p.GET("/bookings/:id/sessions", s.parentSessions)

	// Teacher
	t := v1.Group("/teacher", mw.Required(), auth.RequireRole(auth.RoleTeacher))
	t.GET("/dashboard", s.teacherDashboard)
	t.GET("/profile", s.teacherProfile)
	t.PUT("/profile", s.updateTeacherProfile)
	t.POST("/profile/photo", s.uploadTeacherPhoto)
	t.POST("/verification", s.submitVerification)
	t.GET("/materials", s.teacherMaterials)
	t.POST("/materials", s.createMaterial)
	t.GET("/materials/:id", s.teacherMaterial)
	t.PATCH("/materials/:id", s.updateMaterial)
	t.DELETE("/materials/:id", s.deleteMaterial)
	t.POST("/materials/:id/files", s.uploadMaterialFile)
	t.DELETE("/materials/:id/files/:fileId", s.deleteMaterialFile)
	t.GET("/materials/:id/files/:fileId/content", s.teacherFileContent)
	t.POST("/materials/:id/submit", s.submitMaterial)
	t.POST("/materials/:id/withdraw", s.withdrawMaterial)
	t.POST("/materials/:id/unpublish", s.teacherUnpublishMaterial)
	t.GET("/materials/:id/moderation", s.teacherModerationHistory)
	t.GET("/services", s.teacherServices)
	t.POST("/services", s.createService)
	t.PATCH("/services/:id", s.updateService)
	t.GET("/availability", s.getAvailability)
	t.PUT("/availability", s.putAvailability)
	t.GET("/bookings", s.teacherBookings)
	t.GET("/bookings/:id", s.teacherBooking)
	t.PATCH("/bookings/:id", s.teacherPatchBooking)
	t.POST("/bookings/:id/accept", s.teacherAcceptBooking)
	t.POST("/bookings/:id/reject", s.teacherRejectBooking)
	t.POST("/bookings/:id/cancel", s.teacherCancelBooking)
	t.POST("/bookings/:id/reschedule", s.teacherRescheduleBooking)
	t.POST("/bookings/:id/complete", s.teacherCompleteBooking)
	t.POST("/bookings/:id/no-show", s.teacherNoShowBooking)
	t.POST("/bookings/:id/sessions", s.teacherStartSession)
	t.GET("/bookings/:id/sessions", s.teacherSessions)
	t.GET("/earnings/summary", s.earningsSummary)
	t.GET("/earnings/transactions", s.earningsTransactions)
	t.GET("/payouts", s.teacherPayouts)
	t.GET("/reviews", s.teacherOwnReviews)

	// Admin
	ad := v1.Group("/admin", mw.Required(), auth.RequireRole(auth.RoleAdmin))
	ad.GET("/dashboard", s.adminDashboard)
	ad.GET("/users", s.adminUsers)
	ad.GET("/users/:id", s.adminUser)
	ad.POST("/users/:id/suspend", s.adminSuspendUser)
	ad.POST("/users/:id/activate", s.adminActivateUser)
	ad.GET("/teachers", s.adminTeachers)
	ad.GET("/teachers/:id", s.adminTeacher)
	ad.GET("/teachers/:id/verification-document", s.adminVerificationDocument)
	ad.POST("/teachers/:id/approve", s.adminApproveTeacher)
	ad.POST("/teachers/:id/reject", s.adminRejectTeacher)
	ad.GET("/materials", s.adminMaterials)
	ad.GET("/materials/:id", s.adminMaterial)
	ad.GET("/materials/:id/files/:fileId/content", s.adminFileContent)
	ad.POST("/materials/:id/approve", s.adminApproveMaterial)
	ad.POST("/materials/:id/reject", s.adminRejectMaterial)
	ad.POST("/materials/:id/unpublish", s.adminUnpublishMaterial)
	ad.POST("/materials/:id/republish", s.adminRepublishMaterial)
	ad.PATCH("/materials/:id/featured", s.adminFeatureMaterial)
	ad.GET("/categories", s.adminCategories)
	ad.POST("/categories", s.adminCreateCategory)
	ad.PATCH("/categories/:id", s.adminUpdateCategory)
	ad.DELETE("/categories/:id", s.adminDeleteCategory)
	ad.GET("/learning/contents", s.adminLearningContents)
	ad.POST("/learning/contents", s.adminCreateLearningContent)
	ad.PATCH("/learning/contents/:id", s.adminUpdateLearningContent)
	ad.DELETE("/learning/contents/:id", s.adminDeleteLearningContent)
	ad.GET("/subscription-plans", s.adminPlans)
	ad.POST("/subscription-plans", s.adminCreatePlan)
	ad.PATCH("/subscription-plans/:id", s.adminUpdatePlan)
	ad.GET("/subscriptions", s.adminSubscriptions)
	ad.GET("/orders", s.adminOrders)
	ad.GET("/orders/:id", s.adminOrder)
	ad.POST("/orders/:id/reconcile", s.adminReconcileOrder)
	ad.GET("/refunds", s.adminRefunds)
	ad.POST("/refunds/:id/approve", s.adminApproveRefund)
	ad.POST("/refunds/:id/reject", s.adminRejectRefund)
	ad.GET("/payouts", s.adminPayouts)
	ad.POST("/payouts", s.adminCreatePayout)
	ad.POST("/payouts/:id/mark-processed", s.adminProcessPayout)
	ad.POST("/payouts/:id/reject", s.adminRejectPayout)
	ad.GET("/bookings", s.adminBookings)
	ad.POST("/bookings/:id/cancel", s.adminCancelBooking)
	ad.GET("/services", s.adminServices)
	ad.POST("/services/:id/suspend", s.adminSuspendService)
	ad.POST("/services/:id/activate", s.adminActivateService)
	ad.GET("/reports", s.adminReports)
	ad.POST("/reports/:id/resolve", s.adminResolveReport)
	ad.GET("/settings", s.adminGetSettings)
	ad.PUT("/settings", s.adminPutSettings)
	ad.GET("/integrations", s.adminIntegrations)
	ad.GET("/simulation/labels", s.adminSimLabels)
	ad.POST("/simulation/labels", s.adminCreateSimLabel)
	ad.PATCH("/simulation/labels/:id", s.adminUpdateSimLabel)
	ad.DELETE("/simulation/labels/:id", s.adminDeleteSimLabel)
	ad.GET("/simulation/stats", s.adminSimStats)
	ad.GET("/analytics/revenue", s.adminRevenue)
	ad.GET("/audit-logs", s.adminAuditLogs)
	ad.POST("/notifications/broadcast", s.adminBroadcast)
	return r
}

// initMailer builds the SMTP sender from the configuration when none was injected. Without SMTP_HOST
// email is not configured: Parent registration returns 503 EMAIL_NOT_CONFIGURED.
func (s *Server) initMailer() {
	if s.Mailer != nil {
		return
	}
	if !s.Cfg.EmailConfigured() {
		s.Log.Warn("SMTP_HOST not set; email is not configured, parent registration returns 503 EMAIL_NOT_CONFIGURED")
		return
	}
	m, err := mail.NewSMTP(mail.Config{Host: s.Cfg.SMTPHost, Port: s.Cfg.SMTPPort, Username: s.Cfg.SMTPUsername,
		Password: s.Cfg.SMTPPassword, From: s.Cfg.SMTPFrom})
	if err != nil || m == nil {
		s.Log.Warn("SMTP misconfigured; email is not configured", "err", err)
		return
	}
	s.Mailer = m
}

// ---------- middleware ----------

func (s *Server) requestLog() gin.HandlerFunc {
	return func(c *gin.Context) {
		start := time.Now()
		rid := uuid.NewString()
		c.Header("X-Request-ID", rid)
		c.Next()
		path := c.FullPath()
		if path == "" {
			path = "unmatched"
		}
		s.Log.Info("http", "rid", rid, "method", c.Request.Method, "route", path, "status", c.Writer.Status(),
			"ms", time.Since(start).Milliseconds())
	}
}

func securityHeaders() gin.HandlerFunc {
	return func(c *gin.Context) {
		h := c.Writer.Header()
		h.Set("X-Content-Type-Options", "nosniff")
		h.Set("X-Frame-Options", "DENY")
		h.Set("Referrer-Policy", "no-referrer")
		c.Next()
	}
}

func (s *Server) cors() gin.HandlerFunc {
	allowed := map[string]bool{}
	for _, o := range s.Cfg.CORSOrigins {
		allowed[o] = true
	}
	return func(c *gin.Context) {
		if o := c.GetHeader("Origin"); o != "" && allowed[o] {
			h := c.Writer.Header()
			h.Set("Access-Control-Allow-Origin", o)
			h.Set("Vary", "Origin")
			h.Set("Access-Control-Allow-Methods", "GET,POST,PUT,PATCH,DELETE,OPTIONS")
			h.Set("Access-Control-Allow-Headers", "Authorization,Content-Type")
			h.Set("Access-Control-Max-Age", "600")
		}
		if c.Request.Method == http.MethodOptions {
			c.AbortWithStatus(http.StatusNoContent)
			return
		}
		c.Next()
	}
}

func bodyLimit() gin.HandlerFunc {
	return func(c *gin.Context) {
		limit := int64(1 << 20)
		if strings.HasPrefix(c.ContentType(), "multipart/") {
			limit = 52 << 20
		}
		c.Request.Body = http.MaxBytesReader(c.Writer, c.Request.Body, limit)
		c.Next()
	}
}

// clientKey identifies the caller for rate limiting. The BFF may forward the browser's IP, but it is
// trusted only with the shared secret; otherwise the TCP peer address is used (review F-05).
func (s *Server) clientKey(c *gin.Context) string {
	if sec := s.Cfg.BFFSharedSecret; sec != "" {
		if k := c.GetHeader("X-TT-BFF-Key"); k != "" && subtle.ConstantTimeCompare([]byte(k), []byte(sec)) == 1 {
			if ip := net.ParseIP(c.GetHeader("X-TT-Client-IP")); ip != nil {
				return "bff:" + ip.String()
			}
		}
	}
	ip, _, err := net.SplitHostPort(c.Request.RemoteAddr)
	if err != nil {
		return c.Request.RemoteAddr
	}
	return ip
}

// ipLimiter is an in-memory token-bucket limiter keyed per client. State is per replica.
type ipLimiter struct {
	mu    sync.Mutex
	r     rate.Limit
	b     int
	key   func(*gin.Context) string
	peers map[string]*rate.Limiter
	last  time.Time
}

func newLimiter(r rate.Limit, b int, key func(*gin.Context) string) *ipLimiter {
	return &ipLimiter{r: r, b: b, key: key, peers: map[string]*rate.Limiter{}, last: time.Now()}
}

func (l *ipLimiter) get(k string) *rate.Limiter {
	l.mu.Lock()
	defer l.mu.Unlock()
	if time.Since(l.last) > 30*time.Minute {
		l.peers, l.last = map[string]*rate.Limiter{}, time.Now()
	}
	lim, ok := l.peers[k]
	if !ok {
		lim = rate.NewLimiter(l.r, l.b)
		l.peers[k] = lim
	}
	return lim
}

// Exhausted reports whether key has no tokens left (does not consume).
func (l *ipLimiter) Exhausted(k string) bool { return l.get(k).Tokens() < 1 }

// Consume takes one token for key.
func (l *ipLimiter) Consume(k string) { l.get(k).Allow() }

func (l *ipLimiter) middleware() gin.HandlerFunc {
	return func(c *gin.Context) {
		if !l.get(l.key(c)).Allow() {
			c.Header("Retry-After", "10")
			httpx.Fail(c, httpx.E(429, "RATE_LIMITED", "Terlalu banyak permintaan, coba lagi nanti"))
			return
		}
		c.Next()
	}
}

// ---------- helpers ----------

func idParam(c *gin.Context, name string) (uuid.UUID, error) {
	id, err := uuid.Parse(c.Param(name))
	if err != nil {
		return uuid.Nil, httpx.NotFound("Data")
	}
	return id, nil
}

func me(c *gin.Context) *auth.Principal { return auth.FromContext(c) }

func audit(ctx context.Context, q platform.Querier, actor uuid.UUID, action, targetType, targetID string, details map[string]any) error {
	if details == nil {
		details = map[string]any{}
	}
	b, _ := json.Marshal(details)
	_, err := q.Exec(ctx, `INSERT INTO administrative_audit_logs (actor_id, action, target_type, target_id, details) VALUES ($1,$2,$3,$4,$5)`,
		actor, action, targetType, targetID, b)
	return err
}

func (s *Server) settingInt(ctx context.Context, q platform.Querier, key string, def int) int {
	var v int
	if err := q.QueryRow(ctx, `SELECT (value #>> '{}')::int FROM platform_settings WHERE key=$1`, key).Scan(&v); err != nil {
		return def
	}
	return v
}

func (s *Server) settingBool(ctx context.Context, q platform.Querier, key string, def bool) bool {
	var v bool
	if err := q.QueryRow(ctx, `SELECT (value #>> '{}')::boolean FROM platform_settings WHERE key=$1`, key).Scan(&v); err != nil {
		return def
	}
	return v
}

func (s *Server) publicURL(key *string) *string {
	if key == nil || *key == "" || !platform.IsPublicKey(*key) {
		return nil
	}
	u := s.Cfg.PublicBaseURL + "/api/v1/files/" + *key
	return &u
}

type reasonReq struct {
	Reason string `json:"reason" binding:"required,min=3,max=1000"`
}

func (s *Server) ready(c *gin.Context) {
	ctx, cancel := context.WithTimeout(c.Request.Context(), 3*time.Second)
	defer cancel()
	out := gin.H{"postgres": "up", "redis": "down", "mongo": "down", "midtrans": "not_configured", "fcm": "not_configured", "email": "not_configured", "video": "not_configured"}
	status := 200
	if err := s.DB.Pool.Ping(ctx); err != nil {
		out["postgres"], status = "down", 503
	}
	if s.Cache.Ping(ctx) == nil {
		out["redis"] = "up"
	}
	if s.Learning != nil && s.Learning.Ping(ctx) == nil {
		out["mongo"] = "up"
	}
	if s.Pay != nil && s.Pay.Configured() {
		out["midtrans"] = "configured"
	}
	if s.Pusher != nil && s.Pusher.Configured() {
		out["fcm"] = "configured"
	}
	if s.emailConfigured() {
		out["email"] = "configured"
	}
	if s.videoConfigured() {
		out["video"] = "configured"
	}
	out["cache_stats"] = gin.H{"hits": s.Cache.Stats.Hits.Load(), "misses": s.Cache.Stats.Misses.Load(), "errors": s.Cache.Stats.Errors.Load()}
	c.JSON(status, out)
}
