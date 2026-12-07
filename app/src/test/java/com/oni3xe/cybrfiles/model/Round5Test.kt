package com.oni3xe.cybrfiles.model

import android.content.Context
import com.oni3xe.cybrfiles.SharedPrefsAppPrefs
import com.oni3xe.cybrfiles.ui.FilesController
import com.oni3xe.cybrfiles.ui.MemoryPrefs
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Round5Test {
    @Test fun sliderClamping() {
        assertEquals(1f, PadScale.default)
        assertEquals(0.75f, PadScale.clamp(0.1f))
        assertEquals(1.5f, PadScale.clamp(9f))
        assertEquals(1.05f, PadScale.clamp(1.04f))
        assertEquals(1f, PadScale.clamp(Float.NaN))
        assertEquals(0f, PadHeight.default)
        assertEquals(0f, PadHeight.clamp(-1f))
        assertEquals(1f, PadHeight.clamp(2f))
        assertEquals(0.5f, PadHeight.fromFraction(0.49f))
        assertEquals(1f, PadScale.fraction(1.5f))
        assertEquals(0f, PadScale.fraction(0.75f))
    }

    @Test fun heightMapsZeroToBottomAndHundredToAThird() {
        // 1500px window, plenty of room: 0 = at the bottom, 100 = bottom edge 500px (a third) up.
        assertEquals(0f, padLift(0f, 1500f, 2000f))
        assertEquals(500f, padLift(1f, 1500f, 2000f))
        assertEquals(250f, padLift(0.5f, 1500f, 2000f))
        assertEquals(500f, padLift(5f, 1500f, 2000f))
        assertEquals(0f, padLift(-1f, 1500f, 2000f))
        // Never above the top of the list: capped by the room left.
        assertEquals(120f, padLift(1f, 1500f, 120f))
        // No room (pad taller than the gap): never lifted.
        assertEquals(0f, padLift(1f, 1500f, -50f))
        // SIZE is shrunk when the pad would not fit: 1.5x of 146px in 180px -> 180/146.
        assertEquals(180f / 146f, fitPadScale(1.5f, 180f, 146f), 1e-4f)
        assertEquals(1.25f, fitPadScale(1.25f, 1000f, 146f))
        assertEquals(1f, fitPadScale(1f, 0f, 146f)) // limits not measured yet
    }

    @Test fun unselectModeMirrorsSelectMode() {
        var s = Selection(paths = setOf("/a", "/b", "/c", "/d"))
        s = s.enterUnselect("/a")
        assertTrue(s.unselect); assertFalse(s.mode)
        assertEquals(setOf("/b", "/c", "/d"), s.paths)
        s = s.passOver("/b").passOver("/x")
        assertEquals(setOf("/c", "/d"), s.paths)
        // Toggling unselect mode off leaves neutral, keeping what is left.
        s = s.toggleUnselect("/c")
        assertFalse(s.unselect); assertFalse(s.mode); assertEquals(setOf("/c", "/d"), s.paths)
        s = s.passOver("/c")
        assertEquals(setOf("/c", "/d"), s.paths)
        // Entering select mode from neutral, then unselect: select mode ends.
        s = s.toggleMode("/e")
        assertTrue(s.mode); assertEquals(setOf("/c", "/d", "/e"), s.paths)
        s = s.enterUnselect("/e")
        assertFalse(s.mode); assertTrue(s.unselect); assertEquals(setOf("/c", "/d"), s.paths)
        // Clear keeps the mode.
        assertTrue(s.clear().unselect)
        // Select mode from unselect mode: unselect ends, the current item is added.
        s = s.toggleMode("/f")
        assertTrue(s.mode); assertFalse(s.unselect); assertEquals(setOf("/c", "/d", "/f"), s.paths)
        // Unselect toggle from select mode: select ends, the current item is dropped.
        s = s.toggleUnselect("/f")
        assertFalse(s.mode); assertTrue(s.unselect); assertEquals(setOf("/c", "/d"), s.paths)
    }

    @Test fun okActionInUnselectMode() {
        val e = Entry(File("/sd/a.txt"), directory = false, bytes = 1, modified = 0)
        val s = Selection(paths = setOf("/sd/a.txt")).enterUnselect(null)
        assertEquals(OkAction.UNSELECT, okAction(false, false, false, e, s))
        assertEquals(OkAction.SELECT, okAction(false, false, false, e, s.passOver("/sd/a.txt")))
    }

    @Test fun sliderPrefsPersistAndClamp() {
        val sp = RuntimeEnvironment.getApplication().getSharedPreferences("r5", Context.MODE_PRIVATE)
        val prefs = SharedPrefsAppPrefs(sp)
        assertEquals(PadScale.default, prefs.padScale)
        assertEquals(PadHeight.default, prefs.padHeight)
        prefs.padScale = 1.3f; prefs.padHeight = 0.4f
        val again = SharedPrefsAppPrefs(sp)
        assertEquals(1.3f, again.padScale); assertEquals(0.4f, again.padHeight)
        sp.edit().putFloat("pad_scale", 7f).putFloat("pad_height", -3f).commit()
        assertEquals(1.5f, again.padScale); assertEquals(0f, again.padHeight)
    }

    @Test fun controllerClampsAndPersists() {
        val root = Files.createTempDirectory("r5").toFile()
        val mem = MemoryPrefs(padScale = 1.2f, padHeight = 0.3f)
        val c = FilesController(root, CoroutineScope(Dispatchers.Unconfined), mem) { }
        assertEquals(1.2f, c.padScale); assertEquals(0.3f, c.padHeight)
        c.setScale(3f); c.setHeight(1.7f)
        assertEquals(1.5f, c.padScale); assertEquals(1.5f, mem.padScale)
        assertEquals(1f, c.padHeight); assertEquals(1f, mem.padHeight)
        c.enterUnselectMode()
        assertTrue(c.selection.unselect)
        assertTrue(c.status.startsWith("> UNSELECT"))
        c.toggleUnselectMode()
        assertFalse(c.selection.unselect); assertFalse(c.selection.mode)
    }
}
