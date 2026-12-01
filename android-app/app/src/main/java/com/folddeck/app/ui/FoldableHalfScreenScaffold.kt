package com.folddeck.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.folddeck.app.model.FoldableKeyboardGeometry
import com.folddeck.app.model.computeFoldableHalfScreenKeyboard

/**
 * Reusable Jetpack Compose scaffold function for foldable apps:
 * Automatically splits the screen into an upper workspace and a 50% bottom keyboard
 * panel whenever the device is unfolded or in Flex Laptop mode.
 */
@Composable
fun FoldableHalfScreenScaffold(
    hingeAngleDeg: Float?,
    horizontalCreaseBottomPx: Int? = null,
    halfScreenWhenUnfolded: Boolean = true,
    modifier: Modifier = Modifier,
    topContent: @Composable (FoldableKeyboardGeometry) -> Unit,
    bottomKeyboard: @Composable (FoldableKeyboardGeometry) -> Unit
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.roundToPx() }
        val heightPx = with(density) { maxHeight.roundToPx() }
        val geom = computeFoldableHalfScreenKeyboard(
            displayWidthPx = widthPx,
            displayHeightPx = heightPx,
            density = density.density,
            hingeAngleDeg = hingeAngleDeg,
            horizontalCreaseBottomPx = horizontalCreaseBottomPx,
            halfScreenWhenUnfolded = halfScreenWhenUnfolded
        )

        val topHeightDp = with(density) { geom.topContentHeightPx.toDp() }
        val kbHeightDp = with(density) { geom.keyboardHeightPx.toDp() }

        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topHeightDp)
            ) {
                topContent(geom)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(if (geom.isHalfScreenActive) Color(0xFFD6B47B) else Color(0xFF283142))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(kbHeightDp)
            ) {
                bottomKeyboard(geom)
            }
        }
    }
}
