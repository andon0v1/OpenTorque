package com.andon0v.opentorque.obd

import com.andon0v.opentorque.transport.BluetoothClassicTransport
import com.andon0v.opentorque.transport.BluetoothDeviceInfo
import com.andon0v.opentorque.transport.MockEcuTransport
import com.andon0v.opentorque.transport.ObdTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ElmSanitizationAndTransportTest {

    // --- Raw Response Sanitization ---

    @Test
    fun sanitizeResponse_stripsPromptLineEndingsSearchingAndEcho() {
        val raw = "01 0C\r\nSEARCHING...\r\n410C1AF8\r\n>TRAILING_NOISE"
        assertEquals("410C1AF8", ElmProtocol.sanitizeResponse(rawResponse = raw, command = "010C"))
    }

    @Test
    fun sanitizeResponse_handlesCrOnlyAndMixedCaseSearching() {
        val raw = "atz\r\rsearching...\rELM327 v1.5\r>"
        assertEquals("ELM327 v1.5", ElmProtocol.sanitizeResponse(rawResponse = raw, command = "ATZ"))
    }

    @Test
    fun sanitizeResponse_preservesDistinctMultiEcuLines() {
        val raw = "03\r\nSEARCHING...\r\n430203000420\r\n43010171\r\n>"
        val expected = "430203000420\n43010171"
        assertEquals(expected, ElmProtocol.sanitizeResponse(rawResponse = raw, command = "03"))
    }

    @Test
    fun sanitizeResponse_promptOnlyOrBlank_returnsEmptyString() {
        assertEquals("", ElmProtocol.sanitizeResponse("\r\n>\r\n", command = "010C"))
        assertEquals("", ElmProtocol.sanitizeResponse("   "))
    }

    // --- Transport Framing & State Handling ---

    @Test
    fun elmProtocol_withPreFramedTransport_allowsMissingPromptDelimiter() {
        runBlocking {
            val preFramedTransport = object : ObdTransport {
                override var isConnected: Boolean = true
                override val preservesPromptDelimiter: Boolean = false
                override val initializesOnConnect: Boolean = true
                override val adapterInfo: String = "ELM327 v2.1"

                override suspend fun connect() {
                    isConnected = true
                }

                override suspend fun sendCommand(command: String): String = "410C1AF8"

                override suspend fun disconnect() {
                    isConnected = false
                }
            }

            val protocol = ElmProtocol(preFramedTransport)
            assertEquals(1726.0, protocol.readRpm()!!, 0.001)
            assertTrue(preFramedTransport.initializesOnConnect)
            assertEquals("ELM327 v2.1", preFramedTransport.adapterInfo)
        }
    }

    @Test
    fun mockTransport_defaultsAndStateTransitions() {
        runBlocking {
            val mock = MockEcuTransport(simulatedDelayMs = 0L, connectDelayMs = 0L)
            assertFalse(mock.isConnected)
            assertTrue(mock.preservesPromptDelimiter)
            assertFalse(mock.initializesOnConnect)
            assertNull(mock.adapterInfo)

            mock.connect()
            assertTrue(mock.isConnected)
            // Idempotent connect
            mock.connect()
            assertTrue(mock.isConnected)

            // Clear faults then disconnect/reconnect: faults remain cleared until resetFaults()
            val protocol = ElmProtocol(mock)
            protocol.initialize()
            assertTrue(protocol.clearDtcs())
            assertFalse(mock.hasStoredFaults)

            mock.disconnect()
            assertFalse(mock.isConnected)

            mock.connect()
            protocol.initialize()
            assertTrue(protocol.readDtcs().isEmpty())

            mock.resetFaults()
            assertEquals(listOf("P0300", "P0420"), protocol.readDtcs().map { it.code })
            mock.disconnect()
        }
    }

    @Test(expected = IllegalStateException::class)
    fun mockTransport_sendWhileDisconnected_throwsIllegalStateException() {
        runBlocking {
            val mock = MockEcuTransport(simulatedDelayMs = 0L, connectDelayMs = 0L)
            mock.sendCommand("010C")
        }
    }

    @Test
    fun bluetoothConstantsAndDeviceInfo_matchSppSpec() {
        assertEquals(
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"),
            BluetoothClassicTransport.SPP_UUID
        )
        assertEquals(4_000L, BluetoothClassicTransport.DEFAULT_COMMAND_TIMEOUT_MS)

        val device = BluetoothDeviceInfo(name = "OBDII", address = "00:1D:A5:68:98:8B")
        assertEquals("OBDII", device.name)
        assertEquals("00:1D:A5:68:98:8B", device.address)
    }
}
