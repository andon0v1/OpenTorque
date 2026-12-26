package com.andon0v.opentorque.logging

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TripSample(
    val timestampIso: String,
    val elapsedMs: Long,
    val voltageV: Double? = null,
    val rpm: Double? = null,
    val speedKmh: Int? = null,
    val coolantC: Int? = null,
    val intakeC: Int? = null,
    val engineLoadPct: Double? = null,
    val throttlePct: Double? = null,
    val stftB1Pct: Double? = null,
    val ltftB1Pct: Double? = null,
    val mafGs: Double? = null,
    // Expanded v0.7.0 universal native & derived telemetry columns (canonical SAE/SI units)
    val mapKpa: Int? = null,
    val baroKpa: Int? = null,
    val timingAdvanceDeg: Double? = null,
    val o2B1S1NbV: Double? = null,
    val o2B1S2V: Double? = null,
    val o2B1S1Lambda: Double? = null,
    val o2B1S1V: Double? = null,
    val boostBar: Double? = null,
    val measuredAfr: Double? = null,
    val volumetricEfficiencyPct: Double? = null,
    val instantFuelEconomyLPer100Km: Double? = null,
    val averageFuelEconomyLPer100Km: Double? = null,
    val wheelPowerKw: Double? = null,
    val engineTorqueNm: Double? = null,
    val movingTimeMs: Long? = null,
    val stationaryTimeMs: Long? = null
)

data class TripFileInfo(
    val file: File,
    val fileName: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long
)

/**
 * Buffered UTF-8 CSV trip recorder storing files in app-specific `trips/` storage
 * (`getExternalFilesDir("trips")`, falling back to `filesDir/trips`).
 *
 * Files are exported cleanly via `androidx.core.content.FileProvider` (`text/csv`)
 * with no legacy storage permission prompts.
 */
