package com.oni3xe.cybrfiles.model

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A persisted slider setting: range, default and step. [clamp] snaps to the step and the range. */
data class SliderSpec(val min: Float, val max: Float, val default: Float, val step: Float) {
    fun clamp(v: Float): Float {
        if (v.isNaN()) return default
        val c = v.coerceIn(min, max)
        val snapped = min + ((c - min) / step).roundToInt() * step
        return (snapped * 100f).roundToInt() / 100f
    }
    fun fraction(v: Float): Float = ((clamp(v) - min) / (max - min)).coerceIn(0f, 1f)
    fun fromFraction(f: Float): Float = clamp(min + f.coerceIn(0f, 1f) * (max - min))
}

/** Settings > Clicker > SIZE: scales the clicker. 1.00x is the r4 look. */
val PadScale = SliderSpec(min = 0.75f, max = 1.5f, default = 1f, step = 0.05f)

/**
 * Settings > Clicker > HEIGHT, shown as 0..100: 0 = the clicker at the bottom of the window,
 * 1 (100) = the clicker's bottom edge a third of the window height up from the window bottom.
 */
val PadHeight = SliderSpec(min = 0f, max = 1f, default = 0f, step = 0.05f)

/** Share of the window height the HEIGHT slider travels at 100: about a third. */
const val PAD_TRAVEL_FRACTION = 1f / 3f

/**
 * Pad scale actually used: the SIZE setting, shrunk if a pad of [basePx] (its 1.0x height) would not
 * fit in [availablePx] (top of the list to the window bottom). Never above [scale].
 */
fun fitPadScale(scale: Float, availablePx: Float, basePx: Float): Float {
    val s = PadScale.clamp(scale)
    if (availablePx <= 0f || basePx <= 0f) return s
    return min(s, availablePx / basePx)
}

/**
 * How far (px) to lift the clicker's bottom edge off the window bottom for HEIGHT [height]: a
 * fraction of [windowPx] x [PAD_TRAVEL_FRACTION] (0 at the bottom, a third of the window at 1), but
 * never more than [roomPx] (the gap between the pad's top at the bottom and the top of the list),
 * and 0 when there is no room.
 */
fun padLift(height: Float, windowPx: Float, roomPx: Float): Float =
    min(PadHeight.clamp(height) * max(0f, windowPx) * PAD_TRAVEL_FRACTION, max(0f, roomPx))
