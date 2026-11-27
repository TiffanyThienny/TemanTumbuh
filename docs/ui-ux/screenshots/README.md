# UI screenshots (TT-020)

| Folder | Content |
|---|---|
| `before/web/` | `/login` and `/register` before the redesign, 9 viewports each (320×640 … 1440×900), plus `report.json` (overflow, console errors, failed requests per viewport) |
| `after/web/` | The same pages and viewports after the redesign |
| `before/android/`, `after/android/` | **Empty on purpose.** No device or emulator was available and the human chose build + test verification only (2026-11-21). No Android screen is visually verified. |

How they were made: `docs/ui-ux/tools/cdp-shots.mjs` drives headless Microsoft Edge over the Chrome DevTools Protocol with exact viewport emulation (`Emulation.setDeviceMetricsOverride`). A plain `--window-size` screenshot is not reliable below ~500 px on Windows (the page is laid out wider than the image), and an iframe wrapper is blocked by the app's frame-ancestor headers, so neither was used.

The web dev server ran with `API_BASE_URL=http://127.0.0.1:9` (a dead port): no request reached the backend or any database. Authenticated pages (Teacher, Admin) were not captured: no login was performed against the local stack (human decision, TT-020).
