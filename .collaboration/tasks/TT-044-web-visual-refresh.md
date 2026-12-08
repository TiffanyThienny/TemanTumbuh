# TT-044: Web visual refresh (Teacher dashboard and Admin panel)

- **Status:** IN_REVIEW
- **Assigned:** main session (tt-web rules)
- **Created:** 2026-12-08

## Objective
The human (2026-12-08): "Benerin all tampilan web e ben bagus menarik". Make the Teacher and Admin web look attractive and consistent, without changing behaviour, data or the API.

## Scope
- Shared components (so every page improves):
  - sidebar, header, page header, card, stat card, table;
  - new `HeroBanner` and `SectionTitle`.
- Both dashboards.
- Readable admin activity labels.
- Category label de-duplication.

The landing and login pages were already in the new style (TT-040) and were not changed.

## Files changed (web only)
- `web/src/components/shell/app-shell.tsx`: deep-forest sidebar, compact menu that fits a laptop screen, light header.
- `web/src/components/ui/nav-item.tsx`: `dark` style for the sidebar; the drawer keeps the light style.
- `web/src/components/ui/brand.tsx`: `tone="light"`.
- `web/src/components/ui/layout.tsx`:
  - `PageHeader` and `Card` restyled;
  - `StatCard` icon tiles in 5 tones, picked by icon by default;
  - new `HeroBanner` and `SectionTitle`.
- `web/src/components/ui/table.tsx`: bordered card, sage header row, hover tint.
- `web/src/lib/status.ts`: `auditActionLabel`, `auditActionTone`, `AUDIT_TARGET_LABELS`, `categoryWithType`.
- Dashboards: `web/src/app/teacher/dashboard/page.tsx` and `web/src/app/admin/dashboard/page.tsx`:
  - hero banner;
  - queue cards that highlight pending work;
  - activity lists with readable labels and coloured dots (the dot is never the only signal).
- Materials pages: `web/src/app/admin/materials/page.tsx` and `web/src/app/teacher/materials/page.tsx` ("Lembar Kerja · Lembar Kerja" → "Lembar Kerja").

## Revision 2026-12-08 ("jangan ijo banget")
The human found the first version too green. Changes:
- The sidebar is light again (surface, border). The active item is a soft mustard pill with a thin Forest Green bar.
- The welcome banner is a cream card with soft mustard, terracotta and sage circles (wide screens only).
- Table headers are warm beige.
- Green stays only on primary buttons, links and some stat icons.
- The sidebar alias tokens were removed again: no theme token changes remain in this task.

## QA setup (local demo only)
To look at the logged-in pages, two QA accounts were added to `temantumbuh_demo`, with the human's approval (2026-12-08):
- `qa.admin@demo.temantumbuh.local` (Admin), created with `seed admin`;
- `qa.teacher@demo.temantumbuh.local` (Teacher), registered through the API and approved by the QA admin.

Their password is random and is kept only in the session scratchpad (`qa-login.txt`); it was never printed. Nothing else in the demo data was changed. The approval and the AI-trial entries appear in the audit log.

## Verification
- `npx tsc --noEmit`: OK.
- `npm run lint`: 0 errors, 1 old warning (`material-form.tsx` `step` unused, not from this task).
- `npx vitest run`: 228 tests passed.
- Screenshots before and after of all 8 Teacher and 13 Admin pages at 1366 px, plus phone width 390 px: no console errors. Things checked:
  - the full Admin menu fits at 860 px height;
  - the banner decoration is hidden below `lg` so it never sits behind text.

## Open
- [ ] Human looks at the web.
- [ ] tt-reviewer UI and accessibility review.
- [ ] Remove the QA accounts when they are no longer needed (they stay in the demo DB for now).

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-08 | main session | Created, implemented, IN_REVIEW |
