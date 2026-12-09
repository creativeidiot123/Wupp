package com.wa.beastclient.domain.contacts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceContactFallbackResolverTest {

    @Test
    fun serverNameMissingDetectsEmptyRawJidsAndPhoneNumbersOnly() {
        assertTrue(DeviceContactFallbackResolver.isServerNameMissing("", "923001234567@s.whatsapp.net"))
        assertTrue(DeviceContactFallbackResolver.isServerNameMissing("923001234567", "923001234567@s.whatsapp.net"))
        assertTrue(DeviceContactFallbackResolver.isServerNameMissing("+923001234567", "923001234567@s.whatsapp.net"))
        assertTrue(DeviceContactFallbackResolver.isServerNameMissing("+92 300 1234567", "112233@lid", "923001234567@s.whatsapp.net"))
        assertTrue(DeviceContactFallbackResolver.isServerNameMissing("~ User · …4567", "112233@lid"))
        assertTrue(DeviceContactFallbackResolver.isServerNameMissing(".", "112233@lid"))
        assertTrue(DeviceContactFallbackResolver.isServerNameMissing("...", "923001234567@s.whatsapp.net"))
        assertTrue(DeviceContactFallbackResolver.isServerNameMissing("-", "923001234567@s.whatsapp.net"))
        assertTrue(DeviceContactFallbackResolver.isServerNameMissing("~", "923001234567@s.whatsapp.net"))

        assertFalse(DeviceContactFallbackResolver.isServerNameMissing("Alice Khan", "923001234567@s.whatsapp.net"))
        assertFalse(DeviceContactFallbackResolver.isServerNameMissing("Mom", "923001234567@s.whatsapp.net"))
        assertFalse(DeviceContactFallbackResolver.isServerNameMissing("Mramzan1", "923001234567@s.whatsapp.net"))
    }

    @Test
    fun deviceContactIndexMatchesExactNationalLeadingZeroAndInternationalNumbers() {
        val index = DeviceContactIndex.fromEntries(
            listOf(
                "0300 1234567" to "Mom",
                "+1 (415) 555-0199" to "Sam Work"
            )
        )
        assertEquals("Mom", index.lookup("923001234567@s.whatsapp.net"))
        assertEquals("Mom", index.lookup("+923001234567"))
        assertEquals("Sam Work", index.lookup("14155550199@s.whatsapp.net"))
        assertNull(index.lookup("929998887777@s.whatsapp.net"))
        assertNull(index.lookup("12345678901234@lid"))
    }

    @Test
    fun hiddenIdChatMatchesPhonebookThroughItsSavedPhoneId() {
        val index = DeviceContactIndex.fromEntries(listOf("0300 1234567" to "Mom"))
        val lidToPn = mapOf("89321932197312@lid" to "923001234567@s.whatsapp.net")

        assertEquals(
            "Mom",
            DeviceContactFallbackResolver.lookupPhonebookName(index, "89321932197312@lid", "89321932197312", lidToPn)
        )
        // No saved phone id: the hidden id's own digits must never match someone's number.
        assertNull(
            DeviceContactFallbackResolver.lookupPhonebookName(index, "89321932197312@lid", "", emptyMap())
        )
        // A hidden id's digits stored as its name must not suffix-match a real number.
        val lookalike = DeviceContactIndex.fromEntries(listOf("+44 21932197312" to "Stranger"))
        assertNull(
            DeviceContactFallbackResolver.lookupPhonebookName(lookalike, "89321932197312@lid", "89321932197312", emptyMap())
        )
        // Phone ids still match as before, and their own entry in the map is ignored.
        assertEquals(
            "Mom",
            DeviceContactFallbackResolver.lookupPhonebookName(index, "923001234567@s.whatsapp.net", "", lidToPn)
        )
    }

    @Test
    fun phoneJidForOnlyMapsHiddenIdsToPhoneIds() {
        val lidToPn = mapOf(
            "111@lid" to "923001234567@s.whatsapp.net",
            "222@lid" to "333@lid"
        )
        assertEquals("923001234567@s.whatsapp.net", DeviceContactFallbackResolver.phoneJidFor("111@lid", lidToPn))
        assertEquals("", DeviceContactFallbackResolver.phoneJidFor("222@lid", lidToPn))
        assertEquals("", DeviceContactFallbackResolver.phoneJidFor("923001234567@s.whatsapp.net", lidToPn))
    }

    @Test
    fun deviceContactIndexRefusesAmbiguousSuffixCollisions() {
        val index = DeviceContactIndex.fromEntries(
            listOf(
                "+1 300 1234567" to "US Person",
                "+44 300 1234567" to "UK Person"
            )
        )
        assertEquals("US Person", index.lookup("13001234567@s.whatsapp.net"))
        assertEquals("UK Person", index.lookup("443001234567@s.whatsapp.net"))
        assertNull(index.lookup("923001234567@s.whatsapp.net"))
    }

    @Test
    fun groupJidLikeIdentifierDetectsGroupJidsAndRejectsRealNames() {
        assertTrue(
            DeviceContactFallbackResolver.isGroupJidLikeIdentifier(
                "120363401989542982@g.us",
                "120363401989542982@g.us"
            )
        )
        assertTrue(
            DeviceContactFallbackResolver.isGroupJidLikeIdentifier(
                "120363401989542982",
                "120363401989542982@g.us"
            )
        )
        assertTrue(
            DeviceContactFallbackResolver.isGroupJidLikeIdentifier(
                "923348882974-1595838950",
                "923348882974-1595838950@g.us"
            )
        )
        assertTrue(
            DeviceContactFallbackResolver.isGroupJidLikeIdentifier(
                "923348882974-1595838950"
            )
        )
        assertFalse(DeviceContactFallbackResolver.isGroupJidLikeIdentifier("Talha", "120363401989542982@g.us"))
        assertFalse(DeviceContactFallbackResolver.isGroupJidLikeIdentifier("Mom"))
        assertFalse(DeviceContactFallbackResolver.isGroupJidLikeIdentifier("923001234567"))
    }

    @Test
    fun formatIntlPhoneCompactFormatsNumbersAndRejectsInvalidInput() {
        assertEquals("+92 300 1234567", DeviceContactFallbackResolver.formatIntlPhoneCompact("923001234567"))
        assertEquals("+92 300 1234567", DeviceContactFallbackResolver.formatIntlPhoneCompact("+92 300-1234567"))
        assertEquals("+1 (415) 555-0199", DeviceContactFallbackResolver.formatIntlPhoneCompact("14155550199"))
        assertEquals("", DeviceContactFallbackResolver.formatIntlPhoneCompact("123"))
        assertEquals("", DeviceContactFallbackResolver.formatIntlPhoneCompact(""))
    }

    @Test
    fun contactFallbackAndPhonebookPreferenceRespectStealthSettings() {
        val original = com.wa.beastclient.domain.stealth.StealthMatrixManager.config.value
        try {
            com.wa.beastclient.domain.stealth.StealthMatrixManager.updateConfig {
                it.copy(localContactFallbackEnabled = true, preferPhonebookContactNames = false)
            }
            assertTrue(DeviceContactFallbackResolver.isFallbackEnabled())
            assertFalse(DeviceContactFallbackResolver.isPreferPhonebookEnabled())

            com.wa.beastclient.domain.stealth.StealthMatrixManager.updateConfig {
                it.copy(localContactFallbackEnabled = true, preferPhonebookContactNames = true)
            }
            assertTrue(DeviceContactFallbackResolver.isFallbackEnabled())
            assertTrue(DeviceContactFallbackResolver.isPreferPhonebookEnabled())

            com.wa.beastclient.domain.stealth.StealthMatrixManager.updateConfig {
                it.copy(localContactFallbackEnabled = false, preferPhonebookContactNames = true)
            }
            assertFalse(DeviceContactFallbackResolver.isFallbackEnabled())
            assertFalse(DeviceContactFallbackResolver.isPreferPhonebookEnabled())
        } finally {
            com.wa.beastclient.domain.stealth.StealthMatrixManager.updateConfig { original }
        }
    }
}
