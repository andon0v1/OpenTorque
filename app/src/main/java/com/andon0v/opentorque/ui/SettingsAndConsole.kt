package com.andon0v.opentorque.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.andon0v.opentorque.logging.TripFileInfo
import com.andon0v.opentorque.obd.DisplayUnits
import com.andon0v.opentorque.obd.ElmLogBuffer
import com.andon0v.opentorque.obd.ElmLogDirection
import com.andon0v.opentorque.obd.ElmLogEntry
import com.andon0v.opentorque.obd.FuelEconomyUnit
import com.andon0v.opentorque.obd.FuelTypePreset
import com.andon0v.opentorque.obd.PollingMode
import com.andon0v.opentorque.obd.PressureUnit
import com.andon0v.opentorque.obd.SpeedUnit
import com.andon0v.opentorque.obd.TelemetryThresholds
import com.andon0v.opentorque.obd.TempUnit
import com.andon0v.opentorque.obd.VehicleProfile
import com.andon0v.opentorque.obd.VehicleProfileTemplate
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
import java.util.Locale
import kotlin.math.abs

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
        title = {
            Text(
                text = "Driver Safety & OBD-II Notice",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Do not interact with OpenTorque while driving. Pull over safely before scanning, clearing fault codes, or exporting trip logs.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                Text(
                    text = "OpenTorque is an informational OBD-II diagnostic aid provided as-is. Always verify critical warnings and clearing actions against manufacturer service procedures.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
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
                Text(if (dismissible) "Close" else "I Understand", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: ScannerUiState,
    appVersionName: String,
    onUpdateVehicleProfile: (VehicleProfile) -> Unit,
    onUpdateDisplayUnits: (DisplayUnits) -> Unit,
    onKeepScreenAwakeChange: (Boolean) -> Unit,
    onHideUnsupportedSensorsChange: (Boolean) -> Unit,
    onToggleGaugeVisibility: (GaugeId) -> Unit,
    onPollingModeChange: (PollingMode) -> Unit,
    onPollingIntervalChange: (Long) -> Unit,
    onKeepConnectedInBackgroundChange: (Boolean) -> Unit,
    onAutoConnectOnLaunchChange: (Boolean) -> Unit,
    onAutoReconnectChange: (Boolean) -> Unit,
    onHapticAlertsChange: (Boolean) -> Unit,
    onShiftLightEnabledChange: (Boolean) -> Unit,
    onShiftRpmThresholdChange: (Int) -> Unit,
    onOpenThresholdEditor: () -> Unit,
    onAutoRecordCsvChange: (Boolean) -> Unit,
    onOpenTripsViewer: () -> Unit,
    onGetTripShareUri: (TripFileInfo) -> Uri?,
    onClearAllTrips: () -> Unit,
    onOpenCustomPids: () -> Unit,
    onOpenRawConsole: () -> Unit,
    onExportSessionBundle: () -> Unit,
    onShowDisclaimer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val profile = uiState.vehicleProfile
    val units = uiState.displayUnits
    val activeTemplate = remember(profile) { VehicleProfileTemplate.match(profile) }

    var profileNameText by remember(profile.name) { mutableStateOf(profile.name) }
    var displacementText by remember(profile.displacementLiters) {
        mutableStateOf("%.2f".format(Locale.US, profile.displacementLiters))
    }
    var massText by remember(profile.vehicleMassKg) {
        mutableStateOf("%.0f".format(Locale.US, profile.vehicleMassKg))
    }
    var showClearTripsConfirm by remember { mutableStateOf(false) }

    if (showClearTripsConfirm) {
        AlertDialog(
            onDismissRequest = { showClearTripsConfirm = false },
            containerColor = CockpitSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Clear Saved Trips?") },
            text = {
                Text("Delete all ${uiState.savedTrips.size} saved CSV trip log(s) from device storage?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearTripsConfirm = false
                        onClearAllTrips()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCrimson,
                        contentColor = TextPrimary
                    )
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearTripsConfirm = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1) Vehicle Profile (Universal starter templates, Displacement L, Mass kg, Fuel Type)
        SettingsSectionCard(
            badge = "1 • VEHICLE PROFILE",
            title = profile.name,
            subtitle = "Calibration used for Boost / Vacuum, Volumetric Efficiency, Fuel Economy & Power/Torque"
        ) {
            Text(
                text = "QUICK-FILL TEMPLATES",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VehicleProfileTemplate.entries.forEach { template ->
                    val selected = activeTemplate == template
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val presetProfile = template.profile
                            if (presetProfile != null) {
                                onUpdateVehicleProfile(presetProfile)
                            } else {
                                onUpdateVehicleProfile(profile.copy(name = "Custom Vehicle"))
                            }
                        },
                        label = { Text(template.label, style = MaterialTheme.typography.labelMedium) },
                        colors = settingsChipColors(),
                        border = settingsChipBorder(selected)
                    )
                }
            }

            OutlinedTextField(
                value = profileNameText,
                onValueChange = { raw ->
                    profileNameText = raw
                    if (raw.isNotBlank()) {
                        onUpdateVehicleProfile(profile.copy(name = raw.trim()))
                    }
                },
                label = { Text("Profile Name") },
                singleLine = true,
                colors = settingsTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = displacementText,
                    onValueChange = { raw ->
                        displacementText = raw
                        raw.toDoubleOrNull()?.let { liters ->
                            if (liters in 0.5..12.0) {
                                onUpdateVehicleProfile(profile.copy(displacementLiters = liters))
                            }
                        }
                    },
                    label = { Text("Displacement (L)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = settingsTextFieldColors(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )

                OutlinedTextField(
                    value = massText,
                    onValueChange = { raw ->
                        massText = raw
                        raw.toDoubleOrNull()?.let { kg ->
                            if (kg in 500.0..10_000.0) {
                                onUpdateVehicleProfile(profile.copy(vehicleMassKg = kg))
                            }
                        }
                    },
                    label = { Text("Mass (kg)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = settingsTextFieldColors(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "FUEL TYPE (STOICH AFR: ${"%.1f".format(Locale.US, profile.stoichAfr)} : 1)",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FuelTypePreset.entries.forEach { preset ->
                    val selected = abs(profile.stoichAfr - preset.stoichAfr) < 0.05
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdateVehicleProfile(
                                profile.copy(
                                    stoichAfr = preset.stoichAfr,
                                    fuelDensityGramsPerLiter = preset.densityGramsPerLiter
                                )
                            )
                        },
                        label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                        colors = settingsChipColors(),
                        border = settingsChipBorder(selected)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val baroLabel = uiState.barometricKpa?.let { "Live Baro (0133): $it kPa" }
                    ?: "Baro fallback: ${"%.1f".format(Locale.US, profile.barometricKpa)} kPa"
                Text(
                    text = baroLabel,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                TextButton(
                    onClick = { onUpdateVehicleProfile(VehicleProfile.DEFAULT) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Reset Defaults",
                        color = AccentCyan,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (uiState.vehicleEcuInfo.hasData) {
                HorizontalDivider(color = CockpitOutline)
                val vinText = uiState.vehicleEcuInfo.vin?.let { "VIN: $it" }
                val calText = uiState.vehicleEcuInfo.calibrationId?.let { "CalID: $it" }
                Text(
                    text = listOfNotNull(vinText, calText).joinToString(" • "),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentCyan
                )
            }
        }

        // 2) Units & Cockpit Display
        SettingsSectionCard(
            badge = "2 • UNITS & COCKPIT DISPLAY",
            title = "Display Units & Visible Gauges",
            subtitle = "Canonical SAE units stay intact for CSV trip logs and alarm math"
        ) {
            UnitSelectorRow(
                label = "Speed",
                options = SpeedUnit.entries.map { it to it.label },
                selected = units.speed,
                onSelect = { onUpdateDisplayUnits(units.copy(speed = it)) }
            )
            UnitSelectorRow(
                label = "Temperature",
                options = TempUnit.entries.map { it to it.label },
                selected = units.temp,
                onSelect = { onUpdateDisplayUnits(units.copy(temp = it)) }
            )
            UnitSelectorRow(
                label = "Boost / Vacuum",
                options = PressureUnit.entries.map { it to it.label },
                selected = units.pressure,
                onSelect = { onUpdateDisplayUnits(units.copy(pressure = it)) }
            )
            UnitSelectorRow(
                label = "Fuel Economy",
                options = FuelEconomyUnit.entries.map { it to it.label },
                selected = units.fuelEconomy,
                onSelect = { onUpdateDisplayUnits(units.copy(fuelEconomy = it)) }
            )

            HorizontalDivider(color = CockpitOutline)

            InlineToggleRow(
                title = "Keep Screen Awake",
                subtitle = "Prevents sleep while connected or in Night HUD",
                checked = uiState.keepScreenAwake,
                onCheckedChange = onKeepScreenAwakeChange
            )

            HorizontalDivider(color = CockpitOutline)

            InlineToggleRow(
                title = "Hide Unsupported Sensors",
                subtitle = "Hides gauges not supported by the connected ECU unless pinned below",
                checked = uiState.hideUnsupportedSensors,
                onCheckedChange = onHideUnsupportedSensorsChange
            )

            HorizontalDivider(color = CockpitOutline)

            Text(
                text = "VISIBLE GAUGE MANAGER (${GaugeId.entries.size - uiState.hiddenGauges.size}/${GaugeId.entries.size})",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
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
                        colors = settingsChipColors(),
                        border = settingsChipBorder(visible)
                    )
                }
            }
        }

        // 3) Polling & Connection
        SettingsSectionCard(
            badge = "3 • POLLING & CONNECTION",
            title = "ELM327 Cadence & Background Keep-Alive",
            subtitle = "Adaptive Two-Tier keeps RPM & Boost responsive while rotating slow sensors"
        ) {
            Text(
                text = "POLLING MODE",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PollingMode.entries.forEach { mode ->
                    val selected = uiState.pollingMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onPollingModeChange(mode) },
                        label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                        colors = settingsChipColors(),
                        border = settingsChipBorder(selected)
                    )
                }
            }

            HorizontalDivider(color = CockpitOutline)

            Text(
                text = "POLLING INTERVAL",
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted
            )
            val activeInterval = PollingIntervalPreset.fromMs(uiState.pollingIntervalMs)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PollingIntervalPreset.entries.forEach { preset ->
                    val selected = activeInterval == preset
                    FilterChip(
                        selected = selected,
                        onClick = { onPollingIntervalChange(preset.intervalMs) },
                        label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                        colors = settingsChipColors(),
                        border = settingsChipBorder(selected)
                    )
                }
            }

            HorizontalDivider(color = CockpitOutline)

            InlineToggleRow(
                title = "Keep Connected in Background",
                subtitle = "Runs a connectedDevice foreground notification so telemetry & CSV logging stay alive behind navigation apps",
                checked = uiState.keepConnectedInBackground,
                onCheckedChange = onKeepConnectedInBackgroundChange
            )

            HorizontalDivider(color = CockpitOutline)

            InlineToggleRow(
                title = "Auto-Connect on Startup",
                subtitle = "Connect once at launch to your saved Bluetooth adapter",
                checked = uiState.autoConnectOnLaunch,
                onCheckedChange = onAutoConnectOnLaunchChange
            )

            HorizontalDivider(color = CockpitOutline)

            InlineToggleRow(
                title = "Auto-Reconnect",
                subtitle = "Exponential backoff (1s, 2s, 4s) on unexpected socket drop",
                checked = uiState.autoReconnectEnabled,
                onCheckedChange = onAutoReconnectChange
            )
        }

        // 4) Alarms, Shift Warning & Haptics
        SettingsSectionCard(
            badge = "4 • ALARMS & HAPTICS",
            title = "Alert Thresholds, Shift Light & Haptics",
            subtitle = "Coolant ${uiState.thresholds.coolantWarnC}/${uiState.thresholds.coolantCriticalC}°C • " +
                "Battery ${"%.1f".format(Locale.US, uiState.thresholds.voltageLowWarnV)}–${"%.1f".format(Locale.US, uiState.thresholds.voltageHighWarnV)}V • " +
                "Shift ${if (uiState.shiftLightEnabled) "${uiState.shiftRpmThreshold} RPM" else "Off"}"
        ) {
            InlineToggleRow(
                title = "Haptic Alerts",
                subtitle = "Pulse vibration on new Warning or Critical threshold breach",
                checked = uiState.hapticAlertsEnabled,
                onCheckedChange = onHapticAlertsChange
            )

            HorizontalDivider(color = CockpitOutline)

            InlineToggleRow(
                title = "RPM Shift / Redline Warning",
                subtitle = "Highlight RPM gauge border & arc at ${"%,d".format(Locale.US, uiState.shiftRpmThreshold)} RPM",
                checked = uiState.shiftLightEnabled,
                onCheckedChange = onShiftLightEnabledChange
            )

            ThresholdRow(
                label = "Shift RPM Threshold",
                valueText = "%,d".format(Locale.US, uiState.shiftRpmThreshold),
                onMinus = { onShiftRpmThresholdChange(uiState.shiftRpmThreshold - 100) },
                onPlus = { onShiftRpmThresholdChange(uiState.shiftRpmThreshold + 100) }
            )

            HorizontalDivider(color = CockpitOutline)

            OutlinedButton(
                onClick = onOpenThresholdEditor,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentAmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Edit Alert Thresholds", style = MaterialTheme.typography.labelLarge)
            }
        }

        // 5) Trips, Custom PIDs & ELM327 Console + About v0.7.0
        SettingsSectionCard(
            badge = "5 • TRIPS, CUSTOM PIDS & ELM327 CONSOLE",
            title = "Logging, Diagnostics & Terminal",
            subtitle = "${uiState.savedTrips.size} saved CSV trip(s) • ${uiState.customPids.size} custom PID(s) • ${uiState.rawLogs.size} console lines"
        ) {
            InlineToggleRow(
                title = "Auto-Record CSV on Connect",
                subtitle = "Automatically start a new CSV trip log after ELM327 handshake",
                checked = uiState.autoRecordCsvOnConnect,
                onCheckedChange = onAutoRecordCsvChange
            )

            SettingsActionRow(
                title = "Browse & Analyze Saved Trips",
                subtitle = "${uiState.savedTrips.size} saved trip(s) • Summary KPIs & replay charts",
                icon = AutomotiveIcons.Folder,
                onClick = onOpenTripsViewer
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val latestTrip = uiState.savedTrips.firstOrNull()
                OutlinedButton(
                    onClick = {
                        val trip = latestTrip ?: return@OutlinedButton
                        val uri = onGetTripShareUri(trip) ?: return@OutlinedButton
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_SUBJECT, trip.fileName)
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Latest Trip CSV"))
                    },
                    enabled = latestTrip != null,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CockpitOutline),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Share Latest",
                        color = if (latestTrip != null) AccentCyan else TextMuted,
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = { showClearTripsConfirm = true },
                    enabled = uiState.savedTrips.isNotEmpty(),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.savedTrips.isNotEmpty()) AccentCrimson.copy(alpha = 0.65f) else CockpitOutline
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Clear Trips",
                        color = if (uiState.savedTrips.isNotEmpty()) AccentCrimson else TextMuted,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            HorizontalDivider(color = CockpitOutline)

            SettingsActionRow(
                title = "Custom PIDs (JSON)",
                subtitle = "${uiState.customPids.size} validated definition(s)",
                icon = AutomotiveIcons.Settings,
                onClick = onOpenCustomPids
            )

            SettingsActionRow(
                title = "ELM327 Raw Terminal",
                subtitle = "${uiState.rawLogs.size} / ${ElmLogBuffer.DEFAULT_MAX_ENTRIES} TX/RX lines recorded",
                icon = AutomotiveIcons.Terminal,
                onClick = onOpenRawConsole
            )

            SettingsActionRow(
                title = "Export Session Bundle (.zip)",
                subtitle = "Latest CSV trip, ELM327 log, DTCs, readiness & freeze frame",
                icon = AutomotiveIcons.Share,
                onClick = onExportSessionBundle
            )
        }

        // About v0.7.0 Footer Card
        Card(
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
                Text("ABOUT", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("OpenTorque", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = "v$appVersionName",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AccentCyan
                    )
                }
                Text(
                    text = "Universal SAE J1979 OBD-II Diagnostics & Telemetry",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Text(
                    text = GITHUB_REPO_URL,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AccentCyan,
                    modifier = Modifier.clickable { runCatching { uriHandler.openUri(GITHUB_REPO_URL) } }
                )
                HorizontalDivider(color = CockpitOutline, modifier = Modifier.padding(vertical = 2.dp))
                TextButton(onClick = onShowDisclaimer, contentPadding = PaddingValues(0.dp)) {
                    Text(
                        text = "View Driver Safety Disclaimer",
                        style = MaterialTheme.typography.labelLarge,
                        color = AccentAmber
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
fun ThresholdEditorDialog(
    initialThresholds: TelemetryThresholds,
    onSave: (TelemetryThresholds) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(initialThresholds) { mutableStateOf(initialThresholds) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f),
            shape = RoundedCornerShape(20.dp),
            color = CockpitSurface,
            border = BorderStroke(1.dp, CockpitOutline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Alert Thresholds",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    TextButton(onClick = { draft = TelemetryThresholds() }) {
                        Text(
                            text = "Reset Defaults",
                            color = AccentAmber,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Text(
                    text = "Evaluated on canonical SAE values (°C, V, %).",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )

                ThresholdRow(
                    label = "Coolant Warning",
                    valueText = "${draft.coolantWarnC}°C",
                    onMinus = { draft = draft.copy(coolantWarnC = (draft.coolantWarnC - 2).coerceIn(75, draft.coolantCriticalC - 2)) },
                    onPlus = { draft = draft.copy(coolantWarnC = (draft.coolantWarnC + 2).coerceIn(75, draft.coolantCriticalC - 2)) }
                )
                ThresholdRow(
                    label = "Coolant Critical",
                    valueText = "${draft.coolantCriticalC}°C",
                    onMinus = { draft = draft.copy(coolantCriticalC = (draft.coolantCriticalC - 2).coerceIn(draft.coolantWarnC + 2, 125)) },
                    onPlus = { draft = draft.copy(coolantCriticalC = (draft.coolantCriticalC + 2).coerceIn(draft.coolantWarnC + 2, 125)) }
                )
                ThresholdRow(
                    label = "Battery Low Warn",
                    valueText = "%.1fV".format(Locale.US, draft.voltageLowWarnV),
                    onMinus = { draft = draft.copy(voltageLowWarnV = (draft.voltageLowWarnV - 0.2).coerceIn(11.8, 13.0)) },
                    onPlus = { draft = draft.copy(voltageLowWarnV = (draft.voltageLowWarnV + 0.2).coerceIn(11.8, 13.0)) }
                )
                ThresholdRow(
                    label = "Battery High Warn",
                    valueText = "%.1fV".format(Locale.US, draft.voltageHighWarnV),
                    onMinus = { draft = draft.copy(voltageHighWarnV = (draft.voltageHighWarnV - 0.2).coerceIn(14.2, 15.0)) },
                    onPlus = { draft = draft.copy(voltageHighWarnV = (draft.voltageHighWarnV + 0.2).coerceIn(14.2, 15.0)) }
                )
                ThresholdRow(
                    label = "Engine Load Warn",
                    valueText = "${draft.engineLoadWarnPct.toInt()}%",
                    onMinus = { draft = draft.copy(engineLoadWarnPct = (draft.engineLoadWarnPct - 5.0).coerceIn(50.0, 85.0)) },
                    onPlus = { draft = draft.copy(engineLoadWarnPct = (draft.engineLoadWarnPct + 5.0).coerceIn(50.0, 85.0)) }
                )
                ThresholdRow(
                    label = "Fuel Trim |%| Warn",
                    valueText = "±${draft.fuelTrimAbsWarnPct.toInt()}%",
                    onMinus = { draft = draft.copy(fuelTrimAbsWarnPct = (draft.fuelTrimAbsWarnPct - 2.0).coerceIn(4.0, 16.0)) },
                    onPlus = { draft = draft.copy(fuelTrimAbsWarnPct = (draft.fuelTrimAbsWarnPct + 2.0).coerceIn(4.0, 16.0)) }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CockpitOutline),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Button(
                        onClick = {
                            onSave(draft)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = CockpitBackground
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    badge: String,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitSurface),
        border = BorderStroke(1.dp, CockpitOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(badge, style = MaterialTheme.typography.labelMedium, color = AccentCyan)
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
            content()
        }
    }
}

@Composable
private fun <T> UnitSelectorRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (value, text) ->
                val isSelected = value == selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(value) },
                    label = { Text(text, style = MaterialTheme.typography.labelMedium) },
                    colors = settingsChipColors(),
                    border = settingsChipBorder(isSelected)
                )
            }
        }
    }
}

@Composable
private fun InlineToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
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

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = CockpitSurfaceHigh,
        border = BorderStroke(1.dp, CockpitOutline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentCyanDim),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun settingsChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = AccentCyanDim,
    selectedLabelColor = AccentCyan,
    containerColor = CockpitBackground,
    labelColor = TextSecondary
)

@Composable
private fun settingsChipBorder(selected: Boolean) = FilterChipDefaults.filterChipBorder(
    enabled = true,
    selected = selected,
    borderColor = CockpitOutline,
    selectedBorderColor = AccentCyan.copy(alpha = 0.7f)
)

@Composable
private fun settingsTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AccentCyan,
    unfocusedBorderColor = CockpitOutline,
    focusedContainerColor = CockpitBackground,
    unfocusedContainerColor = CockpitBackground,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = AccentCyan,
    unfocusedLabelColor = TextMuted,
    cursorColor = AccentCyan
)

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
                    Text(
                        text = "Custom PIDs (JSON)",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "Close",
                            color = AccentCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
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
                        .fillMaxWidth()
                        .weight(1f)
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
                            feedback = "Loaded sample definition. Tap Validate & Save to store."
                            isError = false
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CockpitOutline)
                    ) {
                        Text("Sample", color = AccentAmber, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }

                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("OpenTorque Custom PIDs", text))
                            feedback = "JSON copied to clipboard."
                            isError = false
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CockpitOutline)
                    ) {
                        Text("Copy", color = AccentCyan, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = {
                            val result = onImportJson(text)
                            result.onSuccess { count ->
                                feedback = "Saved $count validated Custom PID(s)."
                                isError = false
                            }.onFailure { err ->
                                feedback = err.message ?: "Invalid Custom PID JSON."
                                isError = true
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = CockpitBackground
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Validate & Save", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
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
            listState.scrollToItem(logs.lastIndex)
        }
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    ) {
                        Text(
                            text = "ELM327 Raw Console",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "Ring buffer (${logs.size}/${ElmLogBuffer.DEFAULT_MAX_ENTRIES} lines)",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "Close",
                            color = AccentCyan,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CockpitBackground)
                        .padding(12.dp)
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            text = "No ELM327 traffic logged yet.\nConnect to Mock ECU, Bluetooth Classic (SPP), or BLE to inspect TX/RX frames.",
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
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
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
                        Text("Share", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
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
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
