package com.andon0v.opentorque.obd

import java.util.Locale
import kotlin.math.abs

enum class FuelTypePreset(
    val label: String,
    val stoichAfr: Double,
    val densityGramsPerLiter: Double
) {
    PETROL("Petrol 14.7", 14.7, 737.0),
    E10("E10 14.1", 14.1, 742.0),
    LPG("LPG 15.5", 15.5, 540.0),
    DIESEL("Diesel 14.5", 14.5, 835.0)
}

/**
 * Universal vehicle calibration profile used by [DerivedTelemetryCalculator].
 * Defaults out-of-the-box to a neutral universal baseline (`Standard 1.6L Petrol`).
 */
data class VehicleProfile(
    val name: String = DEFAULT_NAME,
    val displacementLiters: Double = DEFAULT_DISPLACEMENT_LITERS,
    val vehicleMassKg: Double = DEFAULT_MASS_KG,
    val stoichAfr: Double = DEFAULT_STOICH_AFR,
    val barometricKpa: Double = DEFAULT_BAROMETRIC_KPA,
    val fuelDensityGramsPerLiter: Double = DEFAULT_FUEL_DENSITY_G_PER_L
) {
    companion object {
        const val DEFAULT_NAME = "Standard 1.6L Petrol"
        const val DEFAULT_DISPLACEMENT_LITERS = 1.6
        const val DEFAULT_MASS_KG = 1400.0
        const val DEFAULT_STOICH_AFR = 14.7
        const val DEFAULT_BAROMETRIC_KPA = 101.325
        const val DEFAULT_FUEL_DENSITY_G_PER_L = 737.0

        val DEFAULT = VehicleProfile()
    }
}

/**
 * Universal quick-fill vehicle profile templates selectable from Settings.
 */
enum class VehicleProfileTemplate(
    val label: String,
    val profile: VehicleProfile?
) {
    COMPACT_PETROL(
        label = "1.4L–1.6L Compact",
        profile = VehicleProfile(
            name = "Standard 1.6L Petrol",
            displacementLiters = 1.6,
            vehicleMassKg = 1400.0,
            stoichAfr = 14.7,
            barometricKpa = 101.325,
            fuelDensityGramsPerLiter = 737.0
        )
    ),
    FORCED_INDUCTION(
        label = "1.8L–2.0L Turbo / Supercharged",
        profile = VehicleProfile(
            name = "1.8L–2.0L Turbo / Supercharged",
            displacementLiters = 1.8,
            vehicleMassKg = 1475.0,
            stoichAfr = 14.7,
            barometricKpa = 101.325,
            fuelDensityGramsPerLiter = 737.0
        )
    ),
    TURBO_DIESEL(
        label = "2.0L Turbo Diesel",
        profile = VehicleProfile(
            name = "2.0L Turbo Diesel",
            displacementLiters = 2.0,
            vehicleMassKg = 1550.0,
            stoichAfr = 14.5,
            barometricKpa = 101.325,
            fuelDensityGramsPerLiter = 835.0
        )
    ),
    V6_SUV(
        label = "3.0L+ V6 / SUV",
        profile = VehicleProfile(
            name = "3.0L+ V6 / SUV",
            displacementLiters = 3.0,
            vehicleMassKg = 2050.0,
            stoichAfr = 14.7,
            barometricKpa = 101.325,
            fuelDensityGramsPerLiter = 737.0
        )
    ),
    CUSTOM(
        label = "Custom",
        profile = null
    );

    companion object {
        fun match(profile: VehicleProfile): VehicleProfileTemplate {
            return entries.firstOrNull { template ->
                val p = template.profile ?: return@firstOrNull false
                abs(p.displacementLiters - profile.displacementLiters) < 0.05 &&
                    abs(p.vehicleMassKg - profile.vehicleMassKg) < 10.0 &&
                    abs(p.stoichAfr - profile.stoichAfr) < 0.05
            } ?: CUSTOM
        }
    }
}

/**
 * Canonical native telemetry input for a single polling tick.
 */
