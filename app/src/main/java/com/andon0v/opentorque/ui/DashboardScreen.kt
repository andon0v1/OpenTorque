package com.andon0v.opentorque.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andon0v.opentorque.ui.components.ArcGaugeCard
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentCrimson
import com.andon0v.opentorque.ui.theme.AccentCyan
import com.andon0v.opentorque.ui.theme.AccentEmerald
import com.andon0v.opentorque.ui.theme.CockpitBackground
import com.andon0v.opentorque.ui.theme.CockpitOutline
import com.andon0v.opentorque.ui.theme.CockpitSurface
import com.andon0v.opentorque.ui.theme.TextMuted
import com.andon0v.opentorque.ui.theme.TextPrimary
import com.andon0v.opentorque.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    uiState: ScannerUiState,
    onConnectClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coolantColor = when {
        uiState.coolantTempC == null -> AccentCyan
        uiState.coolantTempC >= 102 -> AccentCrimson
        uiState.coolantTempC >= 95 -> AccentAmber
        uiState.coolantTempC >= 70 -> AccentEmerald
        else -> AccentCyan
    }

    val coolantStatus = when {
        uiState.coolantTempC == null -> "Awaiting data"
        uiState.coolantTempC >= 102 -> "Overheating"
        uiState.coolantTempC >= 95 -> "Warm"
        uiState.coolantTempC >= 70 -> "Normal"
        else -> "Cold engine"
    }

    val rpmDisplay = uiState.rpm?.roundToInt()?.let { "%,d".format(it) } ?: "—"
    val speedDisplay = uiState.speedKmh?.toString() ?: "—"
    val coolantDisplay = uiState.coolantTempC?.toString() ?: "—"

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero RPM gauge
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
            subtitle = if (uiState.isConnected) "Live • Mode 01 telemetry" else "Not connected",
            gaugeSize = 236.dp,
            strokeWidth = 15.dp,
            valueFontSize = 46.sp,
            tickCount = 14,
            modifier = Modifier.fillMaxWidth()
        )

        // Speed & Coolant side-by-side
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ArcGaugeCard(
                title = "Speed",
                pidLabel = "PID 010D",
                valueText = speedDisplay,
                unit = "km/h",
                value = uiState.speedKmh?.toFloat(),
                minValue = 0f,
                maxValue = 220f,
                accentColor = AccentCyan,
                warningFraction = 0.75f,
                warningColor = AccentAmber,
                subtitle = "Vehicle sensor",
                strokeWidth = 10.dp,
                valueFontSize = 28.sp,
                tickCount = 8,
                modifier = Modifier.weight(1f)
            )

            ArcGaugeCard(
                title = "Coolant",
                pidLabel = "PID 0105",
                valueText = coolantDisplay,
                unit = "°C",
                value = uiState.coolantTempC?.toFloat(),
                minValue = 40f,
                maxValue = 130f,
                accentColor = coolantColor,
                warningFraction = 0.69f, // ~102°C
                warningColor = AccentCrimson,
                subtitle = coolantStatus,
                strokeWidth = 10.dp,
                valueFontSize = 28.sp,
                tickCount = 8,
                modifier = Modifier.weight(1f)
            )
        }

        // Session info / quick connect card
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
                            uiState.statusMessage
                        } else {
                            "Connect to the simulated ELM327 ECU to stream live RPM, speed, coolant temperature, and test fault code scanning."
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
                            text = if (uiState.isBusyConnecting) "Initializing ELM327…" else "Connect Mock ECU",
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
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "ADAPTER",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted
                        )
                        Text(
                            text = uiState.adapterInfo ?: "ELM327 v1.5",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "PROTOCOL",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted
                        )
                        Text(
                            text = "ATSP0 • Auto",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = AccentEmerald
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}
