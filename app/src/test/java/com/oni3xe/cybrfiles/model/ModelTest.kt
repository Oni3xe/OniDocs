package com.oni3xe.cybrfiles.model

import com.oni3xe.cybrfiles.ui.displayPath
import com.oni3xe.cybrfiles.ui.fitPath
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTest {
    private val root: File = Files.createTempDirectory("cybr").toFile()
    private val store = FileStore(root)

    @Test fun columnsEnterUpAndRememberSelection() {
        File(root, "a").mkdir(); File(root, "b").mkdir(); File(root, "a/inner.txt").writeText("x")
        var cols = Columns(root)
        cols = cols.replace(cols.current.refresh(store.list(root)))
        assertEquals("a", cols.current.selected!!.name)
        cols = cols.replace(cols.current.step(1)).replace(cols.current.step(1))
        assertEquals("b", cols.current.selected!!.name)
        cols = cols.replace(cols.current.step(-1))
        cols = cols.enter(cols.current.selected!!)
        assertEquals(2, cols.layers.size)
        assertEquals("a", cols.parent!!.selected!!.name)
        cols = cols.up()
        assertEquals("a", cols.current.selected!!.name)
        assertEquals(cols, cols.up())
    }

    @Test fun stepClampsAndHandlesEmpty() {
        val empty = Column(root)
        assertNull(empty.step(1).selected)
        File(root, "x").writeText("")
        val c = Column(root).refresh(store.list(root))
        assertEquals(0, c.step(-5).index); assertEquals(0, c.step(5).index)
    }

    @Test fun enterOutsideHomeRejected() {
        val outside = Files.createTempDirectory("elsewhere").toFile()
        val r = runCatching { Columns(root).enter(Entry(outside, true, 0, 0)) }
        assertTrue(r.isFailure)
        assertFalse(within(root, File(root.path + "-evil")))
    }

    @Test fun keyMapping() {
        assertEquals(Nav.UP, keyNavigation(19)); assertEquals(Nav.DOWN, keyNavigation(20))
        assertEquals(Nav.PARENT, keyNavigation(21)); assertEquals(Nav.ENTER, keyNavigation(22))
        assertEquals(Nav.ENTER, keyNavigation(23)); assertEquals(Nav.ENTER, keyNavigation(66))
        assertEquals(Nav.PARENT, keyNavigation(111)); assertNull(keyNavigation(29))
    }

    @Test fun nameValidation() {
        assertNull(nameError("notes.txt")); assertNull(nameError("ünïcode 文件"))
        listOf("", " ", ".", "..", "a/b", "a\\b", " lead", "trail ", "a\u0000b", "x".repeat(256)).forEach { assertNotNull(it, nameError(it)) }
        assertNotNull(nameError("é".repeat(128)))
    }

    @Test fun pastePlanning() {
        val src = File(root, "s.txt").apply { writeText("new") }
        val dir = File(root, "d").apply { mkdir() }
        assertEquals(PasteDecision.READY, planPaste(root, src, dir))
        assertEquals(PasteDecision.SAME_FILE, planPaste(root, src, root))
        File(dir, "s.txt").writeText("old")
        assertEquals(PasteDecision.CONFIRM_OVERWRITE, planPaste(root, src, dir))
        assertEquals(PasteDecision.INTO_SELF, planPaste(root, dir, File(dir, "sub").apply { mkdir() }))
        File(dir, "folder").mkdir(); val f = File(root, "folder").apply { writeText("") }
        assertEquals(PasteDecision.TYPE_CONFLICT, planPaste(root, f, dir))
        assertEquals(PasteDecision.MISSING_SOURCE, planPaste(root, File(root, "gone"), dir))
        assertEquals(PasteDecision.OUTSIDE_VOLUME, planPaste(root, src, Files.createTempDirectory("out").toFile()))
    }

    @Test fun pasteCopyOverwriteAndCut() {
        val src = File(root, "s.txt").apply { writeText("new") }
        val dir = File(root, "d").apply { mkdir() }
        val dest = File(dir, "s.txt").apply { writeText("old") }
        assertTrue(runCatching { store.paste(src, TransferKind.COPY, dir, overwrite = false) }.isFailure)
        assertEquals("old", dest.readText())
        store.paste(src, TransferKind.COPY, dir, overwrite = true)
        assertEquals("new", dest.readText()); assertTrue(src.exists())
        val tree = File(root, "t").apply { mkdir(); File(this, "n.txt").writeText("n") }
        store.paste(tree, TransferKind.CUT, dir, overwrite = false)
        assertFalse(tree.exists()); assertEquals("n", File(dir, "t/n.txt").readText())
        assertTrue(dir.list()!!.none { it.startsWith(".cybr-transfer-") })
    }

    @Test fun renameAndCreate() {
        store.create(root, "f", folder = true); store.create(root, "g.txt", folder = false)
        assertTrue(File(root, "f").isDirectory)
        assertTrue(runCatching { store.rename(File(root, "g.txt"), "f") }.isFailure)
        store.rename(File(root, "g.txt"), "h.txt"); assertTrue(File(root, "h.txt").exists())
        assertTrue(runCatching { store.create(root, "../x", false) }.isFailure)
    }

    @Test fun sampling() {
        assertEquals(1, inSampleSize(100, 100, 200, 200))
        assertEquals(4, inSampleSize(4000, 3000, 900, 700))
        assertEquals(1, inSampleSize(0, 0, 10, 10))
        assertEquals(32, inSampleSize(40000, 500, 1000, 1000)) // panorama stays bounded
        assertTrue(isImageName("A.JPG")); assertFalse(isImageName("a.txt"))
    }

    @Test fun paths() {
        assertEquals("~", displayPath(root, root))
        assertEquals("~/a/b", displayPath(root, File(root, "a/b")))
        assertEquals("…/c/d", fitPath("~/a/b/c/d") { it.length <= 6 })
        assertEquals("~/a", fitPath("~/a") { true })
        assertEquals("/storage/AB12-34CD/Music", displayPath(File("/storage/AB12-34CD"), File("/storage/AB12-34CD/Music"), primary = false))
    }
}
