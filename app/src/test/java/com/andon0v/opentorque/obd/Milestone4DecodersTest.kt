package com.andon0v.opentorque.obd

import com.andon0v.opentorque.logging.TripCsvLogger
import com.andon0v.opentorque.logging.TripSample
import com.andon0v.opentorque.transport.MockEcuTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Milestone4DecodersTest {

    // --- 0100 Supported PID Bitmask ---

    @Test
    fun decodeSupportedPids_be3fa813_matchesSaeJ1979Spec() {
        val expected = setOf(
            0x01, 0x03, 0x04, 0x05, 0x06, 0x07,
            0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10,
            0x11, 0x13, 0x15,
            0x1C, 0x1F, 0x20
        )
        assertEquals(expected, PidDecoder.decodeSupportedPids("41 00 BE 3F A8 13\r\n>"))
        assertEquals(expected, PidDecoder.decodeSupportedPids("4100BE3FA813"))
    }

    @Test
    fun decodeSupportedPids_noDataOrMalformed_returnsEmptySet() {
        assertTrue(PidDecoder.decodeSupportedPids("NO DATA\r\n>").isEmpty())
        assertTrue(PidDecoder.decodeSupportedPids("4100BE3F").isEmpty())
        assertTrue(PidDecoder.decodeSupportedPids("?").isEmpty())
    }

    // --- ATRV Voltage ---

    @Test
    fun decodeBatteryVoltage_validAndErrorInputs() {
        assertEquals(14.1, PidDecoder.decodeBatteryVoltage("14.1V\r\n>")!!, 0.001)
        assertEquals(12.4, PidDecoder.decodeBatteryVoltage("ATRV\r\n12.4 V\r\n>")!!, 0.001)
        assertEquals(13.8, PidDecoder.decodeBatteryVoltage("13.8")!!, 0.001)
        assertNull(PidDecoder.decodeBatteryVoltage("NO DATA"))
        assertNull(PidDecoder.decodeBatteryVoltage("?"))
        assertNull(PidDecoder.decodeBatteryVoltage("-12.0V"))
    }

    // --- Expanded Mode 01 PID Formulas ---

    @Test
    fun decodeEngineLoadAndThrottle_percentFormula() {
        assertEquals(0.0, PidDecoder.decodeEngineLoadPct("410400")!!, 0.01)
        assertEquals(50.2, PidDecoder.decodeEngineLoadPct("41 04 80")!!, 0.05)
        assertEquals(100.0, PidDecoder.decodeEngineLoadPct("4104FF")!!, 0.01)

        assertEquals(0.0, PidDecoder.decodeThrottlePct("411100")!!, 0.01)
        assertEquals(20.0, PidDecoder.decodeThrottlePct("41 11 33")!!, 0.05)
        assertEquals(100.0, PidDecoder.decodeThrottlePct("4111FF")!!, 0.01)
    }

    @Test
    fun decodeFuelTrims_handlesNegativeZeroAndPositive() {
        // STFT Bank 1 (0106): (A - 128) * 100 / 128
        assertEquals(-100.0, PidDecoder.decodeStftBank1Pct("410600")!!, 0.01)
        assertEquals(-12.5, PidDecoder.decodeStftBank1Pct("41 06 70")!!, 0.01)
        assertEquals(0.0, PidDecoder.decodeStftBank1Pct("410680")!!, 0.01)
        assertEquals(12.5, PidDecoder.decodeStftBank1Pct("410690")!!, 0.01)
        assertEquals(99.22, PidDecoder.decodeStftBank1Pct("4106FF")!!, 0.05)

        // LTFT Bank 1 (0107)
        assertEquals(-6.25, PidDecoder.decodeLtftBank1Pct("410778")!!, 0.01)
        assertEquals(3.91, PidDecoder.decodeLtftBank1Pct("41 07 85")!!, 0.05)
    }

    @Test
    fun decodeIntakeAirTemp_supportsSubZeroAndHotValues() {
        assertEquals(-40, PidDecoder.decodeIntakeAirTempC("410F00"))
        assertEquals(-20, PidDecoder.decodeIntakeAirTempC("41 0F 14"))
        assertEquals(25, PidDecoder.decodeIntakeAirTempC("410F41"))
        assertEquals(215, PidDecoder.decodeIntakeAirTempC("410FFF"))
    }

    @Test
    fun decodeMafRate_calculatesGramsPerSecond() {
        assertEquals(0.0, PidDecoder.decodeMafGramsPerSec("41100000")!!, 0.001)
        assertEquals(5.0, PidDecoder.decodeMafGramsPerSec("41 10 01 F4")!!, 0.001)
        assertEquals(50.0, PidDecoder.decodeMafGramsPerSec("41101388")!!, 0.001)
        assertEquals(655.35, PidDecoder.decodeMafGramsPerSec("4110FFFF")!!, 0.001)
    }

    // --- Modes 07/0A & Mode 02 Freeze Frame ---

    @Test
    fun decodePendingAndPermanentDtcs_tagStatusProperly() {
        val pending = DtcDecoder.decodeResponse("47010171\r\n>", status = DtcStatus.PENDING)
        assertEquals(1, pending.size)
        assertEquals("P0171", pending[0].code)
        assertEquals(DtcStatus.PENDING, pending[0].status)

        val permanent = DtcDecoder.decodeResponse("4A 01 04 20\r\n>", status = DtcStatus.PERMANENT)
        assertEquals(1, permanent.size)
        assertEquals("P0420", permanent[0].code)
        assertEquals(DtcStatus.PERMANENT, permanent[0].status)

        // Header mismatch ignored (e.g., 43 frame passed as PENDING)
        assertTrue(DtcDecoder.decodeResponse("43010300", status = DtcStatus.PENDING).isEmpty())
    }

    @Test
    fun decodeFreezeFrame_stripsMode02Frame00HeaderAccurately() {
        val dtc = DtcDecoder.decodeFreezeFrameDtc("42 02 00 03 00\r\n>")
        assertNotNull(dtc)
        assertEquals("P0300", dtc!!.code)

        assertEquals(61.96, DtcDecoder.decodeFreezeFrameLoadPct("4204009E")!!, 0.05)
        assertEquals(92, DtcDecoder.decodeFreezeFrameCoolantTempC("42 05 00 84"))
        assertEquals(8.59, DtcDecoder.decodeFreezeFrameStftBank1Pct("4206008B")!!, 0.05)
        assertEquals(3.91, DtcDecoder.decodeFreezeFrameLtftBank1Pct("42070085")!!, 0.05)
        assertEquals(3050.0, DtcDecoder.decodeFreezeFrameRpm("42 0C 00 2F A8")!!, 0.01)
        assertEquals(88, DtcDecoder.decodeFreezeFrameSpeedKmh("420D0058"))
    }

    @Test
    fun mockEcu_endToEndDiscoveryAllDtcModesAndFreezeFrame() = runBlocking {
        val mock = MockEcuTransport(simulatedDelayMs = 0L, connectDelayMs = 0L)
        mock.connect()
        val protocol = ElmProtocol(mock)
        protocol.initialize()

        val pids = protocol.readSupportedPids()
        assertTrue(PidDecoder.MONITORED_MODE_01_PIDS.all { it in pids })

        val voltage = protocol.readBatteryVoltage()
        assertNotNull(voltage)
        assertTrue(voltage!! in 12.0..15.0)

        assertNotNull(protocol.readEngineLoadPct())
        assertNotNull(protocol.readThrottlePct())
        assertNotNull(protocol.readIntakeAirTempC())
        assertNotNull(protocol.readStftBank1Pct())
        assertNotNull(protocol.readLtftBank1Pct())
        assertNotNull(protocol.readMafGramsPerSec())

        val allDtcs = protocol.readAllDtcs()
        assertEquals(listOf("P0300", "P0420"), allDtcs.filter { it.status == DtcStatus.STORED }.map { it.code })
        assertEquals(listOf("P0171"), allDtcs.filter { it.status == DtcStatus.PENDING }.map { it.code })
        assertEquals(listOf("P0420"), allDtcs.filter { it.status == DtcStatus.PERMANENT }.map { it.code })

        val freezeFrame = protocol.readFreezeFrame()
        assertTrue(freezeFrame.hasData)
        assertEquals("P0300", freezeFrame.triggerDtc?.code)
        assertEquals(3050.0, freezeFrame.rpm!!, 0.01)
        assertEquals(88, freezeFrame.speedKmh)
        assertEquals(92, freezeFrame.coolantTempC)

        // Clearing removes stored & pending, keeping permanent until resetFaults()
        assertTrue(protocol.clearDtcs())
        assertTrue(protocol.readDtcs().isEmpty())
        assertTrue(protocol.readPendingDtcs().isEmpty())
        assertEquals(listOf("P0420"), protocol.readPermanentDtcs().map { it.code })

        mock.resetFaults()
        assertEquals(2, protocol.readDtcs().size)
        assertEquals(1, protocol.readPendingDtcs().size)
        mock.disconnect()
    }

    // --- CSV Trip Row Formatting ---

    @Test
    fun tripCsvLogger_headerAndRowFormatting_matchExactSchema() {
        assertEquals(
            "timestamp_iso,elapsed_ms,voltage_v,rpm,speed_kmh,coolant_c,intake_c,engine_load_pct,throttle_pct,stft_b1_pct,ltft_b1_pct,maf_gs," +
                "map_kpa,baro_kpa,timing_advance_deg,o2_b1s1_nb_v,o2_b1s2_v,o2_b1s1_lambda,o2_b1s1_v,boost_vacuum_bar,measured_afr,ve_pct,inst_fuel_l100km,avg_fuel_l100km,wheel_power_kw,engine_torque_nm,moving_time_ms,stationary_time_ms",
            TripCsvLogger.CSV_HEADER
        )

        val fullSample = TripSample(
            timestampIso = "2026-12-24T21:50:00Z",
            elapsedMs = 1250L,
            voltageV = 14.12,
            rpm = 2450.5,
            speedKmh = 80,
            coolantC = 90,
            intakeC = 24,
            engineLoadPct = 42.3,
            throttlePct = 18.8,
            stftB1Pct = -1.56,
            ltftB1Pct = 2.34,
            mafGs = 12.45,
            mapKpa = 41,
            baroKpa = 101,
            timingAdvanceDeg = 5.0,
            o2B1S1NbV = 0.45,
            o2B1S2V = 0.74,
            o2B1S1Lambda = 1.0033,
            o2B1S1V = 4.013,
            boostBar = -0.603,
            measuredAfr = 14.75,
            volumetricEfficiencyPct = 65.1,
            instantFuelEconomyLPer100Km = 7.98,
            averageFuelEconomyLPer100Km = 8.15,
            wheelPowerKw = 18.4,
            engineTorqueNm = 71.7,
            movingTimeMs = 12000L,
            stationaryTimeMs = 5000L
        )
        assertEquals(
            "2026-12-24T21:50:00Z,1250,14.12,2450.5,80,90,24,42.3,18.8,-1.56,2.34,12.45," +
                "41,101,5.0,0.450,0.740,1.0033,4.013,-0.603,14.75,65.1,7.98,8.15,18.4,71.7,12000,5000",
            TripCsvLogger.formatRow(fullSample)
        )

        val sparseSample = TripSample(
            timestampIso = "2026-12-24T21:50:01Z",
            elapsedMs = 2250L,
            rpm = 800.0
        )
        assertEquals(
            "2026-12-24T21:50:01Z,2250,,800.0,,,,,,,,,,,,,,,,,,,,,,,,",
            TripCsvLogger.formatRow(sparseSample)
        )
    }
}
