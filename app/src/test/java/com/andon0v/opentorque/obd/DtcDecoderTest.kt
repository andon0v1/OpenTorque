package com.andon0v.opentorque.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DtcDecoderTest {

    @Test
    fun decodePair_allCategories_decodeAccurately() {
        val p0300 = DtcDecoder.decodePair(0x03, 0x00)!!
        assertEquals("P0300", p0300.code)
        assertEquals(DtcCategory.POWERTRAIN, p0300.category)
        assertTrue(p0300.isKnown)
        assertEquals("Random/Multiple Cylinder Misfire Detected", p0300.description)

        val p0420 = DtcDecoder.decodePair(0x04, 0x20)!!
        assertEquals("P0420", p0420.code)
        assertEquals(DtcCategory.POWERTRAIN, p0420.category)
        assertTrue(p0420.isKnown)
        assertEquals("Catalyst System Efficiency Below Threshold (Bank 1)", p0420.description)

        val c0035 = DtcDecoder.decodePair(0x40, 0x35)!!
        assertEquals("C0035", c0035.code)
        assertEquals(DtcCategory.CHASSIS, c0035.category)
        assertTrue(c0035.isKnown)

        val b0001 = DtcDecoder.decodePair(0x80, 0x01)!!
        assertEquals("B0001", b0001.code)
        assertEquals(DtcCategory.BODY, b0001.category)
        assertTrue(b0001.isKnown)

        val u0100 = DtcDecoder.decodePair(0xC1, 0x00)!!
        assertEquals("U0100", u0100.code)
        assertEquals(DtcCategory.NETWORK, u0100.category)
        assertTrue(u0100.isKnown)
    }

    @Test
    fun decodePair_hexDigitsAndUnknownCode_handledProperly() {
        // 0b00_01_1010 = 0x1A -> P1A, 0x2F -> 2F => P1A2F
        val custom = DtcDecoder.decodePair(0x1A, 0x2F)!!
        assertEquals("P1A2F", custom.code)
        assertEquals(DtcCategory.POWERTRAIN, custom.category)
        assertFalse(custom.isKnown)
        assertEquals("Unknown Powertrain Trouble Code", custom.description)
    }

    @Test
    fun decodePair_zeroPadding_returnsNull() {
        assertNull(DtcDecoder.decodePair(0x00, 0x00))
    }

    @Test
    fun decodeResponse_canFormatWithTwoFaults_compactAndSpaced() {
        val compact = DtcDecoder.decodeResponse("430203000420\r\n>")
        assertEquals(listOf("P0300", "P0420"), compact.map { it.code })

        val spaced = DtcDecoder.decodeResponse("43 02 03 00 04 20\r\n>")
        assertEquals(listOf("P0300", "P0420"), spaced.map { it.code })
    }

    @Test
    fun decodeResponse_canFormatZeroFaults_returnsEmptyList() {
        assertTrue(DtcDecoder.decodeResponse("4300\r\n>").isEmpty())
        assertTrue(DtcDecoder.decodeResponse("43 00\r\n>").isEmpty())
    }

    @Test
    fun decodeResponse_legacyPaddedFormat_ignoresZeroPadding() {
        val raw = "43 03 00 04 20 00 00\r\n>"
        val dtcs = DtcDecoder.decodeResponse(raw)
        assertEquals(listOf("P0300", "P0420"), dtcs.map { it.code })
    }

    @Test
    fun decodeResponse_withSearchingAndErrors_handlesGracefully() {
        val withSearching = "03\r\nSEARCHING...\r\n430203000420\r\n>"
        assertEquals(listOf("P0300", "P0420"), DtcDecoder.decodeResponse(withSearching).map { it.code })

        assertTrue(DtcDecoder.decodeResponse("NO DATA\r\n>").isEmpty())
        assertTrue(DtcDecoder.decodeResponse("UNABLE TO CONNECT\r\n>").isEmpty())
        assertTrue(DtcDecoder.decodeResponse("43ZZZZ").isEmpty())
        assertTrue(DtcDecoder.decodeResponse("").isEmpty())
    }

    @Test
    fun decodeResponse_multipleEcuLines_deduplicatesCodes() {
        val multi = "430203000420\r\n430203000171\r\n>"
        val codes = DtcDecoder.decodeResponse(multi).map { it.code }
        assertEquals(listOf("P0300", "P0420", "P0171"), codes)
    }
}
