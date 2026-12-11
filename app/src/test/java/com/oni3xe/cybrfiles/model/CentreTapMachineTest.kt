package com.oni3xe.cybrfiles.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure tap classifier: no clock, no UI. Times are fed in, so nothing here sleeps. */
class CentreTapMachineTest {
    private val window = 300L
    private fun machine() = CentreTapMachine { window }

    @Test fun firstTapIsSingleAndResolvesImmediately() {
        assertEquals(TapKind.SINGLE, machine().onTap(1_000))
    }

    @Test fun secondTapWithinTheWindowIsDouble() {
        val m = machine()
        assertEquals(TapKind.SINGLE, m.onTap(downAt = 1_000, upAt = 1_080))
        assertEquals(TapKind.DOUBLE, m.onTap(downAt = 1_080 + 300, upAt = 1_460)) // exactly on the edge still counts
    }

    @Test fun secondTapOutsideTheWindowIsAnotherSingle() {
        val m = machine()
        assertEquals(TapKind.SINGLE, m.onTap(1_000, 1_080))
        assertEquals(TapKind.SINGLE, m.onTap(1_080 + 301, 1_500))
        // ...and that one is the new pending tap.
        assertEquals(TapKind.DOUBLE, m.onTap(1_600, 1_650))
    }

    @Test fun windowRunsFromTheFirstLiftToTheSecondPress() {
        val m = machine()
        m.onTap(downAt = 0, upAt = 250) // a slow tap: press-to-press is 400ms, lift-to-press is 150ms
        assertEquals(TapKind.DOUBLE, m.onTap(downAt = 400, upAt = 450))
    }

    @Test fun aDoubleConsumesThePendingTap() {
        val m = machine()
        m.onTap(0); m.onTap(100) // double
        assertEquals(TapKind.SINGLE, m.onTap(200)) // a third quick tap starts over
        assertEquals(TapKind.DOUBLE, m.onTap(300))
    }

    @Test fun resetDropsThePendingTap() {
        val m = machine()
        m.onTap(0); m.reset()
        assertEquals(TapKind.SINGLE, m.onTap(100))
    }

    @Test fun windowIsReadOnEveryTap() {
        var w = 100L
        val m = CentreTapMachine { w }
        m.onTap(0)
        assertEquals(TapKind.SINGLE, m.onTap(200)) // 200 > 100
        w = 500
        assertEquals(TapKind.DOUBLE, m.onTap(400))
    }

    @Test fun aTimeGoingBackwardsIsNeverADouble() {
        val m = machine()
        m.onTap(1_000)
        assertEquals(TapKind.SINGLE, m.onTap(500))
    }
}
