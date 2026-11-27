# ADR 0011: Admin-managed age groups and parent guidance fields on materials and learning content

Status: accepted (2026-11-16, human decision R1 in TT-005). R1 approved "Option A" of the O9 proposal, so O9 is resolved through R1. Refined the same day by Q1 (profile ages 0–7), Q2 (show all matching groups) and G1 (age-group boundaries).

## Context
- Teachers organise materials by age group and learning objectives, and give parents teaching instructions and practical activities.
- Admins manage age groups.
- Parents pick materials that fit their child: a child profile exists for estimated ages 0–7 (ADR 0007, Q1), and the product's learning content targets 3–6.
- All learning is guided by the parent (D4).

Today materials have none of these fields, and no age-group concept exists (TT-004 audit §6, §8).

## Decision (approved Option A)

**Age groups**
- An admin-managed PostgreSQL table `age_groups`. Each group can be deactivated instead of deleted when in use.
- **Boundaries (G1).** An Admin may create a group with `min_age` and `max_age`:
  - both are whole years, each within **0–7 inclusive**;
  - `min_age ≤ max_age`;
  - overlapping groups are allowed (consistent with Q2).
- The initial seed is **only** 3–4, 4–5 and 5–6 years (G1). No groups are created automatically for ages 0–2 or 7.
- **Materials ↔ age groups** is a many-to-many link table `material_age_groups`. One material may have several age groups.

**Matching a child to age groups (R1, Q1, Q2)**
- Child profiles store **no** age-group link.
- Matching uses the child's estimated age (current calendar year − birth year, ADR 0007). The app shows **all** configured groups that match, never only one. For example, an estimated age of 4 matches both 3–4 and 4–5.
- Profiles for estimated ages 0–2 and 7 are allowed, but no initial group covers them, and no groups are created automatically. Until an Admin configures a suitable group within 0–7, such a child may have no age-group-specific materials. If no group matches, the app may tell the parent that age-specific materials are not available yet for that age (G1). No materials for ages 0–2 or 7 exist today.

**Material fields**

| Field | Shape |
|---|---|
| `learning_objectives` | 1–10 items |
| `parent_instructions` | text |
| `material_activities` | separate table, 0–20 activities per material; each has a title, instructions, a duration, household items and a sort order |
| `learning_focus` | one or more of `NUMBER`, `LETTER`, `VOCABULARY`, `OBJECT` |

**Learning content.** `learning_contents` gets `teaching_instructions` and `activity_suggestion`, so admin-curated numbers, letters, vocabulary and objects also carry parent guidance.

## Reason
- A shared, admin-managed list keeps age labels consistent across teachers.
- Many-to-many covers materials that suit more than one group.
- Computing a child's groups avoids stale data as the child grows. Showing all matching groups avoids hiding suitable materials because the age is only an estimate.
- The guidance fields turn materials and content into instructions the parent can follow, as D4 requires.

## Consequences
- **Target state; implementation pending in later tasks.**
  - The material fields and age groups belong to TT-008.
  - The learning-content fields are implemented in their relevant later task, not now.
  - No table, column or endpoint exists yet.
  - Exact types, length limits, required-on-submit rules, endpoints and caching are specified in the implementation task, starting from the proposal kept as history in `.collaboration/tasks/TT-005-concept-rules-and-docs.md`.
- The schema change needs a new migration; applied migrations are never edited.
- The boundary range is decided by G1 (2026-11-16): `min_age` and `max_age` within 0–7, with `min_age ≤ max_age`. It replaces the 3–6 constraint suggested in the O9 proposal.
