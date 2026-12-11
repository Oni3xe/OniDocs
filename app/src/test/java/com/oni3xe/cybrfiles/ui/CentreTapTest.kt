package com.oni3xe.cybrfiles.ui

import com.oni3xe.cybrfiles.model.Nav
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
import org.robolectric.annotation.Config

/**
 * Clicker centre taps with no double-tap wait (Dec 10, 2026): a tap acts at once, a second tap inside
 * the window turns it into the double-tap action, long-press auto-exits the modes, and a finished
 * paste or rename clears the selection. The clock is injected, so nothing sleeps.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CentreTapTest {
    private var now = 10_000L
    private fun controller(): Pair<FilesController, File> {
        val root = Files.createTempDirectory("ctap").toFile()
        listOf("a.txt", "b.txt", "c.txt").forEach { File(root, it).writeText(it) }
        File(root, "dir").mkdir()
        val c = FilesController(root, CoroutineScope(Dispatchers.Unconfined), MemoryPrefs()) { }
        c.clock = { now }
        c.doubleTapWindowMs = 300
        c.reload()
        waitUntil { c.columns.current.entries.size == 4 && !c.busy }
        return c to root
    }

    private fun waitUntil(cond: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!cond() && System.currentTimeMillis() < until) Thread.sleep(10)
        assertTrue("timed out", cond())
    }

    /** A tap [gapMs] after the previous tap lifted. */
    private fun FilesController.tapAfter(gapMs: Long) { now += gapMs; centreTap() }

    @Test fun firstTapEntersSelectImmediately() {
        val (c, _) = controller()
        c.centreTap()
        assertTrue(c.selection.mode); assertFalse(c.selection.unselect)
        assertEquals(1, c.selection.paths.size); assertEquals("SEL", c.centreCode)
    }

    @Test fun secondTapWithinTheWindowSwitchesToUnselect() {
        val (c, _) = controller()
        c.centreTap()
        c.tapAfter(150)
        assertTrue(c.selection.unselect); assertFalse(c.selection.mode); assertEquals("UNS", c.centreCode)
        assertTrue(c.selection.paths.isEmpty()) // the cursor item is dropped, as a double tap always did
    }

    @Test fun secondTapOutsideTheWindowLeavesTheMode() {
        val (c, _) = controller()
        c.centreTap()
        c.tapAfter(301)
        assertFalse(c.modeLatched); assertEquals(1, c.selection.paths.size) // selection kept
        c.tapAfter(301) // a new single: back into select
        assertTrue(c.selection.mode)
    }

    @Test fun doubleTapFromSelectModeAndFromUnselectModeKeepsTheOldMeaning() {
        val (c, _) = controller()
        c.centreTap(); c.navigate(Nav.DOWN) // SELECT, two items
        now += 1_000
        c.centreTap(); c.tapAfter(100) // SELECT → double → UNSELECT (cursor item dropped)
        assertTrue(c.selection.unselect); assertFalse(c.selection.mode); assertEquals(1, c.selection.paths.size)
        now += 1_000
        c.centreTap(); c.tapAfter(100) // UNSELECT → double → normal
        assertFalse(c.modeLatched); assertEquals(1, c.selection.paths.size)
    }

    @Test fun singleTapInAModeLeavesItWhateverTapIsAssignedTo() {
        val (c, _) = controller()
        c.setAction(CentreGesture.TAP, CentreAction.PREVIEW)
        c.toggleSelectMode(); c.centreTap()
        assertFalse(c.selection.mode); assertFalse(c.preview)
        now += 1_000
        c.toggleUnselectMode(); c.centreTap()
        assertFalse(c.selection.unselect); assertFalse(c.preview)
        now += 1_000
        c.centreTap(); assertTrue(c.preview) // normal mode: the assigned action runs at once
    }

    @Test fun thirdQuickTapStartsOver() {
        val (c, _) = controller()
        c.centreTap(); c.tapAfter(100) // UNSELECT
        c.tapAfter(100) // single: leaves UNSELECT
        assertFalse(c.modeLatched)
    }

    @Test fun ringInputEndsThePendingTap() {
        val (c, _) = controller()
        c.centreTap() // SELECT
        c.navigate(Nav.DOWN)
        c.tapAfter(50) // would be a double, but the ring moved in between: a single that leaves SELECT
        assertFalse(c.modeLatched)
    }

    @Test fun tapsWithTheMenuOpenRunTheRowAndNeverWait() {
        val (c, _) = controller()
        c.centre(CentreGesture.LONG_PRESS)
        assertTrue(c.menuOpen)
        c.menuIndex = c.menuItems().indexOf(MenuItem.SETTINGS)
        c.centreTap()
        assertEquals(Page.SETTINGS, c.page); assertFalse(c.modeLatched)
    }

    @Test fun longPressOpeningTheMenuExitsSelectAndUnselectMode() {
        val (c, _) = controller()
        c.centreTap(); c.navigate(Nav.DOWN) // SELECT with 2 items
        c.centre(CentreGesture.LONG_PRESS)
        assertTrue(c.menuOpen); assertFalse(c.selection.mode); assertFalse(c.selection.unselect)
        assertEquals(2, c.selection.paths.size) // the selection stays for the menu's actions
        c.centre(CentreGesture.LONG_PRESS); assertFalse(c.menuOpen)
        c.toggleUnselectMode()
        c.centre(CentreGesture.LONG_PRESS)
        assertTrue(c.menuOpen); assertFalse(c.modeLatched)
    }

    @Test fun longPressAssignedElsewhereLeavesTheModeAlone() {
        val (c, _) = controller()
        c.setAction(CentreGesture.LONG_PRESS, CentreAction.NONE)
        c.toggleSelectMode(); c.centre(CentreGesture.LONG_PRESS)
        assertTrue(c.selection.mode); assertFalse(c.menuOpen)
    }

    @Test fun finishedPasteClearsSelectionAndMode() {
        val (c, root) = controller()
        File(root, "dir/x.txt").writeText("x") // non-empty, so the folder load visibly finishes before we go on
        c.navigate(Nav.DOWN) // a.txt
        c.centreTap(); c.navigate(Nav.DOWN) // SELECT: a.txt, b.txt
        c.run(MenuItem.COPY)
        assertEquals(2, c.clipboard?.sources?.size)
        c.exitModes()
        c.navigate(Nav.UP); c.navigate(Nav.UP) // dir
        c.navigate(Nav.ENTER)
        waitUntil { c.columns.current.directory == File(root, "dir") && c.columns.current.entries.size == 1 && !c.busy }
        Thread.sleep(100) // the unconfined test scope applies the load on an IO thread; let it settle
        now += 1_000
        c.centreTap() // SELECT again, mode on while pasting
        assertTrue(c.selection.mode)
        c.run(MenuItem.PASTE)
        waitUntil { !c.busy && c.status.startsWith("> PASTED") }
        assertTrue(File(root, "dir/a.txt").exists()); assertTrue(File(root, "dir/b.txt").exists())
        assertTrue(c.selection.paths.isEmpty()); assertFalse(c.modeLatched)
    }

    @Test fun finishedRenameClearsSelectionAndMode() {
        val (c, root) = controller()
        c.navigate(Nav.DOWN) // a.txt
        c.centreTap(); c.navigate(Nav.DOWN) // SELECT mode with two items
        c.run(MenuItem.RENAME)
        val d = c.dialog as Dialog.Name
        d.submit("renamed.txt")
        waitUntil { !c.busy && c.status == "> RENAMED" }
        assertTrue(File(root, "renamed.txt").exists())
        assertTrue(c.selection.paths.isEmpty()); assertFalse(c.modeLatched)
    }

    @Test fun failedRenameKeepsTheSelection() {
        val (c, _) = controller()
        c.navigate(Nav.DOWN)
        c.centreTap()
        c.run(MenuItem.RENAME)
        (c.dialog as Dialog.Name).submit("b.txt") // exists: the rename fails
        waitUntil { !c.busy && c.status.startsWith("!!") }
        assertEquals(1, c.selection.paths.size); assertTrue(c.selection.mode)
    }
}
