package com.andon0v.opentorque.obd

import java.util.Locale
import kotlin.math.roundToInt

enum class SpeedUnit(val label: String, val symbol: String) {
    KMH("km/h", "km/h"),
    MPH("mph", "mph")
}

enum class TempUnit(val label: String, val symbol: String) {
    CELSIUS("°C", "°C"),
    FAHRENHEIT("°F", "°F")
}

enum class PressureUnit(val label: String, val symbol: String) {
    BAR("bar", "bar"),
    PSI("psi", "psi"),
    KPA("kPa", "kPa")
}

enum class FuelEconomyUnit(val label: String, val symbol: String) {
    L_PER_100KM("L/100km", "L/100km"),
    KM_PER_L("km/L", "km/L")
}

data class DisplayUnits(
    val speed: SpeedUnit = SpeedUnit.KMH,
    val temp: TempUnit = TempUnit.CELSIUS,
    val pressure: PressureUnit = PressureUnit.BAR,
    val fuelEconomy: FuelEconomyUnit = FuelEconomyUnit.L_PER_100KM
) {
    val summaryLabel: String
        get() = "${speed.symbol} • ${temp.symbol} • ${pressure.symbol} • ${fuelEconomy.symbol}"
}

/**
 * Pure Kotlin unit converters keeping canonical SAE values (km/h, °C, kPa/bar, L/100km)
 * for CSV logs and alarm thresholds while cleanly formatting UI cards, HUD, and charts.
 *
 * Zero Android framework dependencies.
 */
object UnitConverter {

    private const val KMH_TO_MPH_FACTOR = 0.621371
    private const val BAR_TO_PSI_FACTOR = 14.5037738
    private const val BAR_TO_KPA_FACTOR = 100.0

    fun kmhToMph(kmh: Int): Int = (kmh * KMH_TO_MPH_FACTOR).roundToInt()

    fun kmhToMph(kmh: Double): Double = kmh * KMH_TO_MPH_FACTOR

    fun convertSpeed(kmh: Int, unit: SpeedUnit): Int = when (unit) {
        SpeedUnit.KMH -> kmh
        SpeedUnit.MPH -> kmhToMph(kmh)
    }

    fun convertSpeed(kmh: Double, unit: SpeedUnit): Double = when (unit) {
        SpeedUnit.KMH -> kmh
        SpeedUnit.MPH -> kmhToMph(kmh)
    }

    fun celsiusToFahrenheit(tempC: Int): Int = (tempC * 9.0 / 5.0 + 32.0).roundToInt()

    fun celsiusToFahrenheit(tempC: Double): Double = tempC * 9.0 / 5.0 + 32.0

    fun convertTemp(tempC: Int, unit: TempUnit): Int = when (unit) {
        TempUnit.CELSIUS -> tempC
        TempUnit.FAHRENHEIT -> celsiusToFahrenheit(tempC)
    }

    fun convertTemp(tempC: Double, unit: TempUnit): Double = when (unit) {
        TempUnit.CELSIUS -> tempC
        TempUnit.FAHRENHEIT -> celsiusToFahrenheit(tempC)
    }

    fun barToPsi(bar: Double): Double = bar * BAR_TO_PSI_FACTOR

    fun barToKpa(bar: Double): Double = bar * BAR_TO_KPA_FACTOR

    fun convertBoostFromBar(bar: Double, unit: PressureUnit): Double = when (unit) {
        PressureUnit.BAR -> bar
        PressureUnit.PSI -> barToPsi(bar)
        PressureUnit.KPA -> barToKpa(bar)
    }

    fun formatBoost(bar: Double?, unit: PressureUnit): String {
        if (bar == null) return "—"
        val converted = convertBoostFromBar(bar, unit)
        return when (unit) {
            PressureUnit.BAR -> "%+.2f".format(Locale.US, converted)
            PressureUnit.PSI -> "%+.1f".format(Locale.US, converted)
            PressureUnit.KPA -> "%+.0f".format(Locale.US, converted)
        }
    }

    fun lPer100KmToKmPerL(lPer100Km: Double): Double {
        if (lPer100Km <= 0.0) return 0.0
        return 100.0 / lPer100Km
    }

    fun convertFuelEconomy(lPer100Km: Double, unit: FuelEconomyUnit): Double = when (unit) {
        FuelEconomyUnit.L_PER_100KM -> lPer100Km
        FuelEconomyUnit.KM_PER_L -> lPer100KmToKmPerL(lPer100Km)
    }

    fun formatFuelEconomy(lPer100Km: Double?, unit: FuelEconomyUnit): String {
        if (lPer100Km == null) return "—"
        if (lPer100Km <= 0.0) return "0.0"
        val converted = convertFuelEconomy(lPer100Km, unit)
        return "%.1f".format(Locale.US, converted)
    }
}
