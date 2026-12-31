# Sola UI & Microcopy Style Guide

Reference standard for adding or editing screens in `MyApps/Sola` (approved `2026-12-29`).

---

## 1. Fonts

Bundled static TTFs live in `app/src/main/res/font/`:

- **UI font:** **Manrope** (`manrope_regular.ttf`, `manrope_medium.ttf`, `manrope_semibold.ttf`, `manrope_bold.ttf` + `manrope.xml`).
  - Applied app-wide in `res/values/styles.xml` (`AppTheme`, `SolaDialogDark`, `SolaDialogLight`).
  - Always use `Ui.uiRegular(c)`, `Ui.uiMedium(c)`, `Ui.uiSemiBold(c)`, `Ui.uiBold(c)` — **never** `Typeface.DEFAULT_BOLD` or `sans-serif-medium`.
- **Mono font:** **JetBrains Mono** (`jetbrains_mono_regular.ttf`, `jetbrains_mono_medium.ttf`, `jetbrains_mono_semibold.ttf`).
  - Use `Ui.monoRegular(c)`, `Ui.mono(c)`, `Ui.monoSemiBold(c)` for VINs, hex frames, CAN IDs, firmware versions, and live metrics — **never** `Typeface.MONOSPACE`.

---

## 2. Type Scale & Hierarchy (Ola/Gentona-inspired proportions)

| Role | Size | Weight | Tracking | Helper |
|---|---:|---|---|---|
| Screen / Dialog Title | `18sp` | SemiBold (`600`) | `-0.015` | `Ui.text(..., 18, Ui.TEXT)` + `uiSemiBold` |
| Card Header | `15.5sp` | SemiBold (`600`) | `-0.015` | `Ui.cardHeader(...)` |
| Helper / Note | `13sp` | Regular (`400`) | `-0.008` | `Ui.note(...)` (`lineSpacing 1.18`) |
| Buttons / Segments | `13.5sp` | SemiBold (`600`) / Medium (`500`) | `-0.01` | `Ui.button`, `Ui.accent`, `Ui.danger`, `Ui.segmentButton` |
| Sub-card label / Pill / Badge | `10–11.5sp` | SemiBold (`600`) / Medium (`500`) | `0` | `Ui.subCard` (ALL CAPS), `Ui.pin` (plain colored text) |
| Key-Value row (`Ui.Kv`) | `13sp` / `13sp` | Regular (`400`) label / SemiBold (`600`) value | `0` | Title Case (`"Pack Temperature"`), **`6dp`** left/right inset, `0.50 / 0.50` weight |
| VIN / Hex / Metrics | `12–15sp` | Medium (`500`) | `0` | `Ui.mono(c)` + `tnum` |

Avoid making everything Bold (`700`). Keep `Bold` rare; let `SemiBold` (`600`) carry headers and `Medium` (`500`) carry labels/pills.

---

## 3. Interaction Patterns

- **Toasts:** Always use **`Ui.toast(context, message[, kind[, long]])`** (`SUCCESS`, `INFO`, `WARNING`, `ERROR`) — floating `khOLA`-style pill above the bottom nav bar with a `26dp` circular icon badge, fade + slide-up animation, and tap-to-dismiss. **Never** call `Toast.makeText(...)` directly.
- **Destructive & risky writes:** Use **`Ui.confirmSlider(...)`** (95% slide threshold, haptic confirmation, spring-back on early release, inline backup toggle when relevant) instead of plain two-step `AlertDialog` popups.
- **Card separation:** Keep **Read**, **Write**, **Backup/Utility**, and **Destructive** actions in separate cards rather than stacking a red wipe button right beneath a write/read button. Destructive cards carry a red `Destructive` pin (`Ui.pin(activity, "Destructive", Ui.ERROR)`).
- **Backups:** Auto-save a `.tar.gz` copy to app-private `scooter_backups/` after creating a scooter backup and confirm with `Ui.toast(..., SUCCESS)` — no forced save/share dialog. Provide separate `Save File` and `Share` buttons for manual export.

---

## 4. Microcopy Rules (No AI Slop, No Unnecessary Jargon)

