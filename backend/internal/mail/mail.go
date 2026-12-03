// Package mail sends transactional email through a configurable SMTP provider (TT-034).
//
// No provider is hard-coded: Gmail (app password), Resend SMTP, SendGrid SMTP and others work with
// SMTP_HOST, SMTP_PORT, SMTP_USERNAME, SMTP_PASSWORD and SMTP_FROM. Port 465 uses implicit TLS; any
// other port must offer STARTTLS, otherwise the message is not sent (credentials and content never
// travel in plain text). AUTH PLAIN is used only over TLS.
//
// Nothing in this package logs a message body, a recipient, a code or a credential.
package mail

import (
	"bytes"
	"context"
	"crypto/rand"
	"crypto/tls"
	"encoding/base64"
	"encoding/hex"
	"errors"
	"fmt"
	"mime"
	"net"
	"net/mail"
	"net/smtp"
	"strconv"
	"strings"
	"time"
)

// Message is one email with a plain-text and an HTML alternative.
type Message struct {
	To      string // a single address
	Subject string
	Text    string
	HTML    string
}

// Sender delivers messages. Implementations must not log message content.
type Sender interface {
	Configured() bool
	Send(ctx context.Context, m Message) error
}

// Config holds the SMTP settings (already validated by internal/config).
type Config struct {
	Host     string
	Port     int
	Username string
	Password string
	From     string
	// Timeout bounds one whole delivery (dial, TLS, AUTH, DATA). Default 20 s.
	Timeout time.Duration
}

// SMTP is a Sender using the Go standard library net/smtp.
type SMTP struct {
	cfg  Config
	from *mail.Address
	// tlsConfig overrides the TLS settings (tests only); nil means the system roots and Host.
	tlsConfig *tls.Config
	// forceImplicitTLS selects implicit TLS on a non-465 port (tests only).
	forceImplicitTLS bool
}

// NewSMTP returns (nil, nil) when cfg.Host is empty (email not configured).
func NewSMTP(cfg Config) (*SMTP, error) {
	if cfg.Host == "" {
		return nil, nil
	}
	if cfg.Port <= 0 || cfg.Port > 65535 {
		return nil, errors.New("mail: invalid SMTP port")
	}
	from, err := mail.ParseAddress(cfg.From)
	if err != nil || strings.ContainsAny(cfg.From, "\r\n") {
		return nil, errors.New("mail: invalid SMTP_FROM address")
	}
	if (cfg.Username == "") != (cfg.Password == "") {
		return nil, errors.New("mail: SMTP username and password must be set together")
	}
	if cfg.Timeout <= 0 {
		cfg.Timeout = 20 * time.Second
	}
	return &SMTP{cfg: cfg, from: from}, nil
}

// Configured reports whether the sender can deliver.
func (s *SMTP) Configured() bool { return s != nil && s.cfg.Host != "" }

// ErrNoTLS means the server offered no STARTTLS on a non-465 port; nothing was sent.
var ErrNoTLS = errors.New("mail: SMTP server does not offer STARTTLS; refusing to send without TLS")

