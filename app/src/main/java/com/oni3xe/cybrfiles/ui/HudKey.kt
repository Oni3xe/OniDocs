package com.oni3xe.cybrfiles.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.HudWindowButton

/**
 * Arrow / step key of the input pad and the sliders: an in-window button (Layout v2), so it takes the
 * launcher's style (Segmented by default) and never draws a plain box. [scale] widens it with the pad
 * SIZE; the touch height never drops below 48dp.
 */
@Composable
fun HudKey(symbol: String, description: String, enabled: Boolean = true, scale: Float = 1f, onClick: () -> Unit) {
    HudWindowButton(symbol, enabled = enabled, minWidth = KeyWidth * scale, contentDescription = description, onClick = onClick)
}

/** Base width of one pad key (scaled by SIZE). */
val KeyWidth = 56.dp

/**
 * File-row press: tap and long-press (select toggle) with no ripple; the row draws its own cursor
 * and selection states. Long-press ticks the same KEYBOARD_TAP haptic as the kit press.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.hudRowPress(onLongClick: () -> Unit, onClick: () -> Unit): Modifier = this.composed {
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val view = androidx.compose.ui.platform.LocalView.current
    Modifier.combinedClickable(
        interactionSource = source, indication = null,
        onLongClick = { view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); onLongClick() },
        onClick = { view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); onClick() },
    )
}
