package com.oni3xe.cybrfiles.model

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Round4Test {
    private val file = Entry(File("/sd/a.txt"), directory = false, bytes = 1, modified = 0)
    private val dir = Entry(File("/sd/Music"), directory = true, bytes = 0, modified = 0)

    @Test fun okActionResolution() {
        val off = Selection()
        assertEquals(OkAction.OPEN, okAction(false, false, false, file, off))
        assertEquals(OkAction.OPEN, okAction(false, false, false, dir, off))
        assertEquals(OkAction.NONE, okAction(false, false, false, null, off))
        assertEquals(OkAction.OPEN, okAction(false, false, atVolumes = true, current = null, selection = off))
        val on = Selection(mode = true, paths = setOf(file.file.path))
        assertEquals(OkAction.UNSELECT, okAction(false, false, false, file, on))
        assertEquals(OkAction.SELECT, okAction(false, false, false, dir, on))
        // Selected but select mode off: OK still opens.
        assertEquals(OkAction.OPEN, okAction(false, false, false, file, on.copy(mode = false)))
        assertEquals(OkAction.RUN, okAction(false, menuOpen = true, atVolumes = false, current = file, selection = on))
        assertEquals(OkAction.BUSY, okAction(busy = true, menuOpen = true, atVolumes = false, current = file, selection = on))
        assertEquals(listOf("OP", "SEL", "UNS", "RUN", "BSY", "---"), OkAction.entries.map { it.code })
        assertTrue(OkAction.entries.all { it.code.length == 3 || it.code.length == 2 })
    }

    @Test fun okKeysAreCentreAndEnterNotRight() {
        assertTrue(isOkKey(23)); assertTrue(isOkKey(66)); assertTrue(isOkKey(160))
        assertFalse(isOkKey(22))
        assertEquals(Nav.ENTER, keyNavigation(22))
    }

    @Test fun mimeResolution() {
        val platform = mapOf("pdf" to "application/pdf", "jpg" to "image/jpeg", "apk" to "application/zip")
        val lookup: (String) -> String? = { platform[it] }
        assertEquals("application/pdf", resolveMime("cv.PDF", lookup))
        assertEquals("image/jpeg", resolveMime("a.b.jpg", lookup))
        assertEquals(APK_MIME, resolveMime("OniDocs.apk", lookup))
        assertEquals(APK_MIME, resolveMime("X.APK") { null })
        assertEquals("text/markdown", resolveMime("readme.md") { null })
        assertEquals("*/*", resolveMime("data.xyz", lookup))
        assertEquals("*/*", resolveMime("README", lookup))
        assertEquals("*/*", resolveMime(".bashrc", lookup))
        assertEquals("// NO APP CAN OPEN .xyz", noAppMessage("data.XYZ"))
        assertEquals("// NO APP CAN OPEN THIS FILE", noAppMessage("README"))
    }
}
