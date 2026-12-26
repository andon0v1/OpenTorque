package com.andon0v.opentorque.obd

import com.andon0v.opentorque.transport.MockEcuTransport
import com.andon0v.opentorque.transport.ObdTransport
import com.andon0v.opentorque.ui.ChartMetric
import com.andon0v.opentorque.ui.CockpitPreset
import com.andon0v.opentorque.ui.ConnectionState
import com.andon0v.opentorque.ui.GaugeId
import com.andon0v.opentorque.ui.ScannerUiState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Release070TelemetryAndHardeningTest {

    // --- 1. Universal SAE J1979 Mode 01 Decoding & 0120 Bitmask Chaining ---

    @Test
    fun readSupportedPids_chains0100To0120AndDiscovers0124And0133() = runBlocking {
        val commands = mutableListOf<Pair<String, Long?>>()
        val transport = object : ObdTransport {
            override var isConnected: Boolean = true
            override suspend fun connect() {}
            override suspend fun disconnect() {}
            override suspend fun sendCommand(command: String): String = sendCommand(command, 4_000L)
            override suspend fun sendCommand(command: String, timeoutMs: Long): String {
                commands.add(command to timeoutMs)
                return when (command) {
                    "0100" -> "41 00 BE 3F B8 13\r\n>" // includes 0114, 0115; bit 0 set -> supports 0120
                    "0120" -> "41 20 90 05 A0 10\r\n>" // includes 0124 & 0133
                    else -> "NO DATA\r\n>"
                }
            }
        }

        val protocol = ElmProtocol(transport, busInitRetryDelayMs = 0L)
        val pids = protocol.readSupportedPids()

        assertEquals(listOf("0100", "0120"), commands.map { it.first })
        assertTrue(commands.all { it.second == ElmProtocol.BUS_INIT_TIMEOUT_MS })
        assertTrue(PidDecoder.PID_INTAKE_MAP in pids)
        assertTrue(PidDecoder.PID_TIMING_ADVANCE in pids)
        assertTrue(PidDecoder.PID_O2_B1S1_NARROWBAND in pids)
        assertTrue(PidDecoder.PID_O2_B1S2_NARROWBAND in pids)
        assertTrue(PidDecoder.PID_SUPPORTED_21_40 in pids)
        assertTrue(PidDecoder.PID_O2_B1S1_WIDEBAND in pids)
        assertTrue(PidDecoder.PID_BAROMETRIC_PRESSURE in pids)
    }

    @Test
    fun decodeWidebandO2B1S1_singlePollEmitsBothLambdaAndVoltage() = runBlocking {
        var pollCount = 0
        val recordedTimeouts = mutableListOf<Long>()
        val transport = object : ObdTransport {
            override var isConnected: Boolean = true
            override suspend fun connect() {}
            override suspend fun disconnect() {}
            override suspend fun sendCommand(command: String): String = sendCommand(command, 4_000L)
            override suspend fun sendCommand(command: String, timeoutMs: Long): String {
                pollCount++
                recordedTimeouts.add(timeoutMs)
                // 0x806D = 32877 -> lambda = 32877*2/65536 = 1.003326, V = 32877*8/65536 = 4.013306
                return "41 24 80 6D 80 6D\r\n>"
            }
        }

        val protocol = ElmProtocol(transport)
        val reading = protocol.readWidebandO2B1S1()

        assertEquals(1, pollCount)
        assertEquals(listOf(ElmProtocol.POLLING_TIMEOUT_MS), recordedTimeouts)
        assertNotNull(reading)
        assertEquals(1.0033, reading!!.equivalenceRatioLambda, 0.0002)
        assertEquals(4.0133, reading.voltageV, 0.0005)
    }

    @Test
    fun decodeO2B1S1_O2B1S2_barometric_timingAdvance_andIntakeMap_matchSaeFormulas() {
        // 0114 O2 B1S1 Narrowband: A = 0x5A (90) -> 0.45 V; B = 0x84 (132) -> +3.125% STFT
        val o2s1 = PidDecoder.decodeO2B1S1Narrowband("41 14 5A 84\r\n>")
        assertNotNull(o2s1)
        assertEquals(0.45, o2s1!!.voltageV, 0.001)
        assertEquals(3.125, o2s1.shortTermTrimPct!!, 0.01)
        assertEquals(0.45, PidDecoder.decodeO2B1S1NarrowbandVoltage("41145AFF")!!, 0.001)
        assertNull(PidDecoder.decodeO2B1S1Narrowband("41145AFF")!!.shortTermTrimPct)

        // 0115 O2 B1S2 Narrowband: A = 0x94 (148) -> 148/200 = 0.74 V; B = 0xFF -> null trim
        val o2s2NoTrim = PidDecoder.decodeO2B1S2("41 15 94 FF\r\n>")
        assertNotNull(o2s2NoTrim)
        assertEquals(0.74, o2s2NoTrim!!.voltageV, 0.001)
        assertNull(o2s2NoTrim.shortTermTrimPct)
        assertEquals(0.74, PidDecoder.decodeO2B1S2Voltage("411594FF")!!, 0.001)

        val o2s2WithTrim = PidDecoder.decodeO2B1S2("41 15 94 84")
        assertNotNull(o2s2WithTrim)
        assertEquals(3.125, o2s2WithTrim!!.shortTermTrimPct!!, 0.01)

        // 0133 Barometric Pressure: A kPa -> 101 kPa = 0x65, 92 kPa = 0x5C
        assertEquals(101, PidDecoder.decodeBarometricPressureKpa("41 33 65\r\n>"))
        assertEquals(92, PidDecoder.decodeBarometricPressureKpa("41335C"))
        assertNull(PidDecoder.decodeBarometricPressureKpa("NO DATA"))

        // 010E Timing Advance: (A / 2.0) - 64.0 -> 5.0° when A = 138 (0x8A)
        assertEquals(5.0, PidDecoder.decodeTimingAdvanceDeg("41 0E 8A\r\n>")!!, 0.001)
        assertEquals(-64.0, PidDecoder.decodeTimingAdvanceDeg("410E00")!!, 0.001)
        assertEquals(63.5, PidDecoder.decodeTimingAdvanceDeg("410EFF")!!, 0.001)

        // 010B MAP: A kPa -> 41 kPa = 0x29
        assertEquals(41, PidDecoder.decodeIntakeMapKpa("41 0B 29\r\n>"))
        assertEquals(155, PidDecoder.decodeIntakeMapKpa("410B9B"))
    }

    @Test
    fun mockEcuTransport_supportsAllUniversalPidsAndAtrv() = runBlocking {
        val mock = MockEcuTransport(simulatedDelayMs = 0L, connectDelayMs = 0L)
        mock.connect()
        val protocol = ElmProtocol(mock, busInitRetryDelayMs = 0L)
        protocol.initialize()

        val pids = protocol.readSupportedPids()
        assertTrue(PidDecoder.PID_O2_B1S1_WIDEBAND in pids)
        assertTrue(PidDecoder.PID_O2_B1S1_NARROWBAND in pids)
        assertTrue(PidDecoder.PID_O2_B1S2_NARROWBAND in pids)
        assertTrue(PidDecoder.PID_BAROMETRIC_PRESSURE in pids)
        assertTrue(PidDecoder.PID_INTAKE_MAP in pids)
        assertTrue(PidDecoder.PID_TIMING_ADVANCE in pids)

        val voltage = protocol.readBatteryVoltage()
        assertNotNull(voltage)
        assertTrue("Expected ATRV around 13.2V, got $voltage", voltage!! in 12.5..14.2)

        val map = protocol.readIntakeMapKpa()
        assertNotNull(map)
        assertTrue(map!! in 28..185)

        val baro = protocol.readBarometricPressureKpa()
        assertEquals(101, baro)

        val timing = protocol.readTimingAdvanceDeg()
        assertNotNull(timing)
        assertTrue(timing!! in -10.0..45.0)

        val o2s1 = protocol.readO2B1S1Narrowband()
        assertNotNull(o2s1)
        assertTrue(o2s1!!.voltageV in 0.1..0.95)
        assertNotNull(o2s1.shortTermTrimPct)

        val o2s2 = protocol.readO2B1S2()
        assertNotNull(o2s2)
        assertTrue(o2s2!!.voltageV in 0.1..0.95)
        assertNull(o2s2.shortTermTrimPct)

        val wb = protocol.readWidebandO2B1S1()
        assertNotNull(wb)
        assertTrue(wb!!.equivalenceRatioLambda in 0.8..1.15)
        assertTrue(wb.voltageV in 1.5..4.9)

        mock.disconnect()
    }

    // --- 2. Universal VehicleProfile Defaults, Starter Templates & Derived Telemetry ---

    @Test
    fun vehicleProfile_defaultIsNeutralUniversalBaseline_andTemplatesMatch() {
        val def = VehicleProfile.DEFAULT
        assertEquals("Standard 1.6L Petrol", def.name)
        assertEquals(1.6, def.displacementLiters, 0.0001)
        assertEquals(1400.0, def.vehicleMassKg, 0.01)
        assertEquals(14.7, def.stoichAfr, 0.01)
        assertEquals(101.325, def.barometricKpa, 0.001)
        assertEquals(VehicleProfileTemplate.COMPACT_PETROL, VehicleProfileTemplate.match(def))

        val forced = VehicleProfileTemplate.FORCED_INDUCTION.profile!!
        assertEquals(1.8, forced.displacementLiters, 0.01)
        assertEquals(1475.0, forced.vehicleMassKg, 0.01)
        assertEquals(14.7, forced.stoichAfr, 0.01)

        val diesel = VehicleProfileTemplate.TURBO_DIESEL.profile!!
        assertEquals(2.0, diesel.displacementLiters, 0.01)
        assertEquals(1550.0, diesel.vehicleMassKg, 0.01)
        assertEquals(14.5, diesel.stoichAfr, 0.01)

        val custom = VehicleProfile(name = "Track Car", displacementLiters = 2.5, vehicleMassKg = 1280.0)
        assertEquals(VehicleProfileTemplate.CUSTOM, VehicleProfileTemplate.match(custom))
    }

    @Test
    fun dashboardPresetsAndGaugeNaming_areUniversal() {
        assertEquals(listOf("Drive", "Performance", "Fuel"), CockpitPreset.entries.map { it.label })
        assertEquals("Boost / Vacuum", GaugeId.BOOST.label)
        assertEquals("Boost / Vacuum", ChartMetric.BOOST.label)

        // Hide Unsupported Sensors hides missing PIDs when connected unless user-pinned
        val connectedWithoutMap = ScannerUiState(
            connectionState = ConnectionState.CONNECTED,
            supportedPids = setOf(PidDecoder.PID_ENGINE_RPM, PidDecoder.PID_VEHICLE_SPEED),
            hiddenGauges = emptySet(),
            pinnedGauges = emptySet(),
            hideUnsupportedSensors = true
        )
        assertTrue(connectedWithoutMap.shouldDisplayGauge(GaugeId.RPM, PidDecoder.PID_ENGINE_RPM))
        assertFalse(connectedWithoutMap.shouldDisplayGauge(GaugeId.BOOST, PidDecoder.PID_INTAKE_MAP))
        assertFalse(connectedWithoutMap.shouldDisplayGauge(GaugeId.WIDEBAND_LAMBDA, PidDecoder.PID_O2_B1S1_WIDEBAND))

        // Pinned gauge stays visible even when unsupported
        val pinnedBoost = connectedWithoutMap.copy(pinnedGauges = setOf(GaugeId.BOOST))
        assertTrue(pinnedBoost.shouldDisplayGauge(GaugeId.BOOST, PidDecoder.PID_INTAKE_MAP))

        // Disabling toggle reveals unsupported cards again
        val showAll = connectedWithoutMap.copy(hideUnsupportedSensors = false)
        assertTrue(showAll.shouldDisplayGauge(GaugeId.BOOST, PidDecoder.PID_INTAKE_MAP))
    }

    @Test
    fun derivedCalculator_idleBoostAfrVeEconomyTimers_andDynamicBaroFallback() {
        val calc = DerivedTelemetryCalculator(VehicleProfile.DEFAULT)

        // Fallback to 101.325 kPa when 0133 Barometric Pressure is null (unsupported)
        val idle = calc.compute(
            input = TelemetryTickInput(
                rpm = 750.0,
                speedKmh = 0,
                mapKpa = 41,
                barometricKpa = null,
                intakeTempC = 25,
                mafGs = 3.50,
                engineLoadPct = 22.0,
                widebandLambda = 1.0033
            ),
            nowMs = 1_000L
        )
        assertEquals(101.325, idle.effectiveBarometricKpa, 0.001)
        assertEquals(-0.603, idle.boostBar!!, 0.005)
        assertEquals("-0.60", UnitConverter.formatBoost(idle.boostBar, PressureUnit.BAR))
        assertEquals(14.75, idle.measuredAfr!!, 0.02)
        assertEquals("14.75", DerivedTelemetryCalculator.formatAfr(idle.measuredAfr))
        assertTrue("Expected idle VE in 60..90%, got ${idle.volumetricEfficiencyPct}", idle.volumetricEfficiencyPct!! in 60.0..90.0)
        assertEquals(0.0, idle.instantFuelEconomyLPer100Km!!, 0.001)
        assertEquals(0.0, idle.wheelPowerKw!!, 0.001)
        assertEquals(0.0, idle.engineTorqueNm!!, 0.001)

        // Dynamic live barometric pressure (0133 = 92 kPa at ~800m altitude) updates Boost / Vacuum reference
        val altitudeTick = calc.compute(
            input = TelemetryTickInput(
                rpm = 750.0,
                speedKmh = 0,
                mapKpa = 41,
                barometricKpa = 92,
                intakeTempC = 25,
                mafGs = 3.50,
                widebandLambda = 1.0033
            ),
            nowMs = 3_000L
        )
        assertEquals(92.0, altitudeTick.effectiveBarometricKpa, 0.001)
        assertEquals(-0.51, altitudeTick.boostBar!!, 0.005)
        assertEquals(0L, altitudeTick.movingTimeMs)
        assertEquals(2_000L, altitudeTick.stationaryTimeMs)

        // Cruising at 100 km/h under mild boost, 24 g/s MAF
        val cruise = calc.compute(
            input = TelemetryTickInput(
                rpm = 2600.0,
                speedKmh = 100,
                mapKpa = 125,
                barometricKpa = 101,
                intakeTempC = 32,
                mafGs = 24.0,
                widebandLambda = 1.000
            ),
            nowMs = 6_000L
        )
        assertEquals(3_000L, cruise.movingTimeMs)
        assertEquals(2_000L, cruise.stationaryTimeMs)
        assertEquals(0.24, cruise.boostBar!!, 0.005)
        assertEquals(7.98, cruise.instantFuelEconomyLPer100Km!!, 0.15)
        assertTrue("Expected positive session average fuel economy", cruise.averageFuelEconomyLPer100Km!! > 0.0)
        assertTrue("Expected positive wheel power at 100 km/h", cruise.wheelPowerKw!! > 10.0)
        assertTrue("Expected positive engine torque at 100 km/h", cruise.engineTorqueNm!! > 30.0)
    }

    @Test
    fun derivedCalculator_veAndFuelEconomy_fallbackWhenMafAbsent() {
        val calc = DerivedTelemetryCalculator(VehicleProfile.DEFAULT)
        val snap = calc.compute(
            input = TelemetryTickInput(
                rpm = 2500.0,
                speedKmh = 90,
                mapKpa = 85,
                intakeTempC = 25,
                mafGs = null,
                engineLoadPct = 52.0,
                widebandLambda = null
            ),
            nowMs = 1_000L
        )
        assertEquals(52.0, snap.volumetricEfficiencyPct!!, 0.01)
        assertTrue("Speed-density fuel economy fallback should be > 0", snap.instantFuelEconomyLPer100Km!! > 0.0)
    }

    // --- 3. V-LINK Sanitization & 0100 Retry Recovery ---

    @Test
    fun sanitizeResponseAndBanner_stripsNonPrintableReplacementCharGlitch() {
        val corruptedAtz = "\uFFFD ELM327 v2.1\r\n>"
        assertEquals("ELM327 v2.1", ElmProtocol.sanitizeResponse(corruptedAtz, command = "ATZ"))
        assertEquals("ELM327 v2.1", ElmProtocol.sanitizeAdapterBanner(corruptedAtz))

        val corruptedAti = "ATI\r\u0000\u0007\uFFFD ELM327 v2.1\r>"
        assertEquals("ELM327 v2.1", ElmProtocol.sanitizeResponse(corruptedAti, command = "ATI"))
    }

    @Test
    fun readSupportedPids_retriesOnceOnTimeoutAndRecovers() = runBlocking {
        var attempts = 0
        val flakyTransport = object : ObdTransport {
            override var isConnected: Boolean = true
            override suspend fun connect() {}
            override suspend fun disconnect() {}
            override suspend fun sendCommand(command: String): String = sendCommand(command, 4_000L)
            override suspend fun sendCommand(command: String, timeoutMs: Long): String {
                if (command == "0100") {
                    attempts++
                    if (attempts == 1) {
                        throw ElmProtocolException("Timed out waiting for '>' prompt for '0100'")
                    }
                    return "41 00 BE 3F A8 12\r\n>"
                }
                return "NO DATA\r\n>"
            }
        }

        val protocol = ElmProtocol(flakyTransport, busInitRetryDelayMs = 10L)
        val pids = protocol.readSupportedPids()

        assertEquals(2, attempts)
        assertTrue(PidDecoder.PID_ENGINE_RPM in pids)
        assertTrue(PidDecoder.PID_INTAKE_MAP in pids)
    }

    @Test
    fun readSupportedPids_retriesOnceOnBusInitErrorAndRecovers() = runBlocking {
        var attempts = 0
        val flakyTransport = object : ObdTransport {
            override var isConnected: Boolean = true
            override suspend fun connect() {}
            override suspend fun disconnect() {}
            override suspend fun sendCommand(command: String): String = sendCommand(command, 4_000L)
            override suspend fun sendCommand(command: String, timeoutMs: Long): String {
                if (command == "0100") {
                    attempts++
                    return if (attempts == 1) "BUS INIT: ...ERROR\r\n>" else "41 00 BE 3F A8 12\r\n>"
                }
                return "NO DATA\r\n>"
            }
        }

        val protocol = ElmProtocol(flakyTransport, busInitRetryDelayMs = 10L)
        val pids = protocol.readSupportedPids()

        assertEquals(2, attempts)
        assertTrue(PidDecoder.PID_ENGINE_RPM in pids)
    }

    // --- 4. Pure-Kotlin Unit Conversions ---

    @Test
    fun unitConverter_speedTempPressureAndFuelEconomy_convertAccurately() {
        assertEquals(62, UnitConverter.convertSpeed(100, SpeedUnit.MPH))
        assertEquals(100, UnitConverter.convertSpeed(100, SpeedUnit.KMH))

        assertEquals(194, UnitConverter.convertTemp(90, TempUnit.FAHRENHEIT))
        assertEquals(90, UnitConverter.convertTemp(90, TempUnit.CELSIUS))

        assertEquals(-0.60, UnitConverter.convertBoostFromBar(-0.60, PressureUnit.BAR), 0.001)
        assertEquals(-8.702, UnitConverter.convertBoostFromBar(-0.60, PressureUnit.PSI), 0.01)
        assertEquals(-60.0, UnitConverter.convertBoostFromBar(-0.60, PressureUnit.KPA), 0.01)
        assertEquals("-0.60", UnitConverter.formatBoost(-0.60325, PressureUnit.BAR))
        assertEquals("+14.5", UnitConverter.formatBoost(1.0, PressureUnit.PSI))
        assertEquals("-60", UnitConverter.formatBoost(-0.60325, PressureUnit.KPA))

        assertEquals(8.0, UnitConverter.convertFuelEconomy(8.0, FuelEconomyUnit.L_PER_100KM), 0.001)
        assertEquals(12.5, UnitConverter.convertFuelEconomy(8.0, FuelEconomyUnit.KM_PER_L), 0.001)
        assertEquals("0.0", UnitConverter.formatFuelEconomy(0.0, FuelEconomyUnit.KM_PER_L))
        assertEquals("12.5", UnitConverter.formatFuelEconomy(8.0, FuelEconomyUnit.KM_PER_L))
    }
}
