package com.oni3xe.cybrfiles.ui

import android.graphics.Bitmap
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.oni3xe.chromekit.theme.ChromekitTheme
import com.oni3xe.chromekit.theme.rememberChromekitThemeState
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** r5b: tapping the parent column and the VOLUMES peek, driven through real touches. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ParentTapRenderTest {
    @get:Rule val compose = createComposeRule()
    private var controller: FilesController? = null

    private fun home(): File = Files.createTempDirectory("home5b").toFile().apply {
        listOf("DCIM", "Documents", "Music").forEach { File(this, it).mkdir() }
        listOf("archive", "notes").forEach { File(this, "Documents/$it").mkdir() }
        listOf("2024-taxes.pdf", "old-cv.odt", "scan-001.png", "receipts.zip").forEach { File(this, "Documents/archive/$it").writeText(it) }
        listOf("ideas.md", "todo.md").forEach { File(this, "Documents/notes/$it").writeText(it) }
        listOf("budget.ods", "cv.pdf", "keys.txt").forEach { File(this, "Documents/$it").writeText(it) }
    }

    /** The leftmost node showing [text]: the parent / VOLUMES peek column. */
    private fun leftmost(text: String): SemanticsNodeInteraction {
        val nodes = compose.onAllNodesWithText(text, substring = true)
        val i = nodes.fetchSemanticsNodes().withIndex().minBy { it.value.boundsInRoot.left }.index
        return nodes[i]
    }

    private fun render(size: String) {
        val home = home()
        val sd = Files.createTempDirectory("sd").toFile().apply { File(this, "Podcasts").mkdir(); File(this, "Backups").mkdir() }
        val volumes = testVolumes(home, sd)
        lateinit var c: FilesController
        compose.setContent {
            val scope = rememberCoroutineScope()
            val theme = rememberChromekitThemeState()
            ChromekitTheme(theme) {
                c = remember { FilesController(volumes, scope, MemoryPrefs()) { } }.also { controller = it }
                FramedWindow(theme) { FilesScreen(c) }
            }
        }
        compose.runOnIdle { c.enterVolume(0) }
        compose.waitUntil(5_000) { c.columns.current.entries.size == 3 }
        // VOLUMES peek: tap the SD card -> VOLUMES list with the cursor on it; tap again -> its root.
        save(size, "volumes-before")
        leftmost("EXT").performClick()
        compose.runOnIdle { assertTrue(c.atVolumes); assertEquals(1, c.volumeIndex) }
        save(size, "volumes-after-tap")
        compose.onAllNodesWithText("SanDisk SD card", substring = true)[0].performClick()
        compose.waitUntil(5_000) { !c.atVolumes && c.columns.root == sd && c.columns.current.entries.size == 2 }
        save(size, "volumes-enter")
        compose.runOnIdle { c.tapVolumePeek(0) }
        compose.runOnIdle { c.tapVolume(0) }
        compose.waitUntil(5_000) { c.columns.root == home && c.columns.current.entries.size == 3 }

        // Into Documents/notes with the preview on.
        compose.runOnIdle { c.togglePreview() }
        compose.runOnIdle { c.tap(1); c.tap(1) }
        compose.waitUntil(5_000) { c.columns.current.directory.name == "Documents" && c.columns.current.entries.size == 5 }
        compose.runOnIdle { c.tap(1); c.tap(1) }
        compose.waitUntil(5_000) { c.columns.current.directory.name == "notes" && c.parentEntries.size == 5 }
        save(size, "parent-before")
        // Tap archive/ in the parent column: middle = Documents, cursor on archive, preview lists it.
        leftmost("archive").performClick()
        compose.waitUntil(5_000) { c.columns.current.directory.name == "Documents" && c.columns.current.selected?.name == "archive" }
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Contents of archive").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { assertTrue(c.selection.paths.isEmpty()) }
        save(size, "parent-after-tap")
        // Tap the current folder's own entry (Documents, in the parent column): up one, cursor on it.
        leftmost("Documents").performClick()
        compose.waitUntil(5_000) { c.columns.layers.size == 1 && c.columns.current.selected?.name == "Documents" }
        compose.runOnIdle { assertFalse(c.atVolumes) }
        save(size, "parent-tap-current")
    }

    private fun save(size: String, name: String) {
        compose.runOnIdle { controller?.touched() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        val dir = System.getProperty("cybrfiles.screenshotDir") ?: return
        File(dir, "r5b").mkdirs()
        File(dir, "r5b/$size-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h780dp-port-xhdpi") fun portrait360() = render("portrait-360")
    @Test @Config(sdk = [34], qualifiers = "w840dp-h400dp-land-xhdpi") fun landscape() = render("landscape-840")
}
