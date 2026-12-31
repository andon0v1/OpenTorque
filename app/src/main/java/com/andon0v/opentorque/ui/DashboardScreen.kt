package com.andon0v.opentorque.ui

import android.content.res.Configuration
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andon0v.opentorque.obd.AlertLevel
import com.andon0v.opentorque.obd.DerivedTelemetryCalculator
import com.andon0v.opentorque.obd.PidDecoder
import com.andon0v.opentorque.obd.PollingMode
import com.andon0v.opentorque.obd.SpeedUnit
import com.andon0v.opentorque.obd.TempUnit
import com.andon0v.opentorque.obd.ThresholdEvaluator
import com.andon0v.opentorque.obd.UnitConverter as ObdUnitConverter
import com.andon0v.opentorque.ui.components.ArcGaugeCard
import com.andon0v.opentorque.ui.components.AutomotiveIcons
import com.andon0v.opentorque.ui.components.TelemetryChartCard
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCrimsonDim
import com.andon0v.opentorque.ui.theme.AccentCyan
import com.andon0v.opentorque.ui.theme.AccentEmerald
import com.andon0v.opentorque.ui.theme.AccentEmeraldDim
import com.andon0v.opentorque.ui.theme.CockpitBackground
import com.andon0v.opentorque.ui.theme.CockpitOutline
import com.andon0v.opentorque.ui.theme.CockpitSurface
import com.andon0v.opentorque.ui.theme.CockpitSurfaceHigh
import com.andon0v.opentorque.ui.theme.TextMuted
import com.andon0v.opentorque.ui.theme.TextPrimary
import com.andon0v.opentorque.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.roundToInt

private data class TelemetryCardSpec(
    val title: String,
    val pidLabel: String,
    val valueText: String,
    val unit: String,
    val accentColor: Color,
    val alertLevel: AlertLevel = AlertLevel.NORMAL,
    val progress: Float? = null,
    val peakProgress: Float? = null,
    val peakText: String? = null,
    val supported: Boolean = true
)

