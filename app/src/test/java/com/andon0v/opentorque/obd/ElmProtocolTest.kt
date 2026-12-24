package com.andon0v.opentorque.obd

import com.andon0v.opentorque.transport.MockEcuTransport
import com.andon0v.opentorque.transport.ObdTransport
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ElmProtocolTest {

    @Test
    fun initialize_sendsRequiredElmSequenceInOrder() = runBlocking {
        val recordedCommands = mutableListOf<String>()
        val recordingTransport = object : ObdTransport {
            override var isConnected: Boolean = true
            override suspend fun connect() { isConnected = true }
            override suspend fun disconnect() { isConnected = false }
            override suspend fun sendCommand(command: String): String {
                recordedCommands.add(command)
                return if (command == "ATZ") "\r\nELM327 v1.5\r\n>" else "OK\r\n>"
            }
        }

        val protocol = ElmProtocol(recordingTransport)
        val responses = protocol.initialize()

        assertEquals(listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0"), recordedCommands)
        assertEquals("ELM327 v1.5", responses.first())
        assertTrue(responses.drop(1).all { it == "OK" })
    }

    @Test(expected = ElmProtocolException::class)
    fun sendRawCommand_missingPromptTerminator_throwsException() {
        runBlocking {
            val brokenTransport = object : ObdTransport {
                override var isConnected: Boolean = true
                override suspend fun connect() {}
                override suspend fun disconnect() {}
                override suspend fun sendCommand(command: String): String = "410C1AF8"
            }

            val protocol = ElmProtocol(brokenTransport)
            protocol.readRpm()
        }
    }

    @Test
    fun mockEcuFullFlow_initLivePidsReadClearAndResetDtcs() = runBlocking {
        val mock = MockEcuTransport(simulatedDelayMs = 0L, connectDelayMs = 0L)
        val protocol = ElmProtocol(mock)

        mock.connect()
        val initResponses = protocol.initialize()
        assertEquals(6, initResponses.size)
        assertTrue(initResponses[0].contains("ELM327"))

        // Read live telemetry across multiple ticks
        val rpm1 = protocol.readRpm()
        val speed1 = protocol.readSpeedKmh()
        val coolant1 = protocol.readCoolantTempC()
        assertNotNull(rpm1)
        assertNotNull(speed1)
        assertNotNull(coolant1)
        assertTrue("RPM out of expected range: $rpm1", rpm1!! in 700.0..6500.0)
        assertTrue("Speed out of expected range: $speed1", speed1!! in 0..140)
        assertTrue("Coolant temp out of expected range: $coolant1", coolant1!! in 65..108)

        val rpm2 = protocol.readRpm()
        assertNotNull(rpm2)
        assertTrue("Expected simulated RPM to fluctuate ($rpm1 vs $rpm2)", rpm1 != rpm2)

        // Read initial DTCs
        val initialDtcs = protocol.readDtcs()
        assertEquals(listOf("P0300", "P0420"), initialDtcs.map { it.code })

        // Clear DTCs (Mode 04)
        assertTrue(protocol.clearDtcs())
        assertFalse(mock.hasStoredFaults)
        assertTrue(protocol.readDtcs().isEmpty())

        // Reset restores simulated faults
        mock.resetFaults()
        assertTrue(mock.hasStoredFaults)
        assertEquals(listOf("P0300", "P0420"), protocol.readDtcs().map { it.code })

        mock.disconnect()
    }

    @Test
    fun sendRawCommand_concurrentCalls_areSerializedByMutex() = runBlocking {
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val slowTransport = object : ObdTransport {
            override var isConnected: Boolean = true
            override suspend fun connect() {}
            override suspend fun disconnect() {}
            override suspend fun sendCommand(command: String): String {
                val active = inFlight.incrementAndGet()
                maxInFlight.updateAndGet { prev -> maxOf(prev, active) }
                delay(15)
                inFlight.decrementAndGet()
                return "410C1AF8\r\n>"
            }
        }

        val protocol = ElmProtocol(slowTransport)
        val results = (1..6).map {
            async { protocol.readRpm() }
        }.awaitAll()

        assertEquals(1, maxInFlight.get())
        assertTrue(results.all { it == 1726.0 })
    }
}