class TripCsvLogger(
    private val context: Context
) {
    private val lock = Any()
    private var writer: BufferedWriter? = null
    private var activeFile: File? = null
    private var startMillis: Long = 0L
    private var sampleCount: Int = 0

    val isRecording: Boolean
        get() = synchronized(lock) { writer != null }

    val currentSampleCount: Int
        get() = synchronized(lock) { sampleCount }

    val currentStartMillis: Long
        get() = synchronized(lock) { startMillis }

    fun startTrip(nowMillis: Long = System.currentTimeMillis()): TripFileInfo = synchronized(lock) {
        stopTripLocked()

        val dir = tripsDirectory()
        if (!dir.exists()) {
            dir.mkdirs()
        }

        val timestamp = FILE_NAME_FORMATTER.format(Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()))
        val file = File(dir, "opentorque_trip_${timestamp}.csv")
        val bufferedWriter = BufferedWriter(
            OutputStreamWriter(FileOutputStream(file, false), Charsets.UTF_8)
        )
        bufferedWriter.write(CSV_HEADER)
        bufferedWriter.newLine()
        bufferedWriter.flush()

        writer = bufferedWriter
        activeFile = file
        startMillis = nowMillis
        sampleCount = 0

        TripFileInfo(
            file = file,
            fileName = file.name,
            sizeBytes = file.length(),
            lastModifiedMillis = file.lastModified()
        )
    }

    fun recordSample(sample: TripSample): Int = synchronized(lock) {
        val activeWriter = writer ?: return@synchronized sampleCount
        activeWriter.write(formatRow(sample))
        activeWriter.newLine()
        activeWriter.flush()
        sampleCount++
        sampleCount
    }

    fun stopTrip(): TripFileInfo? = synchronized(lock) {
        stopTripLocked()
    }

    fun listTrips(): List<TripFileInfo> {
        val dir = tripsDirectory()
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".csv", ignoreCase = true) }
            .sortedByDescending { it.lastModified() }
            .map { file ->
                TripFileInfo(
                    file = file,
                    fileName = file.name,
                    sizeBytes = file.length(),
                    lastModifiedMillis = file.lastModified()
                )
            }
    }

    fun deleteTrip(file: File): Boolean = synchronized(lock) {
        if (activeFile?.absolutePath == file.absolutePath) {
            stopTripLocked()
        }
        runCatching { file.delete() }.getOrDefault(false)
    }

    fun clearAllTrips(): Int = synchronized(lock) {
        stopTripLocked()
        val files = listTrips()
        var deleted = 0
        files.forEach { info ->
            if (runCatching { info.file.delete() }.getOrDefault(false)) {
                deleted++
            }
        }
        deleted
    }

    fun getShareUri(file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, file)
    }

    private fun tripsDirectory(): File {
        return context.getExternalFilesDir(TRIPS_DIR_NAME)
            ?: File(context.filesDir, TRIPS_DIR_NAME)
    }

    private fun stopTripLocked(): TripFileInfo? {
        val file = activeFile
        try {
            writer?.flush()
            writer?.close()
        } catch (_: Exception) {
        } finally {
            writer = null
            activeFile = null
            startMillis = 0L
            sampleCount = 0
        }
        return file?.takeIf { it.exists() }?.let {
            TripFileInfo(
                file = it,
                fileName = it.name,
                sizeBytes = it.length(),
                lastModifiedMillis = it.lastModified()
            )
        }
    }

    companion object {
        const val TRIPS_DIR_NAME = "trips"

        const val CSV_HEADER =
            "timestamp_iso,elapsed_ms,voltage_v,rpm,speed_kmh,coolant_c,intake_c,engine_load_pct,throttle_pct,stft_b1_pct,ltft_b1_pct,maf_gs," +
                "map_kpa,baro_kpa,timing_advance_deg,o2_b1s1_nb_v,o2_b1s2_v,o2_b1s1_lambda,o2_b1s1_v,boost_vacuum_bar,measured_afr,ve_pct,inst_fuel_l100km,avg_fuel_l100km,wheel_power_kw,engine_torque_nm,moving_time_ms,stationary_time_ms"

        private val FILE_NAME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)

        fun formatRow(sample: TripSample): String {
            return listOf(
                sample.timestampIso,
                sample.elapsedMs.toString(),
                sample.voltageV?.let { "%.2f".format(Locale.US, it) } ?: "",
                sample.rpm?.let { "%.1f".format(Locale.US, it) } ?: "",
                sample.speedKmh?.toString() ?: "",
                sample.coolantC?.toString() ?: "",
                sample.intakeC?.toString() ?: "",
                sample.engineLoadPct?.let { "%.1f".format(Locale.US, it) } ?: "",
                sample.throttlePct?.let { "%.1f".format(Locale.US, it) } ?: "",
                sample.stftB1Pct?.let { "%.2f".format(Locale.US, it) } ?: "",
                sample.ltftB1Pct?.let { "%.2f".format(Locale.US, it) } ?: "",
                sample.mafGs?.let { "%.2f".format(Locale.US, it) } ?: "",
                sample.mapKpa?.toString() ?: "",
                sample.baroKpa?.toString() ?: "",
                sample.timingAdvanceDeg?.let { "%.1f".format(Locale.US, it) } ?: "",
                sample.o2B1S1NbV?.let { "%.3f".format(Locale.US, it) } ?: "",
                sample.o2B1S2V?.let { "%.3f".format(Locale.US, it) } ?: "",
                sample.o2B1S1Lambda?.let { "%.4f".format(Locale.US, it) } ?: "",
                sample.o2B1S1V?.let { "%.3f".format(Locale.US, it) } ?: "",
                sample.boostBar?.let { "%.3f".format(Locale.US, it) } ?: "",
                sample.measuredAfr?.let { "%.2f".format(Locale.US, it) } ?: "",
                sample.volumetricEfficiencyPct?.let { "%.1f".format(Locale.US, it) } ?: "",
                sample.instantFuelEconomyLPer100Km?.let { "%.2f".format(Locale.US, it) } ?: "",
                sample.averageFuelEconomyLPer100Km?.let { "%.2f".format(Locale.US, it) } ?: "",
                sample.wheelPowerKw?.let { "%.1f".format(Locale.US, it) } ?: "",
                sample.engineTorqueNm?.let { "%.1f".format(Locale.US, it) } ?: "",
                sample.movingTimeMs?.toString() ?: "",
                sample.stationaryTimeMs?.toString() ?: ""
            ).joinToString(",")
        }

        fun formatIsoTimestamp(epochMillis: Long): String {
            return Instant.ofEpochMilli(epochMillis).toString()
        }
    }
}
