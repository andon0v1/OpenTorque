package com.andon0v.opentorque.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.andon0v.opentorque.obd.ElmLogBuffer
import com.andon0v.opentorque.obd.ElmLogDirection
import com.andon0v.opentorque.obd.ElmLogEntry
import com.andon0v.opentorque.obd.TelemetryThresholds
import com.andon0v.opentorque.ui.components.AutomotiveIcons
import com.andon0v.opentorque.ui.theme.AccentAmber
import com.andon0v.opentorque.ui.theme.AccentAmberDim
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

const val GITHUB_REPO_URL = "https://github.com/andon0v1/OpenTorque"

private val SAMPLE_CUSTOM_PID_JSON = """
[
  {
    "id": "oil_temp_example",
    "name": "Engine Oil Temp",
    "mode": "01",
    "pid": "5C",
    "txHeader": null,
    "byteCount": 1,
    "unit": "C",
    "formula": "A - 40"
  }
]
""".trimIndent()

@Composable
fun SafetyDisclaimerDialog(
    onAccept: () -> Unit,
    dismissible: Boolean = false
) {
    AlertDialog(
        onDismissRequest = { if (dismissible) onAccept() },
        properties = DialogProperties(
            dismissOnBackPress = dismissible,
            dismissOnClickOutside = dismissible
        ),
        containerColor = CockpitSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        icon = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentAmberDim),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AutomotiveIcons.Warning,
                    contentDescription = null,
                    tint = AccentAmber,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        title = { Text("Driver Safety Disclaimer") },
        text = {
            Text(
                text = "Never look at, interact with, or operate OpenTorque while driving. " +
                    "Distracted driving can result in serious injury or death.\n\n" +
                    "Always park in a safe location before connecting an OBD-II adapter, " +
                    "checking live telemetry, or clearing fault codes. Clearing DTCs (Mode 04) " +
                    "resets emissions readiness monitors — only clear codes after diagnosing the underlying issue."
            )
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentCyan,
                    contentColor = CockpitBackground
                )
            ) {
                Text("I Understand", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    uiState: ScannerUiState,
    appVersionName: String,
    onDismiss: () -> Unit,
    onKeepScreenAwakeChange: (Boolean) -> Unit,
    onHapticAlertsChange: (Boolean) -> Unit,
    onUnitSystemChange: (UnitSystem) -> Unit,
    onToggleGaugeVisibility: (GaugeId) -> Unit,
    onUpdateThresholds: (TelemetryThresholds) -> Unit,
    onOpenRawConsole: () -> Unit,
    onOpenCustomPids: () -> Unit,
    onExportSessionBundle: () -> Unit,
    onShowDisclaimer: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uriHandler = LocalUriHandler.current
    val th = uiState.thresholds

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CockpitSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Cockpit Settings & Diagnostics",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )

            // Keep Screen Awake
            SettingsToggleCard(
                title = "Keep Screen Awake",
                subtitle = "Prevents sleep while connected to an ECU or in Night HUD",
                checked = uiState.keepScreenAwake,
                onCheckedChange = onKeepScreenAwakeChange
            )

            // Subtle Haptic Alerts
            SettingsToggleCard(
                title = "Haptic Threshold Alerts",
                subtitle = "Subtle vibration pulse when a warning or critical threshold is crossed",
                checked = uiState.hapticAlertsEnabled,
                onCheckedChange = onHapticAlertsChange
            )

            // Unit System Toggle
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                border = BorderStroke(1.dp, CockpitOutline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Unit System", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        UnitSystem.entries.forEach { system ->
                            val selected = uiState.unitSystem == system
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onUnitSystemChange(system) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) AccentCyanDim else CockpitBackground,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) AccentCyan else CockpitOutline
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = system.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) AccentCyan else TextPrimary
                                    )
                                    Text(
                                        text = "${system.speedUnit}, ${system.tempUnit}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Threshold Warning Limits
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                border = BorderStroke(1.dp, CockpitOutline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Warning Thresholds", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    ThresholdRow(
                        label = "Coolant Warn",
                        valueText = "${th.coolantWarnC}°C",
                        onMinus = { onUpdateThresholds(th.copy(coolantWarnC = (th.coolantWarnC - 2).coerceIn(70, th.coolantCriticalC - 1))) },
                        onPlus = { onUpdateThresholds(th.copy(coolantWarnC = (th.coolantWarnC + 2).coerceIn(70, th.coolantCriticalC - 1))) }
                    )
                    ThresholdRow(
                        label = "Coolant Critical",
                        valueText = "${th.coolantCriticalC}°C",
                        onMinus = { onUpdateThresholds(th.copy(coolantCriticalC = (th.coolantCriticalC - 2).coerceIn(th.coolantWarnC + 1, 125))) },
                        onPlus = { onUpdateThresholds(th.copy(coolantCriticalC = (th.coolantCriticalC + 2).coerceIn(th.coolantWarnC + 1, 125))) }
                    )
                    ThresholdRow(
                        label = "Low Battery Warn",
                        valueText = "%.1fV".format(th.voltageLowWarnV),
                        onMinus = { onUpdateThresholds(th.copy(voltageLowWarnV = ((th.voltageLowWarnV - 0.2).coerceIn(th.voltageLowCriticalV + 0.1, 13.5)))) },
                        onPlus = { onUpdateThresholds(th.copy(voltageLowWarnV = ((th.voltageLowWarnV + 0.2).coerceIn(th.voltageLowCriticalV + 0.1, 13.5)))) }
                    )
                    ThresholdRow(
                        label = "Engine Load Warn",
                        valueText = "%.0f%%".format(th.engineLoadWarnPct),
                        onMinus = { onUpdateThresholds(th.copy(engineLoadWarnPct = (th.engineLoadWarnPct - 5.0).coerceIn(40.0, th.engineLoadCriticalPct - 5.0))) },
                        onPlus = { onUpdateThresholds(th.copy(engineLoadWarnPct = (th.engineLoadWarnPct + 5.0).coerceIn(40.0, th.engineLoadCriticalPct - 5.0))) }
                    )
                    ThresholdRow(
                        label = "Fuel Trim ±Warn",
                        valueText = "±%.0f%%".format(th.fuelTrimAbsWarnPct),
                        onMinus = { onUpdateThresholds(th.copy(fuelTrimAbsWarnPct = (th.fuelTrimAbsWarnPct - 1.0).coerceIn(5.0, th.fuelTrimAbsCriticalPct - 1.0))) },
                        onPlus = { onUpdateThresholds(th.copy(fuelTrimAbsWarnPct = (th.fuelTrimAbsWarnPct + 1.0).coerceIn(5.0, th.fuelTrimAbsCriticalPct - 1.0))) }
                    )
                }
            }

            // Per-Gauge Visibility Pin / Hide
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                border = BorderStroke(1.dp, CockpitOutline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Visible Dashboard Gauges", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        GaugeId.entries.forEach { gauge ->
                            val visible = uiState.isGaugeVisible(gauge)
                            FilterChip(
                                selected = visible,
                                onClick = { onToggleGaugeVisibility(gauge) },
                                label = { Text(gauge.label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCyanDim,
                                    selectedLabelColor = AccentCyan,
                                    containerColor = CockpitBackground,
                                    labelColor = TextMuted
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = visible,
                                    borderColor = CockpitOutline,
                                    selectedBorderColor = AccentCyan.copy(alpha = 0.7f)
                                )
                            )
                        }
                    }
                }
            }

            // Custom PIDs JSON
            SettingsActionCard(
                title = "Custom PIDs (JSON)",
                subtitle = "${uiState.customPids.size} validated definition(s) stored",
                icon = AutomotiveIcons.Settings,
                onClick = onOpenCustomPids
            )

            // Raw Console / Export Log
            SettingsActionCard(
                title = "Raw Console / Export Log",
                subtitle = "${uiState.rawLogs.size} / ${ElmLogBuffer.DEFAULT_MAX_ENTRIES} TX/RX lines recorded",
                icon = AutomotiveIcons.Terminal,
                onClick = onOpenRawConsole
            )

            // Export Session Bundle
            SettingsActionCard(
                title = "Export Session Bundle (.zip)",
                subtitle = "Latest CSV trip, ELM327 log, DTCs, readiness & freeze frame",
                icon = AutomotiveIcons.Share,
                onClick = onExportSessionBundle
            )

            // About Section
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
                border = BorderStroke(1.dp, CockpitOutline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("ABOUT", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("OpenTorque", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            text = "v$appVersionName",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AccentCyan
                        )
                    }
                    Text(
                        text = GITHUB_REPO_URL,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AccentCyan,
                        modifier = Modifier.clickable { runCatching { uriHandler.openUri(GITHUB_REPO_URL) } }
                    )
                    HorizontalDivider(color = CockpitOutline, modifier = Modifier.padding(vertical = 4.dp))
                    TextButton(onClick = onShowDisclaimer, contentPadding = PaddingValues(0.dp)) {
                        Text(
                            text = "View Driver Safety Disclaimer",
                            style = MaterialTheme.typography.labelLarge,
                            color = AccentAmber
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
        border = BorderStroke(1.dp, CockpitOutline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = CockpitBackground,
                    checkedTrackColor = AccentCyan,
                    uncheckedThumbColor = TextSecondary,
                    uncheckedTrackColor = CockpitBackground
                )
            )
        }
    }
}

