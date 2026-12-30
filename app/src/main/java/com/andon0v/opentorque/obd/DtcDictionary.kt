package com.andon0v.opentorque.obd

import java.util.Locale

enum class DtcSubsystem(val label: String) {
    FUEL_AIR("Fuel/Air"),
    IGNITION("Ignition"),
    EMISSIONS("Emissions"),
    SPEED_IDLE("Speed/Idle"),
    COMPUTER_OUTPUT("ECU/Output"),
    TRANSMISSION("Transmission"),
    CHASSIS("Chassis"),
    BODY("Body"),
    NETWORK("Network"),
    POWERTRAIN("Powertrain")
}

enum class DtcSeverity(val label: String) {
    LOW("Info"),
    MODERATE("Caution"),
    HIGH("Severe")
}

data class DtcInfo(
    val code: String,
    val title: String,
    val subsystem: DtcSubsystem,
    val severity: DtcSeverity,
    val isExactMatch: Boolean
)

/**
 * Pure Kotlin offline SAE J2012 DTC dictionary with structured ISO/SAE subsystem & code-family
 * fallbacks so no fault code (including manufacturer-specific `P1xxx`/`P3xxx` codes) ever renders blank.
 *
 * Zero Android framework dependencies.
 */
object DtcDictionary {

    private data class Entry(
        val title: String,
        val subsystem: DtcSubsystem,
        val severity: DtcSeverity
    )

    private val DTC_PATTERN = Regex("^[PCBU][0-3][0-9A-F]{3}$")