data class TelemetryTickInput(
    val rpm: Double? = null,
    val speedKmh: Int? = null,
    val mapKpa: Int? = null,
    val barometricKpa: Int? = null,
    val intakeTempC: Int? = null,
    val mafGs: Double? = null,
    val engineLoadPct: Double? = null,
    val widebandLambda: Double? = null
)

/**
 * Derived/virtual gauges calculated with zero extra OBD-II bus requests.
 * All values remain in canonical SAE/SI units (`bar`, `:1`, `%`, `L/100km`, `ms`, `kW`, `Nm`).
 */
data class DerivedTelemetrySnapshot(
    val measuredAfr: Double? = null,
    val boostBar: Double? = null,
    val effectiveBarometricKpa: Double = VehicleProfile.DEFAULT_BAROMETRIC_KPA,
    val volumetricEfficiencyPct: Double? = null,
    val instantFuelEconomyLPer100Km: Double? = null,
    val averageFuelEconomyLPer100Km: Double? = null,
    val movingTimeMs: Long = 0L,
    val stationaryTimeMs: Long = 0L,
    val wheelPowerKw: Double? = null,
    val engineTorqueNm: Double? = null
)

/**
 * Pure Kotlin stateful calculator producing derived gauges and monotonic trip timers
 * from standard Mode 01 telemetry without issuing extra OBD-II requests.
 *
 * Zero Android framework dependencies.
 */
