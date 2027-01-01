package com.andon0v.opentorque.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.andon0v.opentorque.R
import com.andon0v.opentorque.logging.TripFileInfo
import com.andon0v.opentorque.obd.DerivedTelemetryCalculator
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.PressureUnit
import com.andon0v.opentorque.obd.SpeedUnit
import com.andon0v.opentorque.obd.TripSummary
import com.andon0v.opentorque.obd.UnitConverter as ObdUnitConverter
import com.andon0v.opentorque.ui.components.AutomotiveIcons
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCyan
import com.andon0v.opentorque.ui.theme.AccentCyanDim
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

private enum class ReplayChartMetric(@param:StringRes val labelRes: Int) {
    SPEED(R.string.sensor_speed),
    RPM(R.string.sensor_rpm_short),
    COOLANT(R.string.sensor_coolant),
    BOOST(R.string.sensor_boost_vacuum),
    AFR(R.string.sensor_measured_afr)
}

/**
 * In-app Saved Trips Browser & Trip Summary / Replay Chart Viewer dialog.
 * Reachable from both the Dashboard `Trips (N)` pill and Settings -> Trips.
 */
@Composable
fun TripViewerDialog(
    trips: List<TripFileInfo>,
    displayUnits: DisplayUnits,
    onAnalyzeTrip: suspend (TripFileInfo) -> TripSummary,
    onDeleteTrip: (TripFileInfo) -> Unit,
    onGetTripShareUri: (TripFileInfo) -> Uri?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTrip by remember { mutableStateOf<TripFileInfo?>(null) }
    var summariesByPath by remember { mutableStateOf<Map<String, TripSummary>>(emptyMap()) }
    var isLoadingSelected by remember { mutableStateOf(false) }

    val dateFormatter = remember {
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    }

    // Lazily pre-analyze trip metadata for list rows so duration & distance appear automatically
    LaunchedEffect(trips) {
        val updated = summariesByPath.toMutableMap()
        trips.forEach { trip ->
            val key = trip.file.absolutePath
            if (key !in updated) {
                updated[key] = onAnalyzeTrip(trip)
                summariesByPath = updated.toMap()
            }
        }
    }

    LaunchedEffect(selectedTrip) {
        val trip = selectedTrip ?: return@LaunchedEffect
        val key = trip.file.absolutePath
        if (key !in summariesByPath) {
            isLoadingSelected = true
            val analyzed = onAnalyzeTrip(trip)
            summariesByPath = summariesByPath + (key to analyzed)
            isLoadingSelected = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(20.dp),
            color = CockpitSurface,
            border = BorderStroke(1.dp, CockpitOutline)
        ) {
            val activeTrip = selectedTrip
            if (activeTrip == null) {
                // Saved Trips Browser List
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.trips_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            Text(
                                text = stringResource(R.string.trips_subtitle_fmt, trips.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(R.string.action_close),
                                color = AccentCyan,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (trips.isEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                            border = BorderStroke(1.dp, CockpitOutline)
                        ) {
                            Text(
                                text = stringResource(R.string.trips_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(items = trips, key = { it.file.absolutePath }) { trip ->
                                val summary = summariesByPath[trip.file.absolutePath]
                                val dateText = dateFormatter.format(
                                    Instant.ofEpochMilli(trip.lastModifiedMillis).atZone(ZoneId.systemDefault())
                                )
                                val distanceText = summary?.let { formatDistance(it.distanceKm, displayUnits.speed) }
                                val durationText = summary?.let { DerivedTelemetryCalculator.formatTimerMmSs(it.durationMs) }

                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedTrip = trip },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                                    border = BorderStroke(1.dp, CockpitOutline)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = dateText,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = TextPrimary
                                            )
                                            Text(
                                                text = if (durationText != null && distanceText != null) {
                                                    "$durationText • $distanceText • ${formatBytes(trip.sizeBytes)}"
                                                } else {
                                                    "${trip.fileName} • ${formatBytes(trip.sizeBytes)}"
                                                },
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = AccentCyan,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = trip.fileName,
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        IconButton(
                                            onClick = { shareTripCsv(context, trip, onGetTripShareUri) }
                                        ) {
                                            Icon(
                                                imageVector = AutomotiveIcons.Share,
                                                contentDescription = stringResource(R.string.trips_share_csv),
                                                tint = AccentCyan,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }

                                        IconButton(onClick = { onDeleteTrip(trip) }) {
                                            Icon(
                                                imageVector = AutomotiveIcons.Clear,
                                                contentDescription = stringResource(R.string.trips_delete_trip),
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
            } else {
                // Detailed Trip Summary & Replay Chart View
                val summary = summariesByPath[activeTrip.file.absolutePath]
                TripDetailContent(
                    trip = activeTrip,
                    summary = summary,
                    isLoading = isLoadingSelected,
                    displayUnits = displayUnits,
                    onBack = { selectedTrip = null },
                    onShare = { shareTripCsv(context, activeTrip, onGetTripShareUri) },
                    onDelete = {
                        onDeleteTrip(activeTrip)
                        selectedTrip = null
                    }
                )
            }
        }
    }
}

@Composable
private fun TripDetailContent(
    trip: TripFileInfo,
    summary: TripSummary?,
    isLoading: Boolean,
    displayUnits: DisplayUnits,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var selectedMetric by remember { mutableStateOf(ReplayChartMetric.SPEED) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text(
                    text = stringResource(R.string.trips_back_all),
                    color = AccentCyan,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Text(
                text = trip.fileName,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )
        }

        if (isLoading || summary == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AccentCyan)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Key Trip KPIs
                val distanceText = formatDistance(summary.distanceKm, displayUnits.speed)
                val avgSpeedVal = ObdUnitConverter.convertSpeed(summary.averageSpeedKmh, displayUnits.speed)
                val maxSpeedVal = summary.maxSpeedKmh?.let { ObdUnitConverter.convertSpeed(it, displayUnits.speed) }
                val maxCoolantVal = summary.maxCoolantC?.let { ObdUnitConverter.convertTemp(it, displayUnits.temp) }
                val maxBoostText = ObdUnitConverter.formatBoost(summary.maxBoostBar, displayUnits.pressure)
                val minVacText = ObdUnitConverter.formatBoost(summary.minVacuumBar, displayUnits.pressure)
                val avgEconText = ObdUnitConverter.formatFuelEconomy(
                    summary.averageFuelEconomyLPer100Km,
                    displayUnits.fuelEconomy
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                    border = BorderStroke(1.dp, CockpitOutline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.trips_summary_header_fmt, summary.sampleCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = AccentCyan
                        )
                        Row(modifier = Modifier.fillMaxWidth()) {
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_duration),
                                value = DerivedTelemetryCalculator.formatTimerMmSs(summary.durationMs),
                                modifier = Modifier.weight(1f)
                            )
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_distance),
                                value = distanceText,
                                modifier = Modifier.weight(1f)
                            )
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_avg_econ),
                                value = if (avgEconText == "—") "—" else "$avgEconText ${displayUnits.fuelEconomy.symbol}",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(color = CockpitOutline)
                        Row(modifier = Modifier.fillMaxWidth()) {
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_moving),
                                value = DerivedTelemetryCalculator.formatTimerMmSs(summary.movingTimeMs),
                                accent = AccentEmerald,
                                modifier = Modifier.weight(1f)
                            )
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_stationary),
                                value = DerivedTelemetryCalculator.formatTimerMmSs(summary.stationaryTimeMs),
                                accent = AccentAmber,
                                modifier = Modifier.weight(1f)
                            )
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_avg_speed),
                                value = "${"%.0f".format(Locale.US, avgSpeedVal)} ${displayUnits.speed.symbol}",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(color = CockpitOutline)
                        Row(modifier = Modifier.fillMaxWidth()) {
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_max_speed),
                                value = maxSpeedVal?.let { "$it ${displayUnits.speed.symbol}" } ?: "—",
                                modifier = Modifier.weight(1f)
                            )
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_max_rpm),
                                value = summary.maxRpm?.roundToInt()?.let { "%,d".format(Locale.US, it) } ?: "—",
                                modifier = Modifier.weight(1f)
                            )
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_max_coolant),
                                value = maxCoolantVal?.let { "$it ${displayUnits.temp.symbol}" } ?: "—",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(color = CockpitOutline)
                        Row(modifier = Modifier.fillMaxWidth()) {
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_max_boost),
                                value = if (maxBoostText == "—") "—" else "$maxBoostText ${displayUnits.pressure.symbol}",
                                modifier = Modifier.weight(1f)
                            )
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_min_vacuum),
                                value = if (minVacText == "—") "—" else "$minVacText ${displayUnits.pressure.symbol}",
                                modifier = Modifier.weight(1f)
                            )
                            TripStatCell(
                                label = stringResource(R.string.trips_stat_min_battery),
                                value = summary.minBatteryVoltageV?.let { "${"%.1f".format(Locale.US, it)} V" } ?: "—",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Replay Chart Selector + Canvas
                val replaySeries: List<Float> = remember(summary, selectedMetric, displayUnits) {
                    when (selectedMetric) {
                        ReplayChartMetric.SPEED -> summary.series.speedKmh.map { kmh ->
                            ObdUnitConverter.convertSpeed(kmh.toDouble(), displayUnits.speed).toFloat()
                        }
                        ReplayChartMetric.RPM -> summary.series.rpm
                        ReplayChartMetric.COOLANT -> summary.series.coolantC.map { c ->
                            ObdUnitConverter.convertTemp(c.toDouble(), displayUnits.temp).toFloat()
                        }
                        ReplayChartMetric.BOOST -> summary.series.boostBar.map { bar ->
                            ObdUnitConverter.convertBoostFromBar(bar.toDouble(), displayUnits.pressure).toFloat()
                        }
                        ReplayChartMetric.AFR -> summary.series.measuredAfr
                    }
                }

                val chartAccent = when (selectedMetric) {
                    ReplayChartMetric.SPEED, ReplayChartMetric.RPM, ReplayChartMetric.BOOST -> AccentCyan
                    ReplayChartMetric.COOLANT -> AccentAmber
                    ReplayChartMetric.AFR -> AccentEmerald
                }

                val unitLabel = when (selectedMetric) {
                    ReplayChartMetric.SPEED -> displayUnits.speed.symbol
                    ReplayChartMetric.RPM -> "rpm"
                    ReplayChartMetric.COOLANT -> displayUnits.temp.symbol
                    ReplayChartMetric.BOOST -> displayUnits.pressure.symbol
                    ReplayChartMetric.AFR -> ":1"
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                    border = BorderStroke(1.dp, CockpitOutline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.trips_replay_header_fmt, replaySeries.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ReplayChartMetric.entries.forEach { metric ->
                                val selected = selectedMetric == metric
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedMetric = metric },
                                    label = {
                                        Text(
                                            text = stringResource(metric.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentCyanDim,
                                        selectedLabelColor = AccentCyan,
                                        containerColor = CockpitBackground,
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
                        }

                        if (replaySeries.size >= 2) {
                            val minV = replaySeries.minOrNull() ?: 0f
                            val maxV = replaySeries.maxOrNull() ?: 0f
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.trips_replay_min_fmt,
                                        formatReplayVal(minV, selectedMetric, displayUnits.pressure),
                                        unitLabel
                                    ),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary
                                )
                                Text(
                                    text = stringResource(
                                        R.string.trips_replay_max_fmt,
                                        formatReplayVal(maxV, selectedMetric, displayUnits.pressure),
                                        unitLabel
                                    ),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = chartAccent
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CockpitBackground)
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (replaySeries.size < 2) {
                                Text(
                                    text = stringResource(
                                        R.string.trips_replay_empty_fmt,
                                        stringResource(selectedMetric.labelRes)
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextMuted
                                )
                            } else {
                                ReplayLineCanvas(
                                    values = replaySeries,
                                    lineColor = chartAccent,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Share / Delete Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onShare,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentCyan,
                    contentColor = CockpitBackground
                ),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Icon(imageVector = AutomotiveIcons.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.trips_share_csv),
                    style = MaterialTheme.typography.labelLarge,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onDelete,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                border = BorderStroke(1.dp, AccentCrimson.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCrimson),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Icon(imageVector = AutomotiveIcons.Clear, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.trips_delete_trip),
                    style = MaterialTheme.typography.labelLarge,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TripStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = TextPrimary
) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelMedium,
            lineHeight = 14.sp,
            color = TextMuted,
            maxLines = 2,
            softWrap = true,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ReplayLineCanvas(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gridLines = 3
        for (i in 0..gridLines) {
            val y = h * (i.toFloat() / gridLines)
            drawLine(
                color = CockpitOutline.copy(alpha = 0.5f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val rawMin = values.minOrNull() ?: 0f
        val rawMax = values.maxOrNull() ?: 1f
        val span = (rawMax - rawMin).coerceAtLeast(1f)
        val paddedMin = rawMin - span * 0.1f
        val paddedMax = rawMax + span * 0.1f
        val paddedSpan = (paddedMax - paddedMin).coerceAtLeast(0.001f)

        val stepX = if (values.size <= 1) w else w / (values.size - 1)
        val linePath = Path()
        val fillPath = Path()

        values.forEachIndexed { index, value ->
            val x = index * stepX
            val normalized = ((value - paddedMin) / paddedSpan).coerceIn(0f, 1f)
            val y = h - normalized * h
            if (index == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }

        val lastX = (values.size - 1) * stepX
        fillPath.lineTo(lastX, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), lineColor.copy(alpha = 0.02f))
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private fun shareTripCsv(
    context: android.content.Context,
    trip: TripFileInfo,
    onGetTripShareUri: (TripFileInfo) -> Uri?
) {
    val uri = onGetTripShareUri(trip) ?: return
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_SUBJECT, trip.fileName)
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.trips_export_chooser)))
}

private fun formatDistance(distanceKm: Double, speedUnit: SpeedUnit): String {
    return when (speedUnit) {
        SpeedUnit.KMH -> "%.2f km".format(Locale.US, distanceKm)
        SpeedUnit.MPH -> "%.2f mi".format(Locale.US, ObdUnitConverter.kmhToMph(distanceKm))
    }
}

private fun formatReplayVal(value: Float, metric: ReplayChartMetric, pressureUnit: PressureUnit): String {
    return when (metric) {
        ReplayChartMetric.RPM -> "%,d".format(Locale.US, value.roundToInt())
        ReplayChartMetric.SPEED, ReplayChartMetric.COOLANT -> value.roundToInt().toString()
        ReplayChartMetric.AFR -> "%.2f".format(Locale.US, value)
        ReplayChartMetric.BOOST -> when (pressureUnit) {
            PressureUnit.BAR -> "%+.2f".format(Locale.US, value)
            PressureUnit.PSI -> "%+.1f".format(Locale.US, value)
            PressureUnit.KPA -> "%+.0f".format(Locale.US, value)
        }
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1_048_576L -> "%.1f MB".format(Locale.US, bytes / 1_048_576.0)
        bytes >= 1_024L -> "%.1f KB".format(Locale.US, bytes / 1_024.0)
        else -> "$bytes B"
    }
}
