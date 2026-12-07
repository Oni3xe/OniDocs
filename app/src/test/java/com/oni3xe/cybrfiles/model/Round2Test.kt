package com.oni3xe.cybrfiles.model

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Round2Test {
    private val root: File = Files.createTempDirectory("vol").toFile()

    @Test fun selectModeAddsWhatItPassesOnly() {
        var s = Selection()
        s = s.passOver("/a")
        assertTrue(s.paths.isEmpty())
        s = s.toggleMode("/a")
        assertEquals(setOf("/a"), s.paths)
        s = s.passOver("/b").passOver("/c")
        assertEquals(setOf("/a", "/b", "/c"), s.paths)
        s = s.toggleMode("/c")
        assertFalse(s.mode)
        s = s.passOver("/d").passOver("/e")
        assertEquals(3, s.paths.size)
        s = s.toggleMode("/f").passOver("/g")
        assertEquals(setOf("/a", "/b", "/c", "/f", "/g"), s.paths)
    }

    @Test fun longPressTogglesAndTargetsFallBack() {
        var s = Selection().toggle("/x")
        assertEquals(setOf("/x"), s.paths)
        s = s.toggle("/x")
        assertTrue(s.paths.isEmpty())
        assertEquals(listOf(File("/cur")), s.targets(File("/cur")))
        assertEquals(listOf(File("/a"), File("/b")), s.toggle("/b").toggle("/a").targets(File("/cur")))
        assertTrue(Selection().targets(null).isEmpty())
        assertEquals(setOf("/keep"), Selection(paths = setOf("/keep", "/gone")).prune { it == "/keep" }.paths)
        assertTrue(Selection(mode = true, paths = setOf("/a")).clear().let { it.mode && it.paths.isEmpty() })
    }

    @Test fun repeatRates() {
        assertEquals(1, RepeatRate.stepsAt(Nav.DOWN, 0))
        assertEquals(1, RepeatRate.stepsAt(Nav.DOWN, 749))
        assertEquals(2, RepeatRate.stepsAt(Nav.DOWN, 750))
        // ~4/s vertical after the hold: 1 s of repeating adds 4 steps.
        assertEquals(RepeatRate.stepsAt(Nav.UP, 750) + 4, RepeatRate.stepsAt(Nav.UP, 1750))
        // ~2/s horizontal.
        assertEquals(RepeatRate.stepsAt(Nav.ENTER, 750) + 2, RepeatRate.stepsAt(Nav.ENTER, 1750))
        assertEquals(RepeatRate.stepsAt(Nav.PARENT, 750) + 2, RepeatRate.stepsAt(Nav.PARENT, 1750))
    }

    @Test fun clickerZones() {
        assertNull(ringDirection(3f, 3f, 10f))
        assertEquals(Nav.UP, ringDirection(2f, -20f, 10f))
        assertEquals(Nav.DOWN, ringDirection(-2f, 20f, 10f))
        assertEquals(Nav.PARENT, ringDirection(-20f, 5f, 10f))
        assertEquals(Nav.ENTER, ringDirection(20f, -5f, 10f))
        assertEquals(ClickerZone.Center, clickerZone(5f, 5f, 20f, 60f))
        assertEquals(ClickerZone.Ring(Nav.UP), clickerZone(0f, -40f, 20f, 60f))
        assertEquals(ClickerZone.Ring(Nav.ENTER), clickerZone(40f, 0f, 20f, 60f))
        assertNull(clickerZone(70f, 0f, 20f, 60f))
    }

    @Test fun deletePlanning() {
        val dir = File(root, "d").apply { mkdir() }
        val child = File(dir, "c.txt").apply { writeText("c") }
        val other = File(root, "o.txt").apply { writeText("o") }
        val outside = Files.createTempFile("out", ".txt").toFile()
        val plan = planDelete(root, listOf(dir, child, other, other, File(root, "missing"), root, outside))
        assertEquals(listOf(dir, other), plan.targets)
        assertEquals(listOf("missing", "volume root", "outside volumes"), plan.refused.map { it.second })
        val link = File(root, "link")
        runCatching { Files.createSymbolicLink(link.toPath(), outside.toPath()) }.onSuccess {
            assertEquals("symbolic link", planDelete(root, listOf(link)).refused.single().second)
        }
    }

    @Test fun deleteRemovesTreeButNotLinkTargets() {
        val store = FileStore(root)
        val outsideDir = Files.createTempDirectory("keep").toFile()
        val keep = File(outsideDir, "precious.txt").apply { writeText("p") }
        val tree = File(root, "t").apply { mkdirs(); File(this, "a/b").mkdirs(); File(this, "a/b/f.txt").writeText("f") }
        runCatching { Files.createSymbolicLink(File(tree, "a/escape").toPath(), outsideDir.toPath()) }
        store.delete(tree)
        assertFalse(tree.exists())
        assertTrue(keep.exists())
        assertTrue(runCatching { store.delete(root) }.isFailure)
        assertTrue(runCatching { store.delete(Files.createTempFile("x", "").toFile()) }.isFailure)
    }

    @Test fun volumesAndCrossVolumeMove() {
        val sd = Files.createTempDirectory("sd").toFile()
        val roots = listOf(root, sd)
        val src = File(root, "m.txt").apply { writeText("move me") }
        assertEquals(root.canonicalFile, volumeRootOf(roots, src)!!.canonicalFile)
        assertTrue(crossesVolume(roots, src, sd))
        assertFalse(crossesVolume(roots, src, File(root, "x").apply { mkdir() }))
        assertEquals(PasteDecision.READY, planPaste(roots, src, sd))
        assertEquals(PasteDecision.OUTSIDE_VOLUME, planPaste(listOf(root), src, sd))
        val store = FileStore { roots }
        store.paste(src, TransferKind.CUT, sd, overwrite = false)
        assertFalse(src.exists())
        assertEquals("move me", File(sd, "m.txt").readText())
        // Folder across volumes: copy, then delete the source tree.
        val tree = File(sd, "tree").apply { mkdir(); File(this, "n.txt").writeText("n") }
        store.paste(tree, TransferKind.CUT, root, overwrite = false)
        assertFalse(tree.exists())
        assertEquals("n", File(root, "tree/n.txt").readText())
        assertTrue(planDelete(roots, listOf(sd)).targets.isEmpty())
    }
}
