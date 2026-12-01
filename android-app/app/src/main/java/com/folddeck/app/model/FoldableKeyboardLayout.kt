package com.folddeck.app.model

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Computed geometry for turning the bottom half of an unfolded foldable display
 * into a laptop-style keyboard + trackpad deck aligned cleanly to the crease.
 */
data class FoldableKeyboardGeometry(
    val isUnfolded: Boolean,
    val isFlexLaptopMode: Boolean,
    val isHalfScreenActive: Boolean,
    val keyboardHeightPx: Int,
    val topContentHeightPx: Int,
    val hingeAngleDeg: Float
)

/**
 * Pure, reusable layout function for foldables:
 * - On an unfolded inner screen (smallest width >= 580dp) or Flex Laptop posture
 *   (horizontal crease / hinge angle 62°..135°), allocates the bottom 50% of the screen
 *   (or the exact region below a horizontal crease) to the keyboard.
 * - On a folded Cover Screen, automatically compacts to ~34% height for one-hand typing.
 */
fun computeFoldableHalfScreenKeyboard(
    displayWidthPx: Int,
    displayHeightPx: Int,
    density: Float,
    hingeAngleDeg: Float? = null,
    horizontalCreaseBottomPx: Int? = null,
    halfScreenWhenUnfolded: Boolean = true,
    minUnfoldedSmallestWidthDp: Float = 580f
): FoldableKeyboardGeometry {
    val safeW = displayWidthPx.coerceAtLeast(1)
    val safeH = displayHeightPx.coerceAtLeast(1)
    val safeDensity = density.coerceAtLeast(0.5f)

    val smallestWidthDp = min(safeW, safeH) / safeDensity
    val angle = (hingeAngleDeg ?: if (smallestWidthDp >= minUnfoldedSmallestWidthDp) 180f else 0f)
        .coerceIn(0f, 180f)

    val isUnfolded = smallestWidthDp >= minUnfoldedSmallestWidthDp || angle >= 135f
    val isFlexLaptopMode = (horizontalCreaseBottomPx != null && horizontalCreaseBottomPx in 1 until safeH) ||
        (angle in 62f..135f && safeW >= safeH)

    val isHalfScreenActive = halfScreenWhenUnfolded && (isUnfolded || isFlexLaptopMode)

    val keyboardHeightPx = if (isHalfScreenActive) {
        if (horizontalCreaseBottomPx != null && horizontalCreaseBottomPx in (safeH / 3)..((safeH * 2) / 3)) {
            (safeH - horizontalCreaseBottomPx).coerceIn((safeH * 0.40f).roundToInt(), (safeH * 0.60f).roundToInt())
        } else {
            (safeH * 0.50f).roundToInt()
        }
    } else {
        (safeH * 0.34f).roundToInt().coerceAtLeast(180)
    }

    val topContentHeightPx = (safeH - keyboardHeightPx).coerceAtLeast(0)

    return FoldableKeyboardGeometry(
        isUnfolded = isUnfolded,
        isFlexLaptopMode = isFlexLaptopMode,
        isHalfScreenActive = isHalfScreenActive,
        keyboardHeightPx = keyboardHeightPx,
        topContentHeightPx = topContentHeightPx,
        hingeAngleDeg = angle
    )
}

data class FoldDeckSettings(
    val halfScreenWhenUnfolded: Boolean = true,
    val showTrackpadDeck: Boolean = true,
    val hapticFeedback: Boolean = true
)

class FoldDeckPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): FoldDeckSettings {
        return FoldDeckSettings(
            halfScreenWhenUnfolded = prefs.getBoolean(KEY_HALF_SCREEN, true),
            showTrackpadDeck = prefs.getBoolean(KEY_TRACKPAD, true),
            hapticFeedback = prefs.getBoolean(KEY_HAPTICS, true)
        )
    }

    fun save(settings: FoldDeckSettings) {
        prefs.edit()
            .putBoolean(KEY_HALF_SCREEN, settings.halfScreenWhenUnfolded)
            .putBoolean(KEY_TRACKPAD, settings.showTrackpadDeck)
            .putBoolean(KEY_HAPTICS, settings.hapticFeedback)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "folddeck_prefs"
        private const val KEY_HALF_SCREEN = "half_screen_unfolded"
        private const val KEY_TRACKPAD = "show_trackpad_deck"
        private const val KEY_HAPTICS = "haptic_feedback"
    }
}
