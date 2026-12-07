package com.oni3xe.cybrfiles.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.LocalReduceMotion
import com.oni3xe.chromekit.systemReduceMotion
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.cybrfiles.model.ClickerZone
import com.oni3xe.cybrfiles.model.Nav
import com.oni3xe.cybrfiles.model.RepeatRate
import com.oni3xe.cybrfiles.model.clickerZone
import kotlin.math.min
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val PAD_HIDE_MS = 2_000L
val PadSize = 140.dp
/** 1.0x height of the clicker including its 6dp bottom padding, for fitting it under the list top. */
val PadBaseHeight = PadSize + 6.dp
/** Pad disc fill: translucent over the API 31+ blur, near-opaque below 31 so text under it is unreadable. */
val PadFillAlpha: Float = if (android.os.Build.VERSION.SDK_INT >= 31) 0.55f else 0.94f

/**
 * The on-screen input: the circle clicker (the only control; hardware keys and D-pad also work).
 * It stays composed and only fades out after [PAD_HIDE_MS] without input; a touch on the hidden
 * clicker or the preview area brings it back.
 */
@Composable
fun InputOverlay(c: FilesController, backdrop: PadBackdrop, modifier: Modifier = Modifier, scale: Float = 1f, forceVisible: Boolean = false) {
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(c.inputTick) {
        visible = true
        delay(PAD_HIDE_MS)
        visible = false
    }
    val reduce = LocalReduceMotion.current || systemReduceMotion()
    val shown = visible || forceVisible
    val alpha by animateFloatAsState(if (shown) 1f else 0f, if (reduce) snap() else tween(180), label = "pad")
    val view = LocalView.current
    val step: (Nav, Boolean) -> Unit = { nav, repeated ->
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        c.touched()
        if (c.menuOpen) c.menuKey(nav, c.menuItems()) else c.navigate(nav, repeated)
    }
    SideEffect { backdrop.alpha = alpha; backdrop.round = true }
    Box(modifier.padding(bottom = 6.dp).onGloballyPositioned { backdrop.rect = it.boundsInRoot() }.alpha(alpha)) {
        Clicker(
            shown, PadSize * scale, c.centreCode, c.modeLatched,
            // Wait for a possible second tap only when a double tap means something and the menu is closed.
            waitForDouble = !c.menuOpen && c.actionFor(CentreGesture.DOUBLE_TAP) != CentreAction.NONE,
            description = "Clicker: ring quarters step and repeat; centre ${c.centreCode}: " +
                CentreGesture.entries.joinToString(", ") { "${it.label.lowercase()} ${c.actionFor(it).label.lowercase()}" },
            reveal = c::touched, step = step,
        ) { gesture ->
            view.performHapticFeedback(if (gesture == CentreGesture.LONG_PRESS) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP)
            c.touched()
            c.centre(gesture)
        }
    }
}

/** Repeats [nav] while the returned job runs: first step now, continuous after the hold delay. */
private fun kotlinx.coroutines.CoroutineScope.repeatSteps(nav: Nav, step: (Nav, Boolean) -> Unit): Job = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
    step(nav, false) // the first step fires on touch-down, even if the finger lifts at once
    val start = SystemClock.uptimeMillis()
    var fired = 1
    while (isActive) {
        delay(16)
        val want = RepeatRate.stepsAt(nav, SystemClock.uptimeMillis() - start)
        while (fired < want) { fired++; step(nav, true) }
    }
}

/**
 * The circle clicker. Ring quarters step (hold to repeat). The centre has three gestures: single
 * tap, double tap (second tap within the platform double-tap timeout) and long-press (platform
 * long-press timeout); each runs its assigned [CentreGesture] action through [onCentre]. When
 * [waitForDouble] is false a single tap fires at once. [code] is drawn in the centre; [latched]
 * lights it while select or unselect mode is on.
 */
