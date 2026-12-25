package com.andon0v.opentorque.logging

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.andon0v.opentorque.obd.DtcCode
import com.andon0v.opentorque.obd.FreezeFrameSnapshot
import com.andon0v.opentorque.obd.PidDecoder
import com.andon0v.opentorque.obd.ReadinessStatus
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class SessionBundlePayload(
    val appVersion: String,
    val targetLabel: String,
    val targetAddress: String?,
    val adapterInfo: String?,
    val supportedPids: Set<Int>,
    val unitSystemLabel: String,
    val rawConsoleLog: String,
    val dtcs: List<DtcCode>,
    val readiness: ReadinessStatus?,
    val freezeFrame: FreezeFrameSnapshot?,
    val latestTripFile: File?
)

/**
 * Packages diagnostic session artifacts into a single shareable ZIP archive under `trips/`
 * backed by `FileProvider` (`FLAG_GRANT_READ_URI_PERMISSION` only).
 */
class SessionBundleExporter(
    private val context: Context
) {
    fun createBundle(payload: SessionBundlePayload, nowMillis: Long = System.currentTimeMillis()): Uri {
        val dir = context.getExternalFilesDir(TripCsvLogger.TRIPS_DIR_NAME)
            ?: File(context.filesDir, TripCsvLogger.TRIPS_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()

        val stamp = FILE_FORMATTER.format(Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()))
        val bundleFile = File(dir, "opentorque_session_${stamp}.zip")

        ZipOutputStream(BufferedOutputStream(FileOutputStream(bundleFile))).use { zip ->
            writeEntry(zip, "metadata.json", buildMetadataJson(payload, nowMillis))
            writeEntry(zip, "elm327_console.log", payload.rawConsoleLog)
            writeEntry(zip, "diagnostics.txt", buildDiagnosticsReport(payload))

            val csvFile = payload.latestTripFile
            if (csvFile != null && csvFile.exists() && csvFile.isFile) {
                zip.putNextEntry(ZipEntry("trips/${csvFile.name}"))
                csvFile.inputStream().use { input -> input.copyTo(zip) }
                zip.closeEntry()
            }
        }

        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, bundleFile)
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildMetadataJson(payload: SessionBundlePayload, nowMillis: Long): String {
        val pidsHex = payload.supportedPids.sorted().joinToString(", ") { "\"%02X\"".format(Locale.US, it) }
        return """
            {
              "appVersion": "${escape(payload.appVersion)}",
              "exportedAtIso": "${Instant.ofEpochMilli(nowMillis)}",
              "target": "${escape(payload.targetLabel)}",
              "targetAddress": ${payload.targetAddress?.let { "\"${escape(it)}\"" } ?: "null"},
              "adapterInfo": ${payload.adapterInfo?.let { "\"${escape(it)}\"" } ?: "null"},
              "unitSystem": "${escape(payload.unitSystemLabel)}",
              "supportedPids": [$pidsHex],
              "latestTripIncluded": ${payload.latestTripFile != null && payload.latestTripFile.exists()}
            }
        """.trimIndent()
    }

    private fun buildDiagnosticsReport(payload: SessionBundlePayload): String = buildString {
        appendLine("OpenTorque v${payload.appVersion} — Diagnostic Session Report")
        appendLine("Target: ${payload.targetLabel}${payload.targetAddress?.let { " ($it)" }.orEmpty()}")
        appendLine("Adapter: ${payload.adapterInfo ?: "Unknown"}")
        appendLine("========================================")
        appendLine()

        appendLine("DTCs (${payload.dtcs.size}):")
        if (payload.dtcs.isEmpty()) {
            appendLine("  None detected")
        } else {
            payload.dtcs.forEach { dtc ->
                appendLine("  [${dtc.status.label.uppercase(Locale.US)}] ${dtc.code} (${dtc.category.label}): ${dtc.description}")
            }
        }
        appendLine()

        appendLine("Mode 0101 Readiness Monitors:")
        val readiness = payload.readiness
        if (readiness == null) {
            appendLine("  Not queried")
        } else {
            appendLine("  MIL: ${if (readiness.milOn) "ON" else "OFF"} | DTC Count: ${readiness.dtcCount} | Ignition: ${readiness.ignitionType.label}")
            readiness.monitors.forEach { mon ->
                val state = when {
                    !mon.supported -> "N/A"
                    mon.complete -> "READY"
                    else -> "NOT READY"
                }
                appendLine("  - ${mon.name}: $state")
            }
        }
        appendLine()

        appendLine("Mode 02 Freeze Frame (Frame 00):")
        val ff = payload.freezeFrame
        if (ff == null || !ff.hasData) {
            appendLine("  No freeze frame snapshot loaded")
        } else {
            appendLine("  Trigger DTC: ${ff.triggerDtc?.code ?: "—"} ${ff.triggerDtc?.description.orEmpty()}")
            appendLine("  RPM: ${ff.rpm?.let { "%.1f".format(Locale.US, it) } ?: "—"}")
            appendLine("  Speed: ${ff.speedKmh?.let { "$it km/h" } ?: "—"}")
            appendLine("  Coolant: ${ff.coolantTempC?.let { "$it °C" } ?: "—"}")
            appendLine("  Engine Load: ${ff.engineLoadPct?.let { "${PidDecoder.formatPercent(it)}%" } ?: "—"}")
            appendLine("  STFT Bank 1: ${ff.stftBank1Pct?.let { "${PidDecoder.formatFuelTrim(it)}%" } ?: "—"}")
            appendLine("  LTFT Bank 1: ${ff.ltftBank1Pct?.let { "${PidDecoder.formatFuelTrim(it)}%" } ?: "—"}")
        }
    }

    private fun escape(text: String): String {
        return text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")
    }

    companion object {
        private val FILE_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)
    }
}
