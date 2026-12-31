package com.ubodigat.ticketsystem.core.network

import com.ubodigat.ticketsystem.core.branding.CompanyLogoRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UrlAndPinTest {

    @Test
    fun bareHostBecomesHttpsRootUrl() {
        assertEquals("https://tickets.example.com/", ApiClientFactory.normalizeBaseUrl("tickets.example.com"))
    }

    @Test
    fun pathQueryAndTrailingSlashAreDropped() {
        assertEquals("https://tickets.example.com:8443/", ApiClientFactory.normalizeBaseUrl("  https://tickets.example.com:8443/login?x=1#top "))
    }

    @Test
    fun defaultPortIsDroppedAndHostLowercased() {
        assertEquals("https://tickets.example.com/", ApiClientFactory.normalizeBaseUrl("Tickets.Example.com:443"))
    }

    @Test
    fun ipAddressesWork() {
        assertEquals("https://192.168.0.56/", ApiClientFactory.normalizeBaseUrl("192.168.0.56"))
        assertEquals("https://[fd00::1]:8443/", ApiClientFactory.normalizeBaseUrl("[fd00::1]:8443"))
    }

    @Test
    fun httpIsUpgradedToHttps() {
        assertEquals("https://tickets.example.com/", ApiClientFactory.normalizeBaseUrl("HTTP://tickets.example.com"))
    }

    @Test
    fun garbageIsRejected() {
        assertNull(ApiClientFactory.normalizeBaseUrl(""))
        assertNull(ApiClientFactory.normalizeBaseUrl("ftp://example.com"))
        assertNull(ApiClientFactory.normalizeBaseUrl("user@tickets.example.com"))
        assertNull(ApiClientFactory.normalizeBaseUrl("tickets.example.com:99999"))
        assertNull(ApiClientFactory.normalizeBaseUrl("tick ets.example.com"))
    }

    @Test
    fun schemeIsStrippedFromInput() {
        assertEquals("ticket.example.com", ApiClientFactory.stripScheme("https://ticket.example.com"))
        assertEquals("ticket.example.com", ApiClientFactory.stripScheme("http://ticket.example.com"))
        assertEquals("ticket.example.com", ApiClientFactory.stripScheme("ticket.example.com"))
    }

    @Test
    fun pinIsNormalizedToColonSeparatedUpperHex() {
        val raw = "ab".repeat(32)
        val expected = List(32) { "AB" }.joinToString(":")
        assertEquals(expected, normalizePin(raw))
        assertEquals(expected, normalizePin(expected.lowercase()))
        assertEquals(expected, normalizePin(" " + expected.replace(":", " ") + "\n"))
    }

    @Test
    fun pinWithWrongLengthIsRejected() {
        assertNull(normalizePin("AB:CD"))
        assertNull(normalizePin(null))
    }

    @Test
    fun fingerprintFormatMatchesPinFormat() {
        val bytes = ByteArray(32) { it.toByte() }
        assertEquals(bytes.toFingerprint(), normalizePin(bytes.toFingerprint()))
    }

    @Test
    fun logoSampleSizeKeepsSmallLogosAndShrinksLargeOnes() {
        assertEquals(1, CompanyLogoRepository.sampleSize(800, 300))
        assertEquals(1, CompanyLogoRepository.sampleSize(1024, 1024))
        assertEquals(2, CompanyLogoRepository.sampleSize(2000, 500))
        assertEquals(8, CompanyLogoRepository.sampleSize(500, 8000))
        val huge = CompanyLogoRepository.sampleSize(30000, 20000)
        assertTrue(30000 / huge <= CompanyLogoRepository.MAX_DIMENSION)
    }
}