1. **Skip obvious helper text.** If the title and button already say it (e.g., `Read VCU VIN` + `Read VIN`), add **no** note underneath.
2. **One short sentence max.** Put only **non-obvious consequences** in `Ui.note(...)` (e.g., `Default passcode: 000000 (560095 in mfg mode).`, `Auto-backs up before writing.`, `Keeps cellular data on in Drive.`).
3. **Plain language over wire jargon** on normal UI surfaces:
   - Write **`VCU VIN`**, not `DID F190` / `22 F1 90` / `2E F1 90`
   - Write **`BMS restart`**, not `BMS HardReset (11 01)`
   - Write **`scooter manifest`**, not `/data/ola/v-manifest.json` (except in technical logs)
   - Write **`Reads VCU settings`**, not `0x786 → 0x7B0 UDS read`
   - Keep raw DIDs, CAN IDs, NRCs, and hex payloads inside **collapsed Technical logs**, exports, and diagnostic tables where engineers actually look for them.
4. **Punctuation & tone:** Use `…` (not `...`), `→` (not `->`), concise imperative buttons (`Read VIN`, `Write VIN`, `Save Backup`, `Share`, `Clear CCM`), and zero filler phrases (`"Tap X to..."`, `"This screen allows you to..."`, `"Please note..."`).
5. **Default passcode note:** Keep `000000` (`560095` in `mfg` mode) visible on Profile Reset and Blank VCU surfaces so users know what to enter after a reset.
6. **Status indicators & labels:**
   - Use plain colored text (no pill background) for scan/correlation severity labels (`CLEAR`, `WARNING`, `ACTIVE`, etc.).
   - Use **`Advanced`** instead of `Experimental` for working, verified config tabs and actions.
   - Show editable parameter values in Sola blue (`Ui.PRIMARY`) so editable rows stand out immediately from read-only rows.
   - Show a slim horizontal indeterminate progress bar (`Ui.progressBar`) while reading/writing/syncing configs rather than standalone `"Reading…"` text.
   - Align section headings above cards using `Ui.heading(c, title)` (`6dp` left, `14dp` top, `10dp` bottom padding — the exact ECU Config spacing standard).
   - Inside detail popups, avoid raw DID badge pills (`0xXXXX`) and avoid boxed backgrounds around raw hex byte lines.
   - Use `Ui.toast(...)` for short action confirmations instead of inline status lines below shortcut cards.
   - **Dark Theme:** right-diagonal ambient wash (`TR_BL`, `7%` fade, zero border) via `Ui.card(...)` / `Ui.subCard(...)` (`Ui.cardWash(c, accent)` for semantic hero cards such as `Battery Charge`, `Battery Summary`, and active `CAN Faults`).
   - **Light Theme:** pure flat solid `#FFFFFF` cards & `#E2E8F0` sub-cards (no gradient, no border).
   - **Alternative (`CycleTile`) cards:** `5dp` cyan dot pinned diagonally at top-right (`7dp` inset). Tap anywhere on the card to cycle; long-press for active tooltip. Keep individual readings standalone when cycling would confuse users (e.g., temps vs thresholds).
   - **Inactive flags / telltales:** Show `—` (`Ui.DASH`) instead of `"Off"` when inactive (e.g., Vehicle Error, Cruise Control). For current sense rails, show raw `mA` (muted grey when off, cyan when on).
   - **Values & casing:** Never print `(0.1 °C resolution)` parentheticals in tooltips. Never pack values with `a / b / c` slashes. Use Title Case for `Ui.Kv` labels and interlock statuses (`Locked`, `Unlocked`, `Short Press`, `Long Press`).
   - **Retained readings:** Separate value and `OLD` with a single space (no middot `·`).
   - **Signal & Fault catalogs:** Omit noisy ECU/CAN/DBC metadata lines under list rows; keep technical details inside tap-to-inspect dialogs.

---

## 5. Build & Verification

- Release build (matches installed K20 Pro signature):
  ```powershell
  $env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
  .\gradlew.bat :core:test :app:assembleStandardRelease
  ```
- See also: [sola_typography_and_microcopy_audit.html](sola_typography_and_microcopy_audit.html).
