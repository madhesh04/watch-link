package com.madhesh.watchlink.protocol

import org.junit.Assert.*
import org.junit.Test

class NotesTest {
    @Test fun aFirstLineUsedAsTitleIsNotRepeated() {
        assertEquals(listOf("Shopping" to "Milk\nBread"), Note(1, "", "Shopping\nMilk\nBread", 1).messages())
        assertEquals(listOf("Milk" to "Milk"), Note(1, "", "Milk", 1).messages())
    }

    @Test fun aShortNoteIsOneMessage() =
        assertEquals(listOf("Shopping" to "Milk\nBread"), Note(1, "Shopping", " Milk\nBread ", 0).messages())

    @Test fun aLongNoteIsCutBetweenWordsAndNumbered() {
        val words = List(100) { "word$it" }
        val sent = Note(1, "Long", words.joinToString(" "), 0).messages()
        assertTrue(sent.size > 1)
        assertEquals("Long (1/${sent.size})", sent[0].first)
        assertTrue(sent.all { it.second.toByteArray().size <= Messages.MAX_TEXT })
        assertEquals(words, sent.flatMap { it.second.split(' ') })
    }

    @Test fun textWithoutSpacesAndWideLettersIsNotLost() {
        val tamil = "க".repeat(300)
        assertEquals(tamil, Note.parts(tamil, 240).joinToString(""))
        assertEquals("😀".repeat(100), Note.parts("😀".repeat(100), 240).joinToString(""))
    }

    @Test fun aNoteWithoutATitleUsesItsFirstLine() {
        assertEquals("Call mum", Note(1, "", "\n Call mum\nat six", 0).name.trim())
        assertEquals(listOf("Only a title" to ""), Note(1, "Only a title", "", 0).messages())
    }

    @Test fun sharedTextBecomesANote() {
        assertEquals(Note(5, "List", "a", 5), Note.shared(" List\n", " a ", 5))
        assertNull(Note.shared(null, "  ", 5)); assertEquals(Note.MAX_TEXT, Note.shared(null, "x".repeat(9000), 5)!!.text.length)
    }
}
