package com.ubodigat.ticketsystem.feature

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.ubodigat.ticketsystem.core.model.AuthUser
import com.ubodigat.ticketsystem.feature.tickets.matchesQuery
import com.ubodigat.ticketsystem.feature.work.prefixLines
import com.ubodigat.ticketsystem.feature.work.wrapSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormHelpersTest {

    private val person = AuthUser(id = "1", username = "jmueller", name = "Jürgen Müller", email = "j.mueller@example.com")

    @Test
    fun `person search matches name username and email ignoring case and accents`() {
        assertTrue(person.matchesQuery("müller"))
        assertTrue(person.matchesQuery("MULLER"))
        assertTrue(person.matchesQuery("jmue"))
        assertTrue(person.matchesQuery("example.com"))
        assertTrue(person.matchesQuery("jurgen  muller"))
    }

    @Test
    fun `person search requires every word to match`() {
        assertFalse(person.matchesQuery("jürgen schmidt"))
    }

    @Test
    fun `bold wraps selection and keeps it selected`() {
        val result = TextFieldValue("Drucker neu", TextRange(0, 7)).wrapSelection("**")
        assertEquals("**Drucker** neu", result.text)
        assertEquals(TextRange(2, 9), result.selection)
    }

    @Test
    fun `bold without selection inserts markers around cursor`() {
        val result = TextFieldValue("ab", TextRange(1)).wrapSelection("**")
        assertEquals("a****b", result.text)
        assertEquals(TextRange(3), result.selection)
    }

    @Test
    fun `numbered list prefixes all selected lines`() {
        val text = "Intro\nEins\nZwei"
        val result = TextFieldValue(text, TextRange(text.indexOf("Eins"), text.length)).prefixLines(numbered = true)
        assertEquals("Intro\n1. Eins\n2. Zwei", result.text)
    }

    @Test
    fun `bullet list on empty field starts a list item`() {
        assertEquals("- ", TextFieldValue("").prefixLines(numbered = false).text)
    }
}
