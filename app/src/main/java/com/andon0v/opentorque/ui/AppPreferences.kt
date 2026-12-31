package com.andon0v.opentorque.ui

import android.content.Context
import androidx.core.content.edit
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.FuelEconomyUnit
import com.andon0v.opentorque.obd.PollingMode
import com.andon0v.opentorque.obd.PressureUnit
import com.andon0v.opentorque.obd.SpeedUnit
import com.andon0v.opentorque.obd.TelemetryThresholds
import com.andon0v.opentorque.obd.TempUnit
import com.andon0v.opentorque.obd.VehicleProfile
import com.andon0v.opentorque.obd.UnitConverter as ObdUnitConverter
import com.andon0v.opentorque.transport.UsbBaudRateOption
import com.andon0v.opentorque.transport.WifiTcpTransport

enum class UnitSystem(
    val label: String,
    val speedUnit: String,
    val tempUnit: String
) {
    METRIC("Metric", "km/h", "°C"),
    IMPERIAL("Imperial", "mph", "°F")
}

enum class PollingIntervalPreset(val label: String, val intervalMs: Long) {
    FAST("Fast (100ms)", 100L),
    BALANCED("Balanced (250ms)", 250L),
    STABLE("Stable (500ms)", 500L);

    companion object {
        fun fromMs(ms: Long): PollingIntervalPreset =
            entries.minByOrNull { kotlin.math.abs(it.intervalMs - ms) } ?: BALANCED
    }
}

enum class GaugeId(val label: String) {
    RPM("Engine RPM"),
    SPEED("Speed"),
    BOOST("Boost / Vacuum"),
    COOLANT("Coolant Temp"),
    MEASURED_AFR("Measured AFR"),
    INSTANT_ECONOMY("Instant Economy"),
    AVG_ECONOMY("Avg Economy"),
    VOLTAGE("Battery Voltage"),
    TIMING_ADVANCE("Timing Advance"),
    INTAKE("Intake Air Temp"),
    WIDEBAND_LAMBDA("Wideband λ"),
    WIDEBAND_VOLTAGE("Wideband O2 V"),
    O2_B1S1_NARROWBAND("O2 B1S1 (NB)"),
    O2_B1S2_VOLTAGE("O2 B1S2 V"),
    BAROMETRIC("Barometric Pressure"),
    THROTTLE("Throttle"),
    LOAD("Engine Load"),
    STFT("STFT Bank 1"),
    LTFT("LTFT Bank 1"),
    MAF("MAF Air Flow"),
    VE_PCT("Volumetric Eff."),
    WHEEL_POWER("Power & Torque"),
    TRIP_TIMERS("Trip Timers"),
    PERFORMANCE_TIMERS("Performance Timers"),
    CHART("Scrolling Chart")
}

enum class CockpitPreset(val label: String, val visibleGauges: Set<GaugeId>) {
    DRIVE(
        label = "Drive",
        visibleGauges = setOf(
            GaugeId.RPM,
            GaugeId.SPEED,
            GaugeId.BOOST,
            GaugeId.COOLANT,
            GaugeId.MEASURED_AFR,
            GaugeId.INSTANT_ECONOMY,
            GaugeId.VOLTAGE,
            GaugeId.CHART
        )
    ),
    PERFORMANCE(
        label = "Performance",
        visibleGauges = setOf(
            GaugeId.RPM,
            GaugeId.BOOST,
            GaugeId.TIMING_ADVANCE,
            GaugeId.INTAKE,
            GaugeId.WIDEBAND_LAMBDA,
            GaugeId.WIDEBAND_VOLTAGE,
            GaugeId.O2_B1S1_NARROWBAND,
            GaugeId.O2_B1S2_VOLTAGE,
            GaugeId.BAROMETRIC,
            GaugeId.THROTTLE,
            GaugeId.LOAD,
            GaugeId.STFT,
            GaugeId.LTFT,
            GaugeId.WHEEL_POWER,
            GaugeId.PERFORMANCE_TIMERS,
            GaugeId.CHART
        )
    ),
    FUEL(
        label = "Fuel",
        visibleGauges = setOf(
            GaugeId.SPEED,
            GaugeId.INSTANT_ECONOMY,
            GaugeId.AVG_ECONOMY,
            GaugeId.MAF,
            GaugeId.VE_PCT,
            GaugeId.STFT,
            GaugeId.LTFT,
            GaugeId.TRIP_TIMERS,
            GaugeId.MEASURED_AFR
        )
    );

    val hiddenGauges: Set<GaugeId>
        get() = GaugeId.entries.toSet() - visibleGauges
}

