package com.oni3xe.cybrfiles.model

import kotlin.math.abs
import kotlin.math.hypot

/** Hold-to-repeat timing: one step on engage, continuous after [HOLD_MS]: ~4/s vertical, ~2/s horizontal. */
object RepeatRate {
    const val HOLD_MS = 750L
    const val VERTICAL_MS = 250L
    const val HORIZONTAL_MS = 500L
    fun interval(nav: Nav): Long = if (nav == Nav.UP || nav == Nav.DOWN) VERTICAL_MS else HORIZONTAL_MS
    /** Total steps that should have fired [elapsed] ms after engaging [nav]. */
    fun stepsAt(nav: Nav, elapsed: Long): Int =
        if (elapsed < HOLD_MS) 1 else 2 + ((elapsed - HOLD_MS) / interval(nav)).toInt()
}

/** Clicker ring quarter for an offset from the centre (screen coords, y down); null inside [threshold]. */
fun ringDirection(dx: Float, dy: Float, threshold: Float): Nav? {
    if (hypot(dx, dy) < threshold) return null
    return if (abs(dx) > abs(dy)) (if (dx > 0) Nav.ENTER else Nav.PARENT) else (if (dy > 0) Nav.DOWN else Nav.UP)
}

sealed interface ClickerZone {
    data object Center : ClickerZone
    data class Ring(val nav: Nav) : ClickerZone
}

/** Clicker hit test relative to the centre: inner disc, outer ring quarters, or null outside. */
fun clickerZone(dx: Float, dy: Float, innerRadius: Float, outerRadius: Float): ClickerZone? {
    val r = hypot(dx, dy)
    if (r > outerRadius) return null
    if (r <= innerRadius) return ClickerZone.Center
    return ClickerZone.Ring(ringDirection(dx, dy, 0f)!!)
}
