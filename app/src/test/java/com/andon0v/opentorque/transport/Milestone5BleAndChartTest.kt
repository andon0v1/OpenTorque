package com.andon0v.opentorque.transport

import com.andon0v.opentorque.obd.ElmProtocol
import com.andon0v.opentorque.ui.TelemetryRingBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class Milestone5BleAndChartTest {

    // --- BLE Chunk Reassembly ---

    @Test
    fun reassembler_fragmentedByteChunks_reassemblesUntilPromptAndResets() {
        val reassembler = BleResponseReassembler()

        assertNull(reassembler.appendChunk("010C\r\n".toByteArray(Charsets.US_ASCII)))
        assertNull(reassembler.appendChunk("410C".toByteArray(Charsets.US_ASCII)))
        assertNull(reassembler.appendChunk("1AF8\r".toByteArray(Charsets.US_ASCII)))
        val complete = reassembler.appendChunk("\n>".toByteArray(Charsets.US_ASCII))

        assertEquals("010C\r\n410C1AF8\r\n>", complete)
        assertEquals("410C1AF8", ElmProtocol.sanitizeResponse(complete!!, "010C"))
        assertEquals(0, reassembler.currentBufferedLength())

        // Subsequent command starts fresh
        assertNull(reassembler.appendChunk("410D".toByteArray(Charsets.US_ASCII)))
        assertEquals("410D50\r\n>", reassembler.appendChunk("50\r\n>".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun reassembler_emptyChunksTrailingNoiseAndReset() {
        val reassembler = BleResponseReassembler()
        assertNull(reassembler.appendChunk(ByteArray(0)))
        assertNull(reassembler.appendChunk("PARTIAL"))
        assertTrue(reassembler.currentBufferedLength() > 0)

        reassembler.reset()
        assertEquals(0, reassembler.currentBufferedLength())

        val complete = reassembler.appendChunk("OK\r\n>EXTRA")
        assertEquals("OK\r\n>", complete)
        assertEquals(0, reassembler.currentBufferedLength())
    }

    @Test(expected = IllegalStateException::class)
    fun reassembler_overflowWithoutPrompt_throwsAndClears() {
        val reassembler = BleResponseReassembler(maxBufferBytes = 10)
        reassembler.appendChunk("12345678901")
    }

    // --- BLE GATT Profile Selection ---

    @Test
    fun selectProfile_matchesFff0AndBidirectionalFff1Variant() {
        val fff0Standard = listOf(
            DiscoveredService(
                uuid = BleGattProfiles.PROFILE_FFF0.serviceUuid,
                characteristics = listOf(
                    DiscoveredCharacteristic(
                        uuid = BleGattProfiles.PROFILE_FFF0.notifyUuid,
                        canNotifyOrIndicate = true,
                        canWrite = false
                    ),
                    DiscoveredCharacteristic(
                        uuid = BleGattProfiles.PROFILE_FFF0.writeUuid,
                        canNotifyOrIndicate = false,
                        canWrite = true
                    )
                )
            )
        )
        val matched = BleGattProfiles.selectProfile(fff0Standard)
        assertNotNull(matched)
        assertEquals(BleGattProfiles.PROFILE_FFF0, matched)

        // Single-characteristic bidirectional FFF1 clone
        val fff1Single = listOf(
            DiscoveredService(
                uuid = BleGattProfiles.PROFILE_FFF0.serviceUuid,
                characteristics = listOf(
                    DiscoveredCharacteristic(
                        uuid = BleGattProfiles.PROFILE_FFF0.notifyUuid,
                        canNotifyOrIndicate = true,
                        canWrite = true
                    )
                )
            )
        )
        val matchedSingle = BleGattProfiles.selectProfile(fff1Single)
        assertNotNull(matchedSingle)
        assertEquals(BleGattProfiles.PROFILE_FFF0.notifyUuid, matchedSingle!!.notifyUuid)
        assertEquals(BleGattProfiles.PROFILE_FFF0.notifyUuid, matchedSingle.writeUuid)
    }

    @Test
    fun selectProfile_matchesFfe0And18f0AndNordicUart() {
        val ffe0 = listOf(
            DiscoveredService(
                uuid = BleGattProfiles.PROFILE_FFE0.serviceUuid,
                characteristics = listOf(
                    DiscoveredCharacteristic(
                        uuid = BleGattProfiles.PROFILE_FFE0.notifyUuid,
                        canNotifyOrIndicate = true,
                        canWrite = true
                    )
                )
            )
        )
        assertEquals(BleGattProfiles.PROFILE_FFE0, BleGattProfiles.selectProfile(ffe0))

        val nordic = listOf(
            DiscoveredService(
                uuid = BleGattProfiles.PROFILE_NORDIC_UART.serviceUuid,
                characteristics = listOf(
                    DiscoveredCharacteristic(
                        uuid = BleGattProfiles.PROFILE_NORDIC_UART.notifyUuid,
                        canNotifyOrIndicate = true,
                        canWrite = false
                    ),
                    DiscoveredCharacteristic(
                        uuid = BleGattProfiles.PROFILE_NORDIC_UART.writeUuid,
                        canNotifyOrIndicate = false,
                        canWrite = true
                    )
                )
            )
        )
        assertEquals(BleGattProfiles.PROFILE_NORDIC_UART, BleGattProfiles.selectProfile(nordic))
    }

    @Test
    fun selectProfile_dynamicFallbackIgnoresStandardSigServices() {
        val customServiceUuid = UUID.fromString("12345678-0000-1000-8000-00805F9B34FB")
        val customNotify = UUID.fromString("12345679-0000-1000-8000-00805F9B34FB")
        val customWrite = UUID.fromString("1234567A-0000-1000-8000-00805F9B34FB")

        val services = listOf(
            // Standard Generic Access (must be ignored)
            DiscoveredService(
                uuid = UUID.fromString("00001800-0000-1000-8000-00805F9B34FB"),
                characteristics = listOf(
                    DiscoveredCharacteristic(UUID.randomUUID(), canNotifyOrIndicate = true, canWrite = true)
                )
            ),
            // Custom vendor UART service
            DiscoveredService(
                uuid = customServiceUuid,
                characteristics = listOf(
                    DiscoveredCharacteristic(customNotify, canNotifyOrIndicate = true, canWrite = false),
                    DiscoveredCharacteristic(customWrite, canNotifyOrIndicate = false, canWrite = true)
                )
            )
        )

        val selected = BleGattProfiles.selectProfile(services)
        assertNotNull(selected)
        assertEquals(customServiceUuid, selected!!.serviceUuid)
        assertEquals(customNotify, selected.notifyUuid)
        assertEquals(customWrite, selected.writeUuid)
    }

    @Test
    fun selectProfile_noCompatibleService_returnsNull() {
        val onlyStandard = listOf(
            DiscoveredService(
                uuid = UUID.fromString("0000180A-0000-1000-8000-00805F9B34FB"),
                characteristics = listOf(
                    DiscoveredCharacteristic(UUID.randomUUID(), canNotifyOrIndicate = true, canWrite = true)
                )
            )
        )
        assertNull(BleGattProfiles.selectProfile(onlyStandard))
    }

    // --- Bounded Telemetry Ring Buffer ---

    @Test
    fun ringBuffer_enforcesBoundedCapacityAndClears() {
        val buffer = TelemetryRingBuffer(capacity = 4)
        buffer.push(10f)
        buffer.push(20f)
        buffer.push(30f)
        buffer.push(40f)
        assertEquals(listOf(10f, 20f, 30f, 40f), buffer.snapshot())

        buffer.push(50f)
        buffer.push(60f)
        assertEquals(4, buffer.size())
        assertEquals(listOf(30f, 40f, 50f, 60f), buffer.snapshot())

        assertTrue(buffer.clear().isEmpty())
        assertEquals(0, buffer.size())
    }

    @Test(expected = IllegalArgumentException::class)
    fun ringBuffer_zeroCapacity_throws() {
        TelemetryRingBuffer(capacity = 0)
    }
}
