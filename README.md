<p align="center">
  <img src="docs/assets/logo.svg" alt="OpenTorque Logo" width="128" height="128" />
</p>

<h1 align="center">OpenTorque</h1>

<p align="center">
  <a href="https://github.com/andon0v1/OpenTorque/actions/workflows/android-ci.yml">
    <img src="https://github.com/andon0v1/OpenTorque/actions/workflows/android-ci.yml/badge.svg" alt="Android CI" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-00E5FF.svg?style=flat" alt="License: MIT" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-22C55E.svg?style=flat" alt="Platform: Android 8.0+ (API 26+)" />
  <a href="https://github.com/andon0v1/OpenTorque/releases">
    <img src="https://img.shields.io/github/v/release/andon0v1/OpenTorque?include_prereleases&color=FFB300" alt="GitHub Release" />
  </a>
</p>

OpenTorque is an open-source Android OBD-II diagnostics and live telemetry app built with Kotlin, Jetpack Compose (Material 3), and Coroutines. It communicates with standard ELM327 Bluetooth Classic (SPP) adapters and includes a built-in Mock ECU simulator for desk testing without a vehicle.

## Features

- **Live SAE J1979 PID Dashboard** — Animated automotive gauges streaming Engine RPM (`010C`), Vehicle Speed (`010D`), and Coolant Temperature (`0105`).
- **Fault Code Scanner & Clearer (Mode 03 / 04)** — Decodes SAE J2012 Diagnostic Trouble Codes (`P`, `C`, `B`, `U`), displays built-in descriptions for common faults, and clears stored codes with a confirmation prompt.
- **Mock ECU Simulator** — Desk-test the full ELM327 initialization sequence (`ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0`), fluctuating telemetry, Mode `03` faults (`P0300`, `P0420`), and Mode `04` clear/reset flows without a car.
- **Bluetooth Classic SPP (ELM327) Support** — Connects to paired ELM327 adapters via standard RFCOMM SPP UUID `00001101-0000-1000-8000-00805F9B34FB` with half-duplex `Mutex` serialization, 4-second prompt timeout, and Android 12+ runtime permission handling.

## Architecture

The app follows MVVM (`StateFlow` in `ScannerViewModel`) with modular packages under `com.andon0v.opentorque`:

```text
app/src/main/java/com/andon0v/opentorque/
├── obd/          # Pure Kotlin protocol & decoders (zero Android imports)
│   ├── ElmProtocol.kt
│   ├── PidDecoder.kt
│   └── DtcDecoder.kt
├── transport/    # OBD-II transports & Bluetooth helpers
│   ├── ObdTransport.kt
│   ├── MockEcuTransport.kt
│   ├── BluetoothDeviceHelper.kt
│   └── BluetoothClassicTransport.kt
└── ui/           # Jetpack Compose Material 3 screens & ViewModel
    ├── ScannerViewModel.kt
    ├── OpenTorqueApp.kt
    ├── DashboardScreen.kt
    ├── FaultScannerScreen.kt
    ├── ConnectionScreen.kt
    ├── components/
    └── theme/
```

Because `obd/` has zero Android framework dependencies, all PID formulas, DTC decoders, and ELM327 framing rules run quickly as local JVM unit tests.

## Requirements & Permissions

- **Android Version:** Android 8.0 (API 26) through Android 16+
- **Bluetooth Permissions:**
  - Android 8–11 (API 26–30): `BLUETOOTH`, `BLUETOOTH_ADMIN` (install-time, `maxSdkVersion="30"`), plus legacy location caps.
  - Android 12+ (API 31+): Runtime `BLUETOOTH_CONNECT` and `BLUETOOTH_SCAN` (`usesPermissionFlags="neverForLocation"`).
- Bluetooth hardware is marked optional so emulators and tablets can run **Mock ECU** mode.

## Build & Test

From the project root:

```bash
# Run local JVM unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

On Windows PowerShell:

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Driver Safety Disclaimer

> **Warning:** Never look at, interact with, or operate OpenTorque while driving. Distracted driving can result in serious injury or death. Always park safely before connecting an adapter, reading live diagnostics, or clearing trouble codes. Clearing DTCs (Mode `04`) erases emissions readiness monitors and diagnostic history—only clear fault codes after properly diagnosing and repairing the underlying issue. This software is provided as-is without warranty; verify critical vehicle conditions with a certified mechanic.

## License

Licensed under the [MIT License](LICENSE) — Copyright (c) 2026 andon0v1.
