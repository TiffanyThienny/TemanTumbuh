// Package httpx provides the JSON envelope, error model, binding, and pagination helpers.
package httpx

import (
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"reflect"
	"strconv"
	"strings"

	"github.com/gin-gonic/gin"
	"github.com/gin-gonic/gin/binding"
	"github.com/go-playground/validator/v10"
)

// Error is an API error rendered as {"error":{code,message,details}}.
type Error struct {
	Status  int               `json:"-"`
	Code    string            `json:"code"`
	Message string            `json:"message"`
	Details map[string]string `json:"details,omitempty"`
}

func (e *Error) Error() string { return e.Code + ": " + e.Message }

func E(status int, code, msg string) *Error { return &Error{Status: status, Code: code, Message: msg} }

func BadRequest(msg string) *Error { return E(http.StatusBadRequest, "BAD_REQUEST", msg) }
func Unauthenticated(msg string) *Error {
	return E(http.StatusUnauthorized, "UNAUTHENTICATED", msg)
}
func Forbidden(msg string) *Error           { return E(http.StatusForbidden, "FORBIDDEN", msg) }
func ForbiddenCode(code, msg string) *Error { return E(http.StatusForbidden, code, msg) }
func NotFound(what string) *Error           { return E(http.StatusNotFound, "NOT_FOUND", what+" tidak ditemukan") }
func Conflict(code, msg string) *Error      { return E(http.StatusConflict, code, msg) }
func Validation(details map[string]string) *Error {
	return &Error{Status: http.StatusUnprocessableEntity, Code: "VALIDATION_ERROR", Message: "Data tidak valid", Details: details}
}
func Field(field, reason string) *Error { return Validation(map[string]string{field: reason}) }
func Unavailable(msg string) *Error     { return E(http.StatusServiceUnavailable, "SERVICE_UNAVAILABLE", msg) }

// Fail renders err. Unknown errors become 500 and are logged without request bodies.
func Fail(c *gin.Context, err error) {
	var ae *Error
	if errors.As(err, &ae) {
		c.AbortWithStatusJSON(ae.Status, gin.H{"error": ae})
		return
	}
	slog.Error("internal error", "method", c.Request.Method, "path", c.FullPath(), "err", err)
	c.AbortWithStatusJSON(http.StatusInternalServerError, gin.H{"error": E(500, "INTERNAL", "Terjadi kesalahan pada server")})
}

func OK(c *gin.Context, data any)      { c.JSON(http.StatusOK, gin.H{"data": data}) }
func Created(c *gin.Context, data any) { c.JSON(http.StatusCreated, gin.H{"data": data}) }
func NoContent(c *gin.Context)         { c.Status(http.StatusNoContent) }

// Page is the parsed pagination request.
type Page struct {
	Page int `json:"page"`
	Size int `json:"page_size"`
}

func (p Page) Offset() int { return (p.Page - 1) * p.Size }

func ParsePage(c *gin.Context) Page {
	p, _ := strconv.Atoi(c.DefaultQuery("page", "1"))
	s, _ := strconv.Atoi(c.DefaultQuery("page_size", "20"))
	if p < 1 {
		p = 1
	}
	if s < 1 {
		s = 20
	}
	if s > 100 {
		s = 100
	}
	return Page{Page: p, Size: s}
}

func List(c *gin.Context, data any, p Page, total int) {
	if v := reflect.ValueOf(data); v.Kind() == reflect.Slice && v.IsNil() {
		data = []any{}
	}
	c.JSON(http.StatusOK, gin.H{"data": data, "meta": gin.H{"page": p.Page, "page_size": p.Size, "total": total}})
}

func init() {
	if v, ok := binding.Validator.Engine().(*validator.Validate); ok {
		v.RegisterTagNameFunc(func(f reflect.StructField) string {
			name := strings.SplitN(f.Tag.Get("json"), ",", 2)[0]
			if name == "-" || name == "" {
				return f.Name
			}
			return name
		})
	}
}

// Bind decodes JSON into dst and runs `binding` tag validation, returning a 422 with field details.
func Bind(c *gin.Context, dst any) error {
	if err := c.ShouldBindJSON(dst); err != nil {
		var ve validator.ValidationErrors
		if errors.As(err, &ve) {
			d := map[string]string{}
			for _, fe := range ve {
				d[fe.Field()] = describe(fe)
			}
			return Validation(d)
		}
		var se *json.SyntaxError
		var te *json.UnmarshalTypeError
		if errors.As(err, &te) {
			return Field(te.Field, "tipe data salah")
		}
		if errors.As(err, &se) || strings.Contains(err.Error(), "EOF") {
			return BadRequest("JSON tidak valid")
		}
		return BadRequest(err.Error())
	}
	return nil
}

func describe(fe validator.FieldError) string {
	switch fe.Tag() {
	case "required":
		return "wajib diisi"
	case "email":
		return "format email tidak valid"
	case "min":
		return fmt.Sprintf("minimal %s", fe.Param())
	case "max":
		return fmt.Sprintf("maksimal %s", fe.Param())
	case "oneof":
		return "harus salah satu dari: " + fe.Param()
	case "url", "http_url":
		return "URL tidak valid"
	case "uuid":
		return "ID tidak valid"
	case "gte":
		return "minimal " + fe.Param()
	case "lte":
		return "maksimal " + fe.Param()
	}
	return "tidak valid"
}
