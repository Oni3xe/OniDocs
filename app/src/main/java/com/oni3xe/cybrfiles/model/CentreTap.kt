package com.oni3xe.cybrfiles.model

/** Monotonic milliseconds for tap timing; the pad and the controller share this time base. */
fun monotonicMs(): Long = System.nanoTime() / 1_000_000L

/** What a centre tap turned out to be. */
enum class TapKind { SINGLE, DOUBLE }

/**
 * Pure tap classifier for the clicker centre, with no delay: every tap resolves the moment it lands.
 *
 * State machine (one piece of state: when the previous tap lifted, or none):
 *  - SINGLE: no previous tap, or it lifted more than [windowMs] before this tap went down.
 *    The tap acts at once (from normal mode it enters SELECT; in SELECT or UNSELECT it leaves the mode).
 *    The tap is remembered as pending.
 *  - DOUBLE: a pending tap lifted at most [windowMs] before this one went down (Android's double-tap
 *    timeout, first up to second down). The caller undoes the pending tap's mode change and runs the
 *    double-tap action instead (UNSELECT toggles), so a double tap is exactly what it was before the delay
 *    was removed. A double consumes the pending tap, so a third quick tap starts over as a SINGLE.
 *  - [reset] drops the pending tap (long-press, ring input, menu open).
 */
class CentreTapMachine(private val windowMs: () -> Long) {
    private var pendingUpAt: Long? = null

    fun onTap(downAt: Long, upAt: Long = downAt): TapKind {
        val prev = pendingUpAt
        return if (prev != null && downAt - prev in 0..windowMs()) {
            pendingUpAt = null
            TapKind.DOUBLE
        } else {
            pendingUpAt = upAt
            TapKind.SINGLE
        }
    }

    fun reset() { pendingUpAt = null }
}
