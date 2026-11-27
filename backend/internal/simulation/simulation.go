// Package simulation provides the AI-simulation interfaces. No model or AI API is used: results
// are derived deterministically from the label the parent selects in Demo Mode. A real model can
// later implement the same interfaces using Input.Image.
package simulation

import (
	"context"
	"errors"
	"strconv"
)

const (
	Mode       = "SIMULATED"
	Disclaimer = "Hasil ini adalah simulasi, bukan prediksi AI sungguhan."
	KindGesture = "GESTURE"
	KindObject  = "OBJECT"
)

var ErrUnknownLabel = errors.New("label simulasi tidak dikenal")

// Input to a recognizer. Image is unused in simulation mode and must not be persisted.
type Input struct {
	SelectedLabel string
	Image         []byte
}

type Result struct {
	Mode        string `json:"mode"`
	Kind        string `json:"kind"`
	Label       string `json:"label"`
	FingerCount *int   `json:"finger_count,omitempty"`
}

type GestureRecognizer interface {
	Recognize(ctx context.Context, in Input) (Result, error)
}

type ObjectRecognizer interface {
	Recognize(ctx context.Context, in Input) (Result, error)
}

// SimulatedGesture accepts finger counts "0".."5" that are active in the label catalog.
type SimulatedGesture struct{ Allowed map[string]bool }

func (s SimulatedGesture) Recognize(_ context.Context, in Input) (Result, error) {
	n, err := strconv.Atoi(in.SelectedLabel)
	if err != nil || n < 0 || n > 5 || !s.Allowed[in.SelectedLabel] {
		return Result{}, ErrUnknownLabel
	}
	return Result{Mode: Mode, Kind: KindGesture, Label: in.SelectedLabel, FingerCount: &n}, nil
}

// SimulatedObject accepts labels configured by Admin (e.g. apple, car, ball, cat, elephant).
type SimulatedObject struct{ Allowed map[string]bool }

func (s SimulatedObject) Recognize(_ context.Context, in Input) (Result, error) {
	if !s.Allowed[in.SelectedLabel] {
		return Result{}, ErrUnknownLabel
	}
	return Result{Mode: Mode, Kind: KindObject, Label: in.SelectedLabel}, nil
}
