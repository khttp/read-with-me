package com.example.musamer.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuoteSearchTextTest {
    @Test
    fun usesTheFirstLineOfAQuote() =
        assertEquals("a single man in", quoteSearchText("\r\n a single man in \r\npossession of"))

    @Test
    fun cutsLongLinesBetweenWords() =
        assertEquals(
            "It is a truth universally acknowledged,",
            quoteSearchText("It is a truth universally acknowledged, that a single man")
        )

    @Test
    fun ignoresQuotesThatAreTooShortToFind() = assertNull(quoteSearchText("of"))
}