@Composable
private fun Clicker(
    shown: Boolean, padSize: androidx.compose.ui.unit.Dp, code: String, latched: Boolean, waitForDouble: Boolean, description: String,
    reveal: () -> Unit, step: (Nav, Boolean) -> Unit, onCentre: (CentreGesture) -> Unit,
) {
    val t = CybrTheme.tokens
    val measurer = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    val isShown by rememberUpdatedState(shown)
    val onStep by rememberUpdatedState(step)
    val centre by rememberUpdatedState(onCentre)
    val waitDouble by rememberUpdatedState(waitForDouble)
    var active by remember { mutableStateOf<ClickerZone?>(null) }
    Canvas(
        Modifier.size(padSize).semantics { contentDescription = description }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!isShown) { reveal(); waitForUpOrCancellation(); return@awaitEachGesture }
                    reveal()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outer = min(size.width, size.height) / 2f
                    fun zoneOf(ch: PointerInputChange) = (ch.position - center).let { clickerZone(it.x, it.y, outer * 0.4f, outer) }
                    suspend fun AwaitPointerEventScope.ring(ch: PointerInputChange, zone: ClickerZone.Ring) {
                        active = zone
                        ch.consume()
                        val job = scope.repeatSteps(zone.nav) { n, r -> onStep(n, r) }
                        waitForUpOrCancellation()
                        job.cancel(); active = null
                    }
                    when (val zone = zoneOf(down)) {
                        null -> waitForUpOrCancellation()
                        is ClickerZone.Ring -> ring(down, zone)
                        ClickerZone.Center -> {
                            active = zone
                            down.consume()
                            val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                            when {
                                up == null -> { active = null; centre(CentreGesture.LONG_PRESS); waitForUpOrCancellation() }
                                !waitDouble -> { active = null; centre(CentreGesture.TAP) }
                                else -> {
                                    up.consume()
                                    active = null
                                    val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown() }
                                    when {
                                        second == null -> centre(CentreGesture.TAP)
                                        zoneOf(second) == ClickerZone.Center -> {
                                            active = ClickerZone.Center
                                            second.consume()
                                            centre(CentreGesture.DOUBLE_TAP)
                                            waitForUpOrCancellation()
                                            active = null
                                        }
                                        else -> {
                                            // The second press landed on the ring (or outside): the first was a single tap.
                                            centre(CentreGesture.TAP)
                                            (zoneOf(second) as? ClickerZone.Ring)?.let { ring(second, it) } ?: waitForUpOrCancellation()
                                        }
                                    }
                                }
                            }
                            active = null
                        }
                    }
                }
            },
    ) {
        val r = size.minDimension / 2f
        val inner = r * 0.4f
        val center = Offset(size.width / 2f, size.height / 2f)
        // Dark translucent disc over the blurred backdrop (API 31+); near-opaque where there is no blur.
        drawCircle(t.colors.bg.copy(alpha = PadFillAlpha), r, center)
        val a = active
        if (a is ClickerZone.Ring) {
            val startAngle = when (a.nav) { Nav.ENTER -> -45f; Nav.DOWN -> 45f; Nav.PARENT -> 135f; Nav.UP -> 225f }
            drawArc(t.colors.redDeep, startAngle, 90f, useCenter = true, topLeft = center - Offset(r, r), size = androidx.compose.ui.geometry.Size(2 * r, 2 * r))
        }
        drawCircle(t.colors.redDim, r - 1f, center, style = Stroke(1.dp.toPx()))
        // Quarter dividers on the diagonals, from the inner ring outward.
        val k = 0.7071f
        listOf(Offset(k, k), Offset(-k, k), Offset(k, -k), Offset(-k, -k)).forEach { d ->
            drawLine(t.colors.redDim, center + d * inner, center + d * r, 1.dp.toPx())
        }
        if (a == ClickerZone.Center) drawCircle(t.colors.red, inner, center)
        else if (latched) drawCircle(t.colors.cyanDeep, inner, center)
        drawCircle(if (latched) t.colors.cyan else t.colors.red, inner, center, style = Stroke((if (latched) 2 else 1).dp.toPx()))
        arrows(measurer, t, center, (r + inner) / 2f, (a as? ClickerZone.Ring)?.nav)
        val label = measurer.measure(code, t.type.label)
        val labelColor = when { a == ClickerZone.Center -> t.colors.bg; latched -> t.colors.cyan; else -> t.colors.red }
        drawText(label, labelColor, center - Offset(label.size.width / 2f, label.size.height / 2f))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.arrows(
    measurer: androidx.compose.ui.text.TextMeasurer, t: com.oni3xe.chromekit.theme.CybrTokens, center: Offset, at: Float, active: Nav?,
) {
    listOf(Nav.UP to ("↑" to Offset(0f, -at)), Nav.DOWN to ("↓" to Offset(0f, at)), Nav.PARENT to ("←" to Offset(-at, 0f)), Nav.ENTER to ("→" to Offset(at, 0f)))
        .forEach { (nav, p) ->
            val m = measurer.measure(p.first, t.type.data)
            drawText(m, if (nav == active) t.colors.cyan else t.colors.red, center + p.second - Offset(m.size.width / 2f, m.size.height / 2f))
        }
}
