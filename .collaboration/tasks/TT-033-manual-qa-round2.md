# TT-033: Manual QA round 2: vocabulary art, audio buttons, subscriber-only children, transaction history, payment status

- **Status:** IN_PROGRESS
- **Assigned:** main session / `tt-backend`, `tt-android`
- **Created:** 2026-12-02

## Objective
Fix what the human found on the phone (2026-12-02, round 2 screenshots).

The phone still ran the APK from before TT-032, so the old day strip and the old audio buttons appeared. The TT-032 APK is built but not installed.

## Findings and decisions (human, 2026-12-02)
1. **Kosakata.**
   - The 8 vocabulary words (Makan/Eat, Minum/Drink, Tidur/Sleep, Bermain/Play, Senang/Happy, Besar/Big, Kecil/Small, Merah/Red) show no picture.
   - **Decision:** add a drawn cartoon for each word, in the `ObjectArt` style.
2. **Audio buttons.**
   - The human finds the mute and speed toggles useless: "kalau tidak perlu, hapus".
   - **Decision:** remove both toggles. Keep "Putar suara" and the existing auto-play on card change.
   - Remove the TT-032 mute/speed preferences from the UI (the DataStore keys may stay unused).
3. **Child profiles.**
   - **Decision:** child profiles are for subscribers only; there is no free profile.
   - When the subscription ends, existing profiles stay usable (no locking). See the ADR 0018 amendment.
   - Data stays the **birth year**: the human kept the privacy rule (ADR 0007 R4).
   - The form gets a learning-needs dropdown (multi-select) instead of the chip wall, and much less text.
4. **Riwayat transaksi.**
   - Remove the 7 hari / 30 hari / Semua segmented control; use a date-range picker with a "Semua tanggal" option.
   - The status chips become a dropdown.
   - The screen becomes minimal and easy to scan.
5. **Status pembayaran shows "Gagal memuat data: Pembayaran belum dikonfigurasi".**
   - Root cause: `OrderStatusViewModel.refresh` (`ui/commerce/CommerceViewModels.kt:~102`) falls back to `GET /orders/{id}` only for `PAYMENT_PROVIDER_ERROR`. `PAYMENT_NOT_CONFIGURED` (503, the running demo API has no Sandbox keys) therefore fails the whole page.
   - Fix: always show the server order from GET when refresh-status fails, with a small notice.
   - Separately, the human restarts the demo API with `-MidtransSandbox`.

## Files allowed to modify
- **`tt-backend`:** `backend/internal/app/children.go`, `children_test.go`, `learning.go` (lock check only), `docs/api/api.md`, `docs/database/data-placement.md` (lock wording).
- **`tt-android`:** `android/app/src/{main,test}/**` (ObjectArt and the learning card art mapping, the audio bar, the child profile form and gate, the transaction history screen and ViewModel, the order status ViewModel, strings in id and en).
- **Main session:** the ADR 0018 amendment, this file, the board.

## Acceptance criteria
- [ ] All 8 vocabulary words show a matching drawing (from API and local data).
- [ ] The learning card has no mute or speed toggle; "Putar suara" works.
- [ ] Backend: `POST /me/children` without an ACTIVE subscription → 402 (limit 0), even for the first profile; `locked` is always false; PATCH, DELETE and session `child_id` work after the subscription ends. Tests updated.
- [ ] Android: "Tambah anak" without a subscription opens the Premium offer; existing profiles are never shown as locked; the form has a needs dropdown and less text.
- [ ] Riwayat transaksi: date-range filter with "Semua tanggal", a status dropdown, a minimal list; filters really filter.
- [ ] Status pembayaran never shows a full-page error when refresh-status fails; it shows the server order and a notice.
- [ ] Strings in id and en; `go vet`, backend tests and `assembleDebug` pass.

## Review required
Yes (business-rule change, UI).

