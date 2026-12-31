# <img src="docs/app-icon.svg" width="40" align="absmiddle" alt="OpenTorque icon" /> OpenTorque

[![Android CI](https://github.com/andon0v1/OpenTorque/actions/workflows/android-ci.yml/badge.svg)](https://github.com/andon0v1/OpenTorque/actions/workflows/android-ci.yml)
[![Latest Release](https://img.shields.io/github/v/release/andon0v1/OpenTorque)](https://github.com/andon0v1/OpenTorque/releases/latest)

**OpenTorque** is an open-source, Material 3 Android OBD-II cockpit, performance timer, trip recorder, and diagnostic scanner supporting ELM327-compatible adapters over **Classic Bluetooth (SPP)**, **Bluetooth Low Energy (BLE 4.0)**, **Wi-Fi / TCP**, **USB Serial (OTG)**, and a built-in **Mock ECU Simulator**.

## Screenshots

| Cockpit Gauges | Live Telemetry | Diagnostics & Readiness | Connection Manager |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/dashboard-gauges.jpg" width="210" alt="Cockpit Gauges" /> | <img src="docs/screenshots/dashboard-telemetry.jpg" width="210" alt="Live Telemetry" /> | <img src="docs/screenshots/diagnostics-readiness.jpg" width="210" alt="Readiness & Diagnostics" /> | <img src="docs/screenshots/connection-manager.jpg" width="210" alt="Connection Manager" /> |

## Key Features

### Complete Adapter Quartet & Hardened Connectivity
- **Four Hardware Transports + Simulator:** Classic Bluetooth RFCOMM (`SPP`), BLE 4.0 GATT, Wi-Fi / TCP (`192.168.0.10:35000` & custom endpoints), wired USB Serial OTG (`FTDI`, `CP210x`, `CH340`, `PL2303`, `CDC/ACM` with `115200 -> 38400` auto-baud fallback), and an offline Mock ECU Simulator.
- **Resilient Session Lifecycle:** Mutex-serialized socket teardown, 800 ms close cooldown, 10 s initial `0100` protocol-scan timeout with automatic retry, hands-free startup auto-connect, and starred Favorite Bluetooth adapters.

### Real-Time SAE J1979 Telemetry & Adaptive Polling
- **Adaptive Two-Tier PID Scheduler:** Polls high-frequency driving sensors (`010C` RPM, `010D` Speed, `010B` MAP, `0111` Throttle, `0110` MAF, `010E` Timing Advance, `0124` Wideband O2) every cycle while interleaving 1 rotating slow sensor (`0105` Coolant, `010F` IAT, `0104` Load, `0106`/`0107` Fuel Trims, `0114`/`0115` Narrowband O2, `0133` Barometric Pressure, `ATRV` Adapter Voltage) per cycle.
- **Chained Capability Discovery:** Automatically queries `0100` and `0120` bitmasks and hides unequipped sensors unless explicitly pinned.
- **Single-Poll Wideband Decoding:** Extracts both Wideband Equivalence Ratio (`lambda`) and Voltage (`V`) from a single 4-byte `0124` response.

### Performance Timers, Virtual Gauges & Universal Profiles
- **Interpolated Acceleration Timers:** Stationary-armed **0-100 km/h** (`0-60 mph` with `60 km/h` split) and **80-120 km/h** (`50-75 mph`) roll-on timers with linear timestamp interpolation and session Personal Best tracking.
- **Derived Physics Telemetry:** Computes **Boost / Vacuum**, **Measured AFR**, **Volumetric Efficiency (%)**, **Instant & Trip Fuel Economy**, **Estimated Wheel Power (`kW`) & Torque (`Nm`)**, and **Moving vs. Stationary Timers** with zero extra OBD bus traffic.
- **Peak-Hold & Shift Warning:** High-contrast session peak-hold markers on primary gauges, one-tap peak reset, and configurable RPM shift/redline border highlights.
- **Universal Vehicle Profiles & Units:** Quick-fill starter templates (*1.4L-1.6L Compact*, *1.8L-2.0L Turbo/Supercharged*, *2.0L Turbo Diesel*, *3.0L+ V6/SUV*, *Custom*) and switchable display units (`km/h`/`mph`, `C`/`F`, `bar`/`psi`/`kPa`, `L/100km`/`km/L`).

### Diagnostics, Offline DTC Lookup & Mode 09 ECU Info
- **Full Fault Scanning:** Supports `0101` Readiness Monitors, Modes `03` (Stored), `07` (Pending), and `0A` (Permanent) trouble codes, Mode `02` Freeze Frame, and Mode `04` Clear DTCs.
- **Offline SAE J2012 Dictionary:** Human-readable fault descriptions, subsystem badges, severity levels, and an offline code lookup tool that works without internet access.
- **Mode 09 Vehicle Info:** Reads `0902` 17-character VIN and `0904` Calibration ID across ISO 15765-4 CAN and ISO 9141 / KWP2000 protocols.

### Background Service, Saved Trip Viewer & Cockpit Layouts
- **Foreground `connectedDevice` Service:** Keeps the OBD connection, threshold/haptic alarms, and CSV trip logger running while navigation apps (Google Maps / Waze) are in front or the screen is locked.
- **In-App Saved Trip Viewer & Bundles:** Browse recorded `.csv` drives directly in the app with integrated distance, moving/idle split, peak/min stats, downsampled replay charts, and `.zip` diagnostic session bundle export.
- **Portrait, Landscape & Night HUD:** Universal `Drive`, `Performance`, and `Fuel` presets, windshield-mirrored Night HUD, Keep Screen Awake toggle, and an adaptive landscape `NavigationRail` multi-column cockpit.

## Custom PID JSON Format

Extend OpenTorque with vehicle-specific Mode `01`, `21`, or `22` sensors in **Settings -> Custom PIDs** using variables `A`, `B`, `C`, and `D`:

```json
[
  {
    "id": "trans_oil_temp",
    "name": "Transmission Temp",
    "mode": "22",
    "pid": "1E1C",
    "bytes": 2,
    "formula": "(((256.0 * A) + B) / 10.0) - 40.0",
    "unit": "C",
    "min": -40.0,
    "max": 160.0
  }
]
```

## Architecture & Testing

- **UI & State:** Kotlin, Jetpack Compose (Material 3), Coroutines & `StateFlow`, `TelemetrySessionCoordinator` + `TelemetryForegroundService`, backed by Compose `androidTest` UI smoke tests.
- **Pure-Kotlin OBD Domain (`obd/`):** Zero `android.*` imports across ELM327 framing, PID/DTC/Mode 09 decoders, adaptive polling scheduler, performance timer state machine, derived physics calculators, custom formula parser, and CSV trip analyzer—backed by 91+ JUnit unit tests and strict Android Lint rules.

Build and run unit tests + Android Lint + test APK assembly locally:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
```

