package com.liquidglass.text

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldEchoTest {

    @Test fun aLateEchoDoesNotTakeBackNewerLetters() {
        val echo = FieldEcho("")
        assertTrue(echo.typed("u"))
        assertTrue(echo.typed("uy"))
        assertTrue(echo.typed("uyg"))
        assertFalse(echo.arrived("uy"))
        assertFalse(echo.arrived("uyg"))
    }

    @Test fun echoesMayBeSkipped() {
        val echo = FieldEcho("")
        for (text in listOf("a", "ab", "abc")) echo.typed(text)
        assertFalse(echo.arrived("abc"))
        assertTrue("a value from before the last echo is a change made elsewhere", echo.arrived("ab"))
    }

    @Test fun changesFromElsewhereReachTheField() {
        val echo = FieldEcho("")
        echo.typed("abc")
        assertTrue("cleared while the echo was on its way", echo.arrived(""))
        assertFalse("the field's own answer to that is not typing", echo.typed(""))
        assertTrue(echo.typed("x"))
        assertFalse(echo.arrived("x"))
        assertTrue(echo.arrived(""))
    }

    @Test fun theSameTextIsReportedOnce() {
        val echo = FieldEcho("abc")
        assertFalse(echo.typed("abc"))
        assertFalse(echo.arrived("abc"))
        assertTrue(echo.typed("ab"))
        assertFalse(echo.typed("ab"))
        // Back to the first text before the state answered: that is a change too.
        assertTrue(echo.typed("abc"))
        assertFalse(echo.arrived("abc"))
    }
}