// Send delivers m. The context deadline (or the configured timeout, whichever is earlier) bounds the
// whole exchange; cancelling the context closes the connection.
func (s *SMTP) Send(ctx context.Context, m Message) error {
	if !s.Configured() {
		return errors.New("mail: not configured")
	}
	to, err := mail.ParseAddress(m.To)
	if err != nil || strings.ContainsAny(m.To, "\r\n") {
		return errors.New("mail: invalid recipient address")
	}
	body, err := buildMessage(s.from, to, m, time.Now())
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(ctx, s.cfg.Timeout)
	defer cancel()

	addr := net.JoinHostPort(s.cfg.Host, strconv.Itoa(s.cfg.Port))
	tlsCfg := s.tlsConfig
	if tlsCfg == nil {
		tlsCfg = &tls.Config{ServerName: s.cfg.Host, MinVersion: tls.VersionTLS12}
	}
	var d net.Dialer
	conn, err := d.DialContext(ctx, "tcp", addr)
	if err != nil {
		return fmt.Errorf("mail: dial: %w", err)
	}
	if dl, ok := ctx.Deadline(); ok {
		_ = conn.SetDeadline(dl)
	}
	stop := context.AfterFunc(ctx, func() { _ = conn.Close() })
	defer stop()
	implicitTLS := s.cfg.Port == 465 || s.forceImplicitTLS
	if implicitTLS {
		tc := tls.Client(conn, tlsCfg)
		if err := tc.HandshakeContext(ctx); err != nil {
			_ = conn.Close()
			return fmt.Errorf("mail: tls handshake: %w", err)
		}
		conn = tc
	}
	c, err := smtp.NewClient(conn, s.cfg.Host)
	if err != nil {
		_ = conn.Close()
		return fmt.Errorf("mail: smtp greeting: %w", err)
	}
	defer c.Close()
	if err := c.Hello("localhost"); err != nil {
		return fmt.Errorf("mail: ehlo: %w", err)
	}
	if !implicitTLS {
		if ok, _ := c.Extension("STARTTLS"); !ok {
			return ErrNoTLS
		}
		if err := c.StartTLS(tlsCfg); err != nil {
			return fmt.Errorf("mail: starttls: %w", err)
		}
	}
	if s.cfg.Username != "" {
		// TLS is established above, so smtp.PlainAuth accepts the connection; it refuses plain text.
		if err := c.Auth(smtp.PlainAuth("", s.cfg.Username, s.cfg.Password, s.cfg.Host)); err != nil {
			return fmt.Errorf("mail: auth: %w", sanitize(err))
		}
	}
	if err := c.Mail(s.from.Address); err != nil {
		return fmt.Errorf("mail: MAIL FROM: %w", sanitize(err))
	}
	if err := c.Rcpt(to.Address); err != nil {
		return fmt.Errorf("mail: RCPT TO rejected: %w", sanitize(err))
	}
	w, err := c.Data()
	if err != nil {
		return fmt.Errorf("mail: DATA: %w", sanitize(err))
	}
	if _, err := w.Write(body); err != nil {
		_ = w.Close()
		return fmt.Errorf("mail: write: %w", err)
	}
	if err := w.Close(); err != nil {
		return fmt.Errorf("mail: DATA rejected: %w", sanitize(err))
	}
	_ = c.Quit()
	return nil
}

// sanitize keeps only the SMTP status code of a server reply, so that errors (which may be logged)
// never carry server text that could echo an address or other personal data.
func sanitize(err error) error {
	msg := err.Error()
	if len(msg) >= 3 {
		if _, convErr := strconv.Atoi(msg[:3]); convErr == nil {
			return errors.New("smtp status " + msg[:3])
		}
	}
	return errors.New("smtp error")
}

// buildMessage renders a multipart/alternative RFC 5322 message with CRLF line endings.
func buildMessage(from, to *mail.Address, m Message, now time.Time) ([]byte, error) {
	if strings.ContainsAny(m.Subject, "\r\n") {
		return nil, errors.New("mail: subject must be one line")
	}
	var idb [12]byte
	if _, err := rand.Read(idb[:]); err != nil {
		return nil, err
	}
	boundary := "tt-" + hex.EncodeToString(idb[:])
	domain := "temantumbuh.local"
	if at := strings.LastIndex(from.Address, "@"); at >= 0 {
		domain = from.Address[at+1:]
	}
	var b bytes.Buffer
	h := func(k, v string) { b.WriteString(k + ": " + v + "\r\n") }
	h("From", from.String())
	h("To", to.String())
	h("Subject", mime.QEncoding.Encode("utf-8", m.Subject))
	h("Date", now.UTC().Format(time.RFC1123Z))
	h("Message-ID", "<"+hex.EncodeToString(idb[:])+"@"+domain+">")
	h("MIME-Version", "1.0")
	h("Auto-Submitted", "auto-generated")
	h("Content-Type", `multipart/alternative; boundary="`+boundary+`"`)
	b.WriteString("\r\n")
	part := func(ctype, content string) {
		b.WriteString("--" + boundary + "\r\n")
		b.WriteString("Content-Type: " + ctype + "; charset=utf-8\r\n")
		b.WriteString("Content-Transfer-Encoding: base64\r\n\r\n")
		enc := base64.StdEncoding.EncodeToString([]byte(content))
		for len(enc) > 76 {
			b.WriteString(enc[:76] + "\r\n")
			enc = enc[76:]
		}
		b.WriteString(enc + "\r\n")
	}
	part("text/plain", m.Text)
	if m.HTML != "" {
		part("text/html", m.HTML)
	}
	b.WriteString("--" + boundary + "--\r\n")
	return b.Bytes(), nil
}
