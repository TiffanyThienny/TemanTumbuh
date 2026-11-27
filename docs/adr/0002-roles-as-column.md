# ADR 0002: Three fixed roles as a constrained column; no child entity

Status: accepted (2026-10-22). **Partly superseded (2026-11-16):** the child clause ("There is no child table, column, login, or profile") is superseded by [ADR 0007](0007-child-learning-profile.md). A child learning profile under the Parent account is now allowed. The three-role column, the absence of a child login, and the rule that authorization is code all remain in force. The text below is kept unchanged as history.

Context: the product has exactly three roles (Parent, Teacher, Admin). The child is not a user.

Decision: `users.role` with `CHECK (role IN ('PARENT','TEACHER','ADMIN'))` instead of role/permission tables. Authorization is code (`auth.RequireRole` plus per-resource ownership checks). There is no child table, column, login, or profile. Learning activity belongs to the Parent account.

Consequences: simple, auditable checks. Finer Admin permissions (e.g. finance vs moderation) would need a permissions table later; tracked in the checklist as a limitation.
