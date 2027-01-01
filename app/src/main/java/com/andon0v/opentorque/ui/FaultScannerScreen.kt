package com.andon0v.opentorque.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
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
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.DtcCode
import com.andon0v.opentorque.obd.DtcDictionary
import com.andon0v.opentorque.obd.DtcInfo
import com.andon0v.opentorque.obd.DtcSeverity
import com.andon0v.opentorque.obd.DtcStatus
import com.andon0v.opentorque.obd.FreezeFrameSnapshot
import com.andon0v.opentorque.obd.IgnitionType
import com.andon0v.opentorque.obd.PidDecoder
import com.andon0v.opentorque.obd.ReadinessStatus
import com.andon0v.opentorque.obd.UnitConverter as ObdUnitConverter
import com.andon0v.opentorque.obd.VehicleEcuInfo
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

private enum class DtcFilter(@param:StringRes val labelRes: Int, val status: DtcStatus?) {
    ALL(R.string.dtc_filter_all, null),
    STORED(R.string.dtc_filter_stored, DtcStatus.STORED),
    PENDING(R.string.dtc_filter_pending, DtcStatus.PENDING),
    PERMANENT(R.string.dtc_filter_permanent, DtcStatus.PERMANENT)
}

@Composable
fun FaultScannerScreen(
    uiState: ScannerUiState,
    onScanClick: () -> Unit,
    onClearClick: () -> Unit,
    onLoadReadinessClick: () -> Unit,
    onLoadFreezeFrameClick: () -> Unit,
    onRefreshVehicleInfoClick: () -> Unit,
    onExportSessionBundle: () -> Unit,
    onResetMockFaultsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val languageCode = remember(configuration) {
        LanguageManager.resolveEffectiveLanguageCode(configuration.locales[0]?.language)
    }

    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var showOfflineLookupDialog by remember { mutableStateOf(false) }
    var activeFilter by remember { mutableStateOf(DtcFilter.ALL) }

    val filteredDtcs = remember(uiState.dtcs, activeFilter) {
        if (activeFilter.status == null) uiState.dtcs else uiState.dtcs.filter { it.status == activeFilter.status }
    }

    if (showOfflineLookupDialog) {
        OfflineDtcLookupDialog(
            languageCode = languageCode,
            onDismiss = { showOfflineLookupDialog = false }
        )
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = CockpitSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(stringResource(R.string.dtc_clear_dialog_title)) },
            text = {
                Text(stringResource(R.string.dtc_clear_dialog_body))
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
                    Text(
                        text = stringResource(R.string.dtc_clear_confirm_btn),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = TextSecondary, maxLines = 1, softWrap = false)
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
        item {
            FaultSummaryHeaderCard(uiState = uiState)
        }

        // Vehicle ECU Info (Mode 09 — VIN & Calibration ID)
        if (uiState.isConnected || uiState.vehicleEcuInfo.hasData) {
            item {
                VehicleEcuInfoCard(
                    ecuInfo = uiState.vehicleEcuInfo,
                    isLoading = uiState.isLoadingVehicleInfo,
                    canRefresh = uiState.isConnected && !uiState.isLoadingVehicleInfo,
                    onRefresh = onRefreshVehicleInfoClick
                )
            }
        }

        // Primary Scan / Clear Action Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onScanClick,
                    enabled = uiState.isConnected && !uiState.isScanningDtcs && !uiState.isClearingDtcs,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = CockpitBackground,
                        disabledContainerColor = CockpitSurfaceHigh,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .fillMaxHeight()
                ) {
                    if (uiState.isScanningDtcs) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = CockpitBackground
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.dtc_scanning_btn),
                            style = MaterialTheme.typography.labelLarge,
                            lineHeight = 16.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(imageVector = AutomotiveIcons.Scan, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.dtc_scan_btn),
                            style = MaterialTheme.typography.labelLarge,
                            lineHeight = 16.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showClearConfirmDialog = true },
                    enabled = uiState.isConnected && !uiState.isClearingDtcs && !uiState.isScanningDtcs,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.isConnected) AccentCrimson.copy(alpha = 0.7f) else CockpitOutline
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AccentCrimson,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .fillMaxHeight()
                ) {
                    if (uiState.isClearingDtcs) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = AccentCrimson
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.dtc_clearing_btn),
                            style = MaterialTheme.typography.labelLarge,
                            lineHeight = 16.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(imageVector = AutomotiveIcons.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.dtc_clear_btn),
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

        // Secondary Diagnostics Row: Mode 0101 Readiness + Mode 02 Freeze Frame
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onLoadReadinessClick,
                    enabled = uiState.isConnected && !uiState.isLoadingReadiness,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.isConnected) AccentCyan.copy(alpha = 0.7f) else CockpitOutline
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AccentCyan,
                        disabledContentColor = TextMuted
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .fillMaxHeight()
                ) {
                    Text(
                        text = stringResource(
                            if (uiState.isLoadingReadiness) R.string.state_loading else R.string.dtc_readiness_btn
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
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
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .fillMaxHeight()
                ) {
                    Text(
                        text = stringResource(
                            if (uiState.isLoadingFreezeFrame) R.string.state_loading else R.string.dtc_freeze_frame_btn
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Offline DTC Lookup + Export Session Bundle Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showOfflineLookupDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentEmerald),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .fillMaxHeight()
                ) {
                    Icon(imageVector = AutomotiveIcons.Scan, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.dtc_offline_lookup_btn),
                        style = MaterialTheme.typography.labelMedium,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onExportSessionBundle,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CockpitOutline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .fillMaxHeight()
                ) {
                    Icon(imageVector = AutomotiveIcons.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.dtc_session_bundle_btn),
                        style = MaterialTheme.typography.labelMedium,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
            item {
                FreezeFrameCard(
                    snapshot = uiState.freezeFrame,
                    displayUnits = uiState.displayUnits,
                    languageCode = languageCode
                )
            }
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
                        val filterLabel = stringResource(filter.labelRes)
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = {
                                Text(
                                    text = stringResource(R.string.dtc_filter_count_fmt, filterLabel, count),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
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
                    title = stringResource(R.string.dtc_empty_not_connected_title),
                    description = stringResource(R.string.dtc_empty_not_connected_desc)
                )
            }

            filteredDtcs.isNotEmpty() -> items(
                items = filteredDtcs,
                key = { "${it.status.name}_${it.code}" }
            ) { dtc -> DtcCodeCard(dtc = dtc, languageCode = languageCode) }

            uiState.hasScannedDtcs -> item {
                EmptyFaultStateCard(
                    title = if (uiState.dtcs.isEmpty()) {
                        stringResource(R.string.dtc_empty_none_found_title)
                    } else {
                        stringResource(R.string.dtc_empty_filter_none_fmt, stringResource(activeFilter.labelRes))
                    },
                    description = stringResource(
                        if (uiState.dtcs.isEmpty()) {
                            R.string.dtc_empty_none_found_desc
                        } else {
                            R.string.dtc_empty_filter_switch_desc
                        }
                    ),
                    isHealthy = uiState.dtcs.isEmpty(),
                    actionLabel = if (uiState.isMockTransport && !uiState.mockHasFaults) {
                        stringResource(R.string.dtc_restore_demo_faults)
                    } else null,
                    onActionClick = onResetMockFaultsClick
                )
            }

            else -> item {
                EmptyFaultStateCard(
                    title = stringResource(R.string.dtc_ready_to_scan_title),
                    description = stringResource(R.string.dtc_ready_to_scan_desc)
                )
            }
        }

        if (uiState.isConnected && uiState.isMockTransport && !uiState.mockHasFaults && uiState.dtcs.isNotEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onResetMockFaultsClick) {
                        Text(
                            text = stringResource(R.string.dtc_restore_demo_faults),
                            style = MaterialTheme.typography.labelLarge,
                            color = AccentCyan
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VehicleEcuInfoCard(
    ecuInfo: VehicleEcuInfo,
    isLoading: Boolean,
    canRefresh: Boolean,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    var copiedLabel by remember { mutableStateOf<String?>(null) }
    val vinCopiedMsg = stringResource(R.string.ecu_info_vin_copied)
    val calIdCopiedMsg = stringResource(R.string.ecu_info_calid_copied)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, CockpitOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.ecu_info_header),
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentCyan,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = AccentCyan
                    )
                } else if (canRefresh) {
                    TextButton(
                        onClick = onRefresh,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_refresh),
                            style = MaterialTheme.typography.labelMedium,
                            color = AccentCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (!ecuInfo.hasData) {
                Text(
                    text = stringResource(if (isLoading) R.string.ecu_info_querying else R.string.ecu_info_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            } else {
                ecuInfo.vin?.let { vin ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.ecu_info_vin_label), style = MaterialTheme.typography.labelMedium, color = TextMuted)
                            Text(
                                text = vin,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Vehicle VIN", vin))
                                copiedLabel = vinCopiedMsg
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = AutomotiveIcons.Copy,
                                contentDescription = stringResource(R.string.ecu_info_copy_vin),
                                tint = AccentCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                ecuInfo.calibrationId?.let { calId ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.ecu_info_calid_label), style = MaterialTheme.typography.labelMedium, color = TextMuted)
                            Text(
                                text = calId,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Calibration ID", calId))
                                copiedLabel = calIdCopiedMsg
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = AutomotiveIcons.Copy,
                                contentDescription = stringResource(R.string.ecu_info_copy_calid),
                                tint = AccentCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (copiedLabel != null) {
                    Text(
                        text = copiedLabel!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentEmerald
                    )
                }
            }
        }
    }
}

@Composable
private fun OfflineDtcLookupDialog(
    languageCode: String,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val matches = remember(query, languageCode) {
        DtcDictionary.search(query, limit = 30, languageCode = languageCode)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.82f),
            shape = RoundedCornerShape(20.dp),
            color = CockpitSurface,
            border = BorderStroke(1.dp, CockpitOutline)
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
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.dtc_dict_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.dtc_dict_subtitle_fmt, DtcDictionary.indexedCount),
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

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(stringResource(R.string.dtc_dict_search_placeholder), color = TextMuted)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = CockpitOutline,
                        focusedContainerColor = CockpitBackground,
                        unfocusedContainerColor = CockpitBackground,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = AccentCyan
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = matches, key = { it.code }) { info ->
                        DtcDictionaryResultCard(info = info)
                    }
                }
            }
        }
    }
}

