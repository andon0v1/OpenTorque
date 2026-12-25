package com.andon0v.opentorque.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andon0v.opentorque.logging.TripFileInfo
import com.andon0v.opentorque.obd.AlertLevel
import com.andon0v.opentorque.obd.PidDecoder
import com.andon0v.opentorque.obd.ThresholdEvaluator
import com.andon0v.opentorque.ui.components.ArcGaugeCard
import com.andon0v.opentorque.ui.components.AutomotiveIcons
import com.andon0v.opentorque.ui.components.TelemetryChartCard
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCrimsonDim
import com.andon0v.opentorque.ui.theme.AccentCyan
import com.andon0v.opentorque.ui.theme.AccentEmerald
import com.andon0v.opentorque.ui.theme.CockpitBackground
import com.andon0v.opentorque.ui.theme.CockpitOutline
import com.andon0v.opentorque.ui.theme.CockpitSurface
import com.andon0v.opentorque.ui.theme.CockpitSurfaceHigh
import com.andon0v.opentorque.ui.theme.TextMuted
import com.andon0v.opentorque.ui.theme.TextPrimary
import com.andon0v.opentorque.ui.theme.TextSecondary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    uiState: ScannerUiState,
    onConnectClick: () -> Unit,
    onCancelReconnect: () -> Unit,
    onSelectPreset: (CockpitPreset) -> Unit,
    onOpenNightHud: () -> Unit,
    onToggleTripRecording: () -> Unit,
    onRefreshSavedTrips: () -> Unit,
    onDeleteTrip: (TripFileInfo) -> Unit,
    onGetTripShareUri: (TripFileInfo) -> Uri?,
    onToggleChartPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showTripsSheet by remember { mutableStateOf(false) }

    if (showTripsSheet) {
        TripsSheet(
            trips = uiState.savedTrips,
            onDismiss = { showTripsSheet = false },
            onDeleteTrip = onDeleteTrip,
            onGetTripShareUri = onGetTripShareUri
        )
    }

    val isImperial = uiState.unitSystem == UnitSystem.IMPERIAL
    val thresholds = uiState.thresholds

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

    val speedValue = uiState.speedKmh?.let { kmh ->
        if (isImperial) UnitConverter.kmhToMph(kmh) else kmh
    }
    val speedPeakText = formatRangeText(uiState.peaks.speedKmh) { kmh ->
        val converted = if (isImperial) UnitConverter.kmhToMph(kmh.roundToInt()) else kmh.roundToInt()
        converted.toString()
    }

    val coolantValue = uiState.coolantTempC?.let { tempC ->
        if (isImperial) UnitConverter.celsiusToFahrenheit(tempC) else tempC
    }
    val coolantPeakText = formatRangeText(uiState.peaks.coolantTempC) { c ->
        val converted = if (isImperial) UnitConverter.celsiusToFahrenheit(c.roundToInt()) else c.roundToInt()
        "$converted°"
    }

    val intakeValue = uiState.intakeTempC?.let { tempC ->
        if (isImperial) UnitConverter.celsiusToFahrenheit(tempC) else tempC
    }
    val intakePeakText = formatRangeText(uiState.peaks.intakeTempC) { c ->
        val converted = if (isImperial) UnitConverter.celsiusToFahrenheit(c.roundToInt()) else c.roundToInt()
        "$converted°"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
            onOpenTrips = {
                onRefreshSavedTrips()
                showTripsSheet = true
            }
        )

        // Cockpit Presets + Night HUD Toggle Row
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

            OutlinedButton(
                onClick = onOpenNightHud,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.7f)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text("Night HUD", style = MaterialTheme.typography.labelMedium, color = AccentAmber)
            }
        }

        // Hero RPM gauge
        if (uiState.isGaugeVisible(GaugeId.RPM)) {
            ArcGaugeCard(
                title = "Engine Speed",
                pidLabel = "PID 010C",
                valueText = rpmDisplay,
                unit = "RPM",
                value = uiState.rpm?.toFloat(),
                minValue = 0f,
                maxValue = 7000f,
                accentColor = AccentCyan,
                warningFraction = 0.78f,
                warningColor = AccentCrimson,
                subtitle = rpmPeakText ?: if (uiState.isConnected) "Live • Mode 01 telemetry" else "Not connected",
                gaugeSize = 224.dp,
                strokeWidth = 15.dp,
                valueFontSize = 44.sp,
                tickCount = 14,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Speed & Coolant Arc Gauges
        if (uiState.isGaugeVisible(GaugeId.SPEED) || uiState.isGaugeVisible(GaugeId.COOLANT)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (uiState.isGaugeVisible(GaugeId.SPEED)) {
                    ArcGaugeCard(
                        title = "Speed",
                        pidLabel = "010D",
                        valueText = speedValue?.toString() ?: "—",
                        unit = uiState.unitSystem.speedUnit,
                        value = speedValue?.toFloat(),
                        minValue = 0f,
                        maxValue = if (isImperial) 140f else 220f,
                        accentColor = AccentCyan,
                        warningFraction = 0.75f,
                        warningColor = AccentAmber,
                        subtitle = speedPeakText ?: "Vehicle sensor",
                        strokeWidth = 10.dp,
                        valueFontSize = 28.sp,
                        tickCount = 8,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (uiState.isGaugeVisible(GaugeId.COOLANT)) {
                    ArcGaugeCard(
                        title = "Coolant",
                        pidLabel = "0105",
                        valueText = coolantValue?.toString() ?: "—",
                        unit = uiState.unitSystem.tempUnit,
                        value = coolantValue?.toFloat(),
                        minValue = if (isImperial) 100f else 40f,
                        maxValue = if (isImperial) 265f else 130f,
                        accentColor = coolantColor,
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

        // Real-Time Scrolling Telemetry Chart
        if (uiState.isGaugeVisible(GaugeId.CHART)) {
            TelemetryChartCard(
                history = uiState.chartHistory,
                unitSystem = uiState.unitSystem,
                isPaused = uiState.isChartPaused,
                onTogglePause = onToggleChartPause,
                thresholds = thresholds
            )
        }

        // Voltage & Throttle
        if (uiState.isGaugeVisible(GaugeId.VOLTAGE) || uiState.isGaugeVisible(GaugeId.THROTTLE)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (uiState.isGaugeVisible(GaugeId.VOLTAGE)) {
                    CompactTelemetryCard(
                        title = "Battery",
                        pidLabel = "ATRV",
                        valueText = PidDecoder.formatVoltage(uiState.voltageV),
                        unit = "V",
                        accentColor = alertAccentColor(voltageAlert, AccentEmerald),
                        alertLevel = voltageAlert,
                        progress = uiState.voltageV?.let { ((it - 10.0) / 5.5).toFloat().coerceIn(0f, 1f) },
                        peakText = formatRangeText(uiState.peaks.voltageV) { "%.1fV".format(Locale.US, it) },
                        supported = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (uiState.isGaugeVisible(GaugeId.THROTTLE)) {
                    CompactTelemetryCard(
                        title = "Throttle",
                        pidLabel = "0111",
                        valueText = PidDecoder.formatPercent(uiState.throttlePct),
                        unit = "%",
                        accentColor = AccentCyan,
                        alertLevel = AlertLevel.NORMAL,
                        progress = uiState.throttlePct?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) },
                        peakText = formatRangeText(uiState.peaks.throttlePct) { "%.0f%%".format(Locale.US, it) },
                        supported = uiState.isPidSupported(PidDecoder.PID_THROTTLE_POS),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Engine Load & Intake Temp
        if (uiState.isGaugeVisible(GaugeId.LOAD) || uiState.isGaugeVisible(GaugeId.INTAKE)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (uiState.isGaugeVisible(GaugeId.LOAD)) {
                    CompactTelemetryCard(
                        title = "Engine Load",
                        pidLabel = "0104",
                        valueText = PidDecoder.formatPercent(uiState.engineLoadPct),
                        unit = "%",
                        accentColor = alertAccentColor(loadAlert, AccentCyan),
                        alertLevel = loadAlert,
                        progress = uiState.engineLoadPct?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) },
                        peakText = formatRangeText(uiState.peaks.engineLoadPct) { "%.0f%%".format(Locale.US, it) },
                        supported = uiState.isPidSupported(PidDecoder.PID_ENGINE_LOAD),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (uiState.isGaugeVisible(GaugeId.INTAKE)) {
                    CompactTelemetryCard(
                        title = "Intake Air",
                        pidLabel = "010F",
                        valueText = intakeValue?.toString() ?: "—",
                        unit = uiState.unitSystem.tempUnit,
                        accentColor = if ((uiState.intakeTempC ?: 0) >= 50) AccentAmber else AccentCyan,
                        alertLevel = AlertLevel.NORMAL,
                        progress = uiState.intakeTempC?.let { ((it + 20) / 100.0).toFloat().coerceIn(0f, 1f) },
                        peakText = intakePeakText,
                        supported = uiState.isPidSupported(PidDecoder.PID_INTAKE_AIR_TEMP),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // STFT & LTFT Bank 1
        if (uiState.isGaugeVisible(GaugeId.STFT) || uiState.isGaugeVisible(GaugeId.LTFT)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (uiState.isGaugeVisible(GaugeId.STFT)) {
                    CompactTelemetryCard(
                        title = "STFT Bank 1",
                        pidLabel = "0106",
                        valueText = PidDecoder.formatFuelTrim(uiState.stftBank1Pct),
                        unit = "%",
                        accentColor = alertAccentColor(stftAlert, AccentEmerald),
                        alertLevel = stftAlert,
                        progress = uiState.stftBank1Pct?.let { ((it + 25.0) / 50.0).toFloat().coerceIn(0f, 1f) },
                        peakText = formatRangeText(uiState.peaks.stftBank1Pct) { "%+.1f%%".format(Locale.US, it) },
                        supported = uiState.isPidSupported(PidDecoder.PID_STFT_BANK_1),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (uiState.isGaugeVisible(GaugeId.LTFT)) {
                    CompactTelemetryCard(
                        title = "LTFT Bank 1",
                        pidLabel = "0107",
                        valueText = PidDecoder.formatFuelTrim(uiState.ltftBank1Pct),
                        unit = "%",
                        accentColor = alertAccentColor(ltftAlert, AccentEmerald),
                        alertLevel = ltftAlert,
                        progress = uiState.ltftBank1Pct?.let { ((it + 25.0) / 50.0).toFloat().coerceIn(0f, 1f) },
                        peakText = formatRangeText(uiState.peaks.ltftBank1Pct) { "%+.1f%%".format(Locale.US, it) },
                        supported = uiState.isPidSupported(PidDecoder.PID_LTFT_BANK_1),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // MAF Air Flow Rate
        if (uiState.isGaugeVisible(GaugeId.MAF)) {
            CompactTelemetryCard(
                title = "MAF Air Flow Rate",
                pidLabel = "PID 0110",
                valueText = PidDecoder.formatMaf(uiState.mafGs),
                unit = "g/s",
                accentColor = AccentCyan,
                alertLevel = AlertLevel.NORMAL,
                progress = uiState.mafGs?.let { (it / 80.0).toFloat().coerceIn(0f, 1f) },
                peakText = formatRangeText(uiState.peaks.mafGs) { "%.2f g/s".format(Locale.US, it) },
                supported = uiState.isPidSupported(PidDecoder.PID_MAF_RATE),
                modifier = Modifier.fillMaxWidth()
            )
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
                            "Desk Testing Mode"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (uiState.connectionState == ConnectionState.ERROR) AccentCrimson else TextPrimary
                    )
                    Text(
                        text = if (uiState.connectionState == ConnectionState.ERROR) {
                            uiState.connectionError ?: uiState.statusMessage
                        } else {
                            "Connect to ${uiState.activeTargetName} to discover supported PIDs (0100), stream live telemetry, and record CSV trip logs."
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
                    Column {
                        Text("ADAPTER", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        Text(
                            text = uiState.adapterInfo ?: "ELM327 v1.5",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("SUPPORTED PIDS (0100)", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        Text(
                            text = "${uiState.supportedPids.size} active • ${uiState.unitSystem.label}",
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onToggleRecording,
                enabled = uiState.isConnected || uiState.isRecordingTrip,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (uiState.isRecordingTrip) AccentCrimson else CockpitSurfaceHigh,
                    contentColor = if (uiState.isRecordingTrip) TextPrimary else AccentCyan,
                    disabledContainerColor = CockpitSurfaceHigh,
                    disabledContentColor = TextMuted
                ),
                modifier = Modifier.height(36.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .alpha(if (uiState.isRecordingTrip) recAlpha else 1f)
                        .clip(CircleShape)
                        .background(
                            when {
                                uiState.isRecordingTrip -> TextPrimary
                                uiState.isConnected -> AccentCrimson
                                else -> TextMuted
                            }
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (uiState.isRecordingTrip) "Stop CSV" else "Record Trip",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (uiState.isRecordingTrip) {
                        "${formatDuration(uiState.tripElapsedMs)} • ${uiState.tripSampleCount} rows"
                    } else {
                        uiState.tripStatusMessage ?: "CSV trip recorder idle"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (uiState.isRecordingTrip) TextPrimary else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onOpenTrips,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CockpitOutline),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Icon(
                    imageVector = AutomotiveIcons.Folder,
                    contentDescription = null,
                    tint = AccentCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Trips (${uiState.savedTrips.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = AccentCyan
                )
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
    peakText: String?,
    supported: Boolean,
    modifier: Modifier = Modifier
) {
    val borderColor = when (alertLevel) {
        AlertLevel.CRITICAL -> AccentCrimson.copy(alpha = 0.8f)
        AlertLevel.WARNING -> AccentAmber.copy(alpha = 0.7f)
        AlertLevel.NORMAL -> CockpitOutline
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(if (alertLevel == AlertLevel.NORMAL) 1.dp else 1.5.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title.uppercase(Locale.US),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (alertLevel == AlertLevel.NORMAL) TextSecondary else accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(text = pidLabel, style = MaterialTheme.typography.labelMedium, color = TextMuted)
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (supported) valueText else "N/A",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (supported && valueText != "—") TextPrimary else TextMuted
                )
                if (supported) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { if (supported) (progress ?: 0f) else 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = accentColor,
                trackColor = CockpitSurfaceHigh
            )

            Text(
                text = when {
                    !supported -> "Not supported by ECU"
                    peakText != null -> peakText
                    else -> "Awaiting data"
                },
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripsSheet(
    trips: List<TripFileInfo>,
    onDismiss: () -> Unit,
    onDeleteTrip: (TripFileInfo) -> Unit,
    onGetTripShareUri: (TripFileInfo) -> Uri?
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dateFormatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CockpitSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = "Saved Trip CSV Logs", style = MaterialTheme.typography.titleLarge, color = TextPrimary)

            if (trips.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                    border = BorderStroke(1.dp, CockpitOutline)
                ) {
                    Text(
                        text = "No CSV trip recordings yet. Connect to an ECU and tap Record Trip on the dashboard.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = trips, key = { it.file.absolutePath }) { trip ->
                        val dateText = dateFormatter.format(
                            Instant.ofEpochMilli(trip.lastModifiedMillis).atZone(ZoneId.systemDefault())
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                            border = BorderStroke(1.dp, CockpitOutline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = trip.fileName,
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$dateText • ${formatFileSize(trip.sizeBytes)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        val uri = onGetTripShareUri(trip) ?: return@IconButton
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/csv"
                                            putExtra(Intent.EXTRA_SUBJECT, trip.fileName)
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Export Trip CSV"))
                                    }
                                ) {
                                    Icon(
                                        imageVector = AutomotiveIcons.Share,
                                        contentDescription = "Share CSV",
                                        tint = AccentCyan,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }

                                IconButton(onClick = { onDeleteTrip(trip) }) {
                                    Icon(
                                        imageVector = AutomotiveIcons.Clear,
                                        contentDescription = "Delete CSV",
                                        tint = AccentCrimson,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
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

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1_048_576L -> "%.1f MB".format(Locale.US, bytes / 1_048_576.0)
        bytes >= 1_024L -> "%.1f KB".format(Locale.US, bytes / 1_024.0)
        else -> "$bytes B"
    }
}
