package mail

import (
	"bufio"
	"context"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/base64"
	"errors"
	"math/big"
	"mime"
	"net"
	"net/mail"
	"strings"
	"sync"
	"testing"
	"time"
)

// testCert returns a self-signed certificate for 127.0.0.1 and a client config trusting it.
func testCert(t *testing.T) (tls.Certificate, *tls.Config) {
	t.Helper()
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	tmpl := &x509.Certificate{SerialNumber: big.NewInt(1), Subject: pkix.Name{CommonName: "127.0.0.1"},
		NotBefore: time.Now().Add(-time.Hour), NotAfter: time.Now().Add(time.Hour),
		IPAddresses: []net.IP{net.ParseIP("127.0.0.1")}, KeyUsage: x509.KeyUsageDigitalSignature,
		ExtKeyUsage: []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth}}
	der, err := x509.CreateCertificate(rand.Reader, tmpl, tmpl, &key.PublicKey, key)
	if err != nil {
		t.Fatal(err)
	}
	leaf, _ := x509.ParseCertificate(der)
	pool := x509.NewCertPool()
	pool.AddCert(leaf)
	return tls.Certificate{Certificate: [][]byte{der}, PrivateKey: key, Leaf: leaf},
		&tls.Config{RootCAs: pool, ServerName: "127.0.0.1", MinVersion: tls.VersionTLS12}
}

// fakeServer is a minimal SMTP server recording the commands and the DATA it receives.
type fakeServer struct {
	ln          net.Listener
	cert        tls.Certificate
	implicitTLS bool
	offerTLS    bool
	mu          sync.Mutex
	cmds        []string
	data        string
	authPlain   string
	authTLS     bool
	done        chan struct{}
}

func startFake(t *testing.T, implicitTLS, offerTLS bool) (*fakeServer, *tls.Config) {
	t.Helper()
	cert, clientCfg := testCert(t)
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	f := &fakeServer{ln: ln, cert: cert, implicitTLS: implicitTLS, offerTLS: offerTLS, done: make(chan struct{})}
	t.Cleanup(func() { _ = ln.Close() })
	go f.serve()
	return f, clientCfg
}

func (f *fakeServer) port() int { return f.ln.Addr().(*net.TCPAddr).Port }

func (f *fakeServer) serve() {
	defer close(f.done)
	conn, err := f.ln.Accept()
	if err != nil {
		return
	}
	defer conn.Close()
	_ = conn.SetDeadline(time.Now().Add(10 * time.Second))
	secure := false
	if f.implicitTLS {
		conn = tls.Server(conn, &tls.Config{Certificates: []tls.Certificate{f.cert}})
		secure = true
	}
	r, w := bufio.NewReader(conn), bufio.NewWriter(conn)
	reply := func(s string) { _, _ = w.WriteString(s + "\r\n"); _ = w.Flush() }
	reply("220 fake ESMTP")
	for {
		line, err := r.ReadString('\n')
		if err != nil {
			return
		}
		line = strings.TrimRight(line, "\r\n")
		verb := strings.ToUpper(strings.SplitN(line, " ", 2)[0])
		f.mu.Lock()
		f.cmds = append(f.cmds, verb)
		f.mu.Unlock()
		switch verb {
		case "EHLO":
			if f.offerTLS && !secure {
				reply("250-fake\r\n250-STARTTLS\r\n250 AUTH PLAIN")
			} else {
				reply("250-fake\r\n250 AUTH PLAIN")
			}
		case "STARTTLS":
			reply("220 go ahead")
			tc := tls.Server(conn, &tls.Config{Certificates: []tls.Certificate{f.cert}})
			if tc.Handshake() != nil {
				return
			}
			conn, secure = tc, true
			r, w = bufio.NewReader(conn), bufio.NewWriter(conn)
		case "AUTH":
			f.mu.Lock()
			parts := strings.SplitN(line, " ", 3)
			if len(parts) == 3 {
				dec, _ := base64.StdEncoding.DecodeString(parts[2])
				f.authPlain = string(dec)
			}
			f.authTLS = secure
			f.mu.Unlock()
			reply("235 ok")
		case "MAIL", "RCPT", "RSET", "NOOP":
			reply("250 ok")
		case "DATA":
			reply("354 send")
			var sb strings.Builder
			for {
				l, err := r.ReadString('\n')
				if err != nil {
					return
				}
				if l == ".\r\n" {
					break
				}
				sb.WriteString(l)
			}
			f.mu.Lock()
			f.data = sb.String()
			f.mu.Unlock()
			reply("250 queued")
		case "QUIT":
			reply("221 bye")
			return
		default:
			reply("502 unknown")
		}
	}
}

func newTestSMTP(t *testing.T, port int, clientCfg *tls.Config, user, pass string) *SMTP {
	t.Helper()
	s, err := NewSMTP(Config{Host: "127.0.0.1", Port: port, Username: user, Password: pass,
		From: "TemanTumbuh <no-reply@example.test>", Timeout: 5 * time.Second})
	if err != nil {
		t.Fatal(err)
	}
	s.tlsConfig = clientCfg
	return s
}

