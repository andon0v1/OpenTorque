package com.andon0v.opentorque.obd

import com.andon0v.opentorque.transport.MockEcuTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Milestone6CoreTest {

    // --- Mode 0101 Readiness Decoding ---

    @Test
    fun readinessDecoder_sparkIgnition_decodesMilDtcCountAndMonitors() {
        // MIL ON (0x80) + 2 DTCs = 0x82; Spark (bit3=0) + Misfire/Fuel/Comp ready = 0x07;
        // Catalyst (0), EVAP (2), O2 (5), O2 Heater (6), EGR (7) supported = 0xE5;
        // EVAP (2) incomplete = 0x04
        val status = ReadinessDecoder.decode("41 01 82 07 E5 04\r\n>")
        assertNotNull(status)
        assertTrue(status!!.milOn)
        assertEquals(2, status.dtcCount)
        assertEquals(IgnitionType.SPARK, status.ignitionType)

        val byName = status.monitors.associateBy { it.name }
        assertTrue(byName["Misfire"]!!.complete)
        assertTrue(byName["Catalyst"]!!.complete)
        assertTrue(byName["EVAP System"]!!.supported)
        assertFalse(byName["EVAP System"]!!.complete)
        assertTrue(byName["O2 Sensor"]!!.complete)
        assertTrue(byName["EGR / VVT"]!!.complete)
        assertFalse(byName["Secondary Air"]!!.supported)
        assertEquals(1, status.incompleteCount)
    }

    @Test
    fun readinessDecoder_compressionIgnition_usesDieselMonitorNames() {
        // MIL OFF, 0 DTCs; Compression (bit 3 = 1) + Misfire/Fuel/Comp supported = 0x0F;
        // NMHC (0), NOx/SCR (1), Boost (3), PM Filter (6), EGR (7) supported = 0xCB;
        // PM Filter (6) incomplete = 0x40
        val status = ReadinessDecoder.decode("4101000FCB40")
        assertNotNull(status)
        assertFalse(status!!.milOn)
        assertEquals(0, status.dtcCount)
        assertEquals(IgnitionType.COMPRESSION, status.ignitionType)

        val byName = status.monitors.associateBy { it.name }
        assertTrue(byName["NMHC Catalyst"]!!.complete)
        assertTrue(byName["NOx / SCR"]!!.complete)
        assertTrue(byName["Boost Pressure"]!!.complete)
        assertTrue(byName["PM Filter"]!!.supported)
        assertFalse(byName["PM Filter"]!!.complete)
        assertTrue(byName["EGR / VVT"]!!.complete)
    }

    @Test
    fun readinessDecoder_errorsAndMockEcuIntegration() = runBlocking {
        assertNull(ReadinessDecoder.decode("NO DATA"))
        assertNull(ReadinessDecoder.decode("41018207"))

        val mock = MockEcuTransport(simulatedDelayMs = 0L, connectDelayMs = 0L)
        mock.connect()
        val protocol = ElmProtocol(mock)
        protocol.initialize()

        val before = protocol.readReadiness()
        assertNotNull(before)
        assertTrue(before!!.milOn)
        assertEquals(2, before.dtcCount)

        assertTrue(protocol.clearDtcs())
        val after = protocol.readReadiness()
        assertNotNull(after)
        assertFalse(after!!.milOn)
        assertEquals(0, after.dtcCount)
        assertEquals(0, after.incompleteCount)
        mock.disconnect()
    }

    // --- Custom PID Evaluation, Validation & JSON ---

    @Test
    fun customPidEvaluator_safeArithmeticAndEdgeCases() {
        assertEquals(50.0, CustomPidEvaluator.evaluate("A - 40", listOf(90))!!, 0.001)
        assertEquals(1726.0, CustomPidEvaluator.evaluate("((A * 256) + B) / 4", listOf(0x1A, 0xF8))!!, 0.001)
        assertEquals(-12.5, CustomPidEvaluator.evaluate("(A - 128) * 100 / 128", listOf(0x70))!!, 0.001)
        assertEquals(14.5, CustomPidEvaluator.evaluate("A * 0.5 + 2", listOf(25))!!, 0.001)
        assertEquals(-5.0, CustomPidEvaluator.evaluate("-A + 5", listOf(10))!!, 0.001)

        // Division by zero handled safely without throwing
        assertNull(CustomPidEvaluator.evaluate("A / (B - B)", listOf(10, 5)))
    }

    @Test
    fun customPidValidator_rejectsUnsafeOrInvalidDefinitions() {
        val unsafe = CustomPidDefinition(
            id = "bad_expr",
            name = "Exploit Attempt",
            mode = "01",
            pid = "0C",
            byteCount = 2,
            formula = "Runtime.getRuntime()"
        )
        assertTrue(CustomPidValidator.validate(unsafe).isNotEmpty())

        val outOfBoundsVar = CustomPidDefinition(
            id = "bad_var",
            name = "Bad Byte Var",
            mode = "01",
            pid = "05",
            byteCount = 1,
            formula = "A + B"
        )
        assertTrue(CustomPidValidator.validate(outOfBoundsVar).isNotEmpty())

        val badHeader = CustomPidDefinition(
            id = "bad_hdr",
            name = "Bad Header",
            mode = "22",
            pid = "1234",
            txHeader = "ZZ",
            byteCount = 2,
            formula = "A * 256 + B"
        )
        assertTrue(CustomPidValidator.validate(badHeader).isNotEmpty())
    }

    @Test
    fun customPidJsonCodec_roundTripsDefinitionsAccurately() {
        val original = listOf(
            CustomPidDefinition(
                id = "oil_temp",
                name = "Engine Oil Temp",
                mode = "01",
                pid = "5C",
                txHeader = null,
                byteCount = 1,
                unit = "C",
                formula = "A - 40"
            ),
            CustomPidDefinition(
                id = "trans_temp",
                name = "Transmission Temp",
                mode = "22",
                pid = "1E1C",
                txHeader = "7E1",
                byteCount = 2,
                unit = "C",
                formula = "((A * 256) + B) / 10 - 40"
            )
        )

        val json = CustomPidJsonCodec.export(original)
        val imported = CustomPidJsonCodec.import(json).getOrThrow()
        assertEquals(original, imported)

        assertTrue(CustomPidJsonCodec.import("""[{"id":"x","name":"Bad","pid":"05","formula":"E+1"}]""").isFailure)
        assertTrue(CustomPidJsonCodec.import("not json").isFailure)
    }

    // --- Reconnect Backoff Scheduling ---

    @Test
    fun reconnectBackoff_exponentialAndBounded() {
        val defaultBackoff = ReconnectBackoff()
        assertNull(defaultBackoff.nextDelayMs(0))
        assertEquals(1_000L, defaultBackoff.nextDelayMs(1))
        assertEquals(2_000L, defaultBackoff.nextDelayMs(2))
        assertEquals(4_000L, defaultBackoff.nextDelayMs(3))
        assertNull(defaultBackoff.nextDelayMs(4))

        val cappedBackoff = ReconnectBackoff(baseDelayMs = 1_000L, maxDelayMs = 8_000L, maxRetries = 5)
        assertEquals(8_000L, cappedBackoff.nextDelayMs(4))
        assertEquals(8_000L, cappedBackoff.nextDelayMs(5))
        assertNull(cappedBackoff.nextDelayMs(6))
    }

    // --- Threshold Evaluation ---

    @Test
    fun thresholdEvaluator_classifiesNormalWarningAndCritical() {
        val t = TelemetryThresholds()

        assertEquals(AlertLevel.NORMAL, ThresholdEvaluator.evaluateCoolant(90, t))
        assertEquals(AlertLevel.WARNING, ThresholdEvaluator.evaluateCoolant(96, t))
        assertEquals(AlertLevel.CRITICAL, ThresholdEvaluator.evaluateCoolant(103, t))
        assertEquals(AlertLevel.NORMAL, ThresholdEvaluator.evaluateCoolant(null, t))

        assertEquals(AlertLevel.NORMAL, ThresholdEvaluator.evaluateVoltage(13.8, t))
        assertEquals(AlertLevel.WARNING, ThresholdEvaluator.evaluateVoltage(12.1, t))
        assertEquals(AlertLevel.CRITICAL, ThresholdEvaluator.evaluateVoltage(11.4, t))
        assertEquals(AlertLevel.WARNING, ThresholdEvaluator.evaluateVoltage(14.9, t))
        assertEquals(AlertLevel.CRITICAL, ThresholdEvaluator.evaluateVoltage(15.4, t))

        assertEquals(AlertLevel.NORMAL, ThresholdEvaluator.evaluateEngineLoad(55.0, t))
        assertEquals(AlertLevel.WARNING, ThresholdEvaluator.evaluateEngineLoad(78.0, t))
        assertEquals(AlertLevel.CRITICAL, ThresholdEvaluator.evaluateEngineLoad(92.0, t))

        assertEquals(AlertLevel.NORMAL, ThresholdEvaluator.evaluateFuelTrim(-4.5, t))
        assertEquals(AlertLevel.WARNING, ThresholdEvaluator.evaluateFuelTrim(-11.2, t))
        assertEquals(AlertLevel.CRITICAL, ThresholdEvaluator.evaluateFuelTrim(19.5, t))

        assertEquals(
            AlertLevel.CRITICAL,
            ThresholdEvaluator.maxLevel(AlertLevel.NORMAL, AlertLevel.WARNING, AlertLevel.CRITICAL)
        )
    }
}
