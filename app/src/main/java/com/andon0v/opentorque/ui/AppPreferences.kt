package com.andon0v.opentorque.ui

import android.content.Context
import androidx.core.content.edit
import com.andon0v.opentorque.obd.TelemetryThresholds
import kotlin.math.roundToInt

enum class UnitSystem(
    val label: String,
    val speedUnit: String,
    val tempUnit: String
) {
    METRIC("Metric", "km/h", "°C"),
    IMPERIAL("Imperial", "mph", "°F")
}

enum class GaugeId(val label: String) {
    RPM("Engine RPM"),
    SPEED("Speed"),
    COOLANT("Coolant Temp"),
    CHART("Scrolling Chart"),
    VOLTAGE("Battery Voltage"),
    THROTTLE("Throttle"),
    LOAD("Engine Load"),
    INTAKE("Intake Air Temp"),
    STFT("STFT Bank 1"),
    LTFT("LTFT Bank 1"),
    MAF("MAF Air Flow")
}

enum class CockpitPreset(val label: String, val hiddenGauges: Set<GaugeId>) {
    DRIVE(
        label = "Drive",
        hiddenGauges = setOf(GaugeId.INTAKE, GaugeId.STFT, GaugeId.LTFT, GaugeId.MAF)
    ),
    DIAGNOSTICS(
        label = "Diagnostics",
        hiddenGauges = emptySet()
    ),
    FUEL(
        label = "Fuel",
        hiddenGauges = setOf(GaugeId.VOLTAGE, GaugeId.INTAKE)
    )
}

data class SavedAdapterConfig(
    val type: String, // "MOCK", "SPP", "BLE"
    val name: String,
    val address: String?,
    val profileHint: String? = null
)

object UnitConverter {
    fun kmhToMph(kmh: Int): Int = (kmh * 0.621371).roundToInt()

    fun celsiusToFahrenheit(tempC: Int): Int = (tempC * 9.0 / 5.0 + 32.0).roundToInt()
}

class AppPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var hasAcceptedDisclaimer: Boolean
        get() = prefs.getBoolean(KEY_DISCLAIMER_ACCEPTED, false)
        set(value) = prefs.edit { putBoolean(KEY_DISCLAIMER_ACCEPTED, value) }

    var keepScreenAwake: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_AWAKE, true)
        set(value) = prefs.edit { putBoolean(KEY_KEEP_SCREEN_AWAKE, value) }

    var autoReconnect: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RECONNECT, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_RECONNECT, value) }

    var hapticAlertsEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC_ALERTS, true)
        set(value) = prefs.edit { putBoolean(KEY_HAPTIC_ALERTS, value) }

    var unitSystem: UnitSystem
        get() {
            val saved = prefs.getString(KEY_UNIT_SYSTEM, UnitSystem.METRIC.name)
            return UnitSystem.entries.firstOrNull { it.name == saved } ?: UnitSystem.METRIC
        }
        set(value) = prefs.edit { putString(KEY_UNIT_SYSTEM, value.name) }

    var activePreset: CockpitPreset
        get() {
            val saved = prefs.getString(KEY_ACTIVE_PRESET, CockpitPreset.DIAGNOSTICS.name)
            return CockpitPreset.entries.firstOrNull { it.name == saved } ?: CockpitPreset.DIAGNOSTICS
        }
        set(value) = prefs.edit { putString(KEY_ACTIVE_PRESET, value.name) }

    var hiddenGauges: Set<GaugeId>
        get() {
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
        private const val KEY_AUTO_RECONNECT = "auto_reconnect"
        private const val KEY_HAPTIC_ALERTS = "haptic_alerts"
        private const val KEY_UNIT_SYSTEM = "unit_system"
        private const val KEY_ACTIVE_PRESET = "active_preset"
        private const val KEY_HIDDEN_GAUGES = "hidden_gauges"
        private const val KEY_CUSTOM_PIDS_JSON = "custom_pids_json"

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
    }
}
