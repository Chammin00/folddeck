package com.folddeck.app

import com.folddeck.app.model.computeFoldableHalfScreenKeyboard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldableKeyboardLayoutTest {

    @Test
    fun coverScreenUsesCompactKeyboard() {
        // Galaxy Z Fold6 Cover Screen: 968x2376 at ~2.625 density -> smallestWidth ~369dp
        val geom = computeFoldableHalfScreenKeyboard(
            displayWidthPx = 968,
            displayHeightPx = 2376,
            density = 2.625f,
            hingeAngleDeg = 0f,
            halfScreenWhenUnfolded = true
        )
        assertFalse(geom.isUnfolded)
        assertFalse(geom.isHalfScreenActive)
        assertEquals(808, geom.keyboardHeightPx)
    }

    @Test
    fun unfoldedPortraitSplitsExactHalfScreen() {
        // Galaxy Z Fold6 Inner Display Portrait: 1856x2160 at ~2.625 density -> smallestWidth ~707dp
        val geom = computeFoldableHalfScreenKeyboard(
            displayWidthPx = 1856,
            displayHeightPx = 2160,
            density = 2.625f,
            hingeAngleDeg = 180f,
            halfScreenWhenUnfolded = true
        )
        assertTrue(geom.isUnfolded)
        assertTrue(geom.isHalfScreenActive)
        assertEquals(1080, geom.keyboardHeightPx)
        assertEquals(1080, geom.topContentHeightPx)
    }

    @Test
    fun flexLaptopSnapsToHorizontalCreaseBounds() {
        // Galaxy Z Fold6 Landscape Flex Laptop: 2160x1856, crease bottom at y=928
        val geom = computeFoldableHalfScreenKeyboard(
            displayWidthPx = 2160,
            displayHeightPx = 1856,
            density = 2.625f,
            hingeAngleDeg = 95f,
            horizontalCreaseBottomPx = 928,
            halfScreenWhenUnfolded = true
        )
        assertTrue(geom.isFlexLaptopMode)
        assertTrue(geom.isHalfScreenActive)
        assertEquals(928, geom.keyboardHeightPx)
        assertEquals(928, geom.topContentHeightPx)
    }

    @Test
    fun disabledFlagStaysCompactEvenWhenUnfolded() {
        val geom = computeFoldableHalfScreenKeyboard(
            displayWidthPx = 1856,
            displayHeightPx = 2160,
            density = 2.625f,
            hingeAngleDeg = 180f,
            halfScreenWhenUnfolded = false
        )
        assertTrue(geom.isUnfolded)
        assertFalse(geom.isHalfScreenActive)
        assertEquals(734, geom.keyboardHeightPx)
    }
}
