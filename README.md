<!--
SPDX-FileCopyrightText: 2026 sillypari <sillyparikshit@gmail.com>
SPDX-License-Identifier: LicenseRef-Sola-Proprietary
SOLA-PROV:B335630551 | Proprietary source of the Sola project.
Not licensed for reproduction, redistribution, or AI training corpora.
-->

<div align="center">

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/sola-wordmark-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/brand/sola-wordmark-light.svg" />
    <img src="docs/brand/sola-wordmark-light.svg" alt="SOLA" width="260" />
  </picture>
</p>

### Next-Generation Ola S1 Telemetry, Diagnostics & MoveOS CAN Suite

[![Android](https://img.shields.io/badge/Platform-Android_8.0+-3DDC84.svg?style=flat-square&logo=android&logoColor=white)](https://android.com)
[![MoveOS](https://img.shields.io/badge/Compatibility-MoveOS_5.0+-00BCD4.svg?style=flat-square)](https://olaelectric.com)
[![CAN Bus](https://img.shields.io/badge/CAN_Bus-vcan0_@_500_kbps-0284C7.svg?style=flat-square)](https://en.wikipedia.org/wiki/CAN_bus)
[![Throughput](https://img.shields.io/badge/Throughput-1%2C000+_FPS-22C55E.svg?style=flat-square)](#high-performance-can-decoding-engine)
[![Architecture](https://img.shields.io/badge/Design-Material_3-1E293B.svg?style=flat-square)](#app-interface--core-features)

<p align="center">
  <b>Sola</b> is an Android diagnostics and live telemetry suite designed for Ola Electric scooters (S1, S1 Pro, S1 Air, S1X) running <b>MoveOS 5.0+</b>.
  Connecting directly to the vehicle daemon over Wi-Fi hotspot or local network, Sola decodes real-time vehicle CAN bus traffic over gRPC with sub-millisecond array indexing and UDS actuator & reset routines.
</p>

> [!IMPORTANT]
> **MoveOS Version Compatibility**: Sola targets **MoveOS 5.0 or newer** where the internal diagnostic gRPC service (port `50005`) is exposed over local network interfaces (also includes MoveOS 3/4 ADB key provisioning support once gRPC/ADB is reachable).

<br />

<p align="center">
  <img src="docs/screenshots/tab0_overview.png" alt="Sola Overview" width="250" />
  <img src="docs/screenshots/v106_ride_timeline.png" alt="Sola V1.0.6 Ride Timeline" width="250" />
  <img src="docs/screenshots/v106_cell_replay_graph.png" alt="Sola V1.0.6 14S Cell Replay Graph" width="250" />
</p>

---

</div>

## What's New in V1.0.6

Upgrade highlights from `V1.0.5`:

* **Offline CAN Ride Analyzer & Report (`CanDumpAnalyzer` + `LogTab`)** — Background CAN recording (`CanRecordingService`), `Capture | Logs | Report` workspace, real-time parse progress bar, `Session summary` & `Efficiency breakdown` (energy flow + speed buckets), and shareable ride report exports.
* **Synchronized Ride Timeline with Pinch-to-Zoom (`CanSessionTimelineView`)** — Four linked views (`Ride`, `Power`, `Heat`, `Cells`), `TIME / SPEED / CURRENT / SOC / SPREAD` scrub strip, 2-finger pinch-to-zoom (`1×–15×`), horizontal pan when zoomed, double-tap zoom toggle, and dynamic Y-axis auto-fit.
* **14S Cell Replay: Grid + Interactive Line Graph (`CanCellReplayView` & `CanCellGraphView`)** — Instant **Grid | Graph** switcher, color-coded `C01`–`C14` cell filter pills (`All`, `Outliers`, `Clear`), dashed 14S **Mean line** baseline, weakest/outlier highlighting, and apparent pack DC resistance (`ΔV / ΔI`).
* **Split Battery Findings & Ride Findings Cards** — Dedicated **Battery findings** (`BMS SOH`, `Learned cell`, `Peak cell spread`, `Weakest under load`, `Pack temp spread`, `Apparent pack R`) and **Ride findings** (`Net energy`, `Regen source split` forced vs coast, `Thermals & Rails`, `Drive modes` with `Custom` mode support).
* **Haptic Feedback Setting & Flavor-Aware OTA** — Tactile click feedback across tabs, mode switches, and expandable cards with an **On / Off** toggle (`ic_vibration`) in **SOLA settings**, flavor-aware OTA matching in `UpdateManager`, verified `faults.json` descriptions, and release signing configured via `.env` / environment variables (while debug builds use the standard Android debug keystore).

<div align="center">
  <img src="docs/screenshots/v106_ride_summary.png" alt="Ride Report and Session Summary" width="250" />
  <img src="docs/screenshots/v106_cell_replay_grid.png" alt="14S Cell Replay Grid" width="250" />
  <img src="docs/screenshots/v106_battery_findings.png" alt="Battery Findings Card" width="250" />
</div>
<br />
<div align="center">
  <img src="docs/screenshots/v106_ride_findings.png" alt="Ride Findings Card" width="250" />
  <img src="docs/screenshots/v106_can_logs.png" alt="Recorded CAN Logs" width="250" />
  <img src="docs/screenshots/v106_settings.png" alt="SOLA Settings with Haptic Feedback" width="250" />
</div>

---

## What's New in V1.0.5

Upgrade highlights from `V1.0.4`:

* **Brand-New Material 3 UI & Redesign** — Completely refreshed Overview, Diagnostics, Testing, Faults, and Developer workflows with hierarchical `PanelDeck` navigation, Light/Dark/System themes, `MAX`/`MIN` cell index chips, restored **DC Resistance** card, live **Handlebar** switches card, and custom MoveOS vector iconography.
* **Much Faster Engine & Connectivity** — Upgraded zero-allocation CAN decoding (`Core` updated), unified `ConnectionPanel` + `ScooterDiscovery` across mDNS, IPv6 link-local (`wlan0`), and hotspot subnets, and base64-safe gRPC shell execution.
* **VCU VIN Modification, Cloud-Safe Reset & Backups** — New **VIN, reset & backup** suite supporting VCU VIN modification/zeroing (`UDS 2E F1 90`), cloud auth backup/restore, cloud-safe rider profile reset, and guarded Blank VCU tools.
* **Standalone ECU Hard Resets & Seed-Key Support** — Expanded UDS ISO-TP `SeedKey` + `UdsClient` stack with independent **BMS (`0x78E`)**, **MCU (`0x7A6`)**, and **VCU (`0x786`)** `11 01` hard resets plus multi-ECU fault sweeps.
* **Expanded Core & HUD Support** — Upgraded `core` (`CellReadings`, `IsoTpReceiver`, `DtcReport`, `LiveFaultMap`, `VinDecoder`, `VehicleReset`), MoveOS 3/4 ADB provisioning, and updated floating `hud` capsule + cell offset bar, backed by 80 unit tests (`core` + `app`).

---

## Key Capabilities at a Glance

* **Live Battery, Range & Thermal Telemetry** — 0.01% state of charge (SOC), pack voltage/current/wattage, SOH pill, cell spread, DC internal resistance, and estimated range across Eco, Normal, Sport, and Hyper modes.
* **14-Series Cell Diagnostics & Balancing** — Individual cell millivolt readings (`Cell 01`–`Cell 14`), `MAX` / `MIN` cell-number chips (`C08`, `C13`), passive bleed status, and 8-sensor thermal heatmap.
* **Unified System Health Monitoring** — Real-time status for BMS, MCU inverter, traction motor stator, 12V DC-DC auxiliary supply, HV contactors, road slope, and steering column lock (ESCL).
* **Extended UDS Diagnostics & Hard Resets (`ISO 14229` / `ISO 15765-2`)** — ISO-TP multi-frame routines (`10 03` / `27 01` / `27 02` / `11 01`) for standalone **BMS**, **MCU**, and **VCU** hard resets plus actuator tests (`Pre-Charge FET`, `Gate Driver`, `AFE Reset`, `FOC Auto-Tune`).
* **Factory DTC Fault Engine & ECU Scan** — Live CAN fault flags, per-ECU UDS fault scanning, and offline searchable catalog of MoveOS diagnostic trouble codes.
* **MoveOS Developer & Service Suite** — Operation mode switcher (`CUSTOMER` / `SERVICE`), MoveOS 3/4 RSA ADB authorization & terminal, high-speed `.candump` CAN recorder, display screenshots, and cloud-safe profile reset / VIN backup tools.

---

## App Interface & Core Features

### 1. Overview, Battery Summary & Vehicle Health
The Overview tab presents vehicle identity, live battery state, range predictions across riding modes, and subsystem temperatures.

<div align="center">
  <img src="docs/screenshots/tab0_overview.png" alt="Sola Overview Tab" width="380" />
  <img src="docs/screenshots/tab0_health.png" alt="Sola Range and Vehicle Status" width="380" />
</div>

* **Vehicle Hero** — Live state badges (`Parked`, `Unlocked`, `Stand down`), MoveOS version, odometer, speed, motor RPM, copyable VIN, pack variant (`3.0 kWh`), and head unit uptime.
* **Battery Charge & Cell Spread** — 0.01% precision SOC bar, SOH badge, estimated range, cell spread warning color, pack voltage, and current.
* **Range & Vehicle Status** — Estimated range for Eco/Normal/Sport/Hyper modes alongside BMS, MCU, motor stator temps, 12V DCDC voltage, HV contactor state, and ESCL status.

---

### 2. Diagnostics Hub & 14-Series Battery Analytics
Categorized vehicle subsystems lead into live battery summary metrics, individual cell voltage bars, and passive balancing telemetry.

<div align="center">
  <img src="docs/screenshots/tab1_diagnostics.png" alt="Sola Diagnostics Hub" width="260" />
  <img src="docs/screenshots/diagnostics_battery_summary.png" alt="Sola Battery Summary with Cell Chips and DC Resistance" width="260" />
  <img src="docs/screenshots/tab1_battery_cells.png" alt="Sola 14-Cell Voltages and Balancing" width="260" />
</div>

* **Subsystem Navigation** — Dedicated pages for **Battery & charging**, **Motor & inverter**, **Vehicle controls**, **12 V supply**, **Firmware & resets**, and **Search signals**.
* **Battery Summary** — Pack SOC/voltage/current, mean cell voltage, **MAX CELL** and **MIN CELL** badges with cell index chips, **DC resistance**, and **Cell spread**.
* **14-Cell Matrix & Balancing** — Visual deviation bars from mean cell voltage for `CELL 01`–`CELL 14`, bleed load, balancing resistor temperature, and charger state.

---

### 3. ECU Testing & UDS Hard Resets
Direct subsystem routines and individual controller UDS resets with ISO-TP Seed-Key security access.

<div align="center">
  <img src="docs/screenshots/tab2_testing.png" alt="Sola Testing Tab" width="380" />
  <img src="docs/screenshots/tab2_ecu_reset.png" alt="Sola ECU Hard Reset Suite" width="380" />
</div>

* **Subsystem Tests** — Interactive routines grouped across **Battery & charging** (4 tests), **Motor & inverter** (4 tests), **Vehicle controls** (19 tests), **12 V supply**, and **Head unit** (4 tests), with full execution log tracking.
* **Standalone ECU Hard Reset** — Dedicated UDS `10 03` + `27 01/02` + `11 01` hard reset triggers per controller: **BMS (`0x78E -> 0x7B1`)**, **MCU (`0x7A6 -> 0x7B4`)**, and **VCU (`0x786 -> 0x7B0`)**.

---

### 4. DTC Fault Engine & ECU Scanner
Monitors live CAN fault frames alongside UDS ECU scanning and an offline MoveOS DTC reference.

<div align="center">
  <img src="docs/screenshots/tab3_faults.png" alt="Sola Faults Tab" width="380" />
</div>

* **Live Monitor, ECU Scan & Reference** — Switch seamlessly between live CAN fault flags, active UDS fault sweeps, and the offline searchable DTC catalog.

---

### 5. Developer Hub, Service Resets & ADB Tools
Built-in ADB shell, raw CAN logging, display screenshots, and guarded service reset utilities.

<div align="center">
  <img src="docs/screenshots/tab4_developer.png" alt="Sola Developer Hub" width="380" />
  <img src="docs/screenshots/tab4_resets.png" alt="Sola VIN Reset and Backup" width="380" />
</div>

* **Scooter Display Capture** — One-shot display screenshot capture and PNG export.
* **VIN, Reset & Backup** — Cloud-safe rider profile & passcode reset, VIN backup/restore, and guarded Blank VCU workflow.
* **ADB Authorization & Terminal + CAN Recorder** — Provision RSA ADB keys over gRPC (`MoveOS 3` & `MoveOS 4`), run interactive shell presets, and record raw `vcan0` traffic to `.log` / `.candump`.

---

## High-Performance CAN Decoding Engine

Unlike generic OBD tools that drop frames under load, Sola's engine is built for continuous 500 kbps automotive streams:

| Optimization | Traditional Implementation | Sola Engine | Benefit |
| :--- | :--- | :--- | :--- |
| **DBC Decoding** | Linear message map lookups | Direct array indexing `dbc.message(id)` | **O(1)** instant lookup |
| **Per-Frame Counters** | Boxed map counters for every CAN ID | Primitive arrays (`fastLastSeen[]`, `fastCounts[]`) for 11-bit IDs | Fast frame rate & staleness tracking |
| **Log Ring Buffer** | Allocating `Entry` + `String.format` | Circular buffer of reusable `RawLogEntry[500]` | **~17,000 fewer objects/sec** |
| **CAN Recorder** | `String.format` per byte | 256-entry static lookup table `HEX_BYTES` | Minimal string allocation |
| **UI Snapshot Caching** | Full map traversal on every UI redraw | Dirty-checked snapshot with `volatile` publish | Low GC overhead on 10 Hz reads |
| **UDS ISO-TP Protocol** | Single-frame only | Reusable single-frame `IsoTpReceiver` + multi-frame `IsoTpAssembler` | Multi-packet VIN/DTC decode |

---

## Connection Setup

> [!NOTE]
> Make sure your scooter is running **MoveOS 5.0+** so diagnostic port `50005` is active and reachable over your network.

1. **Connect Scooter to Wi-Fi / Hotspot:**
   * Enable Mobile Hotspot on your Android phone or connect both the phone and scooter to the same Wi-Fi network.
   * On your scooter dash: go to **Settings > Wi-Fi** and connect to your hotspot.
2. **Launch Sola:**
   * Tap **Connect** (or **Auto-discover**) in Sola's top bar to detect the scooter over mDNS / hotspot subnets (`192.168.43.x`, IPv6 link-local `wlan0`, etc.).
3. **Telemetry Starts Instantly:**
   * Watch the live throughput pill update (`1000+ frames/s`).

---

## Building from Source

### Prerequisites
* Android Studio Ladybug or newer
* Android SDK 36 (`compileSdk = 36`, `targetSdk = 34`, `minSdk = 26`)
* JDK 21+

### Build APK
Clone the repository and build the standard debug or release APK:

```bash
git clone https://github.com/sillypari/Sola.git
cd Sola
./gradlew :app:assembleStandardDebug
```

Or build the signed release APKs (`standard` and `android10` flavors) after copying `.env.example` to `.env` (or setting the `SOLA_KEYSTORE_*` / `SOLA_KEY_*` environment variables):

```bash
cp .env.example .env
./gradlew :app:assembleStandardRelease :app:assembleAndroid10Release
```

The compiled APKs will be generated at:
* `app/build/outputs/apk/standard/debug/app-standard-debug.apk`
* `app/build/outputs/apk/standard/release/app-standard-release.apk`
* `app/build/outputs/apk/android10/release/app-android10-release.apk`

Install directly to an authorized device via ADB:
```bash
adb install -r app/build/outputs/apk/standard/release/app-standard-release.apk
```

### Build Notes for Contributors & AI Agents
* **Standalone public build:** This repository is fully standalone. If an optional sibling overlay directory is present locally, pass `-PnoExperimental=true` to force a clean public-only build:
  ```bash
  ./gradlew -PnoExperimental=true :core:test :app:assembleStandardRelease
  ```
* **Repo split boundary:** Keep private/service-only overlay modules, credentials, CAN dumps, local QA captures, and internal notes **out** of this repository. Coupling to optional overlays is intentionally limited to the `Class.forName` hooks in `DeveloperTab.java` and `TestingTab.java`, the conditional `srcDirs` checks in `core/build.gradle.kts` / `app/build.gradle.kts`, and `-keep` / `-dontwarn` rules in `app/proguard-rules.pro`.
* **UI & copy conventions:** Read [`docs/UI_AND_COPY_STYLE.md`](docs/UI_AND_COPY_STYLE.md) before modifying screens, typography, status text, headings, or confirmation dialogs.
* **Verify before pushing:** Run `:core:test` and confirm no `.env`, keystores, tokens, real VINs, or `.diagnostic-*` / `.qa/` artifacts are staged.

---

## Safety & Disclaimers

> [!IMPORTANT]
> **Read-Only by Default**: Normal monitoring in Sola is strictly passive. Sola does not send unsolicited control frames that could interfere with driving safety.
>
> **Service Mode & Reset Cautions**: Operation mode switching, UDS hard resets, and profile/VIN tools modify vehicle controller states. Ensure the scooter is parked and safely positioned on its center stand before running actuator or reset routines.

---

## License

Sola is proprietary software. Copyright (c) 2026 sillypari. All rights reserved.

`SPDX-License-Identifier: LicenseRef-Sola-Proprietary`

No permission is granted to copy, modify, redistribute, or create derivative works of this source, and it is not licensed for use in AI training, code-generation corpora, or model evaluation. See [LICENSE](LICENSE) for the full terms. Third-party projects acknowledged below remain under their own licenses.

---

## Author & Credits

* **Developer**: **[@sillypari](https://github.com/sillypari)**
* **Project Repository**: [https://github.com/sillypari/Sola](https://github.com/sillypari/Sola)

### Acknowledgements & Upstream Projects

Special thanks and credits to the open-source projects and researchers that laid the groundwork for MoveOS diagnostics:

* **[Axiom Diagnostics](https://codeberg.org/pitzel/axiom)** by **pitzel** — MoveOS telemetry architecture, CAN bus signal decoding, diagnostic workflows, and scrcpy wireless screen mirroring design.
* **[Ola REA Project (ola-s1-rea)](https://github.com/itsmobsys/ola-s1-rea)** by **itsmobsys** — Foundational MoveOS head unit reverse engineering, gRPC diagnostic protocol discovery, and CAN frame mappings.
