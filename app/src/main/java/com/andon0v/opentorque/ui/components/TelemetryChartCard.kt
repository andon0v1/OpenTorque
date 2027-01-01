package com.andon0v.opentorque.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.andon0v.opentorque.R
import com.andon0v.opentorque.obd.AlertLevel
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.PressureUnit
import com.andon0v.opentorque.obd.TelemetryThresholds
import com.andon0v.opentorque.obd.ThresholdEvaluator
import com.andon0v.opentorque.obd.UnitConverter as ObdUnitConverter
import com.andon0v.opentorque.ui.ChartMetric
import com.andon0v.opentorque.ui.TelemetryChartHistory
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCyan
import com.andon0v.opentorque.ui.theme.AccentEmerald
import com.andon0v.opentorque.ui.theme.CockpitBackground
import com.andon0v.opentorque.ui.theme.CockpitOutline
import com.andon0v.opentorque.ui.theme.CockpitSurface
import com.andon0v.opentorque.ui.theme.CockpitSurfaceHigh
import com.andon0v.opentorque.ui.theme.TextMuted
import com.andon0v.opentorque.ui.theme.TextPrimary
import com.andon0v.opentorque.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TelemetryChartCard(
    history: TelemetryChartHistory,
    displayUnits: DisplayUnits,
    isPaused: Boolean,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
    thresholds: TelemetryThresholds = TelemetryThresholds()
) {
    var selectedMetric by remember { mutableStateOf(ChartMetric.RPM) }

    val series: List<Float> = remember(history, selectedMetric, displayUnits) {
        when (selectedMetric) {
            ChartMetric.RPM -> history.rpm
            ChartMetric.BOOST -> history.boostBar.map { bar ->
                ObdUnitConverter.convertBoostFromBar(bar.toDouble(), displayUnits.pressure).toFloat()
            }
            ChartMetric.AFR -> history.measuredAfr
            ChartMetric.SPEED -> history.speedKmh.map { kmh ->
                ObdUnitConverter.convertSpeed(kmh.roundToInt(), displayUnits.speed).toFloat()
            }
            ChartMetric.COOLANT -> history.coolantC.map { c ->
                ObdUnitConverter.convertTemp(c.roundToInt(), displayUnits.temp).toFloat()
            }
            ChartMetric.THROTTLE -> history.throttlePct
            ChartMetric.VOLTAGE -> history.voltageV
            ChartMetric.LOAD -> history.engineLoadPct
        }
    }

    val baseAccentColor = when (selectedMetric) {
        ChartMetric.RPM, ChartMetric.SPEED, ChartMetric.THROTTLE, ChartMetric.BOOST -> AccentCyan
        ChartMetric.AFR -> AccentEmerald
        ChartMetric.COOLANT, ChartMetric.VOLTAGE, ChartMetric.LOAD -> AccentAmber
    }
    val alertLevel = when (selectedMetric) {
        ChartMetric.COOLANT -> ThresholdEvaluator.evaluateCoolant(
            history.coolantC.lastOrNull()?.roundToInt(),
            thresholds
        )
        ChartMetric.VOLTAGE -> ThresholdEvaluator.evaluateVoltage(
            history.voltageV.lastOrNull()?.toDouble(),
            thresholds
        )
        ChartMetric.LOAD -> ThresholdEvaluator.evaluateEngineLoad(
            history.engineLoadPct.lastOrNull()?.toDouble(),
            thresholds
        )
        else -> AlertLevel.NORMAL
    }
    val accentColor = when (alertLevel) {
        AlertLevel.CRITICAL -> AccentCrimson
        AlertLevel.WARNING -> AccentAmber
        AlertLevel.NORMAL -> baseAccentColor
    }

    val unitLabel = when (selectedMetric) {
        ChartMetric.RPM -> "rpm"
        ChartMetric.BOOST -> displayUnits.pressure.symbol
        ChartMetric.AFR -> ":1"
        ChartMetric.SPEED -> displayUnits.speed.symbol
        ChartMetric.COOLANT -> displayUnits.temp.symbol
        ChartMetric.THROTTLE, ChartMetric.LOAD -> "%"
        ChartMetric.VOLTAGE -> "V"
    }
    val formatVal: (Float) -> String = { v ->
        when (selectedMetric) {
            ChartMetric.RPM -> "%,d".format(Locale.US, v.roundToInt())
            ChartMetric.BOOST -> when (displayUnits.pressure) {
                PressureUnit.BAR -> "%+.2f".format(Locale.US, v)
                PressureUnit.PSI -> "%+.1f".format(Locale.US, v)
                PressureUnit.KPA -> "%+.0f".format(Locale.US, v)
            }
            ChartMetric.AFR -> "%.2f".format(Locale.US, v)
            ChartMetric.SPEED, ChartMetric.COOLANT -> v.roundToInt().toString()
            ChartMetric.VOLTAGE -> "%.1f".format(Locale.US, v)
            ChartMetric.THROTTLE, ChartMetric.LOAD -> "%.1f".format(Locale.US, v)
        }
    }

    val minVal = series.minOrNull()
    val maxVal = series.maxOrNull()
    val currentVal = series.lastOrNull()

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, CockpitOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Pause/Resume button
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
                        text = stringResource(R.string.chart_header),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(
                            if (isPaused) R.string.chart_paused_samples_fmt else R.string.chart_scrolling_samples_fmt,
                            series.size
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isPaused) AccentAmber else TextMuted
                    )
                }

                OutlinedButton(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isPaused) AccentAmber else CockpitOutline
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(
                        text = stringResource(if (isPaused) R.string.action_resume else R.string.action_pause),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isPaused) AccentAmber else AccentCyan,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Metric selector chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ChartMetric.entries.forEach { metric ->
                    val isSelected = selectedMetric == metric
                    val chipAccent = when (metric) {
                        ChartMetric.RPM, ChartMetric.SPEED, ChartMetric.THROTTLE, ChartMetric.BOOST -> AccentCyan
                        ChartMetric.AFR -> AccentEmerald
                        ChartMetric.COOLANT, ChartMetric.VOLTAGE, ChartMetric.LOAD -> AccentAmber
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedMetric = metric },
                        label = {
                            Text(
                                text = stringResource(chartMetricLabelRes(metric)),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CockpitSurfaceHigh,
                            selectedLabelColor = chipAccent,
                            containerColor = CockpitBackground,
                            labelColor = TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = CockpitOutline,
                            selectedBorderColor = chipAccent.copy(alpha = 0.7f)
                        )
                    )
                }
            }

            // Current / Min / Max readout row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ChartStat(
                    label = stringResource(R.string.chart_stat_current),
                    value = currentVal?.let { "${formatVal(it)} $unitLabel" } ?: "—",
                    color = accentColor
                )
                ChartStat(
                    label = stringResource(R.string.chart_stat_min),
                    value = minVal?.let { "${formatVal(it)} $unitLabel" } ?: "—",
                    color = TextSecondary
                )
                ChartStat(
                    label = stringResource(R.string.chart_stat_max),
                    value = maxVal?.let { "${formatVal(it)} $unitLabel" } ?: "—",
                    color = TextPrimary,
                    alignment = Alignment.End
                )
            }

            // Dark carbon Canvas line chart
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CockpitBackground)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (series.size < 2) {
                    Text(
                        text = stringResource(
                            R.string.chart_empty_prompt_fmt,
                            stringResource(chartMetricLabelRes(selectedMetric))
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted
                    )
                } else {
                    TelemetryLineCanvas(
                        values = series,
                        lineColor = accentColor,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryLineCanvas(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val gridLines = 3

        // Subtle horizontal grid lines
        for (i in 0..gridLines) {
            val y = h * (i.toFloat() / gridLines)
            drawLine(
                color = CockpitOutline.copy(alpha = 0.55f),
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
                colors = listOf(
                    lineColor.copy(alpha = 0.28f),
                    lineColor.copy(alpha = 0.02f)
                )
            )
        )

        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Highlight latest live sample dot
        val lastNormalized = ((values.last() - paddedMin) / paddedSpan).coerceIn(0f, 1f)
        val lastY = h - lastNormalized * h
        drawCircle(
            color = lineColor.copy(alpha = 0.3f),
            radius = 6.dp.toPx(),
            center = Offset(lastX, lastY)
        )
        drawCircle(
            color = lineColor,
            radius = 3.dp.toPx(),
            center = Offset(lastX, lastY)
        )
    }
}

private fun chartMetricLabelRes(metric: ChartMetric): Int = when (metric) {
    ChartMetric.RPM -> R.string.sensor_rpm_short
    ChartMetric.BOOST -> R.string.sensor_boost_vacuum
    ChartMetric.AFR -> R.string.sensor_afr
    ChartMetric.SPEED -> R.string.sensor_speed
    ChartMetric.COOLANT -> R.string.sensor_coolant
    ChartMetric.THROTTLE -> R.string.sensor_throttle
    ChartMetric.VOLTAGE -> R.string.sensor_voltage
    ChartMetric.LOAD -> R.string.sensor_load
}

@Composable
private fun ChartStat(
    label: String,
    value: String,
    color: Color,
    alignment: Alignment.Horizontal = Alignment.Start
) {
    Column(horizontalAlignment = alignment) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.labelLarge,
            color = color
        )
    }
}
