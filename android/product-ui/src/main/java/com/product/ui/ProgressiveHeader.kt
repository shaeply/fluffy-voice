package com.product.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Progressive-blur style headers without real blur: the whole header area is a
 * gradient scrim from the opaque scaffold background at the very top, thinning
 * steadily across the whole header and fading to transparent below it, drawn
 * over the scrolling content. The veil is densest at the top edge and read as
 * a decline, not an even slab: content slides under the header and dissolves
 * into it across its full height. Header controls are drawn above the scrim.
 *
 * Screens opt in by construction: while [ENABLED], ProductScaffold passes
 * content a top padding of only the status-bar inset and the shared content
 * padding helpers add [headerHeight] back inside the scrollable area, so
 * initial layout is unchanged but lists can travel under the header.
 *
 * Quick rollback: set [ENABLED] to false.
 * Full rollback: restore the backed-up ProductScaffold.kt from
 * headers-backup-original/ and delete this file.
 */
object ProgressiveHeaderStyle {
    const val ENABLED = true

    /** Material3 TopAppBar height, used to size the gradient and content padding. */
    val headerHeight: Dp = 64.dp

    /** How far below the header the gradient keeps fading over the content. */
    val fadeHeight: Dp = 32.dp
}

/**
 * Gradient veil over the header area plus [ProgressiveHeaderStyle.fadeHeight]
 * below it. [headerHeight] is the full top zone (status bar + toolbar).
 * The veil has no pointer input of its own: touches reach the content below,
 * and header controls are drawn above it by the scaffold.
 */
@Composable
internal fun ProgressiveHeaderScrim(color: Color, headerHeight: Dp) {
    if (!ProgressiveHeaderStyle.ENABLED) return
    val total = headerHeight + ProgressiveHeaderStyle.fadeHeight
    val headerFraction = if (total.value > 0f) headerHeight.value / total.value else 1f
    val midFraction = (headerFraction + 1f) / 2f
    Box(
        Modifier
            .fillMaxWidth()
            .height(total)
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to color,
                        headerFraction * 0.45f to color.copy(alpha = 0.78f),
                        headerFraction to color.copy(alpha = 0.42f),
                        midFraction to color.copy(alpha = 0.18f),
                        1f to Color.Transparent,
                    ),
                ),
            ),
    )
}
