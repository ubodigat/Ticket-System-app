package com.ubodigat.ticketsystem.feature

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.ubodigat.ticketsystem.core.model.AuthUser
import com.ubodigat.ticketsystem.feature.tickets.matchesQuery
import com.ubodigat.ticketsystem.feature.work.prefixLines
import com.ubodigat.ticketsystem.feature.work.wrapSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FormHelpersTest {

    private val person = AuthUser(id = "1", username = "jmueller", name = "Jürgen Müller", email = "j.mueller@example.com")

    @Test
    fun personSearchMatchesNameUsernameAndEmailIgnoringCaseAndAccents() {
        assertTrue(person.matchesQuery("müller"))
        assertTrue(person.matchesQuery("MULLER"))
        assertTrue(person.matchesQuery("jmue"))
        assertTrue(person.matchesQuery("example.com"))
        assertTrue(person.matchesQuery("jurgen  muller"))
        assertTrue(AuthUser(id = "2", username = "ana", name = "Ana Šarić").matchesQuery("saric"))
    }

    @Test
    fun personSearchRequiresEveryWordToMatch() {
        assertFalse(person.matchesQuery("jürgen schmidt"))
    }

    @Test
    fun boldWrapsSelectionAndKeepsItSelected() {
        val result = TextFieldValue("Drucker neu", TextRange(0, 7)).wrapSelection("**")
        assertEquals("**Drucker** neu", result.text)
        assertEquals(TextRange(2, 9), result.selection)
    }

    @Test
    fun boldWithoutSelectionInsertsMarkersAroundCursor() {
        val result = TextFieldValue("ab", TextRange(1)).wrapSelection("**")
        assertEquals("a****b", result.text)
        assertEquals(TextRange(3), result.selection)
    }

    @Test
    fun numberedListPrefixesAllSelectedLines() {
        val text = "Intro\nEins\nZwei"
        val result = TextFieldValue(text, TextRange(text.indexOf("Eins"), text.length)).prefixLines(numbered = true)
        assertEquals("Intro\n1. Eins\n2. Zwei", result.text)
    }

    @Test
    fun bulletListOnEmptyFieldStartsAListItem() {
        assertEquals("- ", TextFieldValue("").prefixLines(numbered = false).text)
    }
}
