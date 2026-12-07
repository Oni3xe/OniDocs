package com.oni3xe.cybrfiles.ui

import android.graphics.Bitmap
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.oni3xe.chromekit.theme.ChromekitTheme
import com.oni3xe.chromekit.theme.rememberChromekitThemeState
import com.oni3xe.cybrfiles.model.Nav
import com.oni3xe.cybrfiles.model.OkAction
import com.oni3xe.cybrfiles.model.Volume
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RobolectricTestRunner

/** Renders every round-2 screen headless (no emulator on the box) and drives it through the UI. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenRenderTest {
    @get:Rule val compose = createComposeRule()
    private var controller: FilesController? = null

    private fun home(): File = Files.createTempDirectory("home").toFile().apply {
        listOf("DCIM", "Documents", "Download", "Music", "Pictures").forEach { File(this, it).mkdir() }
        File(this, "Documents/notes").mkdir()
        (1..30).forEach { File(this, "Documents/notes/note-%02d-quarterly-review-meeting-minutes-final.md".format(it)).writeText("n") }
        listOf("drafts", "scans").forEach { File(this, "Documents/notes/$it").mkdir() }
        listOf("track.flac", "clip.mp4", "backup.zip", "Main.kt", "OniDocs.apk", "quarterly-review-meeting-notes-final.md", "very-long-filename-to-sit-under-the-clicker-pad.txt").forEach { File(this, "Documents/notes/$it").writeText("x") }
        File(this, "Documents/report-2026.pdf").writeBytes(ByteArray(48_213))
        File(this, "Documents/todo.txt").writeText("ship OniDocs")
        listOf("budget.ods", "cv.pdf", "keys.txt", "letter.odt").forEach { File(this, "Documents/$it").writeText(it) }
        File(this, "readme.md").writeText("# hi")
        writeTestImage(File(this, "Documents/shot.png"))
    }

    private fun render(size: String) {
        val home = home()
        val sd = Files.createTempDirectory("sd").toFile().apply { File(this, "Podcasts").mkdir() }
        val volumes = testVolumes(home, sd)
        lateinit var c: FilesController
        compose.setContent {
            val scope = rememberCoroutineScope()
            val theme = rememberChromekitThemeState()
            ChromekitTheme(theme) {
                c = remember { FilesController(volumes, scope, MemoryPrefs()) { } }.also { controller = it }
                FramedWindow(theme) {
                    OniDocsRoot(c, theme, hasAccess = true) { }
                }
            }
        }
        compose.runOnIdle { c.reload() }
        compose.waitUntil(5_000) { c.columns.current.entries.isNotEmpty() }
        compose.runOnIdle { c.navigate(Nav.DOWN) }
        compose.runOnIdle { c.navigate(Nav.ENTER) }
        compose.waitUntil(5_000) { c.columns.current.entries.size == 8 && c.parentEntries.isNotEmpty() }
        assertEquals("Documents", c.columns.current.directory.name)
        // shot.png: notes/, budget, cv, keys, letter, report, shot
        compose.runOnIdle { repeat(6) { c.navigate(Nav.DOWN) } }
        compose.runOnIdle { c.togglePreview() }
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Preview of shot.png").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("// OniDocs", substring = true).assertExists()
        compose.onNodeWithText("// OniDocs", substring = true).assertExists()
        // The clicker is the only control: its centre reads what a single tap does (SEL by default);
        // hardware OK still opens.
        compose.runOnIdle { assertEquals(OkAction.OPEN, c.okAction) }
        compose.onNodeWithContentDescription("centre SEL", substring = true).assertExists()
        save(size, "clicker-image")
        // Folder preview with long names running under the pad.
        compose.runOnIdle { repeat(6) { c.navigate(Nav.UP) } }
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Contents of notes").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("more", substring = true).fetchSemanticsNodes().isNotEmpty() }
        save(size, "clicker-folder")
        compose.runOnIdle { c.navigate(Nav.DOWN) }

        // Select mode: toggle on at "budget", walk down 2, off, skip one, on again, one more.
        val clicker = compose.onNodeWithContentDescription("Clicker", substring = true)
        compose.runOnIdle { c.touched() }; compose.waitForIdle()
        clicker.performTouchInput { click(center) } // single tap (after the double-tap timeout): select mode on
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertTrue(c.selection.mode) }
        compose.runOnIdle { c.navigate(Nav.DOWN); c.navigate(Nav.DOWN); c.toggleSelectMode(); c.navigate(Nav.DOWN); c.toggleSelectMode(); c.navigate(Nav.DOWN); c.toggleSelectMode() }
        compose.runOnIdle { assertEquals(5, c.selection.paths.size); assertFalse(c.selection.mode) }
        // Single tap: select mode on again; single tap again turns it off. The selection stays.
        compose.runOnIdle { c.touched() }; compose.waitForIdle()
        clicker.performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertTrue(c.selection.mode); assertEquals(5, c.selection.paths.size) }
        compose.runOnIdle { c.touched() }; compose.waitForIdle()
        clicker.performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertFalse(c.selection.mode); assertEquals(5, c.selection.paths.size) }
        // Double tap: unselect mode (the current item leaves the selection), centre reads UNS.
        compose.runOnIdle { c.touched() }; compose.waitForIdle()
        clicker.performTouchInput { doubleClick(center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertTrue(c.selection.unselect); assertFalse(c.selection.mode); assertEquals(4, c.selection.paths.size) }
        compose.onNodeWithContentDescription("centre UNS", substring = true).assertExists()
        save(size, "select-uns")
        // One tap leaves unselect mode (no double tap needed).
        compose.runOnIdle { c.touched() }; compose.waitForIdle()
        clicker.performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { assertFalse(c.selection.unselect); assertFalse(c.selection.mode) }
        // Hardware OK keeps toggling the item under the cursor in select mode.
        compose.runOnIdle {
            c.toggleSelectMode(); assertEquals(5, c.selection.paths.size)
            assertEquals(OkAction.UNSELECT, c.okAction); c.ok(); assertEquals(4, c.selection.paths.size)
            c.ok(); assertEquals(5, c.selection.paths.size); c.toggleSelectMode()
        }

        // Long-press: the option menu, Settings first.
        compose.runOnIdle { c.touched() }; compose.waitForIdle()
        clicker.performTouchInput { longClick(center) }
        compose.runOnIdle { assertTrue(c.menuOpen); assertEquals(MenuItem.SETTINGS, c.menuItems().last()) }
        compose.onNodeWithText("DELETE (5)").assertExists()
        save(size, "action-menu")
        compose.onNodeWithText("DELETE (5)").performScrollTo().performClick()
        compose.waitUntil(5_000) { c.dialog is Dialog.Delete }
        compose.onNodeWithText("! DELETE 5 ITEMS").assertExists()
        save(size, "delete-confirm")
        compose.onNodeWithContentDescription("Back, delete nothing").performClick()
        compose.runOnIdle { assertTrue(c.dialog == null) }

        // Settings (option menu > SETTINGS): THEME first, then the app's sections; the system back closes it.
        compose.runOnIdle { c.openMenu() }
        compose.onNodeWithText("SETTINGS").performScrollTo().performClick()
        compose.onNodeWithText("THEME").assertExists()
        compose.onNodeWithText("Follow the launcher", substring = true).assertExists()
        save(size, "settings-themes")
        compose.onNodeWithText("CLICKER").performScrollTo()
        save(size, "settings-input")
        compose.runOnIdle { c.back() }
        compose.runOnIdle { assertTrue(c.page == null) }

        // Volume picker: ← at the volume root opens VOLUMES.
        compose.runOnIdle { c.navigate(Nav.PARENT); c.navigate(Nav.PARENT) }
        compose.runOnIdle { assertTrue(c.atVolumes) }
        compose.runOnIdle { c.navigate(Nav.DOWN) }
        save(size, "volumes")
    }

    private fun save(size: String, name: String) {
        compose.runOnIdle { controller?.touched() }
        compose.mainClock.advanceTimeBy(400)
        val dir = System.getProperty("cybrfiles.screenshotDir") ?: return
        File(dir, "r4").mkdirs()
        File(dir, "r4/$size-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h780dp-port-xhdpi") fun portrait360() = render("portrait-360")
    @Test @Config(sdk = [34], qualifiers = "w412dp-h900dp-port-xhdpi") fun portrait412() = render("portrait-412")
    @Test @Config(sdk = [34], qualifiers = "w840dp-h400dp-land-xhdpi") fun landscape() = render("landscape-840")
}
