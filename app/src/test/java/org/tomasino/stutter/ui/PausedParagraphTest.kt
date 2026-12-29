package org.tomasino.stutter.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PausedParagraphTest {
    @Test
    fun theLineComesToWhereTheEyesAre() {
        assertEquals(350, paragraphTop(textHeight = 300, areaHeight = 1000, lineMiddle = 150f, focusY = 500f))
        assertEquals(-1000, paragraphTop(textHeight = 3000, areaHeight = 1000, lineMiddle = 1500f, focusY = 500f))
    }

    @Test
    fun theTextStaysInTheArea() {
        assertEquals(700, paragraphTop(textHeight = 300, areaHeight = 1000, lineMiddle = 20f, focusY = 900f))
        assertEquals(0, paragraphTop(textHeight = 3000, areaHeight = 1000, lineMiddle = 20f, focusY = 500f))
        assertEquals(-2000, paragraphTop(textHeight = 3000, areaHeight = 1000, lineMiddle = 2980f, focusY = 500f))
    }
}
