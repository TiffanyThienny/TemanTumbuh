package app

import (
	"bytes"
	"errors"
	"io"
	"mime"
	"net/http"
	"path/filepath"
	"strconv"
	"strings"

	"github.com/gabriel-vasile/mimetype"
	"github.com/gin-gonic/gin"

	"github.com/temantumbuh/backend/internal/httpx"
	"github.com/temantumbuh/backend/internal/platform"
)

// uploadSpec lists allowed sniffed MIME types (→ stored extension) and the size limit.
type uploadSpec struct {
	allowed map[string]string
	max     int64
}

var (
	imageTypes = map[string]string{"image/jpeg": "jpg", "image/png": "png", "image/webp": "webp"}
	docTypes   = map[string]string{"application/pdf": "pdf", "image/jpeg": "jpg", "image/png": "png"}
	mainTypes  = map[string]string{"application/pdf": "pdf", "video/mp4": "mp4", "audio/mpeg": "mp3", "image/jpeg": "jpg", "image/png": "png"}

	specPhoto    = uploadSpec{imageTypes, 2 << 20}
	specDocument = uploadSpec{docTypes, 5 << 20}
	specCover    = uploadSpec{imageTypes, 2 << 20}
	specPreview  = uploadSpec{mainTypes, 10 << 20}
	specMain     = uploadSpec{mainTypes, 50 << 20}
)

type savedFile struct {
	Key, Mime, OriginalName string
	Size                    int64
}

// saveUpload validates by size and sniffed content (not the client-declared type or extension)
// and stores the file under a random key, so user-supplied names never reach the filesystem.
func (s *Server) saveUpload(c *gin.Context, field, area string, spec uploadSpec) (*savedFile, error) {
	fh, err := c.FormFile(field)
	if err != nil {
		var mbe *http.MaxBytesError
		if errors.As(err, &mbe) {
			return nil, httpx.E(413, "FILE_TOO_LARGE", "Ukuran file melebihi batas")
		}
		return nil, httpx.Field(field, "file wajib diunggah")
	}
	if fh.Size <= 0 {
		return nil, httpx.Field(field, "file kosong")
	}
	if fh.Size > spec.max {
		return nil, httpx.E(413, "FILE_TOO_LARGE", "Ukuran file maksimal "+strconv.FormatInt(spec.max>>20, 10)+" MB")
	}
	f, err := fh.Open()
	if err != nil {
		return nil, err
	}
	defer f.Close()
	head := make([]byte, 3072)
	n, err := io.ReadFull(f, head)
	if err != nil && !errors.Is(err, io.ErrUnexpectedEOF) && !errors.Is(err, io.EOF) {
		return nil, err
	}
	head = head[:n]
	mt := mimetype.Detect(head).String()
	mt, _, _ = mime.ParseMediaType(mt)
	ext, ok := spec.allowed[mt]
	if !ok {
		return nil, httpx.E(415, "UNSUPPORTED_FILE_TYPE", "Tipe file tidak didukung")
	}
	key, size, err := s.Storage.Put(c.Request.Context(), area, ext, io.MultiReader(bytes.NewReader(head), f))
	if err != nil {
		return nil, err
	}
	name := filepath.Base(strings.ReplaceAll(fh.Filename, "\\", "/"))
	if len(name) > 200 {
		name = name[:200]
	}
	return &savedFile{Key: key, Mime: mt, OriginalName: name, Size: size}, nil
}

// streamFile sends a stored file. Private files are always sent with no-store caching.
func (s *Server) streamFile(c *gin.Context, key, mimeType, downloadName string, inline bool) {
	rc, err := s.Storage.Open(c.Request.Context(), key)
	if err != nil {
		httpx.Fail(c, httpx.NotFound("File"))
		return
	}
	defer rc.Close()
	disp := "attachment"
	if inline {
		disp = "inline"
	}
	h := c.Writer.Header()
	h.Set("Content-Type", mimeType)
	h.Set("Content-Disposition", mime.FormatMediaType(disp, map[string]string{"filename": downloadName}))
	// Uploaded content is never allowed to script our origin (review F-07).
	h.Set("Content-Security-Policy", "sandbox; default-src 'none'; img-src 'self' data:; media-src 'self'; style-src 'unsafe-inline'")
	if platform.IsPublicKey(key) {
		h.Set("Cache-Control", "public, max-age=86400")
	} else {
		h.Set("Cache-Control", "private, no-store")
		h.Set("Cross-Origin-Resource-Policy", "same-origin")
	}
	c.Status(http.StatusOK)
	_, _ = io.Copy(c.Writer, rc)
}

func (s *Server) publicFile(c *gin.Context) {
	key := "public/" + c.Param("name")
	if !platform.ValidKey(key) {
		httpx.Fail(c, httpx.NotFound("File"))
		return
	}
	ext := strings.TrimPrefix(filepath.Ext(key), ".")
	ct := map[string]string{"jpg": "image/jpeg", "png": "image/png", "webp": "image/webp"}[ext]
	if ct == "" {
		httpx.Fail(c, httpx.NotFound("File"))
		return
	}
	s.streamFile(c, key, ct, c.Param("name"), true)
}
