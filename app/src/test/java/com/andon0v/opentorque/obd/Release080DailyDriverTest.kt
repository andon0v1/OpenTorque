package com.andon0v.opentorque.obd

import com.andon0v.opentorque.transport.MockEcuTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Release080DailyDriverTest {

    // --- 1. Adaptive Two-Tier Interleaved PollingScheduler ---

    @Test
    fun pollingScheduler_adaptiveMode_seedsAllOnceThenRotatesOneSlowSensorPerCycle() {
        val scheduler = PollingScheduler(mode = PollingMode.ADAPTIVE_TWO_TIER)
        val supported = setOf(
            PidDecoder.PID_ENGINE_RPM,
            PidDecoder.PID_VEHICLE_SPEED,
            PidDecoder.PID_INTAKE_MAP,
            PidDecoder.PID_COOLANT_TEMP,
            PidDecoder.PID_INTAKE_AIR_TEMP,
            PidDecoder.PID_STFT_BANK_1
        )

        // Seed pass: all active fast + all active slow (including ATRV battery voltage)
        val seed = scheduler.nextCycle(supported)
        assertTrue(seed.isSeedPass)
        assertEquals(
            listOf(PollingSensor.RPM, PollingSensor.SPEED, PollingSensor.MAP),
            seed.fastSensors
        )
        assertEquals(
            listOf(
                PollingSensor.COOLANT,
                PollingSensor.INTAKE_TEMP,
                PollingSensor.STFT_B1,
                PollingSensor.BATTERY_VOLTAGE
            ),
            seed.slowSensors
        )

        // Subsequent ticks: all fast sensors every cycle + exactly 1 rotating slow sensor
        val seenSlowRotation = mutableListOf<PollingSensor>()
        repeat(5) {
            val tick = scheduler.nextCycle(supported)
            assertFalse(tick.isSeedPass)
            assertEquals(3, tick.fastSensors.size)
            assertEquals(1, tick.slowSensors.size)
            seenSlowRotation.add(tick.slowSensors.single())
        }

        // Full 4-item round-robin wraps cleanly back to COOLANT on 5th tick
        assertEquals(
            listOf(
                PollingSensor.COOLANT,
                PollingSensor.INTAKE_TEMP,
                PollingSensor.STFT_B1,
                PollingSensor.BATTERY_VOLTAGE,
                PollingSensor.COOLANT
            ),
            seenSlowRotation
        )
    }

    @Test
    fun pollingScheduler_uniformMode_pollsAllFastAndSlowEveryCycle() {
        val scheduler = PollingScheduler(mode = PollingMode.UNIFORM_ALL)
        val supported = setOf(
            PidDecoder.PID_ENGINE_RPM,
            PidDecoder.PID_COOLANT_TEMP,
            PidDecoder.PID_ENGINE_LOAD
        )

        val seed = scheduler.nextCycle(supported)
        assertTrue(seed.isSeedPass)
        assertEquals(3, seed.slowSensors.size) // COOLANT, ENGINE_LOAD, BATTERY_VOLTAGE

        val tick2 = scheduler.nextCycle(supported)
        assertFalse(tick2.isSeedPass)
        assertEquals(listOf(PollingSensor.RPM), tick2.fastSensors)
        assertEquals(3, tick2.slowSensors.size)

        // Refresh rate tracker computes smoothed Hz
        assertEquals(0.0, scheduler.recordCycleCompleted(1_000L), 0.001)
        val hz = scheduler.recordCycleCompleted(1_250L) // 250ms -> 4.0 Hz
        assertEquals(4.0, hz, 0.01)
    }

    // --- 2. Offline SAE J2012 DTC Dictionary ---

    @Test
    fun dtcDictionary_exactLookupsAndStructuredFallbackForUnknownOemCodes() {
        val p0171 = DtcDictionary.lookup("p0171")
        assertTrue(p0171.isExactMatch)
        assertEquals("P0171", p0171.code)
        assertEquals("System Too Lean (Bank 1)", p0171.title)
        assertEquals(DtcSubsystem.FUEL_AIR, p0171.subsystem)

        val p0300 = DtcDictionary.lookup("P0300")
        assertTrue(p0300.isExactMatch)
        assertEquals(DtcSubsystem.IGNITION, p0300.subsystem)
        assertEquals(DtcSeverity.HIGH, p0300.severity)

        val p0420 = DtcDictionary.lookup("P0420")
        assertTrue(p0420.isExactMatch)
        assertEquals(DtcSubsystem.EMISSIONS, p0420.subsystem)

        val u0100 = DtcDictionary.lookup("U0100")
        assertTrue(u0100.isExactMatch)
        assertEquals(DtcSubsystem.NETWORK, u0100.subsystem)

        // Unindexed OEM code P1234 -> structured SAE fallback, never blank
        val oem = DtcDictionary.lookup("P1234")
        assertFalse(oem.isExactMatch)
        assertEquals("P1234", oem.code)
        assertEquals(DtcSubsystem.FUEL_AIR, oem.subsystem)
        assertTrue(oem.title.contains("Manufacturer-Specific"))
        assertTrue(oem.title.contains("P1234"))

        // Offline search includes exact/fallback code when 5-char DTC is entered
        val searchHits = DtcDictionary.search("P1234")
        assertTrue(searchHits.any { it.code == "P1234" })
        val keywordHits = DtcDictionary.search("misfire")
        assertTrue(keywordHits.any { it.code == "P0300" })
    }

    // --- 3. Mode 09 VIN & Calibration ID Decoding ---

    @Test
    fun mode09Decoder_decodesCanMultiFrameAndLegacyKwpIsoVinPayloads() {
        // ISO 15765-4 CAN multi-frame (1HGCM82633A004352)
        val canVin = """
            014
            0: 49 02 01 31 48 47
            1: 43 4D 38 32 36 33 33
            2: 41 30 30 34 33 35 32
            >
        """.trimIndent()
        assertEquals("1HGCM82633A004352", Mode09Decoder.decodeVin(canVin))

        // Compact CAN multi-frame without spaces or byte-count line
        val compactCanVin = "0:490201314847\r1:434D3832363333\r2:41303034333532\r>"
        assertEquals("1HGCM82633A004352", Mode09Decoder.decodeVin(compactCanVin))

        // Legacy ISO 9141 / KWP2000 5-line 49 02 01..05 format with leading 0x00 padding
        val kwpVin = """
            49 02 01 00 00 00 31
            49 02 02 48 47 43 4D
            49 02 03 38 32 36 33
            49 02 04 33 41 30 30
            49 02 05 34 33 35 32
            >
        """.trimIndent()
        assertEquals("1HGCM82633A004352", Mode09Decoder.decodeVin(kwpVin))

        // Calibration ID with trailing 0x00 padding bytes
        val canCalId = """
            013
            0: 49 04 01 4F 54 51
            1: 2D 45 43 55 2D 30 38
            2: 30 30 00 00 00 00 00
            >
        """.trimIndent()
        assertEquals("OTQ-ECU-0800", Mode09Decoder.decodeCalibrationId(canCalId))

        // Error / NO DATA returns null cleanly
        assertNull(Mode09Decoder.decodeVin("NO DATA\r\n>"))
        assertNull(Mode09Decoder.decodeCalibrationId("NO DATA\r\n>"))
    }

    @Test
    fun mockEcuTransport_mode09VinAndCalId_decodedEndToEnd() = runBlocking {
        val mock = MockEcuTransport(simulatedDelayMs = 0L, connectDelayMs = 0L)
        mock.connect()
        val protocol = ElmProtocol(mock, busInitRetryDelayMs = 0L)
        protocol.initialize()

        val info = protocol.readVehicleEcuInfo()
        assertTrue(info.hasData)
        assertEquals("1HGCM82633A004352", info.vin)
        assertEquals("OTQ-ECU-0800", info.calibrationId)

        mock.disconnect()
    }

    // --- 4. Pure-Kotlin TripCsvAnalyzer ---

    @Test
    fun tripCsvAnalyzer_computesDistancePeaksTimersAndDownsamplesSeries() {
        val csv = buildString {
            appendLine("timestamp_iso,elapsed_ms,voltage_v,rpm,speed_kmh,coolant_c,intake_c,engine_load_pct,throttle_pct,stft_b1_pct,ltft_b1_pct,maf_gs,map_kpa,baro_kpa,timing_advance_deg,o2_b1s1_nb_v,o2_b1s2_v,o2_b1s1_lambda,o2_b1s1_v,boost_vacuum_bar,measured_afr,ve_pct,inst_fuel_l100km,avg_fuel_l100km,wheel_power_kw,engine_torque_nm,moving_time_ms,stationary_time_ms")
            // 0s: stationary idle
            appendLine("2026-12-30T10:00:00Z,0,13.4,780.0,0,75,24,20.0,12.0,0.0,1.0,3.5,41,101,5.0,0.45,0.74,1.003,4.01,-0.600,14.74,65.0,0.00,0.00,0.0,0.0,0,0")
            // 10s: still idle (stationary +10s)
            appendLine("2026-12-30T10:00:10Z,10000,12.9,800.0,0,82,25,21.0,12.5,0.5,1.0,3.6,42,101,5.5,0.48,0.74,1.000,4.00,-0.590,14.70,66.0,0.00,0.00,0.0,0.0,0,10000")
            // 28s (+18s at 100 km/h -> 0.500 km)
            appendLine("2026-12-30T10:00:28Z,28000,14.1,3200.0,100,91,30,68.0,45.0,-1.0,1.2,28.0,145,101,18.0,0.52,0.75,0.980,3.95,0.440,14.41,88.0,8.20,8.20,42.0,125.0,18000,10000")
            // 46s (+18s at 100 km/h -> +0.500 km, total 1.000 km)
            appendLine("2026-12-30T10:00:46Z,46000,14.0,3050.0,100,92,30,64.0,42.0,-0.5,1.2,26.0,138,101,17.0,0.51,0.75,0.990,3.98,0.370,14.55,86.0,8.00,8.10,38.0,118.0,36000,10000")
            // 56s (+10s at 72 km/h -> +0.200 km, total 1.200 km)
            appendLine("2026-12-30T10:00:56Z,56000,13.9,2400.0,72,94,31,45.0,28.0,0.2,1.2,16.0,95,101,14.0,0.50,0.74,1.000,4.00,-0.060,14.70,79.0,7.10,7.85,19.0,75.0,46000,10000")
        }

        val summary = TripCsvAnalyzer.analyze(csv)
        assertEquals("2026-12-30T10:00:00Z", summary.startTimestampIso)
        assertEquals(5, summary.sampleCount)
        assertEquals(56_000L, summary.durationMs)
        assertEquals(46_000L, summary.movingTimeMs)
        assertEquals(10_000L, summary.stationaryTimeMs)
        assertEquals(1.20, summary.distanceKm, 0.05)
        assertEquals(100, summary.maxSpeedKmh)
        assertEquals(3200.0, summary.maxRpm!!, 0.01)
        assertEquals(94, summary.maxCoolantC)
        assertEquals(0.440, summary.maxBoostBar!!, 0.001)
        assertEquals(-0.600, summary.minVacuumBar!!, 0.001)
        assertEquals(12.9, summary.minBatteryVoltageV!!, 0.01)
        assertEquals(7.85, summary.averageFuelEconomyLPer100Km!!, 0.01)
        assertEquals(5, summary.series.speedKmh.size)
        assertEquals(5, summary.series.boostBar.size)

        // Verify downsampling caps large 600-point series cleanly to 150 points preserving endpoints
        val largeSeries = List(600) { it.toFloat() }
        val downsampled = TripCsvAnalyzer.downsample(largeSeries, maxPoints = 150)
        assertEquals(150, downsampled.size)
        assertEquals(0f, downsampled.first(), 0.001f)
        assertEquals(599f, downsampled.last(), 0.001f)
    }
}
