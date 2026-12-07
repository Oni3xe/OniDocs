package com.oni3xe.cybrfiles.model

import com.oni3xe.cybrfiles.ui.FilesController
import com.oni3xe.cybrfiles.ui.MemoryPrefs
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ParentTapTest {
    private val root: File = Files.createTempDirectory("pt").toFile().apply {
        listOf("A", "B", "C").forEach { File(this, it).mkdir() }
        File(this, "B/inner").mkdir()
        File(this, "B/inner/x.txt").writeText("x")
        File(this, "note.txt").writeText("n")
    }
    private fun entry(f: File) = Entry(f, f.isDirectory, f.length(), 0)
    private val rootEntries = listOf("A", "B", "C", "note.txt").map { entry(File(root, it)) }

    @Test fun upFocusLandsOnTheTappedEntry() {
        val inB = Columns(root).replace(Column(root, rootEntries, File(root, "B").path)).enter(entry(File(root, "B")))
        // Tap a sibling folder: middle column is the parent with the cursor on it.
        val onC = inB.upFocus(File(root, "C").path, rootEntries)
        assertEquals(1, onC.layers.size)
        assertEquals(root, onC.current.directory)
        assertEquals(File(root, "C").path, onC.current.selectedPath)
        assertEquals(File(root, "C"), onC.current.selected?.file)
        // Tap a file in the parent column: cursor on that file.
        assertEquals(File(root, "note.txt").path, inB.upFocus(File(root, "note.txt").path, rootEntries).current.selectedPath)
        // Tap the current folder's own entry: plain up with the cursor on it.
        assertEquals(File(root, "B").path, inB.upFocus(File(root, "B").path).current.selectedPath)
        // Two levels deep: one level up only.
        val deep = inB.replace(inB.current.copy(entries = listOf(entry(File(root, "B/inner"))), selectedPath = File(root, "B/inner").path))
            .enter(entry(File(root, "B/inner")))
        val up1 = deep.upFocus(File(root, "B/inner").path)
        assertEquals(File(root, "B"), up1.current.directory)
        assertEquals(2, up1.layers.size)
    }

    @Test fun upFocusRefusesWhatIsNotAParentEntry() {
        val inB = Columns(root).enter(entry(File(root, "B")))
        assertSame(inB, inB.upFocus(File(root, "B/inner").path))
        assertSame(inB, inB.upFocus("/elsewhere/file"))
        val top = Columns(root)
        assertSame(top, top.upFocus(File(root, "A").path))
    }

    private fun waitFor(what: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!what()) { check(System.currentTimeMillis() < end) { "timed out" }; Thread.sleep(10); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    }

    @Test fun controllerTapParentAndSelectionRules() {
        val c = FilesController(root, CoroutineScope(Dispatchers.Main.immediate), MemoryPrefs()) { }
        c.reload(); waitFor { c.columns.current.entries.size == 4 }
        c.tap(1); c.tap(1) // B, then enter
        waitFor { c.columns.current.directory == File(root, "B") && c.columns.current.selected?.file == File(root, "B/inner") && c.parentEntries.size == 4 }
        // Neutral mode: navigation leaves the selection alone.
        c.tapParent(2)
        waitFor { c.columns.current.directory == root }
        assertEquals(File(root, "C").path, c.columns.current.selectedPath)
        assertTrue(c.selection.paths.isEmpty())
        // Select mode: the landing entry counts as passed over (same rule as ←).
        c.tap(1); c.tap(1); waitFor { c.columns.current.directory == File(root, "B") && c.columns.current.selected?.file == File(root, "B/inner") && c.parentEntries.size == 4 }
        c.toggleSelectMode() // selects inner
        c.tapParent(0)
        waitFor { c.columns.current.directory == root }
        assertEquals(setOf(File(root, "B/inner").path, File(root, "A").path), c.selection.paths)
        // Unselect mode: the landing entry is unselected.
        c.tap(1); waitFor { c.columns.current.selectedPath == File(root, "B").path }
        c.enterUnselectMode()
        c.navigate(Nav.ENTER); waitFor { c.columns.current.directory == File(root, "B") && c.columns.current.selected?.file == File(root, "B/inner") && c.parentEntries.size == 4 }
        c.tapParent(0)
        waitFor { c.columns.current.directory == root }
        assertFalse(File(root, "A").path in c.selection.paths)
        // At the volume root there is no parent column: tapParent is a no-op.
        val before = c.columns
        c.tapParent(0)
        assertSame(before, c.columns)
    }

    @Test fun volumePeekTapFocusesTheVolume() {
        val sd = Files.createTempDirectory("sd").toFile()
        val vols = listOf(Volume("Internal", root, removable = false, primary = true), Volume("SD", sd, removable = true, primary = false))
        val c = FilesController(vols, CoroutineScope(Dispatchers.Main.immediate), MemoryPrefs()) { }
        c.enterVolume(0); waitFor { c.columns.current.entries.isNotEmpty() }
        assertFalse(c.atVolumes)
        c.tapVolumePeek(1)
        assertTrue(c.atVolumes); assertEquals(1, c.volumeIndex)
        c.tapVolume(1) // second tap in the VOLUMES list enters it
        assertFalse(c.atVolumes); assertEquals(sd, c.columns.root)
    }
}
