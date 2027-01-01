package com.andon0v.opentorque.obd

import java.util.Locale

enum class DtcSubsystem(val label: String, val bgLabel: String) {
    FUEL_AIR("Fuel/Air", "Гориво / Въздух"),
    IGNITION("Ignition", "Запалване"),
    EMISSIONS("Emissions", "Емисии"),
    SPEED_IDLE("Speed/Idle", "Скорост / Празен ход"),
    COMPUTER_OUTPUT("ECU/Output", "ЕБУ / Изходи"),
    TRANSMISSION("Transmission", "Трансмисия"),
    CHASSIS("Chassis", "Шаси"),
    BODY("Body", "Купе"),
    NETWORK("Network", "Мрежа / CAN"),
    POWERTRAIN("Powertrain", "Задвижване");

    fun localizedLabel(languageCode: String = "en"): String =
        if (languageCode.startsWith("bg", ignoreCase = true)) bgLabel else label
}

enum class DtcSeverity(val label: String, val bgLabel: String) {
    LOW("Info", "ИНФО"),
    MODERATE("Caution", "ВНИМАНИЕ"),
    HIGH("Severe", "КРИТИЧНО");

    fun localizedLabel(languageCode: String = "en"): String =
        if (languageCode.startsWith("bg", ignoreCase = true)) bgLabel else label
}