## Work log
| Date | Agent | Scope | Verified by main session |
|---|---|---|---|
| 2026-12-02 | `tt-android` review fixes | Fixes:<ul><li>M-1: `TtArtRed` in `Color.kt`, `TtIllustrationPalette.red`, "Merah" drawn red.</li><li>L-2: unused strings removed.</li><li>L-3: comment fixed.</li><li>L-4: `summaryA11y` lists all needs.</li><li>L-5: `CustomNeedResult` with an inline duplicate error; `takeWholeCodePoints`.</li><li>L-6: English notices reworded.</li></ul>`ManualQaTT033Test` was emptied by accident and rewritten (11 restored + 2 new). Reported: `assembleDebug compileDebugUnitTestKotlin` OK; 4 classes, 55 tests, 0 failures; full suite not re-run | Checked: `ManualQaTT033Test` has 13 `@Test` (268 lines); `TtArtRed`/`p.red` used only in `ObjectArt.kt:380-384` (Merah). APK 16:33 copied to `.tools\apk\app-debug-20261202-tt033b.apk`; not installed (phone not connected) |
| 2026-12-02 | `tt-reviewer` | `docs/reviews/2026-12-02-TT-033.md`: approve with follow-ups. Findings:<ul><li>M-1: "Merah" is drawn in terracotta, not red.</li><li>L-1: `api.md:12` still says "one free profile".</li><li>L-2: unused `auto_sound`/`slow_sound` strings.</li><li>L-3: stale comment.</li><li>L-4: the needs dropdown announces only 2 items.</li><li>L-5: duplicate need dismissed silently; emoji cut.</li><li>L-6: awkward English notice.</li><li>L-7: no cap for subscribers (business rule; left as is).</li></ul>Reported: vet 0; Child tests ok; the 2 Android classes pass | M-1 decided by the human: an illustration-only red. The main session added `TtArtRed #D64541` to `docs/design/tokens.md` (protected token, approved). L-1 fixed by the main session. L-2…L-6 sent to `tt-android` with the `TtArtRed` wiring |
| 2026-12-02 | `tt-android` (interrupted by a rate limit, resumed) | Changes:<ul><li>8 vocabulary drawings in `ObjectArt.kt` plus `learningArtKey`.</li><li>Audio bar is only "Putar suara" (toggles, 12 strings and 3 drawables removed).</li><li>`addChildGate`: Premium offer whenever there is no ACTIVE subscription; all lock UI removed.</li><li>Simpler form with `TtMultiSelectField` and "Lainnya…".</li><li>Transaction history: `TtDateFilterButton` ("Semua tanggal"), status dropdown, minimal rows; `TtDateRangeBar` removed.</li><li>`OrderStatusViewModel` falls back to GET on any refresh failure, with a `RefreshNotice`.</li><li>Stale `CHILD_LOCKED` fixtures and tests cleaned up.</li></ul>Reported: `assembleDebug compileDebugUnitTestKotlin` OK; full `testDebugUnitTest` 345 tests, 0 failures | APK 12-02 16:21 copied to `.tools\apk\app-debug-20261202-tt033.apk` (contains TT-032 and TT-033). Not installed: phone not connected. Review launched |
| 2026-12-02 | `tt-backend` | `children.go`:<ul><li>`createChild` needs ACTIVE for every profile: 402 with `limit` 0.</li><li>The lock logic was replaced by `loadChild`; `locked` is always false.</li></ul>`learning.go`: no `CHILD_LOCKED`. `children_test.go`: the subscription test was rewritten; the parallel test now checks with and without a subscription. `api.md` and `data-placement.md` updated. Reported: vet 0; `Child|Learning` ok; full suite `-timeout 30m` exit 0 | The stale Android references (fixture `locked:true`, limit 1, `CHILD_LOCKED` code) were forwarded to `tt-android` |

## Change log
| Date | Who | What |
|---|---|---|
| 2026-12-02 | main session | Created from the human's round-2 screenshots; decisions: 0 free children with no locking; birth year kept; audio toggles removed; ADR 0018 amended; IN_PROGRESS |