@Composable
private fun SettingsActionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurfaceHigh),
        border = BorderStroke(1.dp, CockpitOutline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentCyanDim),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun ThresholdRow(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, modifier = Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = onMinus,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                border = BorderStroke(1.dp, CockpitOutline)
            ) { Text("−", color = AccentCyan) }
            Text(
                text = valueText,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                modifier = Modifier.width(62.dp)
            )
            OutlinedButton(
                onClick = onPlus,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                border = BorderStroke(1.dp, CockpitOutline)
            ) { Text("+", color = AccentCyan) }
        }
    }
}

@Composable
fun CustomPidsDialog(
    initialJson: String,
    onImportJson: (String) -> Result<Int>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(initialJson.ifBlank { "[]" }) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.8f),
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Custom PIDs (JSON)", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    TextButton(onClick = onDismiss) { Text("Close", color = AccentCyan) }
                }

                Text(
                    text = "Safe arithmetic only (A..D, numbers, + - * / and parentheses). Zero code execution.",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                if (feedback != null) {
                    Text(
                        text = feedback!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isError) AccentCrimson else AccentEmerald
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            text = SAMPLE_CUSTOM_PID_JSON
                            feedback = "Loaded sample definition. Tap Validate & Save."
                            isError = false
                        },
                        border = BorderStroke(1.dp, CockpitOutline),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Sample", color = AccentAmber, style = MaterialTheme.typography.labelLarge)
                    }

                    OutlinedButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("OpenTorque Custom PIDs", text))
                            feedback = "Copied JSON to clipboard."
                            isError = false
                        },
                        border = BorderStroke(1.dp, CockpitOutline),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Copy", color = AccentCyan, style = MaterialTheme.typography.labelLarge)
                    }

                    Button(
                        onClick = {
                            onImportJson(text)
                                .onSuccess { count ->
                                    feedback = "Saved $count valid custom PID(s)."
                                    isError = false
                                }
                                .onFailure { err ->
                                    feedback = err.message ?: "Invalid JSON."
                                    isError = true
                                }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = CockpitBackground
                        ),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text("Validate & Save", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
fun RawConsoleDialog(
    logs: List<ElmLogEntry>,
    onExportText: () -> String,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var copiedNotice by remember { mutableStateOf(false) }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.84f),
            shape = RoundedCornerShape(20.dp),
            color = CockpitSurface,
            border = BorderStroke(1.dp, CockpitOutline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Raw ELM327 Console", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                        Text(
                            text = "${logs.size} / ${ElmLogBuffer.DEFAULT_MAX_ENTRIES} lines",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = AccentCyan, style = MaterialTheme.typography.labelLarge)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CockpitBackground)
                        .padding(10.dp)
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            text = "No ELM327 traffic recorded yet.\nConnect to Mock ECU or a paired adapter to capture TX/RX frames.",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = TextMuted
                        )
                    } else {
                        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(logs) { entry ->
                                val lineColor = when (entry.direction) {
                                    ElmLogDirection.TX -> AccentCyan
                                    ElmLogDirection.RX -> AccentEmerald
                                    ElmLogDirection.INFO -> AccentAmber
                                    ElmLogDirection.ERROR -> AccentCrimson
                                }
                                Text(
                                    text = entry.formatLine(),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = lineColor
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("OpenTorque ELM327 Log", onExportText()))
                            copiedNotice = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CockpitOutline),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = AutomotiveIcons.Copy,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (copiedNotice) "Copied" else "Copy",
                            color = AccentCyan,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Button(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "OpenTorque ELM327 Console Log")
                                putExtra(Intent.EXTRA_TEXT, onExportText())
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Export ELM327 Log"))
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = CockpitBackground
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(imageVector = AutomotiveIcons.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share", style = MaterialTheme.typography.labelLarge)
                    }

                    OutlinedButton(
                        onClick = {
                            copiedNotice = false
                            onClear()
                        },
                        enabled = logs.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (logs.isNotEmpty()) AccentCrimson.copy(alpha = 0.7f) else CockpitOutline
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Clear",
                            color = if (logs.isNotEmpty()) AccentCrimson else TextMuted,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