data class DtcInfo(
    val code: String,
    val title: String,
    val subsystem: DtcSubsystem,
    val severity: DtcSeverity,
    val isExactMatch: Boolean,
    val subsystemLabel: String = subsystem.label,
    val severityLabel: String = severity.label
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

    private val BG_ENTRIES: Map<String, String> = mapOf(
        // --- P00xx: Разпределителен вал и налягане на горивото ---
        "P0010" to "Верига на актуатора за позиция на всмукателния разпределителен вал (Банка 1)",
        "P0011" to "Прекалено изпреварване на всмукателния разпределителен вал (Банка 1)",
        "P0012" to "Прекалено закъснение на всмукателния разпределителен вал (Банка 1)",
        "P0013" to "Верига на актуатора за изпускателния разпределителен вал (Банка 1)",
        "P0014" to "Прекалено изпреварване на изпускателния разпределителен вал (Банка 1)",
        "P0016" to "Несъответствие между колянов и разпределителен вал (Банка 1, сензор A)",
        "P0017" to "Несъответствие между колянов и разпределителен вал (Банка 1, сензор B)",
        "P0087" to "Твърде ниско налягане в горивната рейка / система",
        "P0088" to "Твърде високо налягане в горивната рейка / система",
        "P0089" to "Неизправност на регулатора за налягане на горивото 1",

        // --- P01xx: Дебитомер (MAF), MAP, IAT, Охладителна течност, Дросел, O2, Смес ---
        "P0100" to "Неизправност във веригата на дебитомера (MAF)",
        "P0101" to "Дебитомер (MAF) – извън обхват / производителност",
        "P0102" to "Дебитомер (MAF) – нисък входен сигнал",
        "P0103" to "Дебитомер (MAF) – висок входен сигнал",
        "P0105" to "Верига на сензора за налягане във всмукателния колектор (MAP)",
        "P0106" to "Сензор за налягане в колектора (MAP) – извън обхват / производителност",
        "P0107" to "Сензор за налягане в колектора (MAP) – нисък сигнал",
        "P0108" to "Сензор за налягане в колектора (MAP) – висок сигнал",
        "P0110" to "Верига на сензора за температура на всмуквания въздух (IAT 1)",
        "P0112" to "Сензор за температура на всмуквания въздух (IAT 1) – нисък сигнал",
        "P0113" to "Сензор за температура на всмуквания въздух (IAT 1) – висок сигнал",
        "P0115" to "Неизправност във веригата на сензора за охладителна течност (ECT)",
        "P0116" to "Сензор за температура на охладителната течност – извън обхват",
        "P0117" to "Сензор за температура на охладителната течност – нисък сигнал",
        "P0118" to "Сензор за температура на охладителната течност – висок сигнал",
        "P0120" to "Верига на сензор A за позиция на дросела / педала",
        "P0121" to "Сензор A за позиция на дросела – извън обхват / производителност",
        "P0122" to "Сензор A за позиция на дросела – ниско напрежение",
        "P0123" to "Сензор A за позиция на дросела – високо напрежение",
        "P0128" to "Термостат – температурата на охладителната течност е под работната",
        "P0130" to "Верига на кислородния сензор (Банка 1, сензор 1)",
        "P0131" to "Кислороден сензор – ниско напрежение (Банка 1, сензор 1)",
        "P0132" to "Кислороден сензор – високо напрежение (Банка 1, сензор 1)",
        "P0133" to "Кислороден сензор – бавна реакция (Банка 1, сензор 1)",
        "P0134" to "Кислороден сензор – липса на активност (Банка 1, сензор 1)",
        "P0135" to "Верига на подгрева на кислородния сензор (Банка 1, сензор 1)",
        "P0136" to "Верига на кислородния сензор (Банка 1, сензор 2)",
        "P0141" to "Верига на подгрева на кислородния сензор (Банка 1, сензор 2)",
        "P0171" to "Твърде бедна горивна смес (Банка 1)",
        "P0172" to "Твърде богата горивна смес (Банка 1)",
        "P0174" to "Твърде бедна горивна смес (Банка 2)",
        "P0175" to "Твърде богата горивна смес (Банка 2)",

        // --- P02xx: Дюзи, прегряване, турбо / бууст ---
        "P0201" to "Отворена / неизправна верига на дюза – цилиндър 1",
        "P0202" to "Отворена / неизправна верига на дюза – цилиндър 2",
        "P0203" to "Отворена / неизправна верига на дюза – цилиндър 3",
        "P0204" to "Отворена / неизправна верига на дюза – цилиндър 4",
        "P0217" to "Прегряване на двигателя (твърде висока температура на охл. течност)",
        "P0234" to "Пренадуване на турбокомпресора / компресора (Overboost)",
        "P0236" to "Сензор за налягане на турбото A – извън обхват / производителност",
        "P0237" to "Сензор за налягане на турбото A – нисък сигнал",
        "P0238" to "Сензор за налягане на турбото A – висок сигнал",
        "P0243" to "Клапан за управление на налягането на турбото (Wastegate A)",
        "P0299" to "Недостатъчно налягане на турбокомпресора (Underboost)",

        // --- P03xx: Запалване и прекъсвания (Misfire) ---
        "P0300" to "Открити случайни / множествени прекъсвания на запалването",
        "P0301" to "Открито прекъсване на запалването в цилиндър 1",
        "P0302" to "Открито прекъсване на запалването в цилиндър 2",
        "P0303" to "Открито прекъсване на запалването в цилиндър 3",
        "P0304" to "Открито прекъсване на запалването в цилиндър 4",
        "P0305" to "Открито прекъсване на запалването в цилиндър 5",
        "P0306" to "Открито прекъсване на запалването в цилиндър 6",
        "P0307" to "Открито прекъсване на запалването в цилиндър 7",
        "P0308" to "Открито прекъсване на запалването в цилиндър 8",
        "P0325" to "Верига на детонационен сензор 1 (Банка 1)",
        "P0335" to "Верига на сензора за позиция на коляновия вал (CKP)",
        "P0336" to "Сензор за колянов вал (CKP) – извън обхват / производителност",
        "P0340" to "Верига на сензора за разпределителен вал A (CMP, Банка 1)",
        "P0341" to "Сензор за разпределителен вал A – извън обхват / производителност",
        "P0351" to "Запалителна бобина A – неизправност във веригата",
        "P0352" to "Запалителна бобина B – неизправност във веригата",
        "P0353" to "Запалителна бобина C – неизправност във веригата",
        "P0354" to "Запалителна бобина D – неизправност във веригата",

        // --- P04xx: Емисии (EGR, катализатор, EVAP) ---
        "P0400" to "Неизправност в потока на EGR системата",
        "P0401" to "Открит недостатъчен поток през EGR системата",
        "P0402" to "Открит прекомерен поток през EGR системата",
        "P0420" to "Ефективност на катализатора под прага (Банка 1)",
        "P0430" to "Ефективност на катализатора под прага (Банка 2)",
        "P0440" to "Неизправност в системата за горивни пари (EVAP)",
        "P0441" to "Неправилен поток на продухване в EVAP системата",
        "P0442" to "Открит малък теч в системата за горивни пари (EVAP)",
        "P0446" to "Верига на вентилационния клапан на EVAP системата",
        "P0455" to "Открит голям теч в системата за горивни пари (EVAP)",
        "P0456" to "Открит много малък теч в системата за горивни пари (EVAP)",

        // --- P05xx / P06xx: Скорост, празен ход, напрежение, ЕБУ ---
        "P0500" to "Неизправност в сензора за скорост на автомобила (VSS)",
        "P0505" to "Неизправност в системата за управление на празния ход",
        "P0506" to "Обороти на празен ход по-ниски от очакваните",
        "P0507" to "Обороти на празен ход по-високи от очакваните",
        "P0560" to "Неизправност в системното напрежение",
        "P0562" to "Ниско системно напрежение (акумулатор / алтернатор)",
        "P0563" to "Високо системно напрежение (презареждане)",
        "P0600" to "Неизправност в серийната комуникационна линия",
        "P0606" to "Грешка в процесора на ЕБУ (ECM/PCM)",

        // --- P07xx: Трансмисия ---
        "P0700" to "Грешка в системата за управление на трансмисията (заявка за MIL)",
        "P0715" to "Верига на сензора за входящи обороти / турбина на скоростната кутия",
        "P0720" to "Верига на сензора за изходящи обороти на скоростната кутия",
        "P0730" to "Неправилно предавателно отношение на трансмисията",
        "P0740" to "Верига на съединителя за блокиране на хидротрансформатора (TCC)",
        "P0750" to "Неизправност на соленоид A за превключване на предавките",

        // --- P2xxx: Разширени SAE кодове ---
        "P2002" to "Ефективност на DPF филтъра за твърди частици под прага (Банка 1)",
        "P2101" to "Мотор на електронния дросел – извън обхват / производителност",
        "P2135" to "Несъответствие между сензори A/B за позиция на дросела",
        "P2177" to "Твърде бедна смес извън празен ход (Банка 1)",
        "P2178" to "Твърде богата смес извън празен ход (Банка 1)",
        "P2187" to "Твърде бедна смес на празен ход (Банка 1)",
        "P2188" to "Твърде богата смес на празен ход (Банка 1)",
        "P2261" to "Механична неизправност на байпас клапана на турбото",
        "P2263" to "Неизправност в системата за налягане на турбокомпресора",

        // --- C0xxx / B0xxx / U0xxx: Шаси, Купе, Мрежа / CAN ---
        "C0035" to "Верига на преден ляв сензор за скорост на колелото (ABS)",
        "C0040" to "Верига на преден десен сензор за скорост на колелото (ABS)",
        "C0045" to "Верига на заден ляв сензор за скорост на колелото (ABS)",
        "C0050" to "Верига на заден десен сензор за скорост на колелото (ABS)",
        "B0001" to "Управление на предна въздушна възглавница на водача (степен 1)",
        "U0001" to "Неизправност във високоскоростната CAN комуникационна шина",
        "U0073" to "Комуникационната шина на модула (Bus A) е изключена",
        "U0100" to "Загубена комуникация с блока за управление на двигателя (ECM/PCM)",
        "U0101" to "Загубена комуникация с модула на трансмисията (TCM)",
        "U0121" to "Загубена комуникация с модула на ABS",
        "U0140" to "Загубена комуникация с модула за управление на купето (BCM)",
        "U0155" to "Загубена комуникация с арматурното табло (IPC)"
    )

    val indexedCount: Int
        get() = ENTRIES.size

    private fun isBulgarian(languageCode: String): Boolean =
        languageCode.trim().startsWith("bg", ignoreCase = true)

    fun lookupExactDescription(rawCode: String, languageCode: String = "en"): String? {
        val normalized = rawCode.trim().uppercase(Locale.US)
        val entry = ENTRIES[normalized] ?: return null
        return if (isBulgarian(languageCode)) {
            BG_ENTRIES[normalized] ?: entry.title
        } else {
            entry.title
        }
    }

    /**
     * Looks up [rawCode] in the built-in SAE J2012 dictionary, falling back to a structured
     * ISO/SAE subsystem & code-family description so no code ever renders blank.
     *
     * When [languageCode] starts with `"bg"`, returns Bulgarian descriptions, subsystem labels,
     * severity labels, and OEM fallback text, gracefully falling back to English for any
     * unindexed entry.
     */
    fun lookup(rawCode: String, languageCode: String = "en"): DtcInfo {
        val code = rawCode.trim().uppercase(Locale.US)
        val exact = ENTRIES[code]
        if (exact != null) {
            val localizedTitle = if (isBulgarian(languageCode)) {
                BG_ENTRIES[code] ?: exact.title
            } else {
                exact.title
            }
            return DtcInfo(
                code = code,
                title = localizedTitle,
                subsystem = exact.subsystem,
                severity = exact.severity,
                isExactMatch = true,
                subsystemLabel = exact.subsystem.localizedLabel(languageCode),
                severityLabel = exact.severity.localizedLabel(languageCode)
            )
        }
        return buildStructuredFallback(code, languageCode)
    }

    /**
     * Offline DTC search supporting exact 5-character codes (including OEM/unindexed fallback)
     * as well as partial code or description keyword filtering in the active [languageCode].
     */
    fun search(rawQuery: String, limit: Int = 25, languageCode: String = "en"): List<DtcInfo> {
        val trimmed = rawQuery.trim()
        val queryUpper = trimmed.uppercase(Locale.US)
        if (trimmed.isEmpty()) {
            return listOf("P0171", "P0300", "P0420", "P0299", "P0101", "P0128", "U0100", "C0035")
                .map { lookup(it, languageCode) }
        }

        val results = LinkedHashMap<String, DtcInfo>()
        if (DTC_PATTERN.matches(queryUpper)) {
            results[queryUpper] = lookup(queryUpper, languageCode)
        }

        val useBg = isBulgarian(languageCode)
        ENTRIES.forEach { (code, entry) ->
            if (results.size >= limit) return@forEach
            val localizedTitle = if (useBg) BG_ENTRIES[code] ?: entry.title else entry.title
            val localizedSubsystem = entry.subsystem.localizedLabel(languageCode)
            if (code.contains(queryUpper) ||
                entry.title.contains(trimmed, ignoreCase = true) ||
                localizedTitle.contains(trimmed, ignoreCase = true) ||
                entry.subsystem.label.contains(trimmed, ignoreCase = true) ||
                localizedSubsystem.contains(trimmed, ignoreCase = true)
            ) {
                results.putIfAbsent(
                    code,
                    DtcInfo(
                        code = code,
                        title = localizedTitle,
                        subsystem = entry.subsystem,
                        severity = entry.severity,
                        isExactMatch = true,
                        subsystemLabel = localizedSubsystem,
                        severityLabel = entry.severity.localizedLabel(languageCode)
                    )
                )
            }
        }
        return results.values.take(limit)
    }

    private fun buildStructuredFallback(code: String, languageCode: String): DtcInfo {
        val useBg = isBulgarian(languageCode)
        if (code.length < 2) {
            val subsystem = DtcSubsystem.POWERTRAIN
            val severity = DtcSeverity.MODERATE
            return DtcInfo(
                code = code.ifEmpty { "UNKNOWN" },
                title = if (useBg) {
                    "Неразпознат диагностичен код за грешка"
                } else {
                    "Unrecognized Diagnostic Trouble Code"
                },
                subsystem = subsystem,
                severity = severity,
                isExactMatch = false,
                subsystemLabel = subsystem.localizedLabel(languageCode),
                severityLabel = severity.localizedLabel(languageCode)
            )
        }

        val prefix = code[0]
        val scopeDigit = code[1]
        val familyDigit = code.getOrNull(2)

        val scopeLabel = if (useBg) {
            when (scopeDigit) {
                '0', '2' -> "SAE стандартен"
                '1', '3' -> "Производител-специфичен (OEM)"
                else -> "OBD-II"
            }
        } else {
            when (scopeDigit) {
                '0', '2' -> "SAE Generic"
                '1', '3' -> "Manufacturer-Specific (OEM)"
                else -> "OBD-II"
            }
        }

        val (subsystem, familyDetailEn, familyDetailBg, severity) = when (prefix) {
            'P' -> when (familyDigit) {
                '0', '1', '2' -> FallbackMeta(
                    DtcSubsystem.FUEL_AIR,
                    "Fuel & Air Metering / Induction",
                    "Гориво и въздух / Пълнене",
                    DtcSeverity.MODERATE
                )
                '3' -> FallbackMeta(
                    DtcSubsystem.IGNITION,
                    "Ignition System / Misfire",
                    "Запалителна система / Прекъсвания",
                    DtcSeverity.HIGH
                )
                '4' -> FallbackMeta(
                    DtcSubsystem.EMISSIONS,
                    "Auxiliary Emission Controls",
                    "Допълнителен контрол на емисиите",
                    DtcSeverity.MODERATE
                )
                '5' -> FallbackMeta(
                    DtcSubsystem.SPEED_IDLE,
                    "Vehicle Speed, Idle & Auxiliary Inputs",
                    "Скорост, празен ход и спомагателни входове",
                    DtcSeverity.MODERATE
                )
                '6' -> FallbackMeta(
                    DtcSubsystem.COMPUTER_OUTPUT,
                    "Computer & Output Circuits",
                    "ЕБУ и изходни вериги",
                    DtcSeverity.HIGH
                )
                '7', '8', '9' -> FallbackMeta(
                    DtcSubsystem.TRANSMISSION,
                    "Transmission / Drivetrain",
                    "Трансмисия / Силово предаване",
                    DtcSeverity.HIGH
                )
                else -> FallbackMeta(
                    DtcSubsystem.POWERTRAIN,
                    "Powertrain Control",
                    "Управление на задвижването",
                    DtcSeverity.MODERATE
                )
            }

            'C' -> FallbackMeta(
                DtcSubsystem.CHASSIS,
                "Chassis / ABS / Stability Control",
                "Шаси / ABS / Стабилност",
                DtcSeverity.MODERATE
            )
            'B' -> FallbackMeta(
                DtcSubsystem.BODY,
                "Body / SRS / Cabin Electronics",
                "Купе / SRS / Салонна електроника",
                DtcSeverity.LOW
            )
            'U' -> FallbackMeta(
                DtcSubsystem.NETWORK,
                "CAN / Vehicle Network Communication",
                "Мрежа / CAN комуникация",
                DtcSeverity.MODERATE
            )
            else -> FallbackMeta(
                DtcSubsystem.POWERTRAIN,
                "Powertrain Control",
                "Управление на задвижването",
                DtcSeverity.MODERATE
            )
        }

        val title = if (useBg) {
            "$scopeLabel – $familyDetailBg ($code)"
        } else {
            "$scopeLabel $familyDetailEn Fault ($code)"
        }

        return DtcInfo(
            code = code,
            title = title,
            subsystem = subsystem,
            severity = severity,
            isExactMatch = false,
            subsystemLabel = subsystem.localizedLabel(languageCode),
            severityLabel = severity.localizedLabel(languageCode)
        )
    }

    private data class FallbackMeta(
        val subsystem: DtcSubsystem,
        val familyDetailEn: String,
        val familyDetailBg: String,
        val severity: DtcSeverity
    )
}
