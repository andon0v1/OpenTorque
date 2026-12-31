package com.andon0v.opentorque

import com.andon0v.opentorque.obd.ElmProtocolException
import com.andon0v.opentorque.obd.PerformanceTimerEngine
import com.andon0v.opentorque.obd.SpeedUnit
import com.andon0v.opentorque.obd.TimerState
import com.andon0v.opentorque.service.TelemetrySessionCoordinator
import com.andon0v.opentorque.transport.SerialBytePort
import com.andon0v.opentorque.transport.SerialElmSession
import com.andon0v.opentorque.transport.UsbBaudRateOption
import com.andon0v.opentorque.transport.WifiTcpTransport
import com.andon0v.opentorque.ui.AppPreferences
import com.andon0v.opentorque.ui.MetricRange
import com.andon0v.opentorque.ui.TelemetryPeaks
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class Release090TransportsAndTimersTest {

    // -------------------------------------------------------------------------
    // 1. PerformanceTimerEngine Tests
    // -------------------------------------------------------------------------

    @Test
    fun performanceTimer_armsAfterOneSecondStationary_andInterpolatesZeroToSixtyAndHundred() {
        val engine = PerformanceTimerEngine(SpeedUnit.KMH)

        // Not stationary long enough yet (500ms < 1000ms)
        assertEquals(TimerState.IDLE, engine.update(elapsedMs = 1_000L, speedKmh = 0.0).zeroToTargetState)
        assertEquals(TimerState.IDLE, engine.update(elapsedMs = 1_500L, speedKmh = 0.4).zeroToTargetState)

        // Held <= 0.5 km/h for >= 1000ms -> READY
        val armed = engine.update(elapsedMs = 2_000L, speedKmh = 0.0)
        assertEquals(TimerState.READY, armed.zeroToTargetState)

        // Launch crossing 1.0 km/h linearly between (2000ms, 0.0) and (2100ms, 2.0) -> start at 2050ms
        val launch = engine.update(elapsedMs = 2_100L, speedKmh = 2.0, rpm = 2800.0, boostBar = 0.35)
        assertEquals(TimerState.RUNNING, launch.zeroToTargetState)

        // 60 km/h crossing linearly between (5000ms, 50.0) and (6000ms, 70.0) -> split at 5500ms => 3.45s
        engine.update(elapsedMs = 5_000L, speedKmh = 50.0, rpm = 5100.0, boostBar = 0.72)
        val afterSplit = engine.update(elapsedMs = 6_000L, speedKmh = 70.0, rpm = 5600.0, boostBar = 0.85)
        assertEquals(TimerState.RUNNING, afterSplit.zeroToTargetState)
        assertEquals(3.45, afterSplit.zeroToTargetSplitSeconds!!, 0.01)

        // 100 km/h crossing linearly between (8000ms, 90.0) and (9000ms, 110.0) -> finish at 8500ms => 6.45s
        engine.update(elapsedMs = 8_000L, speedKmh = 90.0, rpm = 6200.0, boostBar = 0.90)
        val done = engine.update(elapsedMs = 9_000L, speedKmh = 110.0, rpm = 6400.0, boostBar = 0.92)

        assertEquals(TimerState.COMPLETED, done.zeroToTargetState)
        val result = requireNotNull(done.lastZeroToTarget)
        assertEquals(6.45, result.elapsedSeconds, 0.01)
        assertEquals(3.45, result.split60KmhSeconds!!, 0.01)
        assertEquals(6400.0, result.peakRpm!!, 0.1)
        assertEquals(0.92, result.peakBoostBar!!, 0.001)
        assertEquals(result, done.bestZeroToTarget)
    }

    @Test
    fun performanceTimer_mphModeUses96Point56KmhTargetForZeroToSixtyMph() {
        val engine = PerformanceTimerEngine(SpeedUnit.MPH)
        engine.update(elapsedMs = 0L, speedKmh = 0.0)
        assertEquals(TimerState.READY, engine.update(elapsedMs = 1_000L, speedKmh = 0.0).zeroToTargetState)

        // Start at 1050ms (0 -> 2 km/h over 100ms)
        engine.update(elapsedMs = 1_100L, speedKmh = 2.0)
        // Cross 96.56 km/h between (6000ms, 90.0) and (7000ms, 100.0) => t = 6656ms => 5.606s
        engine.update(elapsedMs = 6_000L, speedKmh = 90.0)
        val done = engine.update(elapsedMs = 7_000L, speedKmh = 100.0)

        assertEquals(TimerState.COMPLETED, done.zeroToTargetState)
        assertEquals("0–60 mph", done.zeroToTargetLabel)
        assertEquals(5.606, done.lastZeroToTarget!!.elapsedSeconds, 0.01)
    }

    @Test
    fun performanceTimer_rollOn80To120_interpolatesAndTracksBestRun() {
        val engine = PerformanceTimerEngine(SpeedUnit.KMH)

        // Arm below 78 km/h
        assertEquals(TimerState.READY, engine.update(elapsedMs = 1_000L, speedKmh = 70.0).rollOnState)

        // Cross 80 km/h between (2000ms, 75.0) and (3000ms, 85.0) -> start at 2500ms
        engine.update(elapsedMs = 2_000L, speedKmh = 75.0)
        val running = engine.update(elapsedMs = 3_000L, speedKmh = 85.0, rpm = 4100.0, boostBar = 0.60)
        assertEquals(TimerState.RUNNING, running.rollOnState)

        // Cross 120 km/h between (7000ms, 115.0) and (8000ms, 125.0) -> finish at 7500ms => 5.00s
        engine.update(elapsedMs = 7_000L, speedKmh = 115.0, rpm = 5400.0, boostBar = 0.88)
        val run1 = engine.update(elapsedMs = 8_000L, speedKmh = 125.0, rpm = 5800.0, boostBar = 0.91)
        assertEquals(TimerState.COMPLETED, run1.rollOnState)
        assertEquals(5.00, run1.lastRollOn!!.elapsedSeconds, 0.01)
        assertEquals(5.00, run1.bestRollOn!!.elapsedSeconds, 0.01)

        // Drop below 78 km/h to re-arm and do a faster 4.00s run
        assertEquals(TimerState.READY, engine.update(elapsedMs = 10_000L, speedKmh = 70.0).rollOnState)
        engine.update(elapsedMs = 11_000L, speedKmh = 80.0)
        val run2 = engine.update(elapsedMs = 15_000L, speedKmh = 120.0)
        assertEquals(4.00, run2.lastRollOn!!.elapsedSeconds, 0.01)
        assertEquals(4.00, run2.bestRollOn!!.elapsedSeconds, 0.01)

        // Reset clears bests and states
        val reset = engine.reset()
        assertEquals(TimerState.IDLE, reset.rollOnState)
        assertNull(reset.bestRollOn)
        assertNull(reset.bestZeroToTarget)
    }

    @Test
    fun performanceTimer_abortsOnDecelerationAndTimeouts() {
        val engine = PerformanceTimerEngine(SpeedUnit.KMH)

        // Arm and launch 0-100
        engine.update(elapsedMs = 0L, speedKmh = 0.0)
        engine.update(elapsedMs = 1_000L, speedKmh = 0.0)
        engine.update(elapsedMs = 1_200L, speedKmh = 15.0)
        engine.update(elapsedMs = 3_000L, speedKmh = 65.0)

        // Significant deceleration (> 5 km/h drop) aborts 0-100
        val abortedDecel = engine.update(elapsedMs = 3_500L, speedKmh = 55.0)
        assertEquals(TimerState.ABORTED, abortedDecel.zeroToTargetState)

        // Roll-on abort when dropping < 78 km/h
        engine.update(elapsedMs = 5_000L, speedKmh = 70.0)
        engine.update(elapsedMs = 6_000L, speedKmh = 85.0)
        val abortedRoll = engine.update(elapsedMs = 7_000L, speedKmh = 75.0)
        assertEquals(TimerState.ABORTED, abortedRoll.rollOnState)

        // Timeout > 35s on 0-100
        engine.reset()
        engine.update(elapsedMs = 0L, speedKmh = 0.0)
        engine.update(elapsedMs = 1_000L, speedKmh = 0.0)
        engine.update(elapsedMs = 1_100L, speedKmh = 5.0)
        val abortedTimeout = engine.update(elapsedMs = 37_000L, speedKmh = 50.0)
        assertEquals(TimerState.ABORTED, abortedTimeout.zeroToTargetState)
    }

    // -------------------------------------------------------------------------
    // 2. WifiTcpTransport Loopback Socket Tests
    // -------------------------------------------------------------------------

    @Test
    fun wifiTcpTransport_connectsFramesResponsesHonorsTimeoutAndDisconnects() = runBlocking {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(start = true) {
            try {
                server.accept().use { client ->
                    val input = client.getInputStream()
                    val output = client.getOutputStream()
                    // Write stale pre-handshake garbage that should be drained before ATZ
                    output.write("STALE_BOOT\r".toByteArray(Charsets.US_ASCII))
                    output.flush()

                    val cmdBuf = ByteArrayOutputStream()
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        if (b == '\r'.code || b == '\n'.code) {
                            val cmd = cmdBuf.toString(Charsets.US_ASCII.name()).trim()
                            cmdBuf.reset()
                            if (cmd.isEmpty()) continue
                            val replyBytes: ByteArray? = when (cmd) {
                                "ATZ" -> byteArrayOf(0xFF.toByte(), 0x00) + " ELM327 v2.1 WiFi\r\r>".toByteArray(Charsets.US_ASCII)
                                "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0" -> "OK\r\r>".toByteArray(Charsets.US_ASCII)
                                "010C" -> "41 0C 1A F8\r\r>".toByteArray(Charsets.US_ASCII)
                                "TIMEOUT_CMD" -> null // Do not reply to exercise socket timeout
                                else -> "NO DATA\r\r>".toByteArray(Charsets.US_ASCII)
                            }
                            if (replyBytes != null) {
                                output.write(replyBytes)
                                output.flush()
                            }
                        } else {
                            cmdBuf.write(b)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        val transport = WifiTcpTransport(
            host = "127.0.0.1",
            port = server.localPort,
            connectTimeoutMs = 2_000,
            commandTimeoutMs = 1_500L,
            closeCooldownMs = 0L,
            atzSettleDelayMs = 0L,
            preHandshakeDrainDelayMs = 30L
        )

        try {
            transport.connect()
            assertTrue(transport.isConnected)
            assertEquals("ELM327 v2.1 WiFi", transport.adapterInfo)

            val rpmResp = transport.sendCommand("010C")
            assertEquals("41 0C 1A F8", rpmResp)

            try {
                transport.sendCommand("TIMEOUT_CMD", timeoutMs = 250L)
                fail("Expected ElmProtocolException on socket read timeout")
            } catch (_: ElmProtocolException) {
                // Expected
            }
        } finally {
            transport.disconnect()
            assertFalse(transport.isConnected)
            assertNull(transport.adapterInfo)
            server.close()
            serverThread.join(1_000L)
        }
    }

    // -------------------------------------------------------------------------
    // 3. USB Serial Framing & Auto-Baud Fallback Tests (Pure SerialBytePort)
    // -------------------------------------------------------------------------

    @Test
    fun usbSerialSession_autoBaudFallsBackFrom115200To38400_andConfigures8N1DtrRts() = runBlocking {
        val fakePort = FakeSerialBytePort(responsiveBaudRate = 38_400)
        val session = SerialElmSession(
            portFactory = { fakePort },
            baudRateOption = UsbBaudRateOption.AUTO,
            commandTimeoutMs = 800L,
            autoBaudProbeTimeoutMs = 150L,
            atzSettleDelayMs = 0L
        )

        session.connect()
        assertTrue(session.isConnected)
        assertEquals(38_400, session.negotiatedBaudRate)
        assertEquals(listOf(115_200, 38_400), fakePort.configuredBaudHistory)
        assertEquals(SerialBytePort.DATA_BITS_8, fakePort.lastDataBits)
        assertEquals(SerialBytePort.STOP_BITS_1, fakePort.lastStopBits)
        assertEquals(SerialBytePort.PARITY_NONE, fakePort.lastParity)
        assertTrue(fakePort.dtrAsserted)
        assertTrue(fakePort.rtsAsserted)
        assertEquals("ELM327 v1.5 USB @ 38400bps", session.adapterInfo)

        assertEquals("41 0C 0B B8", session.sendCommand("010C"))

        try {
            session.sendCommand("HANG", timeoutMs = 180L)
            fail("Expected ElmProtocolException when USB serial adapter does not return '>'")
        } catch (_: ElmProtocolException) {
            // Expected
        }

        session.disconnect()
        assertFalse(session.isConnected)
        assertTrue(fakePort.closed)
    }

    @Test
    fun usbSerialSession_autoBaudLocks115200WhenPrimaryResponds() = runBlocking {
        val fakePort = FakeSerialBytePort(responsiveBaudRate = 115_200)
        val session = SerialElmSession(
            portFactory = { fakePort },
            baudRateOption = UsbBaudRateOption.AUTO,
            commandTimeoutMs = 800L,
            autoBaudProbeTimeoutMs = 200L,
            atzSettleDelayMs = 0L
        )

        session.connect()
        assertTrue(session.isConnected)
        assertEquals(115_200, session.negotiatedBaudRate)
        assertEquals(listOf(115_200), fakePort.configuredBaudHistory)
        assertEquals("ELM327 v1.5 USB @ 115200bps", session.adapterInfo)

        session.disconnect()
        assertTrue(fakePort.closed)
    }

    // -------------------------------------------------------------------------
    // 4. Peak-Hold Tracking & Shift Threshold Tests
    // -------------------------------------------------------------------------

    @Test
    fun peakHoldAndShiftThreshold_recordResetAndClampCleanly() {
        var peaks = TelemetryPeaks()
        peaks = peaks.copy(
            rpm = peaks.rpm.record(900.0).record(6100.0).record(3200.0),
            boostBar = peaks.boostBar.record(-0.60).record(0.85).record(0.20)
        )
        assertEquals(900.0, peaks.rpm.min!!, 0.01)
        assertEquals(6100.0, peaks.rpm.max!!, 0.01)
        assertEquals(-0.60, peaks.boostBar.min!!, 0.001)
        assertEquals(0.85, peaks.boostBar.max!!, 0.001)

        // Reset via MetricRange() / coordinator.resetPeaks()
        val coordinator = TelemetrySessionCoordinator()
        coordinator.setShiftLightEnabled(true)
        coordinator.setShiftRpmThreshold(99999)
        assertTrue(coordinator.uiState.value.shiftLightEnabled)
        assertEquals(AppPreferences.MAX_SHIFT_RPM_THRESHOLD, coordinator.uiState.value.shiftRpmThreshold)

        coordinator.setShiftRpmThreshold(1000)
        assertEquals(AppPreferences.MIN_SHIFT_RPM_THRESHOLD, coordinator.uiState.value.shiftRpmThreshold)

        coordinator.resetPeaks()
        assertNull(coordinator.uiState.value.peaks.rpm.max)
        assertNull(coordinator.uiState.value.peaks.boostBar.max)
        assertEquals(MetricRange(), coordinator.uiState.value.peaks.speedKmh)
    }

    private class FakeSerialBytePort(
        private val responsiveBaudRate: Int
    ) : SerialBytePort {
        var opened = false
        var closed = false
        var dtrAsserted = false
        var rtsAsserted = false
        var lastDataBits = 0
        var lastStopBits = 0
        var lastParity = -1
        private var currentBaudRate = 0
        val configuredBaudHistory = mutableListOf<Int>()
        private val rxQueue = ArrayBlockingQueue<ByteArray>(32)

        override fun open() {
            opened = true
        }

        override fun setParameters(baudRate: Int, dataBits: Int, stopBits: Int, parity: Int) {
            currentBaudRate = baudRate
            lastDataBits = dataBits
            lastStopBits = stopBits
            lastParity = parity
            configuredBaudHistory += baudRate
        }

        override fun setDtr(value: Boolean) {
            dtrAsserted = value
        }

        override fun setRts(value: Boolean) {
            rtsAsserted = value
        }

        override fun write(data: ByteArray, timeoutMs: Int) {
            val cmd = String(data, Charsets.US_ASCII).trim()
            if (currentBaudRate != responsiveBaudRate) {
                return // Wrong baud rate -> silence (triggers timeout fallback)
            }
            val reply = when (cmd) {
                "ATI", "ATZ" -> "ELM327 v1.5 USB\r\r>"
                "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0" -> "OK\r\r>"
                "010C" -> "41 0C 0B B8\r\r>"
                "HANG" -> null
                else -> "NO DATA\r\r>"
            }
            if (reply != null) {
                rxQueue.offer(reply.toByteArray(Charsets.US_ASCII))
            }
        }

        override fun read(dest: ByteArray, timeoutMs: Int): Int {
            val chunk = rxQueue.poll(timeoutMs.toLong(), TimeUnit.MILLISECONDS) ?: return 0
            val copyLen = minOf(chunk.size, dest.size)
            System.arraycopy(chunk, 0, dest, 0, copyLen)
            return copyLen
        }

        override fun purgeBuffers() {
            rxQueue.clear()
        }

        override fun close() {
            closed = true
            rxQueue.clear()
        }
    }
}
