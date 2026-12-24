package com.andon0v.opentorque.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.andon0v.opentorque.obd.DtcCode
import com.andon0v.opentorque.ui.components.AutomotiveIcons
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

@Composable
fun FaultScannerScreen(
    uiState: ScannerUiState,
    onScanClick: () -> Unit,
    onClearClick: () -> Unit,
    onResetMockFaultsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = CockpitSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Clear Fault Codes?") },
            text = {
                Text(
                    "This sends OBD-II Mode 04 to erase stored diagnostic trouble codes and reset the Check Engine indicator. Only clear codes after diagnosing the issue."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearClick()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCrimson,
                        contentColor = TextPrimary
                    )
                ) {
                    Text("Clear Codes")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Summary Card
        FaultSummaryCard(uiState = uiState)

        // Primary Actions: Scan Codes / Clear Codes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onScanClick,
                enabled = uiState.isConnected && !uiState.isScanningDtcs && !uiState.isClearingDtcs,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentCyan,
                    contentColor = CockpitBackground,
                    disabledContainerColor = CockpitSurfaceHigh,
                    disabledContentColor = TextMuted
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                if (uiState.isScanningDtcs) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = CockpitBackground
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scanning…", style = MaterialTheme.typography.labelLarge)
                } else {
                    Icon(
                        imageVector = AutomotiveIcons.Scan,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan Codes", style = MaterialTheme.typography.labelLarge)
                }
            }

            OutlinedButton(
                onClick = { showClearConfirmDialog = true },
                enabled = uiState.isConnected &&
                    !uiState.isScanningDtcs &&
                    !uiState.isClearingDtcs &&
                    uiState.dtcs.isNotEmpty(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (uiState.isConnected && uiState.dtcs.isNotEmpty()) AccentCrimson else CockpitOutline
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = AccentCrimson,
                    disabledContentColor = TextMuted
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                if (uiState.isClearingDtcs) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = AccentCrimson
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clearing…", style = MaterialTheme.typography.labelLarge)
                } else {
                    Icon(
                        imageVector = AutomotiveIcons.Clear,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear Codes", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Optional status message
        if (uiState.dtcFeedbackMessage != null) {
            Text(
                text = uiState.dtcFeedbackMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // Fault List or Empty States
        when {
            !uiState.isConnected -> {
                EmptyFaultStateCard(
                    title = "Not Connected",
                    description = "Connect to the Mock ECU using the button in the top bar to scan and clear trouble codes."
                )
            }

            uiState.dtcs.isNotEmpty() -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items = uiState.dtcs, key = { it.code }) { dtc ->
                        DtcCodeCard(dtc = dtc)
                    }
                }
            }

            uiState.hasScannedDtcs -> {
                EmptyFaultStateCard(
                    title = "No Stored Fault Codes",
                    description = "The ECU reported zero trouble codes during the last Mode 03 scan.",
                    isHealthy = true,
                    actionLabel = if (uiState.isMockTransport && !uiState.mockHasFaults) {
                        "Restore Demo Faults"
                    } else {
                        null
                    },
                    onActionClick = onResetMockFaultsClick
                )
            }

            else -> {
                EmptyFaultStateCard(
                    title = "Ready to Scan",
                    description = "Tap Scan Codes to query stored Diagnostic Trouble Codes via OBD-II Mode 03."
                )
            }
        }
    }
}

@Composable
private fun FaultSummaryCard(uiState: ScannerUiState) {
    val faultCount = uiState.dtcs.size
    val (accentColor, containerColor, headline, subtitle) = when {
        !uiState.isConnected -> Quad(
            TextMuted,
            CockpitSurfaceHigh,
            "Diagnostics Offline",
            "Connect adapter to run Mode 03 / Mode 04"
        )

        faultCount > 0 -> Quad(
            AccentCrimson,
            AccentCrimsonDim,
            if (faultCount == 1) "1 Fault Detected" else "$faultCount Faults Detected",
            "Stored codes read via Mode 03"
        )

        uiState.hasScannedDtcs -> Quad(
            AccentEmerald,
            AccentEmeraldDim,
            "System Clear",
            "0 stored diagnostic trouble codes"
        )

        else -> Quad(
            AccentAmber,
            CockpitSurfaceHigh,
            "Scan Not Run Yet",
            "Connected • Tap Scan Codes to check ECU"
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, if (faultCount > 0) AccentCrimson.copy(alpha = 0.45f) else CockpitOutline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (faultCount == 0 && uiState.hasScannedDtcs && uiState.isConnected) {
                        AutomotiveIcons.CheckCircle
                    } else {
                        AutomotiveIcons.Warning
                    },
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun DtcCodeCard(dtc: DtcCode) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, CockpitOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AccentCrimsonDim)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = dtc.code,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = AccentCrimson
                    )
                }

                Text(
                    text = dtc.category.label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentAmber
                )
            }

            Text(
                text = dtc.description,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun EmptyFaultStateCard(
    title: String,
    description: String,
    isHealthy: Boolean = false,
    actionLabel: String? = null,
    onActionClick: () -> Unit = {}
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, CockpitOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isHealthy) AutomotiveIcons.CheckCircle else AutomotiveIcons.Scan,
                contentDescription = null,
                tint = if (isHealthy) AccentEmerald else TextMuted,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(onClick = onActionClick) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = AccentCyan
                    )
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
