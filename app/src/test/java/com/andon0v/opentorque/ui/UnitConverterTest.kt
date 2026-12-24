package com.andon0v.opentorque.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UnitConverterTest {

    @Test
    fun kmhToMph_commonSpeeds_convertAndRoundAccurately() {
        assertEquals(0, UnitConverter.kmhToMph(0))
        assertEquals(19, UnitConverter.kmhToMph(30))
        assertEquals(31, UnitConverter.kmhToMph(50))
        assertEquals(50, UnitConverter.kmhToMph(80))
        assertEquals(62, UnitConverter.kmhToMph(100))
        assertEquals(75, UnitConverter.kmhToMph(120))
        assertEquals(124, UnitConverter.kmhToMph(200))
    }

    @Test
    fun celsiusToFahrenheit_automotiveRange_convertsAccurately() {
        assertEquals(-40, UnitConverter.celsiusToFahrenheit(-40))
        assertEquals(32, UnitConverter.celsiusToFahrenheit(0))
        assertEquals(165, UnitConverter.celsiusToFahrenheit(74))
        assertEquals(194, UnitConverter.celsiusToFahrenheit(90))
        assertEquals(212, UnitConverter.celsiusToFahrenheit(100))
        assertEquals(230, UnitConverter.celsiusToFahrenheit(110))
        assertEquals(419, UnitConverter.celsiusToFahrenheit(215))
    }
}