@Composable
fun DashboardScreen(
    uiState: ScannerUiState,
    onConnectClick: () -> Unit,
    onCancelReconnect: () -> Unit,
    onSelectPreset: (CockpitPreset) -> Unit,
    onOpenNightHud: () -> Unit,
    onResetPeaks: () -> Unit,
    onResetPerformanceTimers: () -> Unit,
    onToggleTripRecording: () -> Unit,
    onOpenTripsViewer: () -> Unit,
    onToggleChartPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val windowWidthDp = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp()
    }
    val landscapeColumns = if (windowWidthDp >= 840.dp) 4 else 3

    val units = uiState.displayUnits
    val thresholds = uiState.thresholds
    val derived = uiState.derived

    val coolantAlert = ThresholdEvaluator.evaluateCoolant(uiState.coolantTempC, thresholds)
    val voltageAlert = ThresholdEvaluator.evaluateVoltage(uiState.voltageV, thresholds)
    val loadAlert = ThresholdEvaluator.evaluateEngineLoad(uiState.engineLoadPct, thresholds)
    val stftAlert = ThresholdEvaluator.evaluateFuelTrim(uiState.stftBank1Pct, thresholds)
    val ltftAlert = ThresholdEvaluator.evaluateFuelTrim(uiState.ltftBank1Pct, thresholds)

    val coolantColor = alertAccentColor(coolantAlert, AccentEmerald)
    val coolantStatus = when {
        uiState.coolantTempC == null -> "Awaiting data"
        coolantAlert == AlertLevel.CRITICAL -> "CRITICAL"
        coolantAlert == AlertLevel.WARNING -> "Warning"
        uiState.coolantTempC >= 70 -> "Normal"
        else -> "Cold engine"
    }

    val rpmDisplay = uiState.rpm?.roundToInt()?.let { "%,d".format(Locale.US, it) } ?: "—"
    val rpmPeakText = formatRangeText(uiState.peaks.rpm) { "%,d".format(Locale.US, it.roundToInt()) }

    val speedValue = uiState.speedKmh?.let { ObdUnitConverter.convertSpeed(it, units.speed) }
    val speedPeakText = formatRangeText(uiState.peaks.speedKmh) { kmh ->
        ObdUnitConverter.convertSpeed(kmh.roundToInt(), units.speed).toString()
    }

    val coolantValue = uiState.coolantTempC?.let { ObdUnitConverter.convertTemp(it, units.temp) }
    val coolantPeakText = formatRangeText(uiState.peaks.coolantTempC) { c ->
        "${ObdUnitConverter.convertTemp(c.roundToInt(), units.temp)}°"
    }

    val intakeValue = uiState.intakeTempC?.let { ObdUnitConverter.convertTemp(it, units.temp) }
    val intakePeakText = formatRangeText(uiState.peaks.intakeTempC) { c ->
        "${ObdUnitConverter.convertTemp(c.roundToInt(), units.temp)}°"
    }

    val boostValueText = ObdUnitConverter.formatBoost(derived.boostBar, units.pressure)
    val boostPeakText = formatRangeText(uiState.peaks.boostBar) { bar ->
        ObdUnitConverter.formatBoost(bar, units.pressure)
    }
    val boostColor = when {
        (derived.boostBar ?: 0.0) >= 0.45 -> AccentAmber
        (derived.boostBar ?: 0.0) > 0.0 -> AccentCyan
        else -> AccentEmerald
    }

    val afrDisplay = DerivedTelemetryCalculator.formatAfr(derived.measuredAfr)
    val afrPeakText = formatRangeText(uiState.peaks.measuredAfr) { "%.2f".format(Locale.US, it) }
    val afrColor = when (derived.measuredAfr) {
        null -> AccentCyan
        in 14.0..15.3 -> AccentEmerald
        in 12.2..16.2 -> AccentCyan
        else -> AccentAmber
    }

    // Build ordered list of visible compact telemetry cards for adaptive 2/3/4-column grids
    val compactCards = buildList {
        if (uiState.shouldDisplayGauge(GaugeId.BOOST, PidDecoder.PID_INTAKE_MAP)) {
            val mapSubtitle = uiState.mapKpa?.let { map ->
                "MAP $map • Baro ${derived.effectiveBarometricKpa.roundToInt()} kPa"
            }
            add(
                TelemetryCardSpec(
                    title = "Boost / Vacuum",
                    pidLabel = "010B",
                    valueText = boostValueText,
                    unit = units.pressure.symbol,
                    accentColor = boostColor,
                    progress = derived.boostBar?.let { ((it + 0.8) / 1.8).toFloat().coerceIn(0f, 1f) },
                    peakProgress = uiState.peaks.boostBar.max?.let { ((it + 0.8) / 1.8).toFloat().coerceIn(0f, 1f) },
                    peakText = boostPeakText ?: mapSubtitle,
                    supported = uiState.isPidSupported(PidDecoder.PID_INTAKE_MAP)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.MEASURED_AFR, PidDecoder.PID_O2_B1S1_WIDEBAND)) {
            add(
                TelemetryCardSpec(
                    title = "Measured AFR",
                    pidLabel = "0124 • AFR",
                    valueText = afrDisplay,
                    unit = ":1",
                    accentColor = afrColor,
                    progress = derived.measuredAfr?.let { ((it - 10.0) / 8.0).toFloat().coerceIn(0f, 1f) },
                    peakText = afrPeakText ?: "Stoich ${"%.1f".format(Locale.US, uiState.vehicleProfile.stoichAfr)}",
                    supported = uiState.isPidSupported(PidDecoder.PID_O2_B1S1_WIDEBAND)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.INSTANT_ECONOMY)) {
            add(
                TelemetryCardSpec(
                    title = "Instant Economy",
                    pidLabel = "CALC",
                    valueText = ObdUnitConverter.formatFuelEconomy(derived.instantFuelEconomyLPer100Km, units.fuelEconomy),
                    unit = units.fuelEconomy.symbol,
                    accentColor = AccentEmerald,
                    progress = derived.instantFuelEconomyLPer100Km?.let { (it / 20.0).toFloat().coerceIn(0f, 1f) },
                    peakText = if ((uiState.speedKmh ?: 0) == 0) "Stationary" else "Live MAF / MAP + AFR"
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.AVG_ECONOMY)) {
            add(
                TelemetryCardSpec(
                    title = "Avg Economy",
                    pidLabel = "SESSION",
                    valueText = ObdUnitConverter.formatFuelEconomy(derived.averageFuelEconomyLPer100Km, units.fuelEconomy),
                    unit = units.fuelEconomy.symbol,
                    accentColor = AccentCyan,
                    progress = derived.averageFuelEconomyLPer100Km?.let { (it / 20.0).toFloat().coerceIn(0f, 1f) },
                    peakText = "Session integrated"
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.VOLTAGE)) {
            add(
                TelemetryCardSpec(
                    title = "Battery",
                    pidLabel = "ATRV",
                    valueText = PidDecoder.formatVoltage(uiState.voltageV),
                    unit = "V",
                    accentColor = alertAccentColor(voltageAlert, AccentEmerald),
                    alertLevel = voltageAlert,
                    progress = uiState.voltageV?.let { ((it - 10.0) / 5.5).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.voltageV) { "%.1fV".format(Locale.US, it) }
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.THROTTLE, PidDecoder.PID_THROTTLE_POS)) {
            add(
                TelemetryCardSpec(
                    title = "Throttle",
                    pidLabel = "0111",
                    valueText = PidDecoder.formatPercent(uiState.throttlePct),
                    unit = "%",
                    accentColor = AccentCyan,
                    progress = uiState.throttlePct?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.throttlePct) { "%.0f%%".format(Locale.US, it) },
                    supported = uiState.isPidSupported(PidDecoder.PID_THROTTLE_POS)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.TIMING_ADVANCE, PidDecoder.PID_TIMING_ADVANCE)) {
            add(
                TelemetryCardSpec(
                    title = "Timing Advance",
                    pidLabel = "010E",
                    valueText = PidDecoder.formatTiming(uiState.timingAdvanceDeg),
                    unit = "°",
                    accentColor = AccentCyan,
                    progress = uiState.timingAdvanceDeg?.let { ((it + 20.0) / 70.0).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.timingAdvanceDeg) { "%+.1f°".format(Locale.US, it) },
                    supported = uiState.isPidSupported(PidDecoder.PID_TIMING_ADVANCE)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.INTAKE, PidDecoder.PID_INTAKE_AIR_TEMP)) {
            add(
                TelemetryCardSpec(
                    title = "Intake Air",
                    pidLabel = "010F",
                    valueText = intakeValue?.toString() ?: "—",
                    unit = units.temp.symbol,
                    accentColor = if ((uiState.intakeTempC ?: 0) >= 50) AccentAmber else AccentCyan,
                    progress = uiState.intakeTempC?.let { ((it + 20) / 100.0).toFloat().coerceIn(0f, 1f) },
                    peakText = intakePeakText,
                    supported = uiState.isPidSupported(PidDecoder.PID_INTAKE_AIR_TEMP)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.WIDEBAND_LAMBDA, PidDecoder.PID_O2_B1S1_WIDEBAND)) {
            add(
                TelemetryCardSpec(
                    title = "Wideband λ",
                    pidLabel = "0124",
                    valueText = PidDecoder.formatLambda(uiState.widebandLambda),
                    unit = "λ",
                    accentColor = AccentEmerald,
                    progress = uiState.widebandLambda?.let { ((it - 0.7) / 0.6).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.widebandLambda) { "%.3f".format(Locale.US, it) },
                    supported = uiState.isPidSupported(PidDecoder.PID_O2_B1S1_WIDEBAND)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.WIDEBAND_VOLTAGE, PidDecoder.PID_O2_B1S1_WIDEBAND)) {
            add(
                TelemetryCardSpec(
                    title = "Wideband O2 V",
                    pidLabel = "0124",
                    valueText = PidDecoder.formatPrecisionVoltage(uiState.widebandVoltageV),
                    unit = "V",
                    accentColor = AccentCyan,
                    progress = uiState.widebandVoltageV?.let { (it / 5.0).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.widebandVoltageV) { "%.2fV".format(Locale.US, it) },
                    supported = uiState.isPidSupported(PidDecoder.PID_O2_B1S1_WIDEBAND)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.O2_B1S1_NARROWBAND, PidDecoder.PID_O2_B1S1_NARROWBAND)) {
            val trimNote = uiState.o2B1S1NarrowbandStftPct?.let { "STFT ${PidDecoder.formatFuelTrim(it)}%" }
            add(
                TelemetryCardSpec(
                    title = "O2 B1S1 (Pre-Cat)",
                    pidLabel = "0114",
                    valueText = PidDecoder.formatPrecisionVoltage(uiState.o2B1S1NarrowbandVoltageV),
                    unit = "V",
                    accentColor = AccentEmerald,
                    progress = uiState.o2B1S1NarrowbandVoltageV?.let { (it / 1.0).toFloat().coerceIn(0f, 1f) },
                    peakText = trimNote ?: "Narrowband sensor",
                    supported = uiState.isPidSupported(PidDecoder.PID_O2_B1S1_NARROWBAND)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.BAROMETRIC, PidDecoder.PID_BAROMETRIC_PRESSURE)) {
            add(
                TelemetryCardSpec(
                    title = "Barometric",
                    pidLabel = "0133",
                    valueText = uiState.barometricKpa?.toString() ?: "—",
                    unit = "kPa",
                    accentColor = AccentCyan,
                    progress = uiState.barometricKpa?.let { ((it - 60) / 55.0).toFloat().coerceIn(0f, 1f) },
                    peakText = "Ambient boost ref.",
                    supported = uiState.isPidSupported(PidDecoder.PID_BAROMETRIC_PRESSURE)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.O2_B1S2_VOLTAGE, PidDecoder.PID_O2_B1S2_NARROWBAND)) {
            val trimNote = uiState.o2B1S2StftPct?.let { "Trim ${PidDecoder.formatFuelTrim(it)}%" }
            add(
                TelemetryCardSpec(
                    title = "O2 B1S2 (Post-Cat)",
                    pidLabel = "0115",
                    valueText = PidDecoder.formatPrecisionVoltage(uiState.o2B1S2VoltageV),
                    unit = "V",
                    accentColor = AccentEmerald,
                    progress = uiState.o2B1S2VoltageV?.let { (it / 1.0).toFloat().coerceIn(0f, 1f) },
                    peakText = trimNote ?: formatRangeText(uiState.peaks.o2B1S2V) { "%.2fV".format(Locale.US, it) },
                    supported = uiState.isPidSupported(PidDecoder.PID_O2_B1S2_NARROWBAND)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.LOAD, PidDecoder.PID_ENGINE_LOAD)) {
            add(
                TelemetryCardSpec(
                    title = "Engine Load",
                    pidLabel = "0104",
                    valueText = PidDecoder.formatPercent(uiState.engineLoadPct),
                    unit = "%",
                    accentColor = alertAccentColor(loadAlert, AccentCyan),
                    alertLevel = loadAlert,
                    progress = uiState.engineLoadPct?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.engineLoadPct) { "%.0f%%".format(Locale.US, it) },
                    supported = uiState.isPidSupported(PidDecoder.PID_ENGINE_LOAD)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.STFT, PidDecoder.PID_STFT_BANK_1)) {
            add(
                TelemetryCardSpec(
                    title = "STFT Bank 1",
                    pidLabel = "0106",
                    valueText = PidDecoder.formatFuelTrim(uiState.stftBank1Pct),
                    unit = "%",
                    accentColor = alertAccentColor(stftAlert, AccentEmerald),
                    alertLevel = stftAlert,
                    progress = uiState.stftBank1Pct?.let { ((it + 25.0) / 50.0).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.stftBank1Pct) { "%+.1f%%".format(Locale.US, it) },
                    supported = uiState.isPidSupported(PidDecoder.PID_STFT_BANK_1)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.LTFT, PidDecoder.PID_LTFT_BANK_1)) {
            add(
                TelemetryCardSpec(
                    title = "LTFT Bank 1",
                    pidLabel = "0107",
                    valueText = PidDecoder.formatFuelTrim(uiState.ltftBank1Pct),
                    unit = "%",
                    accentColor = alertAccentColor(ltftAlert, AccentEmerald),
                    alertLevel = ltftAlert,
                    progress = uiState.ltftBank1Pct?.let { ((it + 25.0) / 50.0).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.ltftBank1Pct) { "%+.1f%%".format(Locale.US, it) },
                    supported = uiState.isPidSupported(PidDecoder.PID_LTFT_BANK_1)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.MAF, PidDecoder.PID_MAF_RATE)) {
            add(
                TelemetryCardSpec(
                    title = "MAF Air Flow",
                    pidLabel = "0110",
                    valueText = PidDecoder.formatMaf(uiState.mafGs),
                    unit = "g/s",
                    accentColor = AccentCyan,
                    progress = uiState.mafGs?.let { (it / 80.0).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.mafGs) { "%.2f g/s".format(Locale.US, it) },
                    supported = uiState.isPidSupported(PidDecoder.PID_MAF_RATE)
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.VE_PCT)) {
            add(
                TelemetryCardSpec(
                    title = "Volumetric Eff.",
                    pidLabel = "CALC • VE",
                    valueText = PidDecoder.formatPercent(derived.volumetricEfficiencyPct),
                    unit = "%",
                    accentColor = AccentCyan,
                    progress = derived.volumetricEfficiencyPct?.let { (it / 130.0).toFloat().coerceIn(0f, 1f) },
                    peakText = formatRangeText(uiState.peaks.volumetricEfficiencyPct) { "%.0f%%".format(Locale.US, it) }
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.WHEEL_POWER)) {
            val waitingForMotion = (uiState.speedKmh ?: 0) <= 5
            add(
                TelemetryCardSpec(
                    title = "Wheel Power",
                    pidLabel = "PHYSICS",
                    valueText = DerivedTelemetryCalculator.formatPowerKw(derived.wheelPowerKw),
                    unit = "kW",
                    accentColor = AccentAmber,
                    progress = derived.wheelPowerKw?.let { (it / 140.0).toFloat().coerceIn(0f, 1f) },
                    peakText = if (waitingForMotion) {
                        "Waiting (>5 km/h)"
                    } else {
                        formatRangeText(uiState.peaks.wheelPowerKw) { "%.1f kW".format(Locale.US, it) }
                    }
                )
            )
            add(
                TelemetryCardSpec(
                    title = "Torque Est.",
                    pidLabel = "PHYSICS",
                    valueText = DerivedTelemetryCalculator.formatTorqueNm(derived.engineTorqueNm),
                    unit = "Nm",
                    accentColor = AccentAmber,
                    progress = derived.engineTorqueNm?.let { (it / 260.0).toFloat().coerceIn(0f, 1f) },
                    peakText = if (waitingForMotion) "Stationary" else "${uiState.vehicleProfile.vehicleMassKg.roundToInt()} kg mass"
                )
            )
        }
        if (uiState.shouldDisplayGauge(GaugeId.TRIP_TIMERS)) {
            add(
                TelemetryCardSpec(
                    title = "Trip Moving",
                    pidLabel = "TIMER",
                    valueText = DerivedTelemetryCalculator.formatTimerMmSs(derived.movingTimeMs),
                    unit = "",
                    accentColor = AccentEmerald,
                    peakText = if ((uiState.speedKmh ?: 0) > 0) "Active" else "Paused"
                )
            )
            add(
                TelemetryCardSpec(
                    title = "Trip Stationary",
                    pidLabel = "TIMER",
                    valueText = DerivedTelemetryCalculator.formatTimerMmSs(derived.stationaryTimeMs),
                    unit = "",
                    accentColor = AccentAmber,
                    peakText = if (uiState.isConnected && (uiState.speedKmh ?: 0) == 0) "Idling" else "Standby"
                )
            )
        }
    }

    val showRpm = uiState.shouldDisplayGauge(GaugeId.RPM, PidDecoder.PID_ENGINE_RPM)
    val showSpeed = uiState.shouldDisplayGauge(GaugeId.SPEED, PidDecoder.PID_VEHICLE_SPEED)
    val showCoolant = uiState.shouldDisplayGauge(GaugeId.COOLANT, PidDecoder.PID_COOLANT_TEMP)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isLandscape) 12.dp else 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (uiState.isReconnecting) {
            ReconnectStatusPill(
                attempt = uiState.reconnectAttempt,
                maxAttempts = uiState.reconnectMaxAttempts,
                delayMs = uiState.reconnectDelayMs,
                onCancel = onCancelReconnect
            )
        }

        // Trip CSV Recording Bar
        TripRecordingBar(
            uiState = uiState,
            onToggleRecording = onToggleTripRecording,
            onOpenTrips = onOpenTripsViewer
        )

        // Cockpit Presets (Drive / Performance / Fuel) + Live Hz Pill + Night HUD Toggle Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CockpitPreset.entries.forEach { preset ->
                val selected = uiState.activePreset == preset
                FilterChip(
                    selected = selected,
                    onClick = { onSelectPreset(preset) },
                    label = {
                        Text(preset.label, style = MaterialTheme.typography.labelMedium)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CockpitSurfaceHigh,
                        selectedLabelColor = AccentCyan,
                        containerColor = CockpitSurface,
                        labelColor = TextSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = CockpitOutline,
                        selectedBorderColor = AccentCyan.copy(alpha = 0.7f)
                    )
                )
            }

            if (uiState.isConnected) {
                val modeShort = if (uiState.pollingMode == PollingMode.ADAPTIVE_TWO_TIER) "Adaptive" else "Uniform"
                val hzText = if (uiState.refreshRateHz > 0.0) {
                    "%.1f Hz • %s".format(Locale.US, uiState.refreshRateHz, modeShort)
                } else {
                    "Seeding… • $modeShort"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(AccentEmeraldDim)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = hzText,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentEmerald
                    )
                }
            }

            OutlinedButton(
                onClick = onResetPeaks,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitOutline),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text(
                    text = "Reset Peaks",
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentCyan,
                    maxLines = 1,
                    softWrap = false
                )
            }

            OutlinedButton(
                onClick = onOpenNightHud,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.7f)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text(
                    text = "Night HUD",
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentAmber,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        val rpmPeakValue = uiState.peaks.rpm.max?.toFloat()
        val speedPeakValue = uiState.peaks.speedKmh.max?.let {
            ObdUnitConverter.convertSpeed(it.roundToInt(), units.speed).toFloat()
        }
        val coolantPeakValue = uiState.peaks.coolantTempC.max?.let {
            ObdUnitConverter.convertTemp(it.roundToInt(), units.temp).toFloat()
        }
        val isShiftWarningActive = uiState.shiftLightEnabled &&
            (uiState.rpm ?: 0.0) >= uiState.shiftRpmThreshold
        val rpmWarningFraction = if (uiState.shiftLightEnabled) {
            (uiState.shiftRpmThreshold / 7000f).coerceIn(0.35f, 0.98f)
        } else {
            0.78f
        }

        // Hero Arc Gauges — side-by-side 3-up cockpit strip in Landscape, hero + 2-up in Portrait
        if (isLandscape) {
            if (showRpm || showSpeed || showCoolant) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (showRpm) {
                        ArcGaugeCard(
                            title = "Engine Speed",
                            pidLabel = "010C",
                            valueText = rpmDisplay,
                            unit = "RPM",
                            value = uiState.rpm?.toFloat(),
                            minValue = 0f,
                            maxValue = 7000f,
                            accentColor = AccentCyan,
                            peakValue = rpmPeakValue,
                            isShiftWarningActive = isShiftWarningActive,
                            warningFraction = rpmWarningFraction,
                            warningColor = AccentCrimson,
                            subtitle = rpmPeakText ?: uiState.vehicleProfile.name,
                            gaugeSize = 152.dp,
                            strokeWidth = 11.dp,
                            valueFontSize = 30.sp,
                            tickCount = 10,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (showSpeed) {
                        ArcGaugeCard(
                            title = "Speed",
                            pidLabel = "010D",
                            valueText = speedValue?.toString() ?: "—",
                            unit = units.speed.symbol,
                            value = speedValue?.toFloat(),
                            minValue = 0f,
                            maxValue = if (units.speed == SpeedUnit.MPH) 140f else 220f,
                            accentColor = AccentCyan,
                            peakValue = speedPeakValue,
                            warningFraction = 0.75f,
                            warningColor = AccentAmber,
                            subtitle = speedPeakText ?: "Vehicle sensor",
                            gaugeSize = 152.dp,
                            strokeWidth = 10.dp,
                            valueFontSize = 28.sp,
                            tickCount = 8,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (showCoolant) {
                        ArcGaugeCard(
                            title = "Coolant",
                            pidLabel = "0105",
                            valueText = coolantValue?.toString() ?: "—",
                            unit = units.temp.symbol,
                            value = coolantValue?.toFloat(),
                            minValue = if (units.temp == TempUnit.FAHRENHEIT) 100f else 40f,
                            maxValue = if (units.temp == TempUnit.FAHRENHEIT) 265f else 130f,
                            accentColor = coolantColor,
                            peakValue = coolantPeakValue,
                            warningFraction = 0.69f,
                            warningColor = AccentCrimson,
                            subtitle = coolantPeakText ?: coolantStatus,
                            gaugeSize = 152.dp,
                            strokeWidth = 10.dp,
                            valueFontSize = 28.sp,
                            tickCount = 8,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        } else {
            if (showRpm) {
                ArcGaugeCard(
                    title = "Engine Speed",
                    pidLabel = "PID 010C",
                    valueText = rpmDisplay,
                    unit = "RPM",
                    value = uiState.rpm?.toFloat(),
                    minValue = 0f,
                    maxValue = 7000f,
                    accentColor = AccentCyan,
                    peakValue = rpmPeakValue,
                    isShiftWarningActive = isShiftWarningActive,
                    warningFraction = rpmWarningFraction,
                    warningColor = AccentCrimson,
                    subtitle = rpmPeakText ?: if (uiState.isConnected) uiState.vehicleProfile.name else "Not connected",
                    gaugeSize = 224.dp,
                    strokeWidth = 15.dp,
                    valueFontSize = 44.sp,
                    tickCount = 14,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (showSpeed || showCoolant) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (showSpeed) {
                        ArcGaugeCard(
                            title = "Speed",
                            pidLabel = "010D",
                            valueText = speedValue?.toString() ?: "—",
                            unit = units.speed.symbol,
                            value = speedValue?.toFloat(),
                            minValue = 0f,
                            maxValue = if (units.speed == SpeedUnit.MPH) 140f else 220f,
                            accentColor = AccentCyan,
                            peakValue = speedPeakValue,
                            warningFraction = 0.75f,
                            warningColor = AccentAmber,
                            subtitle = speedPeakText ?: "Vehicle sensor",
                            strokeWidth = 10.dp,
                            valueFontSize = 28.sp,
                            tickCount = 8,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (showCoolant) {
                        ArcGaugeCard(
                            title = "Coolant",
                            pidLabel = "0105",
                            valueText = coolantValue?.toString() ?: "—",
                            unit = units.temp.symbol,
                            value = coolantValue?.toFloat(),
                            minValue = if (units.temp == TempUnit.FAHRENHEIT) 100f else 40f,
                            maxValue = if (units.temp == TempUnit.FAHRENHEIT) 265f else 130f,
                            accentColor = coolantColor,
                            peakValue = coolantPeakValue,
                            warningFraction = 0.69f,
                            warningColor = AccentCrimson,
                            subtitle = coolantPeakText ?: coolantStatus,
                            strokeWidth = 10.dp,
                            valueFontSize = 28.sp,
                            tickCount = 8,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Performance Acceleration & Roll-On Timers Card (0-100 / 0-60 & 80-120 / 50-75)
        if (uiState.shouldDisplayGauge(GaugeId.PERFORMANCE_TIMERS)) {
            PerformanceTimerCard(
                snapshot = uiState.performanceTimers,
                displayUnits = units,
                onReset = onResetPerformanceTimers
            )
        }

        // Dense Adaptive Telemetry Grid (2 columns in Portrait, 3 or 4 columns in Landscape)
        val columnCount = if (isLandscape) landscapeColumns else 2
        val firstBatch = if (isLandscape) compactCards else compactCards.take(4)
        val remainingBatch = if (isLandscape) emptyList() else compactCards.drop(4)

        TelemetryCardGrid(cards = firstBatch, columns = columnCount)

        // Real-Time Scrolling Telemetry Chart
        if (uiState.shouldDisplayGauge(GaugeId.CHART)) {
            TelemetryChartCard(
                history = uiState.chartHistory,
                displayUnits = units,
                isPaused = uiState.isChartPaused,
                onTogglePause = onToggleChartPause,
                thresholds = thresholds
            )
        }

        if (remainingBatch.isNotEmpty()) {
            TelemetryCardGrid(cards = remainingBatch, columns = columnCount)
        }

        // Connection / Discovered PIDs Footer Card
        if (!uiState.isConnected) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitSurface),
                border = BorderStroke(1.dp, CockpitOutline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (uiState.connectionState == ConnectionState.ERROR) {
                            "Connection Error"
                        } else {
                            "Ready to Connect"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (uiState.connectionState == ConnectionState.ERROR) AccentCrimson else TextPrimary
                    )
                    Text(
                        text = if (uiState.connectionState == ConnectionState.ERROR) {
                            uiState.connectionError ?: uiState.statusMessage
                        } else {
                            "Connect to ${uiState.activeTargetName} to discover Mode 01 PIDs (0100→0120), stream live ${uiState.vehicleProfile.name} telemetry, and record CSV trips."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Button(
                        onClick = onConnectClick,
                        enabled = !uiState.isBusyConnecting,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = CockpitBackground
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (uiState.isBusyConnecting) "Initializing ELM327…" else "Connect ${uiState.activeTargetName}",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitSurface),
                border = BorderStroke(1.dp, CockpitOutline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ADAPTER", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        Text(
                            text = uiState.adapterInfo ?: "ELM327",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("SUPPORTED PIDS (0100/0120)", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        val hzDisplay = if (uiState.refreshRateHz > 0.0) {
                            " • %.1f Hz".format(Locale.US, uiState.refreshRateHz)
                        } else ""
                        Text(
                            text = "${uiState.supportedPids.size} active$hzDisplay",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = AccentEmerald
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun TelemetryCardGrid(
    cards: List<TelemetryCardSpec>,
    columns: Int
) {
    if (cards.isEmpty()) return
    val chunked = cards.chunked(columns.coerceAtLeast(1))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        chunked.forEach { rowCards ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowCards.forEach { spec ->
                    CompactTelemetryCard(
                        title = spec.title,
                        pidLabel = spec.pidLabel,
                        valueText = spec.valueText,
                        unit = spec.unit,
                        accentColor = spec.accentColor,
                        alertLevel = spec.alertLevel,
                        progress = spec.progress,
                        peakProgress = spec.peakProgress,
                        peakText = spec.peakText,
                        supported = spec.supported,
                        modifier = Modifier.weight(1f)
                    )
                }
                // Pad incomplete trailing row in 3/4-column landscape grid so card widths stay aligned
                if (columns > 2 && rowCards.size < columns) {
                    repeat(columns - rowCards.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun TripRecordingBar(
    uiState: ScannerUiState,
    onToggleRecording: () -> Unit,
    onOpenTrips: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "rec_dot")
    val recAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_alpha"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (uiState.isRecordingTrip) AccentCrimsonDim else CockpitSurface
        ),
        border = BorderStroke(
            1.dp,
            if (uiState.isRecordingTrip) AccentCrimson.copy(alpha = 0.65f) else CockpitOutline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .alpha(if (uiState.isRecordingTrip) recAlpha else 1f)
                        .clip(CircleShape)
                        .background(if (uiState.isRecordingTrip) AccentCrimson else TextMuted)
                )
                Column {
                    Text(
                        text = if (uiState.isRecordingTrip) "REC • Trip CSV Logging" else "Trip Data Logger",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (uiState.isRecordingTrip) AccentCrimson else TextPrimary
                    )
                    Text(
                        text = if (uiState.isRecordingTrip) {
                            "${formatDuration(uiState.tripElapsedMs)} • ${uiState.tripSampleCount} rows"
                        } else {
                            uiState.tripStatusMessage ?: "${uiState.savedTrips.size} saved trip(s)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenTrips,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CockpitOutline),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(
                        imageVector = AutomotiveIcons.Folder,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Trips (${uiState.savedTrips.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Button(
                    onClick = onToggleRecording,
                    enabled = uiState.isConnected || uiState.isRecordingTrip,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uiState.isRecordingTrip) AccentCrimson else AccentCyan,
                        contentColor = if (uiState.isRecordingTrip) TextPrimary else CockpitBackground,
                        disabledContainerColor = CockpitSurfaceHigh,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(
                        text = if (uiState.isRecordingTrip) "Stop" else "Record",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactTelemetryCard(
    title: String,
    pidLabel: String,
    valueText: String,
    unit: String,
    accentColor: Color,
    alertLevel: AlertLevel,
    progress: Float?,
    peakProgress: Float?,
    peakText: String?,
    supported: Boolean,
    modifier: Modifier = Modifier
) {
    val borderColor = when (alertLevel) {
        AlertLevel.CRITICAL -> AccentCrimson.copy(alpha = 0.85f)
        AlertLevel.WARNING -> AccentAmber.copy(alpha = 0.7f)
        AlertLevel.NORMAL -> CockpitOutline
    }
    val containerColor = when (alertLevel) {
        AlertLevel.CRITICAL -> AccentCrimsonDim
        else -> CockpitSurface
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(if (alertLevel == AlertLevel.NORMAL) 1.dp else 1.5.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = pidLabel,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )
            }

            if (!supported) {
                Text(
                    text = "Not supported",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            } else {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = valueText,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = if (valueText == "—") TextMuted else accentColor,
                        maxLines = 1
                    )
                    if (unit.isNotEmpty()) {
                        Text(
                            text = unit,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }

                if (progress != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = accentColor,
                            trackColor = CockpitSurfaceHigh
                        )
                        if (peakProgress != null) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val peakX = (size.width * peakProgress.coerceIn(0f, 1f))
                                    .coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
                                drawLine(
                                    color = AccentAmber,
                                    start = Offset(peakX, 0f),
                                    end = Offset(peakX, size.height),
                                    strokeWidth = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }
                }

                if (peakText != null) {
                    Text(
                        text = peakText,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun alertAccentColor(level: AlertLevel, normalColor: Color): Color = when (level) {
    AlertLevel.NORMAL -> normalColor
    AlertLevel.WARNING -> AccentAmber
    AlertLevel.CRITICAL -> AccentCrimson
}

private fun formatRangeText(range: MetricRange, format: (Double) -> String): String? {
    val min = range.min ?: return null
    val max = range.max ?: return null
    return "Min ${format(min)} • Max ${format(max)}"
}

private fun formatDuration(elapsedMs: Long): String {
    val totalSeconds = (elapsedMs / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(Locale.US, totalSeconds / 60L, totalSeconds % 60L)
}
