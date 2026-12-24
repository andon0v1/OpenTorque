package com.andon0v.opentorque.obd

import com.andon0v.opentorque.transport.MockEcuTransport
import com.andon0v.opentorque.ui.UnitConverter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class ElmLogBufferTest {

    @Test
    fun append_enforcesRollingMaxEntriesLimit() {
        val buffer = ElmLogBuffer(maxEntries = 3)
        buffer.append(ElmLogDirection.TX, "ATZ", timestampMillis = 1_000L)
        buffer.append(ElmLogDirection.RX, "ELM327", timestampMillis = 1_100L)
        buffer.append(ElmLogDirection.TX, "010C", timestampMillis = 1_200L)
        buffer.append(ElmLogDirection.RX, "410C1AF8", timestampMillis = 1_300L)

        val entries = buffer.snapshot()
        assertEquals(3, entries.size)
        assertEquals(listOf("ELM327", "010C", "410C1AF8"), entries.map { it.message })
    }

    @Test
    fun formatLine_andExport_includeDirectionAndHeader() {
        val entry = ElmLogEntry(
            timestampMillis = 0L,
            direction = ElmLogDirection.TX,
            message = "010C"
        )
        assertEquals("[00:00:00.000] TX >> 010C", entry.formatLine(ZoneOffset.UTC))

        val buffer = ElmLogBuffer(maxEntries = 200)
        buffer.append(ElmLogDirection.TX, "010C", timestampMillis = 0L)
        buffer.append(ElmLogDirection.RX, "410C1AF8", timestampMillis = 250L)

        val exported = buffer.formatExport(header = "OpenTorque Test Header")
        assertTrue(exported.startsWith("OpenTorque Test Header"))
        assertTrue(exported.contains("TX >> 010C"))
        assertTrue(exported.contains("RX << 410C1AF8"))

        buffer.clear()
        assertTrue(buffer.snapshot().isEmpty())
    }

    @Test
    fun elmProtocol_emitsTxAndRxLogEntries() = runBlocking {
        val recorded = mutableListOf<Pair<ElmLogDirection, String>>()
        val mock = MockEcuTransport(simulatedDelayMs = 0L, connectDelayMs = 0L)
        mock.connect()

        val protocol = ElmProtocol(mock) { direction, message ->
            recorded.add(direction to message)
        }
        protocol.readRpm()

        assertEquals(2, recorded.size)
        assertEquals(ElmLogDirection.TX to "010C", recorded[0])
        assertEquals(ElmLogDirection.RX, recorded[1].first)
        assertTrue(recorded[1].second.startsWith("41 0C") || recorded[1].second.startsWith("410C"))
        mock.disconnect()
    }

    @Test
    fun unitConverter_metricToImperial_convertsAccurately() {
        assertEquals(0, UnitConverter.kmhToMph(0))
        assertEquals(62, UnitConverter.kmhToMph(100))
        assertEquals(32, UnitConverter.celsiusToFahrenheit(0))
        assertEquals(194, UnitConverter.celsiusToFahrenheit(90))
        assertEquals(212, UnitConverter.celsiusToFahrenheit(100))
    }
}