@Composable
private fun DtcDictionaryResultCard(info: DtcInfo) {
    val (sevFg, sevBg) = severityColors(info.severity)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
        border = BorderStroke(1.dp, CockpitOutline)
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
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = info.code,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = AccentCyan,
                        maxLines = 1,
                        softWrap = false
                    )
                    PillBadge(
                        text = info.subsystemLabel,
                        fg = TextPrimary,
                        bg = CockpitBackground
                    )
                }
                PillBadge(
                    text = info.severityLabel.uppercase(),
                    fg = sevFg,
                    bg = sevBg
                )
            }
            Text(text = info.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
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
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(stringResource(R.string.readiness_title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = stringResource(
                            when (status.ignitionType) {
                                IgnitionType.SPARK -> R.string.readiness_ignition_spark
                                IgnitionType.COMPRESSION -> R.string.readiness_ignition_compression
                            }
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (status.milOn) AccentCrimsonDim else AccentEmeraldDim)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (status.milOn) {
                            stringResource(R.string.readiness_mil_on_fmt, status.dtcCount)
                        } else {
                            stringResource(R.string.readiness_mil_off)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (status.milOn) AccentCrimson else AccentEmerald,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            HorizontalDivider(color = CockpitOutline)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                status.monitors.forEach { mon ->
                    val (label, color) = when {
                        !mon.supported -> stringResource(R.string.readiness_na) to TextMuted
                        mon.complete -> stringResource(R.string.readiness_ready) to AccentEmerald
                        else -> stringResource(R.string.readiness_not_ready) to AccentAmber
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = localizedReadinessMonitorName(mon.name),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        Text(
                            text = label,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = color,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FaultSummaryHeaderCard(uiState: ScannerUiState) {
    val total = uiState.dtcs.size
    val storedCount = uiState.dtcs.count { it.status == DtcStatus.STORED }
    val pendingCount = uiState.dtcs.count { it.status == DtcStatus.PENDING }
    val permanentCount = uiState.dtcs.count { it.status == DtcStatus.PERMANENT }

    val (accentColor, containerColor, headline, subtitle) = when {
        !uiState.isConnected -> Quad(
            TextMuted,
            CockpitSurfaceHigh,
            stringResource(R.string.dtc_summary_offline_title),
            stringResource(R.string.dtc_summary_offline_desc)
        )
        !uiState.hasScannedDtcs -> Quad(
            AccentCyan,
            AccentCyanDim,
            stringResource(R.string.dtc_summary_ready_title),
            stringResource(R.string.dtc_summary_ready_desc)
        )
        total == 0 -> Quad(
            AccentEmerald,
            AccentEmeraldDim,
            stringResource(R.string.dtc_summary_clear_title),
            stringResource(R.string.dtc_summary_clear_desc)
        )
        else -> Quad(
            if (storedCount > 0) AccentCrimson else AccentAmber,
            if (storedCount > 0) AccentCrimsonDim else AccentAmberDim,
            if (total == 1) {
                stringResource(R.string.dtc_summary_found_one)
            } else {
                stringResource(R.string.dtc_summary_found_many_fmt, total)
            },
            stringResource(R.string.dtc_summary_breakdown_fmt, storedCount, pendingCount, permanentCount)
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, CockpitOutline)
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
private fun DtcCodeCard(dtc: DtcCode, languageCode: String) {
    val info = remember(dtc.code, languageCode) { DtcDictionary.lookup(dtc.code, languageCode) }
    val (statusFg, statusBg) = when (dtc.status) {
        DtcStatus.STORED -> AccentCrimson to AccentCrimsonDim
        DtcStatus.PENDING -> AccentAmber to AccentAmberDim
        DtcStatus.PERMANENT -> AccentCyan to AccentCyanDim
    }
    val (sevFg, sevBg) = severityColors(info.severity)
    val statusLabel = stringResource(
        when (dtc.status) {
            DtcStatus.STORED -> R.string.dtc_filter_stored
            DtcStatus.PENDING -> R.string.dtc_filter_pending
            DtcStatus.PERMANENT -> R.string.dtc_filter_permanent
        }
    )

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
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                            color = statusFg,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    PillBadge(
                        text = statusLabel.uppercase(),
                        fg = statusFg,
                        bg = CockpitSurfaceHigh
                    )
                    PillBadge(
                        text = info.subsystemLabel,
                        fg = AccentCyan,
                        bg = AccentCyanDim
                    )
                }

                PillBadge(
                    text = info.severityLabel.uppercase(),
                    fg = sevFg,
                    bg = sevBg
                )
            }

            Text(text = info.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        }
    }
}

@Composable
private fun PillBadge(
    text: String,
    fg: androidx.compose.ui.graphics.Color,
    bg: androidx.compose.ui.graphics.Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun severityColors(severity: DtcSeverity) = when (severity) {
    DtcSeverity.HIGH -> AccentCrimson to AccentCrimsonDim
    DtcSeverity.MODERATE -> AccentAmber to AccentAmberDim
    DtcSeverity.LOW -> AccentEmerald to AccentEmeraldDim
}

@Composable
private fun FreezeFrameCard(
    snapshot: FreezeFrameSnapshot,
    displayUnits: DisplayUnits,
    languageCode: String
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
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AutomotiveIcons.FreezeFrame,
                        contentDescription = null,
                        tint = AccentAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(stringResource(R.string.freeze_frame_title), style = MaterialTheme.typography.titleMedium, color = AccentAmber)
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
                            color = AccentAmber,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            if (snapshot.triggerDtc != null) {
                val triggerInfo = remember(snapshot.triggerDtc.code, languageCode) {
                    DtcDictionary.lookup(snapshot.triggerDtc.code, languageCode)
                }
                Text(triggerInfo.title, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            HorizontalDivider(color = CockpitOutline)
            Row(modifier = Modifier.fillMaxWidth()) {
                SnapshotStat(stringResource(R.string.sensor_rpm_short), rpmText, Modifier.weight(1f))
                SnapshotStat(stringResource(R.string.sensor_speed), speedText, Modifier.weight(1f))
                SnapshotStat(stringResource(R.string.sensor_coolant), coolantText, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                SnapshotStat(stringResource(R.string.sensor_engine_load), loadText, Modifier.weight(1f))
                SnapshotStat(stringResource(R.string.freeze_frame_stft_b1), stftText, Modifier.weight(1f))
                SnapshotStat(stringResource(R.string.freeze_frame_ltft_b1), ltftText, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun localizedReadinessMonitorName(rawName: String): String = when (rawName) {
    "Misfire" -> stringResource(R.string.readiness_mon_misfire)
    "Fuel System" -> stringResource(R.string.readiness_mon_fuel_system)
    "Components" -> stringResource(R.string.readiness_mon_components)
    "Catalyst" -> stringResource(R.string.readiness_mon_catalyst)
    "Heated Catalyst" -> stringResource(R.string.readiness_mon_heated_catalyst)
    "EVAP System" -> stringResource(R.string.readiness_mon_evap)
    "Secondary Air" -> stringResource(R.string.readiness_mon_secondary_air)
    "O2 Sensor" -> stringResource(R.string.readiness_mon_o2_sensor)
    "O2 Heater" -> stringResource(R.string.readiness_mon_o2_heater)
    "EGR / VVT" -> stringResource(R.string.readiness_mon_egr_vvt)
    "NMHC Catalyst" -> stringResource(R.string.readiness_mon_nmhc_catalyst)
    "NOx / SCR" -> stringResource(R.string.readiness_mon_nox_scr)
    "Boost Pressure" -> stringResource(R.string.readiness_mon_boost_pressure)
    "Exhaust Gas Sensor" -> stringResource(R.string.readiness_mon_exhaust_gas_sensor)
    "PM Filter" -> stringResource(R.string.readiness_mon_pm_filter)
    else -> rawName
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
