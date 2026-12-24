package com.andon0v.opentorque.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PidDecoderTest {

    // --- Engine RPM (PID 010C): ((A * 256) + B) / 4.0 ---

    @Test
    fun decodeRpm_compactResponse_returnsExpectedValue() {
        // 0x1AF8 = 6904 -> 6904 / 4 = 1726.0 RPM
        assertEquals(1726.0, PidDecoder.decodeRpm("410C1AF8\r\n>")!!, 0.001)
    }

    @Test
    fun decodeRpm_spacedLowercaseWithEchoAndSearching_returnsExpectedValue() {
        val raw = "010C\r\nSEARCHING...\r\n41 0c 0b b8\r\n>"
        // 0x0BB8 = 3000 -> 3000 / 4 = 750.0 RPM
        assertEquals(750.0, PidDecoder.decodeRpm(raw)!!, 0.001)
    }

    @Test
    fun decodeRpm_boundaryValues_zeroAndMax() {
        assertEquals(0.0, PidDecoder.decodeRpm("410C0000")!!, 0.001)
        // 0xFFFF = 65535 -> 65535 / 4 = 16383.75 RPM
        assertEquals(16383.75, PidDecoder.decodeRpm("410CFFFF")!!, 0.001)
    }

    @Test
    fun decodeRpm_fractionalValue_preserved() {
        // 0x0FA1 = 4001 -> 4001 / 4 = 1000.25 RPM
        assertEquals(1000.25, PidDecoder.decodeRpm("410C0FA1")!!, 0.001)
    }

    @Test
    fun decodeRpm_errorsAndMalformedInputs_returnNull() {
        assertNull(PidDecoder.decodeRpm("NO DATA\r\n>"))
        assertNull(PidDecoder.decodeRpm("UNABLE TO CONNECT\r\n>"))
        assertNull(PidDecoder.decodeRpm("?\r\n>"))
        assertNull(PidDecoder.decodeRpm("410C1A"))          // missing byte B
        assertNull(PidDecoder.decodeRpm("410D1AF8"))        // wrong PID
        assertNull(PidDecoder.decodeRpm("410CZZZZ"))        // invalid hex
        assertNull(PidDecoder.decodeRpm("410C1AF"))         // odd hex length
        assertNull(PidDecoder.decodeRpm(""))
    }

    // --- Vehicle Speed (PID 010D): A ---

    @Test
    fun decodeSpeedKmh_validResponses_returnExpectedValue() {
        assertEquals(0, PidDecoder.decodeSpeedKmh("410D00\r\n>"))
        assertEquals(60, PidDecoder.decodeSpeedKmh("41 0D 3C\r\n>"))
        assertEquals(100, PidDecoder.decodeSpeedKmh("410d64"))
        assertEquals(255, PidDecoder.decodeSpeedKmh("410DFF"))
    }

    @Test
    fun decodeSpeedKmh_withEchoAndSearching_returnsExpectedValue() {
        val raw = "010D\rSEARCHING...\r41 0D 50\r>"
        assertEquals(80, PidDecoder.decodeSpeedKmh(raw))
    }

    @Test
    fun decodeSpeedKmh_errorsAndMalformedInputs_returnNull() {
        assertNull(PidDecoder.decodeSpeedKmh("NO DATA"))
        assertNull(PidDecoder.decodeSpeedKmh("ERROR"))
        assertNull(PidDecoder.decodeSpeedKmh("410D"))
        assertNull(PidDecoder.decodeSpeedKmh("410C50"))
        assertNull(PidDecoder.decodeSpeedKmh("410DGG"))
    }

    // --- Coolant Temperature (PID 0105): A - 40 ---

    @Test
    fun decodeCoolantTempC_boundaryAndOperatingValues_returnExpectedValue() {
        assertEquals(-40, PidDecoder.decodeCoolantTempC("410500"))
        assertEquals(0, PidDecoder.decodeCoolantTempC("410528"))
        assertEquals(90, PidDecoder.decodeCoolantTempC("41 05 82\r\n>"))
        assertEquals(215, PidDecoder.decodeCoolantTempC("4105FF\r\n>"))
    }

    @Test
    fun decodeCoolantTempC_errorsAndMalformedInputs_returnNull() {
        assertNull(PidDecoder.decodeCoolantTempC("NO DATA\r\n>"))
        assertNull(PidDecoder.decodeCoolantTempC("CAN ERROR\r\n>"))
        assertNull(PidDecoder.decodeCoolantTempC("4105"))
        assertNull(PidDecoder.decodeCoolantTempC("410C82"))
        assertNull(PidDecoder.decodeCoolantTempC("4105XX"))
    }
}
