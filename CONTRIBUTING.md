# Contributing to OpenTorque

Thanks for your interest in contributing to **OpenTorque**! This guide covers our architecture, ELM327 safety rules, and how to test changes without a physical vehicle.

## Project Architecture

All application code lives under `app/src/main/java/com/andon0v/opentorque/` and is split into three focused packages:

- **`obd/` — Pure Kotlin Protocol & Decoders**
  - Contains `ElmProtocol`, `PidDecoder`, `DtcDecoder`, and `ElmLogBuffer`.
  - **Rule:** Keep **zero `android.*` imports** in `obd/` so unit tests stay fast on the local JVM and GitHub Actions.
  - Every new PID formula or DTC decoding rule must include JUnit tests in `app/src/test/java/com/andon0v/opentorque/obd/`.

- **`transport/` — OBD-II Transports**
  - `ObdTransport`: common suspend interface (`connect`, `sendCommand`, `disconnect`).
  - `MockEcuTransport`: built-in ELM327 + vehicle ECU simulator for desk testing.
  - `BluetoothClassicTransport`: real RFCOMM SPP (`00001101-0000-1000-8000-00805F9B34FB`) implementation with discovery cancellation, `Mutex` serialization, and a 4-second prompt timeout.
  - `BluetoothDeviceHelper`: `BluetoothDeviceInfo`, Android 12+ permission checks, and sorted paired device queries.

- **`ui/` — Jetpack Compose (Material 3) & MVVM**
  - `ScannerViewModel`: exposes immutable `StateFlow<ScannerUiState>`.
  - `DashboardScreen`, `FaultScannerScreen`, `ConnectionScreen`, `SettingsAndConsole`, and `OpenTorqueApp`.
  - `ui/components/` and `ui/theme/`: reusable gauges, vector icons, and dark automotive Material 3 styling.

## ELM327 Hardware & Safety Rules

1. **Half-duplex only:** Serialize every `sendCommand()` call with a Kotlin `Mutex` and wait for the `>` prompt terminator before sending the next command.
2. **Initialization sequence:** Always initialize with `ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0`.
3. **Android 12+ permissions:** Check/request `BLUETOOTH_CONNECT` and `BLUETOOTH_SCAN` cleanly before touching Bluetooth sockets or `bondedDevices`.
4. **Raw console logging:** Emit TX/RX/INFO/ERR entries through the `onLog` callback so users can export adapter logs for troubleshooting.

## Testing Without a Car (`MockEcuTransport`)

You can develop and verify almost everything on an emulator or desk phone using **Mock ECU**:

1. Launch the app and accept the one-time Driver Safety Disclaimer.
2. Tap **Connect** (or select **Mock ECU (Simulator)** in the **Connection** tab).
3. `MockEcuTransport` simulates:
   - Full ELM327 init (`ATZ` → `ATSP0`) ending each response with `>`
   - Smoothly fluctuating RPM (`010C`), Speed (`010D`), and Coolant Temp (`0105`)
   - Stored Mode `03` faults (`P0300`, `P0420`)
   - Mode `04` clearing (persisting until **Restore Demo Faults** or `resetFaults()` is called)
4. Open **Settings → Raw Console / Export Log** to inspect or share TX/RX traffic.

## Running Checks Locally

```bash
# Linux / macOS
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

```powershell
# Windows PowerShell
.\gradlew.bat testDebugUnitTest assembleDebug
```

## Submitting a Pull Request

1. Fork the repository and create a focused feature/fix branch from `main`.
2. Add or update JUnit tests in `app/src/test/` for any `obd/` or `transport/` changes.
3. Ensure `./gradlew testDebugUnitTest assembleDebug` passes with no errors.
4. Keep UI changes aligned with the dark automotive Material 3 theme and avoid adding unnecessary dependencies.
5. Open a PR describing the change, how it was tested (Mock ECU and/or vehicle/adapter model), and screenshots for UI updates.
