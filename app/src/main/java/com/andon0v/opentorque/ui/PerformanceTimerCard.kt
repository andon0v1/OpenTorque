package com.andon0v.opentorque.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andon0v.opentorque.R
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.PerformanceTimerSnapshot
import com.andon0v.opentorque.obd.SpeedUnit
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
                            text = stringResource(R.string.perf_timers_header),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = AccentCyan
                        )
                        Text(
                            text = stringResource(R.string.perf_timers_subtitle_fmt, displayUnits.speed.symbol),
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
                        text = stringResource(R.string.action_reset),
                        color = AccentAmber,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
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
                    splitText = zeroSplit?.let { stringResource(R.string.perf_timer_split_60_fmt, it) },
                    peaksText = zeroPeaks,
                    hint = localizedZeroHint(snapshot.zeroToTargetState),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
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
                    hint = localizedRollHint(snapshot.rollOnState, displayUnits.speed),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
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
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 2,
                    softWrap = true,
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
                        text = stringResource(timerStateLabelRes(state)).uppercase(),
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
                    text = stringResource(R.string.perf_timer_best_fmt, bestSeconds),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentEmerald,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (splitText != null) {
                Text(
                    text = splitText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    lineHeight = 15.sp,
                    color = TextSecondary,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (peaksText != null) {
                Text(
                    text = peaksText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelSmall,
                    lineHeight = 14.sp,
                    color = TextMuted,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = CockpitOutline)

            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                lineHeight = 14.sp,
                color = TextMuted,
                maxLines = 2,
                softWrap = true,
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

private fun timerStateLabelRes(state: TimerState): Int = when (state) {
    TimerState.IDLE -> R.string.perf_timer_state_idle
    TimerState.READY -> R.string.perf_timer_state_ready
    TimerState.RUNNING -> R.string.perf_timer_state_running
    TimerState.COMPLETED -> R.string.perf_timer_state_completed
    TimerState.ABORTED -> R.string.perf_timer_state_aborted
}

@Composable
private fun localizedZeroHint(state: TimerState): String = when (state) {
    TimerState.IDLE -> stringResource(R.string.perf_timer_hint_zero_idle)
    TimerState.READY -> stringResource(R.string.perf_timer_hint_zero_ready)
    TimerState.RUNNING -> stringResource(R.string.perf_timer_hint_running)
    TimerState.COMPLETED -> stringResource(R.string.perf_timer_hint_zero_done)
    TimerState.ABORTED -> stringResource(R.string.perf_timer_hint_zero_aborted)
}

@Composable
private fun localizedRollHint(state: TimerState, unit: SpeedUnit): String = when (state) {
    TimerState.IDLE -> stringResource(
        if (unit == SpeedUnit.MPH) R.string.perf_timer_hint_roll_idle_mph else R.string.perf_timer_hint_roll_idle_kmh
    )
    TimerState.READY -> stringResource(
        if (unit == SpeedUnit.MPH) R.string.perf_timer_hint_roll_ready_mph else R.string.perf_timer_hint_roll_ready_kmh
    )
    TimerState.RUNNING -> stringResource(R.string.perf_timer_hint_running)
    TimerState.COMPLETED -> stringResource(R.string.perf_timer_hint_roll_done)
    TimerState.ABORTED -> stringResource(R.string.perf_timer_hint_roll_aborted)
}

private fun timerStateColors(state: TimerState): Pair<Color, Color> = when (state) {
    TimerState.IDLE -> TextMuted to CockpitBackground
    TimerState.READY -> AccentCyan to AccentCyanDim
    TimerState.RUNNING -> AccentAmber to AccentAmberDim
    TimerState.COMPLETED -> AccentEmerald to AccentEmeraldDim
    TimerState.ABORTED -> AccentCrimson to AccentCrimsonDim
}
