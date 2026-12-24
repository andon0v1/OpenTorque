# OpenTorque Project Rules

## Architecture & Tech Stack
- Use Kotlin, Jetpack Compose (Material 3), Coroutines, and MVVM (`StateFlow` in ViewModels).
- Keep packages modular under the main package:
    - `transport/`: `ObdTransport` interface (`connect`, `sendCommand`, `disconnect`) with `MockEcuTransport` (desk testing without a car) and `BluetoothClassicTransport` (SPP UUID `00001101-0000-1000-8000-00805F9B34FB`).
    - `obd/`: Pure Kotlin `ElmProtocol`, `PidDecoder`, and `DtcDecoder` with zero Android framework imports so unit tests run fast on local JVM and GitHub Actions.
    - `ui/`: Jetpack Compose screens (`DashboardScreen`, `FaultScannerScreen`, `ConnectionScreen`) and `ScannerViewModel`.

## ELM327 Hardware & Safety Rules
- ELM327 adapters are half-duplex: serialize every `sendCommand()` call using a Kotlin `Mutex` and wait for the `>` prompt character before sending the next command.
- Initialization sequence: `ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0`.
- Request Android 12+ runtime permissions (`BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`) cleanly before touching Bluetooth sockets.
- Add JUnit tests in `app/src/test/` for every PID hex formula and DTC byte decoder.