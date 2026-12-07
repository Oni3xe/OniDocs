package com.oni3xe.cybrfiles.ui

import android.content.Context
import com.oni3xe.cybrfiles.SharedPrefsAppPrefs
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Clicker centre gestures (Dec 4, 2026): defaults, assignable actions, persistence, option menu order. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClickerControlsTest {
    private fun controller(prefs: AppPrefs = MemoryPrefs()): Pair<FilesController, File> {
        val root = Files.createTempDirectory("clk").toFile()
        listOf("a.txt", "b.txt", "c.txt").forEach { File(root, it).writeText(it) }
        File(root, "dir").mkdir()
        val c = FilesController(root, CoroutineScope(Dispatchers.Unconfined), prefs) { }
        c.reload()
        val until = System.currentTimeMillis() + 5_000
        while (c.columns.current.entries.size != 4 && System.currentTimeMillis() < until) Thread.sleep(10)
        return c to root
    }

    @Test fun defaults() {
        assertEquals(CentreAction.SELECT_MODE, CentreGesture.TAP.default)
        assertEquals(CentreAction.UNSELECT_MODE, CentreGesture.DOUBLE_TAP.default)
        assertEquals(CentreAction.OPTIONS, CentreGesture.LONG_PRESS.default)
        val (c, _) = controller()
        CentreGesture.entries.forEach { assertEquals(it.default, c.actionFor(it)) }
        assertEquals("SEL", c.centreCode)
    }

    @Test fun tapTogglesSelectDoubleTapTogglesUnselectAndEachEndsTheOther() {
        val (c, _) = controller()
        c.centre(CentreGesture.TAP)
        assertTrue(c.selection.mode); assertEquals(1, c.selection.paths.size); assertEquals("SEL", c.centreCode); assertTrue(c.modeLatched)
        c.navigate(Nav.DOWN)
        assertEquals(2, c.selection.paths.size)
        c.centre(CentreGesture.TAP)
        assertFalse(c.selection.mode); assertEquals(2, c.selection.paths.size); assertFalse(c.modeLatched)
        c.centre(CentreGesture.DOUBLE_TAP)
        assertTrue(c.selection.unselect); assertEquals(1, c.selection.paths.size); assertEquals("UNS", c.centreCode)
        c.centre(CentreGesture.TAP) // one tap leaves unselect mode: back to normal, selection kept
        assertFalse(c.selection.unselect); assertFalse(c.selection.mode); assertEquals(1, c.selection.paths.size)
        c.centre(CentreGesture.TAP) // from normal a tap enters select mode again
        assertTrue(c.selection.mode)
        c.centre(CentreGesture.DOUBLE_TAP) // double tap from select mode switches to unselect mode
        assertTrue(c.selection.unselect); assertFalse(c.selection.mode)
        c.centre(CentreGesture.DOUBLE_TAP) // double tap also toggles it off
        assertFalse(c.selection.unselect); assertFalse(c.selection.mode)
        // One tap exits either mode even when the tap is assigned something else.
        c.setAction(CentreGesture.TAP, CentreAction.PREVIEW)
        c.toggleSelectMode(); c.centre(CentreGesture.TAP)
        assertFalse(c.selection.mode); assertFalse(c.preview)
        c.toggleUnselectMode(); c.centre(CentreGesture.TAP)
        assertFalse(c.selection.unselect); assertFalse(c.preview)
        c.centre(CentreGesture.TAP); assertTrue(c.preview) // normal mode: the assigned action runs
    }

    @Test fun longPressOpensTheOptionMenuSettingsFirst() {
        val (c, _) = controller()
        c.centre(CentreGesture.LONG_PRESS)
        assertTrue(c.menuOpen); assertEquals("RUN", c.centreCode)
        val items = c.menuItems()
        assertEquals(MenuItem.OPEN, items.first())
        assertEquals(MenuItem.SETTINGS, items.last())
        assertEquals(listOf(MenuItem.OPEN, MenuItem.COPY, MenuItem.CUT, MenuItem.PASTE, MenuItem.RENAME, MenuItem.NEW_FILE, MenuItem.NEW_FOLDER, MenuItem.DELETE, MenuItem.PREVIEW, MenuItem.SETTINGS), items)
        assertFalse(items.any { it == MenuItem.SELECT_MODE || it == MenuItem.UNSELECT_MODE || it == MenuItem.COPY_PATH })
        // Menu open: the ring moves the highlight only (the file cursor stays), a tap runs the highlighted row, a long-press closes the menu.
        val cursor = c.columns.current.selected?.file
        c.menuKey(Nav.DOWN, items); c.menuKey(Nav.DOWN, items); c.menuKey(Nav.UP, items)
        assertEquals(1, c.menuIndex); assertEquals(cursor, c.columns.current.selected?.file)
        c.menuKey(Nav.UP, items); c.menuKey(Nav.UP, items)
        assertEquals(0, c.menuIndex) // stops at the top
        c.menuKey(Nav.PARENT, items); c.menuKey(Nav.ENTER, items.take(0)) // left does nothing; Enter on nothing closes
        assertFalse(c.menuOpen)
        c.openMenu()
        repeat(20) { c.menuKey(Nav.DOWN, items) }
        assertEquals(items.lastIndex, c.menuIndex) // stops at Settings
        c.centre(CentreGesture.TAP)
        assertEquals(Page.SETTINGS, c.page); assertFalse(c.menuOpen)
        c.back()
        c.centre(CentreGesture.LONG_PRESS); c.centre(CentreGesture.LONG_PRESS)
        assertFalse(c.menuOpen)
    }

    @Test fun openStaysReachableFromTheMenuAndTheRing() {
        val (c, root) = controller()
        assertEquals("dir", c.columns.current.selected?.name)
        c.openMenu(); c.menuIndex = c.menuItems().indexOf(MenuItem.OPEN); c.centre(CentreGesture.TAP)
        val until = System.currentTimeMillis() + 5_000
        while (c.columns.current.directory != File(root, "dir") && System.currentTimeMillis() < until) Thread.sleep(10)
        assertEquals(File(root, "dir"), c.columns.current.directory)
        c.navigate(Nav.PARENT); c.navigate(Nav.ENTER) // ring → still enters folders
        assertEquals(File(root, "dir"), c.columns.current.directory)
    }

    @Test fun actionsAreAssignable() {
        val (c, _) = controller()
        c.setAction(CentreGesture.TAP, CentreAction.PREVIEW)
        assertEquals("PRV", c.centreCode)
        c.centre(CentreGesture.TAP); assertTrue(c.preview)
        c.setAction(CentreGesture.DOUBLE_TAP, CentreAction.SETTINGS)
        c.centre(CentreGesture.DOUBLE_TAP); assertEquals(Page.SETTINGS, c.page); c.back()
        c.setAction(CentreGesture.LONG_PRESS, CentreAction.NONE)
        c.centre(CentreGesture.LONG_PRESS); assertFalse(c.menuOpen)
        var copied: String? = null
        c.copyText = { copied = it }
        c.setAction(CentreGesture.TAP, CentreAction.COPY_PATH)
        c.centre(CentreGesture.TAP)
        assertEquals(c.columns.current.selected?.file?.absolutePath, copied)
        // Every assignable action names a 2-3 letter centre code, and includes the required ones.
        assertTrue(CentreAction.entries.all { it.code.length in 2..3 })
        assertTrue(CentreAction.entries.containsAll(listOf(CentreAction.SELECT_MODE, CentreAction.UNSELECT_MODE, CentreAction.OPTIONS, CentreAction.PREVIEW, CentreAction.SETTINGS, CentreAction.OPEN)))
    }

    @Test fun gestureActionsPersist() {
        val sp = RuntimeEnvironment.getApplication().getSharedPreferences("clk", Context.MODE_PRIVATE)
        val prefs = SharedPrefsAppPrefs(sp)
        CentreGesture.entries.forEach { assertEquals(it.default, prefs.centreAction(it)) }
        val (c, _) = controller(prefs)
        c.setAction(CentreGesture.LONG_PRESS, CentreAction.OPEN)
        assertEquals(CentreAction.OPEN, SharedPrefsAppPrefs(sp).centreAction(CentreGesture.LONG_PRESS))
        assertEquals(CentreAction.OPEN, controller(SharedPrefsAppPrefs(sp)).first.actionFor(CentreGesture.LONG_PRESS))
        sp.edit().putString("centre_tap", "bogus").commit()
        assertEquals(CentreAction.SELECT_MODE, SharedPrefsAppPrefs(sp).centreAction(CentreGesture.TAP))
    }
}
