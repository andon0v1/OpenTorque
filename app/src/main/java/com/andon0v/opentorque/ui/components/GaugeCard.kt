package com.andon0v.opentorque.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andon0v.opentorque.R
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCrimsonDim
import com.andon0v.opentorque.ui.theme.CockpitOutline
import com.andon0v.opentorque.ui.theme.CockpitSurface
import com.andon0v.opentorque.ui.theme.CockpitSurfaceHigh
import com.andon0v.opentorque.ui.theme.TextMuted
import com.andon0v.opentorque.ui.theme.TextPrimary
import com.andon0v.opentorque.ui.theme.TextSecondary
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ArcGaugeCard(
    title: String,
    pidLabel: String,
    valueText: String,
    unit: String,
    value: Float?,
    minValue: Float,
    maxValue: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    peakValue: Float? = null,
    isShiftWarningActive: Boolean = false,
    warningFraction: Float? = null,
    warningColor: Color = accentColor,
    subtitle: String? = null,
    gaugeSize: Dp? = null,
    strokeWidth: Dp = 12.dp,
    valueFontSize: TextUnit = 32.sp,
    tickCount: Int = 8
) {
    val targetFraction = if (value == null || maxValue <= minValue) {
        0f
    } else {
        ((value - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
    }

    val peakFraction = if (peakValue == null || maxValue <= minValue) {
        null
    } else {
        ((peakValue - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
    }

    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "gauge_fraction_$title"
    )

    val effectiveContainerColor = if (isShiftWarningActive) AccentCrimsonDim else CockpitSurface
    val effectiveBorderColor = if (isShiftWarningActive) AccentCrimson else CockpitOutline
    val effectiveBorderWidth = if (isShiftWarningActive) 2.dp else 1.dp

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = effectiveContainerColor),
        border = BorderStroke(effectiveBorderWidth, effectiveBorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    lineHeight = 14.sp,
                    color = if (isShiftWarningActive) AccentCrimson else TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                )
                Text(
                    text = if (isShiftWarningActive) stringResource(R.string.dashboard_shift_badge) else pidLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isShiftWarningActive) FontWeight.Bold else FontWeight.Normal,
                    color = if (isShiftWarningActive) AccentCrimson else TextMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            val gaugeModifier = if (gaugeSize != null) {
                Modifier.size(gaugeSize)
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.12f)
            }

            Box(
                modifier = gaugeModifier,
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val startAngle = 140f
                    val totalSweep = 260f
                    val strokePx = strokeWidth.toPx()
                    val inset = strokePx / 2f + 10.dp.toPx()
                    val diameter = minOf(size.width, size.height) - inset * 2f
                    val topLeft = Offset(
                        x = (size.width - diameter) / 2f,
                        y = (size.height - diameter) / 2f + 4.dp.toPx()
                    )
                    val arcSize = Size(diameter, diameter)
                    val center = Offset(topLeft.x + diameter / 2f, topLeft.y + diameter / 2f)
                    val radius = diameter / 2f

                    // Track arc
                    drawArc(
                        color = CockpitSurfaceHigh,
                        startAngle = startAngle,
                        sweepAngle = totalSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )

                    // Optional warning / redline zone hint on track
                    if (warningFraction != null && warningFraction in 0f..1f) {
                        drawArc(
                            color = warningColor.copy(alpha = 0.25f),
                            startAngle = startAngle + totalSweep * warningFraction,
                            sweepAngle = totalSweep * (1f - warningFraction),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }

                    // Active value arc
                    if (animatedFraction > 0.002f) {
                        val activeColor = when {
                            isShiftWarningActive -> AccentCrimson
                            warningFraction != null && animatedFraction >= warningFraction -> warningColor
                            else -> accentColor
                        }
                        drawArc(
                            color = activeColor,
                            startAngle = startAngle,
                            sweepAngle = totalSweep * animatedFraction,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }

                    // Subtle outer tick marks
                    val tickOuter = radius + strokePx * 0.5f + 6.dp.toPx()
                    val tickInner = radius + strokePx * 0.5f + 1.5.dp.toPx()
                    for (i in 0..tickCount) {
                        val frac = i.toFloat() / tickCount
                        val angleRad = Math.toRadians((startAngle + totalSweep * frac).toDouble())
                        val cosA = cos(angleRad).toFloat()
                        val sinA = sin(angleRad).toFloat()
                        val tickColor = if (warningFraction != null && frac >= warningFraction) {
                            warningColor.copy(alpha = 0.7f)
                        } else if (value != null && frac <= animatedFraction) {
                            accentColor.copy(alpha = 0.85f)
                        } else {
                            CockpitOutline
                        }
                        drawLine(
                            color = tickColor,
                            start = Offset(center.x + tickInner * cosA, center.y + tickInner * sinA),
                            end = Offset(center.x + tickOuter * cosA, center.y + tickOuter * sinA),
                            strokeWidth = if (i % 2 == 0) 2.2.dp.toPx() else 1.2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    // High-contrast session Peak-Hold tick marker across the gauge track
                    if (peakFraction != null && peakFraction > 0.01f) {
                        val peakAngleRad = Math.toRadians((startAngle + totalSweep * peakFraction).toDouble())
                        val cosP = cos(peakAngleRad).toFloat()
                        val sinP = sin(peakAngleRad).toFloat()
                        val peakInner = radius - strokePx * 0.65f
                        val peakOuter = radius + strokePx * 0.65f + 2.dp.toPx()
                        drawLine(
                            color = AccentAmber,
                            start = Offset(center.x + peakInner * cosP, center.y + peakInner * sinP),
                            end = Offset(center.x + peakOuter * cosP, center.y + peakOuter * sinP),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Text(
                        text = valueText,
                        fontSize = valueFontSize,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isShiftWarningActive -> AccentCrimson
                            value != null -> TextPrimary
                            else -> TextMuted
                        },
                        style = MaterialTheme.typography.displaySmall
                    )
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
            }

            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    lineHeight = 15.sp,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
