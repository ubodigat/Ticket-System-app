package com.ubodigat.ticketsystem.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlAndPinTest {

    @Test
    fun `bare host becomes https root url`() {
        assertEquals("https://tickets.example.com/", ApiClientFactory.normalizeBaseUrl("tickets.example.com"))
    }

    @Test
    fun `path query and trailing slash are dropped`() {
        assertEquals("https://tickets.example.com:8443/", ApiClientFactory.normalizeBaseUrl("  https://tickets.example.com:8443/login?x=1#top "))
    }

    @Test
    fun `http is upgraded to https`() {
        assertEquals("https://tickets.example.com/", ApiClientFactory.normalizeBaseUrl("HTTP://tickets.example.com"))
    }

    @Test
    fun `garbage is rejected`() {
        assertNull(ApiClientFactory.normalizeBaseUrl(""))
        assertNull(ApiClientFactory.normalizeBaseUrl("ftp://example.com"))
    }

    @Test
    fun `scheme is stripped from input`() {
        assertEquals("ticket.example.com", ApiClientFactory.stripScheme("https://ticket.example.com"))
        assertEquals("ticket.example.com", ApiClientFactory.stripScheme("http://ticket.example.com"))
        assertEquals("ticket.example.com", ApiClientFactory.stripScheme("ticket.example.com"))
    }

    @Test
    fun `pin is normalized to colon separated upper hex`() {
        val raw = "ab".repeat(32)
        val expected = List(32) { "AB" }.joinToString(":")
        assertEquals(expected, normalizePin(raw))
        assertEquals(expected, normalizePin(expected.lowercase()))
        assertEquals(expected, normalizePin(" " + expected.replace(":", " ") + "\n"))
    }

    @Test
    fun `pin with wrong length is rejected`() {
        assertNull(normalizePin("AB:CD"))
        assertNull(normalizePin(null))
    }
}
