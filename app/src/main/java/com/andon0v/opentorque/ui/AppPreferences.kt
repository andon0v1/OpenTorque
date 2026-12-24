package com.andon0v.opentorque.ui

import android.content.Context
import androidx.core.content.edit
import kotlin.math.roundToInt

enum class UnitSystem(
    val label: String,
    val speedUnit: String,
    val tempUnit: String
) {
    METRIC("Metric", "km/h", "°C"),
    IMPERIAL("Imperial", "mph", "°F")
}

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

    var unitSystem: UnitSystem
        get() {
            val saved = prefs.getString(KEY_UNIT_SYSTEM, UnitSystem.METRIC.name)
            return UnitSystem.entries.firstOrNull { it.name == saved } ?: UnitSystem.METRIC
        }
        set(value) = prefs.edit { putString(KEY_UNIT_SYSTEM, value.name) }

    companion object {
        private const val PREFS_NAME = "opentorque_prefs"
        private const val KEY_DISCLAIMER_ACCEPTED = "disclaimer_accepted"
        private const val KEY_KEEP_SCREEN_AWAKE = "keep_screen_awake"
        private const val KEY_UNIT_SYSTEM = "unit_system"
    }
}