    private val ENTRIES: Map<String, Entry> = linkedMapOf(
        // --- P00xx: Fuel & Air / Cam / Boost / Fuel Pressure ---
        "P0010" to Entry("Intake Camshaft Position Actuator Circuit (Bank 1)", DtcSubsystem.IGNITION, DtcSeverity.MODERATE),
        "P0011" to Entry("Intake Camshaft Position Timing Over-Advanced (Bank 1)", DtcSubsystem.IGNITION, DtcSeverity.MODERATE),
        "P0012" to Entry("Intake Camshaft Position Timing Over-Retarded (Bank 1)", DtcSubsystem.IGNITION, DtcSeverity.MODERATE),
        "P0013" to Entry("Exhaust Camshaft Position Actuator Circuit (Bank 1)", DtcSubsystem.IGNITION, DtcSeverity.MODERATE),
        "P0014" to Entry("Exhaust Camshaft Position Timing Over-Advanced (Bank 1)", DtcSubsystem.IGNITION, DtcSeverity.MODERATE),
        "P0016" to Entry("Crankshaft/Camshaft Position Correlation (Bank 1 Sensor A)", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0017" to Entry("Crankshaft/Camshaft Position Correlation (Bank 1 Sensor B)", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0030" to Entry("HO2S Heater Control Circuit (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0036" to Entry("HO2S Heater Control Circuit (Bank 1 Sensor 2)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0087" to Entry("Fuel Rail/System Pressure Too Low", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0088" to Entry("Fuel Rail/System Pressure Too High", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0089" to Entry("Fuel Pressure Regulator 1 Performance", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),

        // --- P01xx: Fuel & Air Metering (MAF, MAP, IAT, ECT, TPS, O2, Fuel Trims) ---
        "P0100" to Entry("Mass or Volume Air Flow Circuit Malfunction", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0101" to Entry("Mass or Volume Air Flow Circuit Range/Performance", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0102" to Entry("Mass or Volume Air Flow Circuit Low Input", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0103" to Entry("Mass or Volume Air Flow Circuit High Input", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0105" to Entry("Manifold Absolute Pressure/Barometric Pressure Circuit", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0106" to Entry("Manifold Absolute Pressure/Barometric Pressure Circuit Range/Performance", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0107" to Entry("Manifold Absolute Pressure/Barometric Pressure Circuit Low", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0108" to Entry("Manifold Absolute Pressure/Barometric Pressure Circuit High", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0110" to Entry("Intake Air Temperature Sensor 1 Circuit", DtcSubsystem.FUEL_AIR, DtcSeverity.LOW),
        "P0112" to Entry("Intake Air Temperature Sensor 1 Circuit Low", DtcSubsystem.FUEL_AIR, DtcSeverity.LOW),
        "P0113" to Entry("Intake Air Temperature Sensor 1 Circuit High", DtcSubsystem.FUEL_AIR, DtcSeverity.LOW),
        "P0115" to Entry("Engine Coolant Temperature Circuit Malfunction", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0116" to Entry("Engine Coolant Temperature Circuit Range/Performance", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0117" to Entry("Engine Coolant Temperature Circuit Low", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0118" to Entry("Engine Coolant Temperature Circuit High", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0120" to Entry("Throttle/Pedal Position Sensor/Switch A Circuit", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0121" to Entry("Throttle/Pedal Position Sensor/Switch A Range/Performance", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0122" to Entry("Throttle/Pedal Position Sensor/Switch A Circuit Low", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0123" to Entry("Throttle/Pedal Position Sensor/Switch A Circuit High", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0128" to Entry("Coolant Thermostat (Coolant Temperature Below Thermostat Regulating Temperature)", DtcSubsystem.FUEL_AIR, DtcSeverity.LOW),
        "P0130" to Entry("O2 Sensor Circuit (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0131" to Entry("O2 Sensor Circuit Low Voltage (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0132" to Entry("O2 Sensor Circuit High Voltage (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0133" to Entry("O2 Sensor Circuit Slow Response (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0134" to Entry("O2 Sensor Circuit No Activity Detected (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0135" to Entry("O2 Sensor Heater Circuit (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0136" to Entry("O2 Sensor Circuit (Bank 1 Sensor 2)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0137" to Entry("O2 Sensor Circuit Low Voltage (Bank 1 Sensor 2)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0138" to Entry("O2 Sensor Circuit High Voltage (Bank 1 Sensor 2)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0140" to Entry("O2 Sensor Circuit No Activity Detected (Bank 1 Sensor 2)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0141" to Entry("O2 Sensor Heater Circuit (Bank 1 Sensor 2)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0150" to Entry("O2 Sensor Circuit (Bank 2 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0155" to Entry("O2 Sensor Heater Circuit (Bank 2 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0161" to Entry("O2 Sensor Heater Circuit (Bank 2 Sensor 2)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0171" to Entry("System Too Lean (Bank 1)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0172" to Entry("System Too Rich (Bank 1)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0174" to Entry("System Too Lean (Bank 2)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0175" to Entry("System Too Rich (Bank 2)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0190" to Entry("Fuel Rail Pressure Sensor A Circuit", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0191" to Entry("Fuel Rail Pressure Sensor A Circuit Range/Performance", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),

        // --- P02xx: Injectors, Boost / Turbo / Supercharger ---
        "P0201" to Entry("Injector Circuit/Open - Cylinder 1", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0202" to Entry("Injector Circuit/Open - Cylinder 2", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0203" to Entry("Injector Circuit/Open - Cylinder 3", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0204" to Entry("Injector Circuit/Open - Cylinder 4", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0217" to Entry("Engine Coolant Over Temperature Condition", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0234" to Entry("Turbocharger/Supercharger Overboost Condition", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P0236" to Entry("Turbocharger/Supercharger Boost Sensor A Circuit Range/Performance", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0237" to Entry("Turbocharger/Supercharger Boost Sensor A Circuit Low", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0238" to Entry("Turbocharger/Supercharger Boost Sensor A Circuit High", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0243" to Entry("Turbocharger/Supercharger Wastegate Solenoid A", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P0299" to Entry("Turbocharger/Supercharger Underboost Condition", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),

        // --- P03xx: Ignition System & Misfires ---
        "P0300" to Entry("Random/Multiple Cylinder Misfire Detected", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0301" to Entry("Cylinder 1 Misfire Detected", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0302" to Entry("Cylinder 2 Misfire Detected", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0303" to Entry("Cylinder 3 Misfire Detected", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0304" to Entry("Cylinder 4 Misfire Detected", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0305" to Entry("Cylinder 5 Misfire Detected", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0306" to Entry("Cylinder 6 Misfire Detected", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0307" to Entry("Cylinder 7 Misfire Detected", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0308" to Entry("Cylinder 8 Misfire Detected", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0325" to Entry("Knock Sensor 1 Circuit (Bank 1 or Single Sensor)", DtcSubsystem.IGNITION, DtcSeverity.MODERATE),
        "P0326" to Entry("Knock Sensor 1 Circuit Range/Performance (Bank 1)", DtcSubsystem.IGNITION, DtcSeverity.MODERATE),
        "P0335" to Entry("Crankshaft Position Sensor A Circuit", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0336" to Entry("Crankshaft Position Sensor A Circuit Range/Performance", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0340" to Entry("Camshaft Position Sensor A Circuit (Bank 1 or Single Sensor)", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0341" to Entry("Camshaft Position Sensor A Circuit Range/Performance (Bank 1)", DtcSubsystem.IGNITION, DtcSeverity.MODERATE),
        "P0351" to Entry("Ignition Coil A Primary/Secondary Circuit", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0352" to Entry("Ignition Coil B Primary/Secondary Circuit", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0353" to Entry("Ignition Coil C Primary/Secondary Circuit", DtcSubsystem.IGNITION, DtcSeverity.HIGH),
        "P0354" to Entry("Ignition Coil D Primary/Secondary Circuit", DtcSubsystem.IGNITION, DtcSeverity.HIGH),

        // --- P04xx: Auxiliary Emission Controls (EGR, Catalyst, EVAP) ---
        "P0400" to Entry("Exhaust Gas Recirculation Flow Malfunction", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0401" to Entry("Exhaust Gas Recirculation Flow Insufficient Detected", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0402" to Entry("Exhaust Gas Recirculation Flow Excessive Detected", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0410" to Entry("Secondary Air Injection System Malfunction", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0411" to Entry("Secondary Air Injection System Incorrect Flow Detected", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0420" to Entry("Catalyst System Efficiency Below Threshold (Bank 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0430" to Entry("Catalyst System Efficiency Below Threshold (Bank 2)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0440" to Entry("Evaporative Emission System", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0441" to Entry("Evaporative Emission System Incorrect Purge Flow", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0442" to Entry("Evaporative Emission System Leak Detected (Small Leak)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0446" to Entry("Evaporative Emission System Vent Control Circuit", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P0455" to Entry("Evaporative Emission System Leak Detected (Large Leak)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P0456" to Entry("Evaporative Emission System Leak Detected (Very Small Leak)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),

        // --- P05xx / P06xx: Speed, Idle, Charging & ECU ---
        "P0500" to Entry("Vehicle Speed Sensor A", DtcSubsystem.SPEED_IDLE, DtcSeverity.MODERATE),
        "P0505" to Entry("Idle Air Control System", DtcSubsystem.SPEED_IDLE, DtcSeverity.MODERATE),
        "P0506" to Entry("Idle Air Control System RPM Lower Than Expected", DtcSubsystem.SPEED_IDLE, DtcSeverity.MODERATE),
        "P0507" to Entry("Idle Air Control System RPM Higher Than Expected", DtcSubsystem.SPEED_IDLE, DtcSeverity.MODERATE),
        "P0560" to Entry("System Voltage Malfunction", DtcSubsystem.COMPUTER_OUTPUT, DtcSeverity.MODERATE),
        "P0562" to Entry("System Voltage Low", DtcSubsystem.COMPUTER_OUTPUT, DtcSeverity.HIGH),
        "P0563" to Entry("System Voltage High", DtcSubsystem.COMPUTER_OUTPUT, DtcSeverity.HIGH),
        "P0600" to Entry("Serial Communication Link Malfunction", DtcSubsystem.COMPUTER_OUTPUT, DtcSeverity.HIGH),
        "P0606" to Entry("ECM/PCM Processor Fault", DtcSubsystem.COMPUTER_OUTPUT, DtcSeverity.HIGH),

        // --- P07xx: Transmission ---
        "P0700" to Entry("Transmission Control System (MIL Request)", DtcSubsystem.TRANSMISSION, DtcSeverity.HIGH),
        "P0715" to Entry("Input/Turbine Speed Sensor A Circuit", DtcSubsystem.TRANSMISSION, DtcSeverity.HIGH),
        "P0720" to Entry("Output Speed Sensor Circuit", DtcSubsystem.TRANSMISSION, DtcSeverity.HIGH),
        "P0730" to Entry("Incorrect Gear Ratio", DtcSubsystem.TRANSMISSION, DtcSeverity.HIGH),
        "P0740" to Entry("Torque Converter Clutch Circuit/Open", DtcSubsystem.TRANSMISSION, DtcSeverity.MODERATE),
        "P0750" to Entry("Shift Solenoid A Malfunction", DtcSubsystem.TRANSMISSION, DtcSeverity.HIGH),

        // --- P2xxx: Extended SAE Generic Powertrain (Wideband, DPF, Boost, Trim) ---
        "P2002" to Entry("Diesel Particulate Filter Efficiency Below Threshold (Bank 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P2004" to Entry("Intake Manifold Runner Control Stuck Open (Bank 1)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P2096" to Entry("Post Catalyst Fuel Trim System Too Lean (Bank 1)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P2097" to Entry("Post Catalyst Fuel Trim System Too Rich (Bank 1)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P2101" to Entry("Throttle Actuator Control Motor Circuit Range/Performance", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P2135" to Entry("Throttle/Pedal Position Sensor/Switch A/B Voltage Correlation", DtcSubsystem.FUEL_AIR, DtcSeverity.HIGH),
        "P2177" to Entry("System Too Lean Off Idle (Bank 1)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P2178" to Entry("System Too Rich Off Idle (Bank 1)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P2187" to Entry("System Too Lean at Idle (Bank 1)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P2188" to Entry("System Too Rich at Idle (Bank 1)", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P2195" to Entry("O2 Sensor Signal Biased/Stuck Lean (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P2196" to Entry("O2 Sensor Signal Biased/Stuck Rich (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P2237" to Entry("O2 Sensor Positive Current Control Circuit/Open (Bank 1 Sensor 1)", DtcSubsystem.EMISSIONS, DtcSeverity.MODERATE),
        "P2261" to Entry("Turbocharger/Supercharger Bypass Valve Mechanical", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P2263" to Entry("Turbocharger/Supercharger Boost System Performance", DtcSubsystem.FUEL_AIR, DtcSeverity.MODERATE),
        "P2270" to Entry("O2 Sensor Signal Biased/Stuck Lean (Bank 1 Sensor 2)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),
        "P2271" to Entry("O2 Sensor Signal Biased/Stuck Rich (Bank 1 Sensor 2)", DtcSubsystem.EMISSIONS, DtcSeverity.LOW),

        // --- C0xxx: Chassis / ABS / Wheel Speed ---
        "C0035" to Entry("Left Front Wheel Speed Sensor Circuit", DtcSubsystem.CHASSIS, DtcSeverity.MODERATE),
        "C0040" to Entry("Right Front Wheel Speed Sensor Circuit", DtcSubsystem.CHASSIS, DtcSeverity.MODERATE),
        "C0045" to Entry("Left Rear Wheel Speed Sensor Circuit", DtcSubsystem.CHASSIS, DtcSeverity.MODERATE),
        "C0050" to Entry("Right Rear Wheel Speed Sensor Circuit", DtcSubsystem.CHASSIS, DtcSeverity.MODERATE),
        "C0265" to Entry("EBCM Motor Relay Circuit", DtcSubsystem.CHASSIS, DtcSeverity.HIGH),

        // --- B0xxx: Body / SRS / Cabin ---
        "B0001" to Entry("Driver Frontal Stage 1 Deployment Control", DtcSubsystem.BODY, DtcSeverity.HIGH),
        "B0010" to Entry("Passenger Frontal Stage 1 Deployment Control", DtcSubsystem.BODY, DtcSeverity.HIGH),
        "B0100" to Entry("Electronic Frontal Sensor 1 Malfunction", DtcSubsystem.BODY, DtcSeverity.HIGH),

        // --- U0xxx: Network / CAN Bus ---
        "U0001" to Entry("High Speed CAN Communication Bus", DtcSubsystem.NETWORK, DtcSeverity.HIGH),
        "U0073" to Entry("Control Module Communication Bus A Off", DtcSubsystem.NETWORK, DtcSeverity.HIGH),
        "U0100" to Entry("Lost Communication with ECM/PCM A", DtcSubsystem.NETWORK, DtcSeverity.HIGH),
        "U0101" to Entry("Lost Communication with TCM", DtcSubsystem.NETWORK, DtcSeverity.HIGH),
        "U0121" to Entry("Lost Communication with Anti-Lock Brake System (ABS) Control Module", DtcSubsystem.NETWORK, DtcSeverity.MODERATE),
        "U0140" to Entry("Lost Communication with Body Control Module", DtcSubsystem.NETWORK, DtcSeverity.MODERATE),
        "U0155" to Entry("Lost Communication with Instrument Panel Cluster (IPC) Control Module", DtcSubsystem.NETWORK, DtcSeverity.MODERATE)
    )

    val indexedCount: Int
        get() = ENTRIES.size

    fun lookupExactDescription(rawCode: String): String? {
        val normalized = rawCode.trim().uppercase(Locale.US)
        return ENTRIES[normalized]?.title
    }

    /**
     * Looks up [rawCode] in the built-in SAE J2012 dictionary, falling back to a structured
     * ISO/SAE subsystem & code-family description so no code ever renders blank.
     */
    fun lookup(rawCode: String): DtcInfo {
        val code = rawCode.trim().uppercase(Locale.US)
        val exact = ENTRIES[code]
        if (exact != null) {
            return DtcInfo(
                code = code,
                title = exact.title,
                subsystem = exact.subsystem,
                severity = exact.severity,
                isExactMatch = true
            )
        }
        return buildStructuredFallback(code)
    }

    /**
     * Offline DTC search supporting exact 5-character codes (including OEM/unindexed fallback)
     * as well as partial code or description keyword filtering.
     */
    fun search(rawQuery: String, limit: Int = 25): List<DtcInfo> {
        val query = rawQuery.trim().uppercase(Locale.US)
        if (query.isEmpty()) {
            return listOf("P0171", "P0300", "P0420", "P0299", "P0101", "P0128", "U0100", "C0035")
                .map { lookup(it) }
        }

        val results = LinkedHashMap<String, DtcInfo>()
        if (DTC_PATTERN.matches(query)) {
            results[query] = lookup(query)
        }

        ENTRIES.forEach { (code, entry) ->
            if (results.size >= limit) return@forEach
            if (code.contains(query) || entry.title.uppercase(Locale.US).contains(query) ||
                entry.subsystem.label.uppercase(Locale.US).contains(query)
            ) {
                results.putIfAbsent(
                    code,
                    DtcInfo(
                        code = code,
                        title = entry.title,
                        subsystem = entry.subsystem,
                        severity = entry.severity,
                        isExactMatch = true
                    )
                )
            }
        }
        return results.values.take(limit)
    }

    private fun buildStructuredFallback(code: String): DtcInfo {
        if (code.length < 2) {
            return DtcInfo(
                code = code.ifEmpty { "UNKNOWN" },
                title = "Unrecognized Diagnostic Trouble Code",
                subsystem = DtcSubsystem.POWERTRAIN,
                severity = DtcSeverity.MODERATE,
                isExactMatch = false
            )
        }

        val prefix = code[0]
        val scopeDigit = code[1]
        val familyDigit = code.getOrNull(2)

        val scopeLabel = when (scopeDigit) {
            '0', '2' -> "SAE Generic"
            '1', '3' -> "Manufacturer-Specific (OEM)"
            else -> "OBD-II"
        }

        val (subsystem, familyDetail, severity) = when (prefix) {
            'P' -> when (familyDigit) {
                '0', '1', '2' -> Triple(DtcSubsystem.FUEL_AIR, "Fuel & Air Metering / Induction", DtcSeverity.MODERATE)
                '3' -> Triple(DtcSubsystem.IGNITION, "Ignition System / Misfire", DtcSeverity.HIGH)
                '4' -> Triple(DtcSubsystem.EMISSIONS, "Auxiliary Emission Controls", DtcSeverity.MODERATE)
                '5' -> Triple(DtcSubsystem.SPEED_IDLE, "Vehicle Speed, Idle & Auxiliary Inputs", DtcSeverity.MODERATE)
                '6' -> Triple(DtcSubsystem.COMPUTER_OUTPUT, "Computer & Output Circuits", DtcSeverity.HIGH)
                '7', '8', '9' -> Triple(DtcSubsystem.TRANSMISSION, "Transmission / Drivetrain", DtcSeverity.HIGH)
                else -> Triple(DtcSubsystem.POWERTRAIN, "Powertrain Control", DtcSeverity.MODERATE)
            }

            'C' -> Triple(DtcSubsystem.CHASSIS, "Chassis / ABS / Stability Control", DtcSeverity.MODERATE)
            'B' -> Triple(DtcSubsystem.BODY, "Body / SRS / Cabin Electronics", DtcSeverity.LOW)
            'U' -> Triple(DtcSubsystem.NETWORK, "CAN / Vehicle Network Communication", DtcSeverity.MODERATE)
            else -> Triple(DtcSubsystem.POWERTRAIN, "Powertrain Control", DtcSeverity.MODERATE)
        }

        return DtcInfo(
            code = code,
            title = "$scopeLabel $familyDetail Fault ($code)",
            subsystem = subsystem,
            severity = severity,
            isExactMatch = false
        )
    }
}