class DerivedTelemetryCalculator(
    private var profile: VehicleProfile = VehicleProfile.DEFAULT
) {
    private var lastTickMs: Long? = null
    private var prevSpeedMs: Double? = null
    private var smoothedPowerKw: Double = 0.0

    private var movingTimeMs: Long = 0L
    private var stationaryTimeMs: Long = 0L
    private var totalFuelLiters: Double = 0.0
    private var totalDistanceKm: Double = 0.0

    fun updateProfile(newProfile: VehicleProfile) {
        profile = newProfile.copy(
            displacementLiters = newProfile.displacementLiters.coerceIn(0.5, 12.0),
            vehicleMassKg = newProfile.vehicleMassKg.coerceIn(500.0, 10_000.0),
            stoichAfr = newProfile.stoichAfr.coerceIn(8.0, 25.0),
            barometricKpa = newProfile.barometricKpa.coerceIn(60.0, 115.0),
            fuelDensityGramsPerLiter = newProfile.fuelDensityGramsPerLiter.coerceIn(450.0, 950.0)
        )
    }

    fun currentProfile(): VehicleProfile = profile

    fun reset() {
        lastTickMs = null
        prevSpeedMs = null
        smoothedPowerKw = 0.0
        movingTimeMs = 0L
        stationaryTimeMs = 0L
        totalFuelLiters = 0.0
        totalDistanceKm = 0.0
    }

    /**
     * Advances session timers, fuel/distance integrators, and power/torque smoothing
     * using monotonic [nowMs] (defaults to `System.nanoTime() / 1_000_000L`).
     */
    fun compute(
        input: TelemetryTickInput,
        nowMs: Long = System.nanoTime() / NANOS_PER_MS
    ): DerivedTelemetrySnapshot {
        val dtMs = lastTickMs?.let { prev ->
            (nowMs - prev).coerceIn(0L, MAX_TICK_DELTA_MS)
        } ?: 0L
        lastTickMs = nowMs
        val dtSec = dtMs / 1000.0

        val speedKmh = input.speedKmh
        if (dtMs > 0L && speedKmh != null) {
            if (speedKmh > 0) {
                movingTimeMs += dtMs
            } else {
                stationaryTimeMs += dtMs
            }
        }

        // Dynamic barometric baseline: prefer live PID 0133 when valid, fallback to profile baseline (101.325 kPa)
        val effectiveBaroKpa = input.barometricKpa
            ?.takeIf { it in 60..115 }
            ?.toDouble()
            ?: profile.barometricKpa

        // 1. Measured AFR from Wideband Lambda (0124)
        val measuredAfr = input.widebandLambda?.let { lambda ->
            lambda * profile.stoichAfr
        }

        // 2. Boost / Vacuum in bar relative to ambient barometric pressure
        val boostBar = input.mapKpa?.let { map ->
            (map - effectiveBaroKpa) / 100.0
        }

        // 3. Theoretical 100% VE air mass flow (g/s) for 4-stroke engine:
        //    MAF_100% = (RPM / 120) * V_d(L) * (MAP_kPa / (R_air * T_K))
        val tempKelvin = ((input.intakeTempC ?: DEFAULT_IAT_C) + KELVIN_OFFSET).coerceAtLeast(200.0)
        val theoreticalMafGs = if (input.rpm != null && input.rpm > 0.0 && input.mapKpa != null && input.mapKpa > 0) {
            (input.rpm / 120.0) * profile.displacementLiters * (input.mapKpa / (SPECIFIC_GAS_CONSTANT_AIR * tempKelvin))
        } else {
            null
        }

        // 4. Volumetric Efficiency (%): prefer real 0110 MAF vs theoretical air mass; fallback to load/MAP estimate
        val volumetricEfficiencyPct = when {
            input.mafGs != null && theoreticalMafGs != null && theoreticalMafGs > 0.01 -> {
                ((input.mafGs / theoreticalMafGs) * 100.0).coerceIn(0.0, 150.0)
            }
            input.engineLoadPct != null -> {
                input.engineLoadPct.coerceIn(0.0, 150.0)
            }
            input.mapKpa != null -> {
                ((input.mapKpa / effectiveBaroKpa) * ASSUMED_SPEED_DENSITY_VE * 100.0).coerceIn(0.0, 150.0)
            }
            else -> null
        }

        // 5. Fuel Economy (Instant & Session Average)
        val effectiveMafGs = input.mafGs ?: theoreticalMafGs?.times(ASSUMED_SPEED_DENSITY_VE)
        val effectiveAfr = (measuredAfr ?: profile.stoichAfr).coerceAtLeast(5.0)
        val fuelLitersPerSec = effectiveMafGs?.let { maf ->
            val fuelGramsPerSec = maf / effectiveAfr
            (fuelGramsPerSec / profile.fuelDensityGramsPerLiter).coerceAtLeast(0.0)
        }

        if (dtSec > 0.0) {
            if (fuelLitersPerSec != null) {
                totalFuelLiters += fuelLitersPerSec * dtSec
            }
            if (speedKmh != null && speedKmh > 0) {
                totalDistanceKm += (speedKmh / 3600.0) * dtSec
            }
        }

        val instantFuelEconomyLPer100Km = when {
            speedKmh == null -> null
            speedKmh <= 0 -> 0.0
            fuelLitersPerSec == null -> null
            else -> {
                val fuelLitersPerHour = fuelLitersPerSec * 3600.0
                ((fuelLitersPerHour / speedKmh.toDouble()) * 100.0).coerceIn(0.0, MAX_FUEL_ECONOMY_L100)
            }
        }

        val averageFuelEconomyLPer100Km = if (totalDistanceKm >= MIN_AVG_ECONOMY_DISTANCE_KM) {
            ((totalFuelLiters / totalDistanceKm) * 100.0).coerceIn(0.0, MAX_FUEL_ECONOMY_L100)
        } else if (speedKmh != null) {
            0.0
        } else {
            null
        }

        // 6. Wheel Power (kW) & Engine Torque Est. (Nm)
        val currentSpeedMs = speedKmh?.let { it / 3.6 }
        val wheelPowerKw: Double?
        val engineTorqueNm: Double?
        if (speedKmh != null && speedKmh > MIN_POWER_SPEED_KMH && input.rpm != null && input.rpm > 0.0 && currentSpeedMs != null) {
            val accelMs2 = if (prevSpeedMs != null && dtSec >= MIN_ACCEL_DT_SEC) {
                ((currentSpeedMs - prevSpeedMs!!) / dtSec).coerceIn(-MAX_ACCEL_MS2, MAX_ACCEL_MS2)
            } else {
                0.0
            }
            val rollingForceN = ROLLING_RESISTANCE_COEFF * profile.vehicleMassKg * GRAVITY_MS2
            val aeroForceN = 0.5 * AIR_DENSITY_KG_M3 * STANDARD_CDA_M2 * currentSpeedMs * currentSpeedMs
            val accelForceN = profile.vehicleMassKg * accelMs2
            val rawPowerKw = (((rollingForceN + aeroForceN + accelForceN) * currentSpeedMs) / 1000.0)
                .coerceAtLeast(0.0)

            smoothedPowerKw = if (smoothedPowerKw <= 0.0) {
                rawPowerKw
            } else {
                smoothedPowerKw * (1.0 - POWER_EMA_ALPHA) + rawPowerKw * POWER_EMA_ALPHA
            }

            wheelPowerKw = smoothedPowerKw
            engineTorqueNm = ((smoothedPowerKw * POWER_TO_TORQUE_CONST) / input.rpm).coerceAtLeast(0.0)
        } else {
            smoothedPowerKw = 0.0
            wheelPowerKw = if (speedKmh != null) 0.0 else null
            engineTorqueNm = if (speedKmh != null) 0.0 else null
        }
        prevSpeedMs = currentSpeedMs

        return DerivedTelemetrySnapshot(
            measuredAfr = measuredAfr,
            boostBar = boostBar,
            effectiveBarometricKpa = effectiveBaroKpa,
            volumetricEfficiencyPct = volumetricEfficiencyPct,
            instantFuelEconomyLPer100Km = instantFuelEconomyLPer100Km,
            averageFuelEconomyLPer100Km = averageFuelEconomyLPer100Km,
            movingTimeMs = movingTimeMs,
            stationaryTimeMs = stationaryTimeMs,
            wheelPowerKw = wheelPowerKw,
            engineTorqueNm = engineTorqueNm
        )
    }

    companion object {
        private const val NANOS_PER_MS = 1_000_000L
        private const val MAX_TICK_DELTA_MS = 10_000L
        private const val KELVIN_OFFSET = 273.15
        private const val DEFAULT_IAT_C = 25
        // Specific gas constant for dry air: 0.287058 kPa·L / (g·K)
        private const val SPECIFIC_GAS_CONSTANT_AIR = 0.287058
        private const val ASSUMED_SPEED_DENSITY_VE = 0.85
        private const val MAX_FUEL_ECONOMY_L100 = 99.9
        private const val MIN_AVG_ECONOMY_DISTANCE_KM = 0.005

        private const val MIN_POWER_SPEED_KMH = 5
        private const val MIN_ACCEL_DT_SEC = 0.05
        private const val MAX_ACCEL_MS2 = 8.0
        private const val GRAVITY_MS2 = 9.80665
        private const val ROLLING_RESISTANCE_COEFF = 0.015
        private const val AIR_DENSITY_KG_M3 = 1.225
        // Standard passenger car Cd * Frontal Area (e.g., 0.29 * 2.2 m^2)
        private const val STANDARD_CDA_M2 = 0.638
        private const val POWER_EMA_ALPHA = 0.35
        // 60_000 / (2 * PI) = 9549.2965855 Nm·RPM per kW
        private const val POWER_TO_TORQUE_CONST = 9549.2965855

        fun formatAfr(value: Double?): String =
            value?.let { "%.2f".format(Locale.US, it) } ?: "—"

        fun formatPowerKw(value: Double?): String =
            value?.let { "%.1f".format(Locale.US, it) } ?: "—"

        fun formatTorqueNm(value: Double?): String =
            value?.let { "%.0f".format(Locale.US, it) } ?: "—"

        fun formatTimerMmSs(elapsedMs: Long): String {
            val totalSeconds = (elapsedMs / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                "%d:%02d:%02d".format(Locale.US, hours, minutes, seconds)
            } else {
                "%02d:%02d".format(Locale.US, minutes, seconds)
            }
        }
    }
}
