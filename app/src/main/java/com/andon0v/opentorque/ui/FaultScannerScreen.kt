package com.andon0v.opentorque.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.DtcCode
import com.andon0v.opentorque.obd.DtcStatus
import com.andon0v.opentorque.obd.FreezeFrameSnapshot
import com.andon0v.opentorque.obd.PidDecoder
import com.andon0v.opentorque.obd.ReadinessStatus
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

private enum class DtcFilter(val label: String, val status: DtcStatus?) {
    ALL("All", null),
    STORED("Stored", DtcStatus.STORED),
    PENDING("Pending", DtcStatus.PENDING),
    PERMANENT("Permanent", DtcStatus.PERMANENT)
}

@Composable
fun FaultScannerScreen(
    uiState: ScannerUiState,
    onScanClick: () -> Unit,
    onClearClick: () -> Unit,
    onLoadReadinessClick: () -> Unit,
    onLoadFreezeFrameClick: () -> Unit,
    onExportSessionBundle: () -> Unit,
    onResetMockFaultsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var activeFilter by remember { mutableStateOf(DtcFilter.ALL) }

    val filteredDtcs = remember(uiState.dtcs, activeFilter) {
        if (activeFilter.status == null) uiState.dtcs else uiState.dtcs.filter { it.status == activeFilter.status }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = CockpitSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Clear Fault Codes?") },
            text = {
                Text(
                    "This sends OBD-II Mode 04 to erase stored and pending diagnostic trouble codes and reset the Check Engine indicator. Permanent (Mode 0A) codes clear automatically after the ECU completes its drive cycle."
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { FaultSummaryCard(uiState = uiState) }

        // Primary Actions: Scan Codes / Clear Codes
        item {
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
                        .height(46.dp)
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
                        Icon(imageVector = AutomotiveIcons.Scan, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Scan Codes", style = MaterialTheme.typography.labelLarge)
                    }
                }

                OutlinedButton(
                    onClick = { showClearConfirmDialog = true },
                    enabled = uiState.isConnected &&
                        !uiState.isScanningDtcs &&
                        !uiState.isClearingDtcs &&
                        uiState.dtcs.any { it.status != DtcStatus.PERMANENT },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (uiState.isConnected && uiState.dtcs.any { it.status != DtcStatus.PERMANENT }) {
                            AccentCrimson
                        } else CockpitOutline
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AccentCrimson,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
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
                        Icon(imageVector = AutomotiveIcons.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Clear Codes", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Secondary actions: Readiness (0101) & Freeze Frame (02)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onLoadReadinessClick,
                    enabled = uiState.isConnected && !uiState.isLoadingReadiness,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.isConnected) AccentEmerald.copy(alpha = 0.7f) else CockpitOutline
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AccentEmerald,
                        disabledContentColor = TextMuted
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                ) {
                    Text(
                        text = if (uiState.isLoadingReadiness) "Loading…" else "Readiness (0101)",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                OutlinedButton(
                    onClick = onLoadFreezeFrameClick,
                    enabled = uiState.isConnected && !uiState.isLoadingFreezeFrame,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.isConnected) AccentAmber.copy(alpha = 0.7f) else CockpitOutline
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AccentAmber,
                        disabledContentColor = TextMuted
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                ) {
                    Text(
                        text = if (uiState.isLoadingFreezeFrame) "Loading…" else "Freeze Frame (02)",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Export Session Bundle (.zip)
        item {
            OutlinedButton(
                onClick = onExportSessionBundle,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CockpitOutline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            ) {
                Icon(imageVector = AutomotiveIcons.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Export Session Bundle (.zip)", style = MaterialTheme.typography.labelLarge)
            }
        }

        if (uiState.dtcFeedbackMessage != null) {
            item {
                Text(
                    text = uiState.dtcFeedbackMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        // Mode 0101 Readiness Monitors Card
        if (uiState.readinessStatus != null) {
            item { ReadinessMonitorsCard(status = uiState.readinessStatus) }
        } else if (uiState.readinessMessage != null) {
            item {
                Text(
                    text = uiState.readinessMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AccentAmber,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        // Mode 02 Freeze Frame Snapshot Card
        if (uiState.freezeFrame != null) {
            item { FreezeFrameCard(snapshot = uiState.freezeFrame, displayUnits = uiState.displayUnits) }
        } else if (uiState.freezeFrameMessage != null) {
            item {
                Text(
                    text = uiState.freezeFrameMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AccentAmber,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        // Status Filter Chips
        if (uiState.hasScannedDtcs && uiState.dtcs.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DtcFilter.entries.forEach { filter ->
                        val count = if (filter.status == null) uiState.dtcs.size else uiState.dtcs.count { it.status == filter.status }
                        val accent = when (filter.status) {
                            DtcStatus.STORED -> AccentCrimson
                            DtcStatus.PENDING -> AccentAmber
                            DtcStatus.PERMANENT, null -> AccentCyan
                        }
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text("${filter.label} ($count)", style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CockpitSurfaceHigh,
                                selectedLabelColor = accent,
                                containerColor = CockpitSurface,
                                labelColor = TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = activeFilter == filter,
                                borderColor = CockpitOutline,
                                selectedBorderColor = accent.copy(alpha = 0.7f)
                            )
                        )
                    }
                }
            }
        }

        when {
            !uiState.isConnected -> item {
                EmptyFaultStateCard(
                    title = "Not Connected",
                    description = "Connect to the Mock ECU or an ELM327 adapter to scan DTCs, Mode 0101 readiness, and Mode 02 Freeze Frame."
                )
            }

            filteredDtcs.isNotEmpty() -> items(
                items = filteredDtcs,
                key = { "${it.status.name}_${it.code}" }
            ) { dtc -> DtcCodeCard(dtc = dtc) }

            uiState.hasScannedDtcs -> item {
                EmptyFaultStateCard(
                    title = if (uiState.dtcs.isEmpty()) "No Trouble Codes Found" else "No ${activeFilter.label} Codes",
                    description = if (uiState.dtcs.isEmpty()) {
                        "Modes 03, 07, and 0A returned zero active fault codes."
                    } else {
                        "Switch filter chips above to inspect codes with other statuses."
                    },
                    isHealthy = uiState.dtcs.isEmpty(),
                    actionLabel = if (uiState.isMockTransport && !uiState.mockHasFaults) "Restore Demo Faults" else null,
                    onActionClick = onResetMockFaultsClick
                )
            }

            else -> item {
                EmptyFaultStateCard(
                    title = "Ready to Scan",
                    description = "Tap Scan Codes to query Modes 03 (Stored), 07 (Pending), and 0A (Permanent)."
                )
            }
        }

        if (uiState.isConnected && uiState.isMockTransport && !uiState.mockHasFaults && uiState.dtcs.isNotEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onResetMockFaultsClick) {
                        Text("Restore Demo Faults", style = MaterialTheme.typography.labelLarge, color = AccentCyan)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadinessMonitorsCard(status: ReadinessStatus) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(
            1.dp,
            if (status.milOn) AccentCrimson.copy(alpha = 0.5f) else AccentEmerald.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Readiness Monitors (0101)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(status.ignitionType.label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (status.milOn) AccentCrimsonDim else AccentEmeraldDim)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (status.milOn) "MIL ON (${status.dtcCount})" else "MIL OFF",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (status.milOn) AccentCrimson else AccentEmerald
                    )
                }
            }

            HorizontalDivider(color = CockpitOutline)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                status.monitors.forEach { mon ->
                    val (label, color) = when {
                        !mon.supported -> "N/A" to TextMuted
                        mon.complete -> "READY" to AccentEmerald
                        else -> "NOT READY" to AccentAmber
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(mon.name, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text(
                            text = label,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = color
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FaultSummaryCard(uiState: ScannerUiState) {
    val storedCount = uiState.dtcs.count { it.status == DtcStatus.STORED }
    val pendingCount = uiState.dtcs.count { it.status == DtcStatus.PENDING }
    val permanentCount = uiState.dtcs.count { it.status == DtcStatus.PERMANENT }
    val total = uiState.dtcs.size

    val (accentColor, containerColor, headline, subtitle) = when {
        !uiState.isConnected -> Quad(
            TextMuted,
            CockpitSurfaceHigh,
            "Diagnostics Offline",
            "Connect adapter for Modes 0101 / 02 / 03 / 04 / 07 / 0A"
        )
        storedCount > 0 -> Quad(
            AccentCrimson,
            AccentCrimsonDim,
            "$total Fault${if (total == 1) "" else "s"} Detected",
            "$storedCount Stored • $pendingCount Pending • $permanentCount Permanent"
        )
        pendingCount > 0 || permanentCount > 0 -> Quad(
            AccentAmber,
            AccentAmberDim,
            "$total Non-MIL Code${if (total == 1) "" else "s"}",
            "$pendingCount Pending • $permanentCount Permanent"
        )
        uiState.hasScannedDtcs -> Quad(
            AccentEmerald,
            AccentEmeraldDim,
            "System Clear",
            "0 stored, pending, or permanent codes"
        )
        else -> Quad(
            AccentAmber,
            CockpitSurfaceHigh,
            "Scan Not Run Yet",
            "Tap Scan Codes to query Modes 03, 07, and 0A"
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, if (storedCount > 0) AccentCrimson.copy(alpha = 0.45f) else CockpitOutline)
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
                    imageVector = if (total == 0 && uiState.hasScannedDtcs && uiState.isConnected) {
                        AutomotiveIcons.CheckCircle
                    } else AutomotiveIcons.Warning,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = headline, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun DtcCodeCard(dtc: DtcCode) {
    val (statusFg, statusBg) = when (dtc.status) {
        DtcStatus.STORED -> AccentCrimson to AccentCrimsonDim
        DtcStatus.PENDING -> AccentAmber to AccentAmberDim
        DtcStatus.PERMANENT -> AccentCyan to AccentCyanDim
    }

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(statusBg)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = dtc.code,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = statusFg
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(CockpitSurfaceHigh)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = dtc.status.label.uppercase(Locale.US),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = statusFg
                        )
                    }
                }
                Text(
                    text = dtc.category.label.uppercase(Locale.US),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )
            }
            Text(text = dtc.description, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        }
    }
}

@Composable
private fun FreezeFrameCard(
    snapshot: FreezeFrameSnapshot,
    displayUnits: DisplayUnits
) {
    val speedText = snapshot.speedKmh?.let { kmh ->
        "${ObdUnitConverter.convertSpeed(kmh, displayUnits.speed)} ${displayUnits.speed.symbol}"
    } ?: "—"
    val coolantText = snapshot.coolantTempC?.let { c ->
        "${ObdUnitConverter.convertTemp(c, displayUnits.temp)} ${displayUnits.temp.symbol}"
    } ?: "—"
    val rpmText = snapshot.rpm?.roundToInt()?.let { "%,d RPM".format(Locale.US, it) } ?: "—"
    val loadText = snapshot.engineLoadPct?.let { "${PidDecoder.formatPercent(it)}%" } ?: "—"
    val stftText = snapshot.stftBank1Pct?.let { "${PidDecoder.formatFuelTrim(it)}%" } ?: "—"
    val ltftText = snapshot.ltftBank1Pct?.let { "${PidDecoder.formatFuelTrim(it)}%" } ?: "—"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AutomotiveIcons.FreezeFrame,
                        contentDescription = null,
                        tint = AccentAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Freeze Frame (Mode 02)", style = MaterialTheme.typography.titleMedium, color = AccentAmber)
                }
                if (snapshot.triggerDtc != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(AccentAmberDim)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = snapshot.triggerDtc.code,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = AccentAmber
                        )
                    }
                }
            }
            if (snapshot.triggerDtc != null) {
                Text(snapshot.triggerDtc.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            HorizontalDivider(color = CockpitOutline)
            Row(modifier = Modifier.fillMaxWidth()) {
                SnapshotStat("RPM", rpmText, Modifier.weight(1f))
                SnapshotStat("Speed", speedText, Modifier.weight(1f))
                SnapshotStat("Coolant", coolantText, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                SnapshotStat("Engine Load", loadText, Modifier.weight(1f))
                SnapshotStat("STFT B1", stftText, Modifier.weight(1f))
                SnapshotStat("LTFT B1", ltftText, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SnapshotStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = label.uppercase(Locale.US), style = MaterialTheme.typography.labelMedium, color = TextMuted)
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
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
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(text = description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(onClick = onActionClick) {
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = AccentCyan)
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