data class SavedAdapterConfig(
    val type: String, // "MOCK", "SPP", "BLE", "WIFI_TCP", "USB_SERIAL"
    val name: String,
    val address: String?,
    val profileHint: String? = null
)

/**
 * Compatibility delegate to pure-Kotlin [com.andon0v.opentorque.obd.UnitConverter].
 */
object UnitConverter {
    fun kmhToMph(kmh: Int): Int = ObdUnitConverter.kmhToMph(kmh)

    fun celsiusToFahrenheit(tempC: Int): Int = ObdUnitConverter.celsiusToFahrenheit(tempC)
}

class AppPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var hasAcceptedDisclaimer: Boolean
        get() = prefs.getBoolean(KEY_DISCLAIMER_ACCEPTED, false)
        set(value) = prefs.edit { putBoolean(KEY_DISCLAIMER_ACCEPTED, value) }

    var keepScreenAwake: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_AWAKE, true)
        set(value) = prefs.edit { putBoolean(KEY_KEEP_SCREEN_AWAKE, value) }

    var autoConnectOnLaunch: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CONNECT_ON_LAUNCH, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_CONNECT_ON_LAUNCH, value) }

    var autoReconnect: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RECONNECT, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_RECONNECT, value) }

    var autoRecordCsvOnConnect: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RECORD_CSV, false)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_RECORD_CSV, value) }

    var pollingIntervalMs: Long
        get() = prefs.getLong(KEY_POLLING_INTERVAL_MS, PollingIntervalPreset.BALANCED.intervalMs)
            .coerceIn(100L, 1_000L)
        set(value) = prefs.edit { putLong(KEY_POLLING_INTERVAL_MS, value.coerceIn(100L, 1_000L)) }

    var pollingMode: PollingMode
        get() {
            val saved = prefs.getString(KEY_POLLING_MODE, PollingMode.ADAPTIVE_TWO_TIER.name)
            return PollingMode.entries.firstOrNull { it.name == saved } ?: PollingMode.ADAPTIVE_TWO_TIER
        }
        set(value) = prefs.edit { putString(KEY_POLLING_MODE, value.name) }

    var keepConnectedInBackground: Boolean
        get() = prefs.getBoolean(KEY_KEEP_CONNECTED_IN_BACKGROUND, true)
        set(value) = prefs.edit { putBoolean(KEY_KEEP_CONNECTED_IN_BACKGROUND, value) }

    var hapticAlertsEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC_ALERTS, true)
        set(value) = prefs.edit { putBoolean(KEY_HAPTIC_ALERTS, value) }

    var shiftLightEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHIFT_LIGHT_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_SHIFT_LIGHT_ENABLED, value) }

    var shiftRpmThreshold: Int
        get() = prefs.getInt(KEY_SHIFT_RPM_THRESHOLD, DEFAULT_SHIFT_RPM_THRESHOLD)
            .coerceIn(MIN_SHIFT_RPM_THRESHOLD, MAX_SHIFT_RPM_THRESHOLD)
        set(value) = prefs.edit {
            putInt(KEY_SHIFT_RPM_THRESHOLD, value.coerceIn(MIN_SHIFT_RPM_THRESHOLD, MAX_SHIFT_RPM_THRESHOLD))
        }

    var wifiHost: String
        get() = prefs.getString(KEY_WIFI_HOST, WifiTcpTransport.DEFAULT_HOST)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: WifiTcpTransport.DEFAULT_HOST
        set(value) = prefs.edit {
            putString(KEY_WIFI_HOST, value.trim().ifEmpty { WifiTcpTransport.DEFAULT_HOST })
        }

    var wifiPort: Int
        get() = prefs.getInt(KEY_WIFI_PORT, WifiTcpTransport.DEFAULT_PORT).coerceIn(1, 65535)
        set(value) = prefs.edit { putInt(KEY_WIFI_PORT, value.coerceIn(1, 65535)) }

    var usbBaudRateOption: UsbBaudRateOption
        get() = UsbBaudRateOption.fromName(prefs.getString(KEY_USB_BAUD_RATE, UsbBaudRateOption.AUTO.name))
        set(value) = prefs.edit { putString(KEY_USB_BAUD_RATE, value.name) }

    var hideUnsupportedSensors: Boolean
        get() = prefs.getBoolean(KEY_HIDE_UNSUPPORTED_SENSORS, true)
        set(value) = prefs.edit { putBoolean(KEY_HIDE_UNSUPPORTED_SENSORS, value) }

    var pinnedGauges: Set<GaugeId>
        get() {
            val raw = prefs.getStringSet(KEY_PINNED_GAUGES, emptySet()).orEmpty()
            return raw.mapNotNull { name -> GaugeId.entries.firstOrNull { it.name == name } }.toSet()
        }
        set(value) = prefs.edit {
            putStringSet(KEY_PINNED_GAUGES, value.map { it.name }.toSet())
        }

    var favoriteDeviceAddresses: Set<String>
        get() = prefs.getStringSet(KEY_FAVORITE_DEVICES, emptySet()).orEmpty().toSet()
        set(value) = prefs.edit { putStringSet(KEY_FAVORITE_DEVICES, value.toSet()) }

    var unitSystem: UnitSystem
        get() {
            val saved = prefs.getString(KEY_UNIT_SYSTEM, UnitSystem.METRIC.name)
            return UnitSystem.entries.firstOrNull { it.name == saved } ?: UnitSystem.METRIC
        }
        set(value) = prefs.edit { putString(KEY_UNIT_SYSTEM, value.name) }

    var displayUnits: DisplayUnits
        get() {
            val fallbackImperial = unitSystem == UnitSystem.IMPERIAL
            val speedDefault = if (fallbackImperial) SpeedUnit.MPH else SpeedUnit.KMH
            val tempDefault = if (fallbackImperial) TempUnit.FAHRENHEIT else TempUnit.CELSIUS

            val speed = prefs.getString(KEY_SPEED_UNIT, null)
                ?.let { name -> SpeedUnit.entries.firstOrNull { it.name == name } }
                ?: speedDefault
            val temp = prefs.getString(KEY_TEMP_UNIT, null)
                ?.let { name -> TempUnit.entries.firstOrNull { it.name == name } }
                ?: tempDefault
            val pressure = prefs.getString(KEY_PRESSURE_UNIT, null)
                ?.let { name -> PressureUnit.entries.firstOrNull { it.name == name } }
                ?: PressureUnit.BAR
            val economy = prefs.getString(KEY_FUEL_ECONOMY_UNIT, null)
                ?.let { name -> FuelEconomyUnit.entries.firstOrNull { it.name == name } }
                ?: FuelEconomyUnit.L_PER_100KM

            return DisplayUnits(
                speed = speed,
                temp = temp,
                pressure = pressure,
                fuelEconomy = economy
            )
        }
        set(value) = prefs.edit {
            putString(KEY_SPEED_UNIT, value.speed.name)
            putString(KEY_TEMP_UNIT, value.temp.name)
            putString(KEY_PRESSURE_UNIT, value.pressure.name)
            putString(KEY_FUEL_ECONOMY_UNIT, value.fuelEconomy.name)
            putString(
                KEY_UNIT_SYSTEM,
                if (value.speed == SpeedUnit.MPH && value.temp == TempUnit.FAHRENHEIT) {
                    UnitSystem.IMPERIAL.name
                } else {
                    UnitSystem.METRIC.name
                }
            )
        }

    var vehicleProfile: VehicleProfile
        get() = VehicleProfile(
            name = prefs.getString(KEY_VEHICLE_NAME, VehicleProfile.DEFAULT_NAME)
                ?.takeIf { it.isNotBlank() }
                ?: VehicleProfile.DEFAULT_NAME,
            displacementLiters = prefs.getFloat(
                KEY_VEHICLE_DISPLACEMENT,
                VehicleProfile.DEFAULT_DISPLACEMENT_LITERS.toFloat()
            ).toDouble(),
            vehicleMassKg = prefs.getFloat(
                KEY_VEHICLE_MASS,
                VehicleProfile.DEFAULT_MASS_KG.toFloat()
            ).toDouble(),
            stoichAfr = prefs.getFloat(
                KEY_VEHICLE_STOICH_AFR,
                VehicleProfile.DEFAULT_STOICH_AFR.toFloat()
            ).toDouble(),
            barometricKpa = prefs.getFloat(
                KEY_VEHICLE_BARO_KPA,
                VehicleProfile.DEFAULT_BAROMETRIC_KPA.toFloat()
            ).toDouble(),
            fuelDensityGramsPerLiter = prefs.getFloat(
                KEY_VEHICLE_FUEL_DENSITY,
                VehicleProfile.DEFAULT_FUEL_DENSITY_G_PER_L.toFloat()
            ).toDouble()
        )
        set(value) = prefs.edit {
            putString(KEY_VEHICLE_NAME, value.name)
            putFloat(KEY_VEHICLE_DISPLACEMENT, value.displacementLiters.toFloat())
            putFloat(KEY_VEHICLE_MASS, value.vehicleMassKg.toFloat())
            putFloat(KEY_VEHICLE_STOICH_AFR, value.stoichAfr.toFloat())
            putFloat(KEY_VEHICLE_BARO_KPA, value.barometricKpa.toFloat())
            putFloat(KEY_VEHICLE_FUEL_DENSITY, value.fuelDensityGramsPerLiter.toFloat())
        }

    var activePreset: CockpitPreset
        get() {
            val saved = prefs.getString(KEY_ACTIVE_PRESET, CockpitPreset.DRIVE.name)
            return when (saved) {
                "DIAGNOSTICS", "KOMPRESSOR" -> CockpitPreset.PERFORMANCE
                else -> CockpitPreset.entries.firstOrNull { it.name == saved } ?: CockpitPreset.DRIVE
            }
        }
        set(value) = prefs.edit { putString(KEY_ACTIVE_PRESET, value.name) }

    var hiddenGauges: Set<GaugeId>
        get() {
            if (!prefs.contains(KEY_HIDDEN_GAUGES)) {
                return activePreset.hiddenGauges
            }
            val raw = prefs.getStringSet(KEY_HIDDEN_GAUGES, emptySet()).orEmpty()
            return raw.mapNotNull { name -> GaugeId.entries.firstOrNull { it.name == name } }.toSet()
        }
        set(value) = prefs.edit {
            putStringSet(KEY_HIDDEN_GAUGES, value.map { it.name }.toSet())
        }

    var customPidsJson: String
        get() = prefs.getString(KEY_CUSTOM_PIDS_JSON, "[]") ?: "[]"
        set(value) = prefs.edit { putString(KEY_CUSTOM_PIDS_JSON, value) }

    var savedAdapter: SavedAdapterConfig?
        get() {
            val type = prefs.getString(KEY_LAST_ADAPTER_TYPE, null) ?: return null
            val name = prefs.getString(KEY_LAST_ADAPTER_NAME, null) ?: return null
            val address = prefs.getString(KEY_LAST_ADAPTER_ADDRESS, null)
            val profileHint = prefs.getString(KEY_LAST_ADAPTER_PROFILE, null)
            return SavedAdapterConfig(type = type, name = name, address = address, profileHint = profileHint)
        }
        set(value) = prefs.edit {
            if (value == null) {
                remove(KEY_LAST_ADAPTER_TYPE)
                remove(KEY_LAST_ADAPTER_NAME)
                remove(KEY_LAST_ADAPTER_ADDRESS)
                remove(KEY_LAST_ADAPTER_PROFILE)
            } else {
                putString(KEY_LAST_ADAPTER_TYPE, value.type)
                putString(KEY_LAST_ADAPTER_NAME, value.name)
                putString(KEY_LAST_ADAPTER_ADDRESS, value.address)
                putString(KEY_LAST_ADAPTER_PROFILE, value.profileHint)
            }
        }

    var thresholds: TelemetryThresholds
        get() = TelemetryThresholds(
            coolantWarnC = prefs.getInt(KEY_COOLANT_WARN, 95),
            coolantCriticalC = prefs.getInt(KEY_COOLANT_CRIT, 102),
            voltageLowWarnV = prefs.getFloat(KEY_VOLT_LOW_WARN, 12.2f).toDouble(),
            voltageLowCriticalV = prefs.getFloat(KEY_VOLT_LOW_CRIT, 11.6f).toDouble(),
            voltageHighWarnV = prefs.getFloat(KEY_VOLT_HIGH_WARN, 14.8f).toDouble(),
            voltageHighCriticalV = prefs.getFloat(KEY_VOLT_HIGH_CRIT, 15.2f).toDouble(),
            engineLoadWarnPct = prefs.getFloat(KEY_LOAD_WARN, 75f).toDouble(),
            engineLoadCriticalPct = prefs.getFloat(KEY_LOAD_CRIT, 90f).toDouble(),
            fuelTrimAbsWarnPct = prefs.getFloat(KEY_TRIM_WARN, 10f).toDouble(),
            fuelTrimAbsCriticalPct = prefs.getFloat(KEY_TRIM_CRIT, 18f).toDouble()
        )
        set(value) = prefs.edit {
            putInt(KEY_COOLANT_WARN, value.coolantWarnC)
            putInt(KEY_COOLANT_CRIT, value.coolantCriticalC)
            putFloat(KEY_VOLT_LOW_WARN, value.voltageLowWarnV.toFloat())
            putFloat(KEY_VOLT_LOW_CRIT, value.voltageLowCriticalV.toFloat())
            putFloat(KEY_VOLT_HIGH_WARN, value.voltageHighWarnV.toFloat())
            putFloat(KEY_VOLT_HIGH_CRIT, value.voltageHighCriticalV.toFloat())
            putFloat(KEY_LOAD_WARN, value.engineLoadWarnPct.toFloat())
            putFloat(KEY_LOAD_CRIT, value.engineLoadCriticalPct.toFloat())
            putFloat(KEY_TRIM_WARN, value.fuelTrimAbsWarnPct.toFloat())
            putFloat(KEY_TRIM_CRIT, value.fuelTrimAbsCriticalPct.toFloat())
        }

    companion object {
        private const val PREFS_NAME = "opentorque_prefs"
        private const val KEY_DISCLAIMER_ACCEPTED = "disclaimer_accepted"
        private const val KEY_KEEP_SCREEN_AWAKE = "keep_screen_awake"
        private const val KEY_AUTO_CONNECT_ON_LAUNCH = "auto_connect_on_launch"
        private const val KEY_AUTO_RECONNECT = "auto_reconnect"
        private const val KEY_AUTO_RECORD_CSV = "auto_record_csv_on_connect"
        private const val KEY_POLLING_INTERVAL_MS = "polling_interval_ms"
        private const val KEY_POLLING_MODE = "polling_mode"
        private const val KEY_KEEP_CONNECTED_IN_BACKGROUND = "keep_connected_in_background"
        private const val KEY_HAPTIC_ALERTS = "haptic_alerts"
        private const val KEY_HIDE_UNSUPPORTED_SENSORS = "hide_unsupported_sensors"
        private const val KEY_PINNED_GAUGES = "pinned_gauges"
        private const val KEY_FAVORITE_DEVICES = "favorite_device_addresses"
        private const val KEY_UNIT_SYSTEM = "unit_system"
        private const val KEY_SPEED_UNIT = "display_speed_unit"
        private const val KEY_TEMP_UNIT = "display_temp_unit"
        private const val KEY_PRESSURE_UNIT = "display_pressure_unit"
        private const val KEY_FUEL_ECONOMY_UNIT = "display_fuel_economy_unit"
        private const val KEY_ACTIVE_PRESET = "active_preset"
        private const val KEY_HIDDEN_GAUGES = "hidden_gauges"
        private const val KEY_CUSTOM_PIDS_JSON = "custom_pids_json"

        private const val KEY_VEHICLE_NAME = "vehicle_profile_name"
        private const val KEY_VEHICLE_DISPLACEMENT = "vehicle_profile_displacement_l"
        private const val KEY_VEHICLE_MASS = "vehicle_profile_mass_kg"
        private const val KEY_VEHICLE_STOICH_AFR = "vehicle_profile_stoich_afr"
        private const val KEY_VEHICLE_BARO_KPA = "vehicle_profile_baro_kpa"
        private const val KEY_VEHICLE_FUEL_DENSITY = "vehicle_profile_fuel_density"

        private const val KEY_LAST_ADAPTER_TYPE = "last_adapter_type"
        private const val KEY_LAST_ADAPTER_NAME = "last_adapter_name"
        private const val KEY_LAST_ADAPTER_ADDRESS = "last_adapter_address"
        private const val KEY_LAST_ADAPTER_PROFILE = "last_adapter_profile"

        private const val KEY_COOLANT_WARN = "thresh_coolant_warn"
        private const val KEY_COOLANT_CRIT = "thresh_coolant_crit"
        private const val KEY_VOLT_LOW_WARN = "thresh_volt_low_warn"
        private const val KEY_VOLT_LOW_CRIT = "thresh_volt_low_crit"
        private const val KEY_VOLT_HIGH_WARN = "thresh_volt_high_warn"
        private const val KEY_VOLT_HIGH_CRIT = "thresh_volt_high_crit"
        private const val KEY_LOAD_WARN = "thresh_load_warn"
        private const val KEY_LOAD_CRIT = "thresh_load_crit"
        private const val KEY_TRIM_WARN = "thresh_trim_warn"
        private const val KEY_TRIM_CRIT = "thresh_trim_crit"
        private const val KEY_SHIFT_LIGHT_ENABLED = "shift_light_enabled"
        private const val KEY_SHIFT_RPM_THRESHOLD = "shift_rpm_threshold"
        private const val KEY_WIFI_HOST = "wifi_tcp_host"
        private const val KEY_WIFI_PORT = "wifi_tcp_port"
        private const val KEY_USB_BAUD_RATE = "usb_baud_rate_option"

        const val DEFAULT_SHIFT_RPM_THRESHOLD = 5800
        const val MIN_SHIFT_RPM_THRESHOLD = 2500
        const val MAX_SHIFT_RPM_THRESHOLD = 8500
    }
}