var testMsg = Message{To: "ortu@example.test", Subject: "Kode verifikasi – TemanTumbuh", Text: "Kode Anda: 123456", HTML: "<p>Kode Anda: <b>123456</b></p>"}

func TestNewSMTPNotConfigured(t *testing.T) {
	s, err := NewSMTP(Config{})
	if s != nil || err != nil || s.Configured() {
		t.Fatalf("empty host must mean not configured: %v %v", s, err)
	}
	if _, err := NewSMTP(Config{Host: "h", Port: 587, From: "bad"}); err == nil {
		t.Fatal("invalid From accepted")
	}
}

func TestSendSTARTTLSWithAuth(t *testing.T) {
	f, cc := startFake(t, false, true)
	s := newTestSMTP(t, f.port(), cc, "apikey", "s3cret")
	if err := s.Send(context.Background(), testMsg); err != nil {
		t.Fatal(err)
	}
	<-f.done
	f.mu.Lock()
	defer f.mu.Unlock()
	if !f.authTLS || f.authPlain != "\x00apikey\x00s3cret" {
		t.Fatalf("AUTH PLAIN not over TLS or wrong: tls=%v", f.authTLS)
	}
	if got := strings.Join(f.cmds, ","); !strings.HasPrefix(got, "EHLO,STARTTLS,EHLO,AUTH,MAIL,RCPT,DATA") {
		t.Fatalf("command order %s", got)
	}
	msg, err := mail.ReadMessage(strings.NewReader(f.data))
	if err != nil {
		t.Fatal(err)
	}
	if msg.Header.Get("To") != "<ortu@example.test>" || !strings.Contains(msg.Header.Get("Content-Type"), "multipart/alternative") {
		t.Fatalf("headers %v", msg.Header)
	}
	dec := new(mime.WordDecoder)
	if subj, _ := dec.DecodeHeader(msg.Header.Get("Subject")); subj != testMsg.Subject {
		t.Fatalf("subject %q", subj)
	}
	for _, want := range []string{base64.StdEncoding.EncodeToString([]byte(testMsg.Text)), "text/html"} {
		if !strings.Contains(f.data, want) {
			t.Fatalf("message lacks %q", want)
		}
	}
}

func TestSendImplicitTLS465Style(t *testing.T) {
	f, cc := startFake(t, true, false)
	s := newTestSMTP(t, f.port(), cc, "u", "p")
	s.cfg.Port = f.port()
	// Implicit TLS is selected by port 465; emulate it by forcing the mode on the random test port.
	s.forceImplicitTLS = true
	if err := s.Send(context.Background(), testMsg); err != nil {
		t.Fatal(err)
	}
	<-f.done
	f.mu.Lock()
	defer f.mu.Unlock()
	if !f.authTLS || f.data == "" {
		t.Fatal("implicit TLS delivery did not authenticate over TLS")
	}
}

func TestSendRefusesWithoutSTARTTLS(t *testing.T) {
	f, cc := startFake(t, false, false)
	s := newTestSMTP(t, f.port(), cc, "u", "p")
	if err := s.Send(context.Background(), testMsg); !errors.Is(err, ErrNoTLS) {
		t.Fatalf("want ErrNoTLS, got %v", err)
	}
	_ = f.ln.Close()
	f.mu.Lock()
	defer f.mu.Unlock()
	for _, c := range f.cmds {
		if c == "AUTH" || c == "MAIL" || c == "DATA" {
			t.Fatalf("sent %s without TLS", c)
		}
	}
}

func TestSendHonoursContextTimeout(t *testing.T) {
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer ln.Close()
	go func() { // accepts and never greets
		c, err := ln.Accept()
		if err == nil {
			time.Sleep(3 * time.Second)
			_ = c.Close()
		}
	}()
	s := newTestSMTP(t, ln.Addr().(*net.TCPAddr).Port, nil, "", "")
	ctx, cancel := context.WithTimeout(context.Background(), 300*time.Millisecond)
	defer cancel()
	start := time.Now()
	if err := s.Send(ctx, testMsg); err == nil {
		t.Fatal("send succeeded against a silent server")
	}
	if time.Since(start) > 2*time.Second {
		t.Fatalf("timeout not honoured: %v", time.Since(start))
	}
}

func TestBuildMessageRejectsHeaderInjection(t *testing.T) {
	s := newTestSMTP(t, 2525, nil, "", "")
	if err := s.Send(context.Background(), Message{To: "a@example.test\r\nBcc: x@example.test", Subject: "x", Text: "x"}); err == nil {
		t.Fatal("recipient with CRLF accepted")
	}
	if err := s.Send(context.Background(), Message{To: "a@example.test", Subject: "x\r\nBcc: x@example.test", Text: "x"}); err == nil {
		t.Fatal("subject with CRLF accepted")
	}
}

func TestSanitizeDropsServerText(t *testing.T) {
	if got := sanitize(errors.New("550 5.1.1 <ortu@example.test> unknown user")).Error(); got != "smtp status 550" || strings.Contains(got, "@") {
		t.Fatalf("sanitize leaked: %q", got)
	}
}
