package com.andon0v.opentorque.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andon0v.opentorque.R
import com.andon0v.opentorque.obd.AlertLevel
import com.andon0v.opentorque.obd.PidDecoder
import com.andon0v.opentorque.obd.ThresholdEvaluator
import com.andon0v.opentorque.obd.UnitConverter as ObdUnitConverter
import com.andon0v.opentorque.ui.ScannerUiState
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCyan
import com.andon0v.opentorque.ui.theme.AccentEmerald
import com.andon0v.opentorque.ui.theme.TextMuted
import com.andon0v.opentorque.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Full-screen high-contrast Night HUD mode mirrored horizontally (`scaleX = -1f`)
 * for windshield reflection. Tap anywhere to exit.
 */
@Composable
fun NightHudOverlay(
    uiState: ScannerUiState,
    onExit: () -> Unit
) {
    val units = uiState.displayUnits
    val speedVal = uiState.speedKmh?.let { kmh ->
        ObdUnitConverter.convertSpeed(kmh, units.speed)
    }
    val coolantVal = uiState.coolantTempC?.let { c ->
        ObdUnitConverter.convertTemp(c, units.temp)
    }
    val boostText = ObdUnitConverter.formatBoost(uiState.derived.boostBar, units.pressure)

    val coolantLevel = ThresholdEvaluator.evaluateCoolant(uiState.coolantTempC, uiState.thresholds)
    val voltageLevel = ThresholdEvaluator.evaluateVoltage(uiState.voltageV, uiState.thresholds)

    val coolantColor = alertColor(coolantLevel, AccentEmerald)
    val voltageColor = alertColor(voltageLevel, AccentCyan)
    val rpmFraction = ((uiState.rpm ?: 0.0) / 7000.0).toFloat().coerceIn(0f, 1f)
    val rpmColor = if (rpmFraction >= 0.78f) AccentCrimson else AccentCyan

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onExit
            )
            .padding(28.dp)
    ) {
        // Mirrored projection content
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .graphicsLayer { scaleX = -1f },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                text = speedVal?.toString() ?: "—",
                fontSize = 112.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                color = AccentCyan,
                style = MaterialTheme.typography.displaySmall
            )
            Text(
                text = units.speed.symbol.uppercase(Locale.US),
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp,
                color = AccentCyan.copy(alpha = 0.8f)
            )

            Spacer(modifier = Modifier.height(6.dp))

            // High-contrast RPM bar & readout
            Column(
                modifier = Modifier.fillMaxWidth(0.9f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LinearProgressIndicator(
                    progress = { rpmFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = rpmColor,
                    trackColor = Color(0xFF1A222D)
                )
                Text(
                    text = uiState.rpm?.roundToInt()?.let { "%,d RPM".format(Locale.US, it) } ?: "— RPM",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = rpmColor
                )
            }

            // Boost, Coolant & Voltage indicators
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudPill(
                    label = stringResource(R.string.hud_boost_vac),
                    value = "$boostText ${units.pressure.symbol}",
                    color = AccentCyan
                )
                HudPill(
                    label = stringResource(R.string.hud_coolant),
                    value = coolantVal?.let { "$it ${units.temp.symbol}" } ?: "—",
                    color = coolantColor
                )
                HudPill(
                    label = stringResource(R.string.hud_battery),
                    value = "${PidDecoder.formatVoltage(uiState.voltageV)} V",
                    color = voltageColor
                )
            }
        }

        // Unmirrored quick exit hint at bottom
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter),
            shape = RoundedCornerShape(999.dp),
            color = Color(0xFF161B22)
        ) {
            Text(
                text = stringResource(R.string.hud_tap_to_exit),
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun HudPill(
    label: String,
    value: String,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted
        )
        Text(
            text = value,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = color
        )
    }
}

private fun alertColor(level: AlertLevel, normalColor: Color): Color = when (level) {
    AlertLevel.NORMAL -> normalColor
    AlertLevel.WARNING -> AccentAmber
    AlertLevel.CRITICAL -> AccentCrimson
}
