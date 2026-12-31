package com.andon0v.opentorque.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.PerformanceTimerSnapshot
import com.andon0v.opentorque.obd.TimerState
import com.andon0v.opentorque.obd.UnitConverter as ObdUnitConverter
import com.andon0v.opentorque.ui.components.AutomotiveIcons
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentAmberDim
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCrimsonDim
import com.andon0v.opentorque.ui.theme.AccentCyan
import com.andon0v.opentorque.ui.theme.AccentCyanDim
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

/**
 * Cockpit card displaying live & personal-best 0–100 km/h (0–60 mph) and 80–120 km/h (50–75 mph)
 * acceleration timers computed by [com.andon0v.opentorque.obd.PerformanceTimerEngine].
 */
@Composable
fun PerformanceTimerCard(
    snapshot: PerformanceTimerSnapshot,
    displayUnits: DisplayUnits,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AutomotiveIcons.Timer,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "PERFORMANCE TIMERS",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentCyan
                        )
                        Text(
                            text = "Interpolated OBD-II speed runs (${displayUnits.speed.symbol})",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }

                TextButton(
                    onClick = onReset,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Reset",
                        color = AccentAmber,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val zeroDisplayTime = when {
                    snapshot.zeroToTargetState == TimerState.RUNNING -> snapshot.zeroToTargetElapsedSeconds
                    snapshot.lastZeroToTarget != null -> snapshot.lastZeroToTarget.elapsedSeconds
                    else -> null
                }
                val zeroSplit = snapshot.zeroToTargetSplitSeconds
                    ?: snapshot.lastZeroToTarget?.split60KmhSeconds
                val zeroBest = snapshot.bestZeroToTarget
                val zeroPeaks = formatRunPeaks(
                    peakRpm = zeroBest?.peakRpm ?: snapshot.lastZeroToTarget?.peakRpm,
                    peakBoostBar = zeroBest?.peakBoostBar ?: snapshot.lastZeroToTarget?.peakBoostBar,
                    displayUnits = displayUnits
                )

                TimerSubCard(
                    title = snapshot.zeroToTargetLabel,
                    state = snapshot.zeroToTargetState,
                    timeSeconds = zeroDisplayTime,
                    bestSeconds = zeroBest?.elapsedSeconds,
                    splitText = zeroSplit?.let { "0–60 km/h: ${"%.2f".format(Locale.US, it)}s" },
                    peaksText = zeroPeaks,
                    hint = snapshot.zeroToTargetHint,
                    modifier = Modifier.weight(1f)
                )

                val rollDisplayTime = when {
                    snapshot.rollOnState == TimerState.RUNNING -> snapshot.rollOnElapsedSeconds
                    snapshot.lastRollOn != null -> snapshot.lastRollOn.elapsedSeconds
                    else -> null
                }
                val rollBest = snapshot.bestRollOn
                val rollPeaks = formatRunPeaks(
                    peakRpm = rollBest?.peakRpm ?: snapshot.lastRollOn?.peakRpm,
                    peakBoostBar = rollBest?.peakBoostBar ?: snapshot.lastRollOn?.peakBoostBar,
                    displayUnits = displayUnits
                )

                TimerSubCard(
                    title = snapshot.rollOnLabel,
                    state = snapshot.rollOnState,
                    timeSeconds = rollDisplayTime,
                    bestSeconds = rollBest?.elapsedSeconds,
                    splitText = null,
                    peaksText = rollPeaks,
                    hint = snapshot.rollOnHint,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TimerSubCard(
    title: String,
    state: TimerState,
    timeSeconds: Double?,
    bestSeconds: Double?,
    splitText: String?,
    peaksText: String?,
    hint: String,
    modifier: Modifier = Modifier
) {
    val (badgeFg, badgeBg) = timerStateColors(state)

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
        border = BorderStroke(
            width = 1.dp,
            color = if (state == TimerState.RUNNING || state == TimerState.READY) {
                badgeFg.copy(alpha = 0.6f)
            } else {
                CockpitOutline
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = state.label.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = timeSeconds?.let { "%.2f".format(Locale.US, it) } ?: "—",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    color = if (timeSeconds != null) badgeFg else TextMuted,
                    maxLines = 1
                )
                Text(
                    text = "s",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            if (bestSeconds != null) {
                Text(
                    text = "PB: ${"%.2f".format(Locale.US, bestSeconds)}s",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentEmerald,
                    maxLines = 1
                )
            }

            if (splitText != null) {
                Text(
                    text = splitText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (peaksText != null) {
                Text(
                    text = peaksText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = CockpitOutline)

            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatRunPeaks(
    peakRpm: Double?,
    peakBoostBar: Double?,
    displayUnits: DisplayUnits
): String? {
    val parts = buildList {
        peakRpm?.let { add("${it.roundToInt()} rpm") }
        peakBoostBar?.let {
            add("${ObdUnitConverter.formatBoost(it, displayUnits.pressure)} ${displayUnits.pressure.symbol}")
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
}

private fun timerStateColors(state: TimerState): Pair<Color, Color> = when (state) {
    TimerState.IDLE -> TextMuted to CockpitBackground
    TimerState.READY -> AccentCyan to AccentCyanDim
    TimerState.RUNNING -> AccentAmber to AccentAmberDim
    TimerState.COMPLETED -> AccentEmerald to AccentEmeraldDim
    TimerState.ABORTED -> AccentCrimson to AccentCrimsonDim
}
