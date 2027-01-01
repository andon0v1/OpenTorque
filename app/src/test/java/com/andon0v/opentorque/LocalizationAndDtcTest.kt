package com.andon0v.opentorque

import com.andon0v.opentorque.obd.DtcDictionary
import com.andon0v.opentorque.obd.DtcSeverity
import com.andon0v.opentorque.obd.DtcSubsystem
import com.andon0v.opentorque.ui.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests covering:
 * - [AppLanguage] BCP-47 tag resolution and extensibility invariants
 * - [DtcDictionary] Bulgarian (`bg`) lookup, subsystem/severity labels, OEM fallbacks,
 *   unindexed-entry English fallback, and Cyrillic keyword search.
 */
class LocalizationAndDtcTest {

    // --- AppLanguage Tag Resolution ---

    @Test
    fun appLanguage_emptyOrNullTag_resolvesToSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag("   "))
    }

    @Test
    fun appLanguage_englishTags_resolveToEnglish() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("EN"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en-US"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en_GB"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromLanguageTag("en-US,bg-BG"))
    }

    @Test
    fun appLanguage_bulgarianTags_resolveToBulgarian() {
        assertEquals(AppLanguage.BULGARIAN, AppLanguage.fromLanguageTag("bg"))
        assertEquals(AppLanguage.BULGARIAN, AppLanguage.fromLanguageTag("BG"))
        assertEquals(AppLanguage.BULGARIAN, AppLanguage.fromLanguageTag("bg-BG"))
        assertEquals(AppLanguage.BULGARIAN, AppLanguage.fromLanguageTag("bg_BG"))
        assertEquals(AppLanguage.BULGARIAN, AppLanguage.fromLanguageTag("bg-BG,en-US"))
    }

    @Test
    fun appLanguage_unknownTag_fallsBackToSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag("de"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag("fr-FR"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag("xx-YY"))
    }

    @Test
    fun appLanguage_explicitEntriesHaveNonEmptyTagAndNativeName() {
        val explicit = AppLanguage.entries.filter { it != AppLanguage.SYSTEM }
        assertTrue(explicit.contains(AppLanguage.ENGLISH))
        assertTrue(explicit.contains(AppLanguage.BULGARIAN))
        explicit.forEach { lang ->
            assertTrue("Missing tag for $lang", lang.languageTag.isNotBlank())
            assertTrue("Missing native display name for $lang", lang.nativeDisplayName.isNotBlank())
        }
        assertEquals("Български", AppLanguage.BULGARIAN.nativeDisplayName)
        assertEquals("English", AppLanguage.ENGLISH.nativeDisplayName)
    }

    // --- DtcDictionary Bulgarian Lookup & Fallback ---

    @Test
    fun dtcDictionary_commonCodes_returnBulgarianDescriptionsAndLabels() {
        val requiredBgCodes = listOf(
            "P0100", "P0101", "P0102", "P0103",
            "P0115", "P0116", "P0117", "P0118",
            "P0128", "P0171", "P0172", "P0299",
            "P0300", "P0301", "P0302", "P0303", "P0304",
            "P0305", "P0306", "P0307", "P0308",
            "P0401", "P0420", "P0442", "P0455",
            "P0500", "P0562", "U0100"
        )

        requiredBgCodes.forEach { code ->
            val enInfo = DtcDictionary.lookup(code, "en")
            val bgInfo = DtcDictionary.lookup(code, "bg")

            assertTrue("$code should be exact match", bgInfo.isExactMatch)
            assertNotEquals("$code should have localized Bulgarian title", enInfo.title, bgInfo.title)
            assertTrue(
                "$code Bulgarian title should contain Cyrillic: ${bgInfo.title}",
                bgInfo.title.any { it in '\u0400'..'\u04FF' }
            )
        }
    }

    @Test
    fun dtcDictionary_bulgarianSubsystemAndSeverityLabels_matchExpectedTerms() {
        assertEquals("Гориво / Въздух", DtcSubsystem.FUEL_AIR.localizedLabel("bg"))
        assertEquals("Запалване", DtcSubsystem.IGNITION.localizedLabel("bg"))
        assertEquals("Емисии", DtcSubsystem.EMISSIONS.localizedLabel("bg"))
        assertEquals("Трансмисия", DtcSubsystem.TRANSMISSION.localizedLabel("bg"))
        assertEquals("Мрежа / CAN", DtcSubsystem.NETWORK.localizedLabel("bg"))
        assertEquals("Купе", DtcSubsystem.BODY.localizedLabel("bg"))
        assertEquals("Шаси", DtcSubsystem.CHASSIS.localizedLabel("bg"))

        assertEquals("ИНФО", DtcSeverity.LOW.localizedLabel("bg"))
        assertEquals("ВНИМАНИЕ", DtcSeverity.MODERATE.localizedLabel("bg"))
        assertEquals("КРИТИЧНО", DtcSeverity.HIGH.localizedLabel("bg"))

        val p0300Bg = DtcDictionary.lookup("P0300", "bg-BG")
        assertEquals("Запалване", p0300Bg.subsystemLabel)
        assertEquals("КРИТИЧНО", p0300Bg.severityLabel)

        val p0171En = DtcDictionary.lookup("P0171", "en")
        assertEquals("System Too Lean (Bank 1)", p0171En.title)
        assertEquals("Fuel/Air", p0171En.subsystemLabel)
        assertEquals("Caution", p0171En.severityLabel)
    }

    @Test
    fun dtcDictionary_indexedCodeWithoutBulgarianTranslation_fallsBackCleanlyToEnglishTitle() {
        // P0030 is indexed in ENTRIES but intentionally unindexed in BG_ENTRIES
        val enInfo = DtcDictionary.lookup("P0030", "en")
        val bgInfo = DtcDictionary.lookup("P0030", "bg")

        assertTrue(bgInfo.isExactMatch)
        assertEquals(enInfo.title, bgInfo.title)
        assertEquals("Емисии", bgInfo.subsystemLabel)
        assertEquals("ИНФО", bgInfo.severityLabel)
        assertEquals(enInfo.title, DtcDictionary.lookupExactDescription("P0030", "bg"))
    }

    @Test
    fun dtcDictionary_oemAndUnindexedCodes_returnBulgarianStructuredFallback() {
        val oemPowertrain = DtcDictionary.lookup("P1399", "bg")
        assertFalse(oemPowertrain.isExactMatch)
        assertEquals(DtcSubsystem.IGNITION, oemPowertrain.subsystem)
        assertEquals("Запалване", oemPowertrain.subsystemLabel)
        assertEquals("КРИТИЧНО", oemPowertrain.severityLabel)
        assertTrue(oemPowertrain.title.contains("Производител-специфичен (OEM)"))
        assertTrue(oemPowertrain.title.contains("P1399"))

        val oemNetwork = DtcDictionary.lookup("U1123", "bg")
        assertFalse(oemNetwork.isExactMatch)
        assertEquals("Мрежа / CAN", oemNetwork.subsystemLabel)
        assertEquals("ВНИМАНИЕ", oemNetwork.severityLabel)
        assertTrue(oemNetwork.title.contains("U1123"))

        assertNull(DtcDictionary.lookupExactDescription("P1399", "bg"))
    }

    @Test
    fun dtcDictionary_searchSupportsBulgarianKeywordsAndCodes() {
        val leanMatches = DtcDictionary.search("бедна", languageCode = "bg")
        assertTrue("Expected P0171 in Bulgarian search for 'бедна'", leanMatches.any { it.code == "P0171" })

        val catalystMatches = DtcDictionary.search("катализатор", languageCode = "bg")
        assertTrue("Expected P0420 in Bulgarian search for 'катализатор'", catalystMatches.any { it.code == "P0420" })

        val oemMatches = DtcDictionary.search("P1456", languageCode = "bg")
        assertEquals(1, oemMatches.size)
        assertEquals("P1456", oemMatches.first().code)
        assertEquals("Емисии", oemMatches.first().subsystemLabel)
    }
}
