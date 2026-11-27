# ADR 0007: Child learning profile under the Parent account; still exactly three roles

Status: accepted (2026-11-16, human decisions D1 and D2 in TT-005). It supersedes the child clause of ADR 0002 ("There is no child table, column, login, or profile"); the rest of ADR 0002 stays in force.

Refinements, all on 2026-11-16 (TT-005):
- O7, O8, O14;
- R1 (age groups), R4 (birth year), R5 (suspend and delete), R6 (older children);
- Q1 (creation age range), Q2 (matching age groups), Q3 (learning data after deletion), Q6 (Parent account deletion).

**O7 and R6 are partially superseded by Q1:**

| Rule | Superseded | Kept |
|---|---|---|
| O7 | Its 3–6 range as the profile limit is replaced by Q1's creation range of 0–7 | Nickname, birth year and learning needs; no photo |
| R6 | Its "older than 6" notice threshold is replaced by Q1's "8 or older" | Keep the profile, show a notice, do not block or delete it because of age |

The history of O7 and R6 is kept in `.collaboration/tasks/TT-005-concept-rules-and-docs.md`.

## Context
The revised concept serves parents of young children; the product's learning content targets ages 3–6. The parent is the only person using the apps. Children never hold or operate the phone. Parents need to prepare and track learning per child. ADR 0002 forbade any child data at all, which made per-child preparation impossible.

## Decision
- **Roles.** Exactly three roles remain: `PARENT`, `TEACHER`, `ADMIN`. This stays the `users.role` CHECK from ADR 0002. There is no fourth role and no child role.
- **What a profile is.** A child **learning profile** may exist, owned by exactly one Parent account. It is data that the parent manages, not a user:
  - no account, login, credentials, token or session;
  - no notification target;
  - never authorised on its own.

  Only the owning Parent can read or change a profile. The backend enforces ownership on every route, as for all parent resources (`CLAUDE.md` engineering rules).
- **Storage (O14).** Child profiles are stored in PostgreSQL, as Parent-owned business data, through a new migration.
- **Fields (O7, R4).** A profile holds only:
  - a nickname;
  - the **birth year**;
  - learning needs.

  It holds no photo, and it never stores or asks for a full date of birth or any other personal data that is not needed.
- **Estimated age (R4, Q1).** Estimated age = current calendar year − birth year. It is an **estimate, not an exact age**, and can be off by up to a year.
- **Creation range (Q1).** A Parent may create a profile only when the estimated age is between **0 and 7 years inclusive**. A new profile is refused when the estimated age is 8 or older.
- **Older profiles (Q1, R6 retained part).** When an existing profile's estimated age reaches 8 or older, the profile is kept and the app shows an appropriate notice. It is not blocked, suspended or deleted only because of the child's age.
- **Age groups (R1, Q1, Q2).**
  - A profile stores **no** link to an age group.
  - The matching age groups are computed from the estimated age, and **all** configured groups that match are shown ([ADR 0011](0011-age-groups-and-material-guidance.md)).
  - The initial groups are 3–4, 4–5 and 5–6. Profiles for estimated ages 0–2 and 7 are allowed even though no initial group covers them. No extra groups are created automatically.
  - If no configured group matches, there may be no age-group-specific materials for that child until an Admin configures a suitable group. No such materials exist today.
- **Learning sessions (O8).** A learning session may optionally be linked to one child profile. The backend must check that the child belongs to the authenticated Parent before it accepts the link. A session without a child link stays valid, as today.
- **Parent suspended (R5).** The child profiles are kept but cannot be accessed. Suspension already blocks every request of a suspended account (ADR 0002 principal reload).
- **Parent account deleted (R5, Q6: anonymise, not hard delete).** When a Parent requests account deletion:
  - the Parent can no longer log in;
  - the Parent's child profiles are deleted;
  - the Parent's personal information is removed or irreversibly anonymised, as far as the required transaction records allow;
  - transaction records needed for financial history, auditability and database integrity are kept (orders, payments, entitlements, subscriptions, refunds, commissions, audit logs) and are not hard-deleted because the account is deleted;
  - if a user row must remain to keep foreign keys valid, it is anonymised and can never be used to authenticate.
- **Learning data after deletion (Q3).** When a child profile or a Parent account is deleted:
  - learning-session records and learning events that could still identify or be linked to that child profile or Parent are deleted or irreversibly anonymised;
  - identifiable session history is never kept as orphaned records;
  - only genuinely anonymous aggregate learning statistics, which cannot reasonably be linked back to a child or Parent, may be retained. No such aggregates exist today, and none are designed here.

  The exact operation must respect the existing data placement and references: sessions and events live in MongoDB and reference PostgreSQL ids (`docs/database/data-placement.md`). Q3 covers learning data only. It never authorises deleting financial transaction records (Q6).

## Reason
Per-child preparation and records need some child data. Keeping it as a sub-resource of the Parent keeps the authorization model and the three-role constraint unchanged, and avoids any path where a child authenticates. Storing only the birth year keeps personal data minimal. Anonymising instead of hard-deleting the Parent keeps financial history and foreign keys intact, while personal and learning data are removed.

## Consequences
- **Target state; implementation pending in a later task (TT-007).** Today the code has no child profile (`backend/migrations/0001_init.up.sql:2` still says so, and applied migrations are never edited). A new migration and API are needed. Exact column names, types and validation are defined in TT-007, and so is how the session link is stored in MongoDB.
- **Current fact:** there is no way to delete a Parent account today, only suspend and activate. `orders.parent_id` references `users` without cascade (`backend/migrations/0001_init.up.sql:200`), so a hard delete of a Parent who has orders would be rejected by the database. Q6 (anonymise) fits that constraint. The account-deletion flow itself is not designed here and needs its own task.
- Privacy reviews (`tt-reviewer`) must now check child-profile data handling instead of checking that child data is absent.
