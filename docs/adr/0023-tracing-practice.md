# ADR 0023: Tracing practice ("Menggambar Ajaib"): the child draws on screen, scored by geometry

Status: accepted (2026-12-08, human approval in TT-037). Refines the product rule "the child does not operate the app" (`CLAUDE.md`). Does not change the AI scope of ADR 0008 and ADR 0022.

## Context
The human asked for a tracing activity:
- the child follows dashed lines with a finger to form a picture;
- the app evaluates the result;
- difficulty adapts to the child.

The pasted idea named "AI" for the evaluation. Two product rules apply. The child does not operate the phone. AI features are limited to object detection and the pose game.

## Decision
- **The child may draw on a practice screen.** The parent opens the app, picks the activity and stays nearby. The child only draws on the tracing canvas and never navigates, buys or changes settings. The screen says so.
- **Evaluation is geometry, not an AI model.** Every figure is an ordered set of vector strokes in a unit square. It is resampled every 0.01, and the finger ink is compared with it (`domain/tracing/Tracing.kt`):
  - **coverage:** share of guide samples with ink within the tolerance;
  - **accuracy:** share of ink within 1.5× the tolerance of the guide;
  - **direction** (level 3+): share of forward steps along each stroke. It is lenient: 90% forward counts as full, and closed shapes may go either way;
  - **stroke order** (level 4+): share of stroke pairs drawn in order.

  The total is weighted by level. Stars: 3 at ≥ 85, 2 at ≥ 65, 1 for trying. No model, dataset or download is involved. Free-drawing recognition with a model would need a new decision and ADR.
- **Levels (amended 2026-12-08, TT-039): 5 levels, each with its own content.**

  | Level | Content | Guide | Tolerance | Judged |
  |---|---|---|---|---|
  | 1 | Lines (6) | thick dashes, ink pulled to the line | 0.09 | coverage, accuracy |
  | 2 | Shapes (5) | dashes | 0.075 | coverage, accuracy |
  | 3 | Numbers 0–9 | dashes | 0.065 | + direction |
  | 4 | Letters A–Z | sparse dashes | 0.06 | + direction, stroke order |
  | 5 | Pictures (6: house, sun, fish, apple, flower, boat) | dashes | 0.06 | + stroke order (pictures are closed, so direction is free) |

  A level opens after 6 stars in the previous level; the parent can open all levels. ~~Help mode~~ (removed 2026-12-08, TT-041, on the human's request: the parent saw no use in it). After 2 tries below 50 (level 2 and up) the result suggests practising the easier previous level instead. An average of ≥ 85 over the last 3 tries suggests the next level. Scoring always uses the real finger positions. This replaces the earlier per-category levels 1–5 and the interim 10-level ladder of TT-038.
- **Content:** 6 lines, 5 shapes, numbers 0–9, capital letters A–Z and 6 multi-stroke pictures (53 figures). These are original vectors following the common school stroke order. Finishing turns the guide into a coloured drawing with sparkles and a spoken line ("Wah, kamu menggambar lingkaran!").
- **Data:** the last 5 scores per level, the "open all levels" switch and the best stars per figure are kept in app-private preferences on the device. Nothing is sent to the backend, and no drawing is stored.

## Consequences
- No backend, API, schema, web or dependency change. Works offline.
- Progress is per device, not per child profile. Moving it to the backend or per profile needs a later task (and the ADR 0007 rules).
- Tolerances and weights are starting values to tune after manual QA on phones and tablets.
