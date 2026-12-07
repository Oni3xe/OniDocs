package com.oni3xe.cybrfiles.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.theme.ChromekitTheme
import com.oni3xe.chromekit.theme.rememberChromekitThemeState
import com.oni3xe.cybrfiles.model.Nav
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * OniDocs (exception to layout v2): no bottom buttons at all. The circle clicker is the only control; its centre
 * long-press opens the option menu right above it (Settings first). The grant screen has in-page `[ GRANT ] [ SET ]`,
 * Settings closes with the system back; Back instead of Cancel with the discard confirmation, separator lists.
 * Shots go to `<screenshotDir>/v2/`; the clicker shots also to `<screenshotDir>/clicker/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayoutV2RenderTest {
    @get:Rule val compose = createComposeRule()
    private var controller: FilesController? = null

    private fun home(): File = Files.createTempDirectory("v2").toFile().apply {
        listOf("DCIM", "Documents", "Download", "Music", "Pictures").forEach { File(this, it).mkdir() }
        writeDocuments(this)
        File(this, "readme.md").writeText("# hi")
    }

    private fun render(size: String) {
        val home = home()
        val sd = Files.createTempDirectory("sd").toFile().apply { File(this, "Podcasts").mkdir() }
        val volumes = testVolumes(home, sd)
        lateinit var c: FilesController
        var access by mutableStateOf(false)
        compose.setContent {
            val scope = rememberCoroutineScope()
            val theme = rememberChromekitThemeState()
            ChromekitTheme(theme) {
                c = remember { FilesController(volumes, scope, MemoryPrefs()) { } }.also { controller = it }
                FramedWindow(theme) { ProvideHudGlitch { OniDocsRoot(c, theme, access) { } } }
            }
        }
        // No access yet: explanation + in-page [ GRANT ] [ SET ].
        assertNoDock()
        compose.onNodeWithContentDescription("Grant all files access").assertExists()
        save(size, "grant")
        compose.runOnIdle { access = true; c.reload() }
        compose.waitUntil(5_000) { c.columns.current.entries.isNotEmpty() }
        compose.runOnIdle { c.navigate(Nav.DOWN); c.navigate(Nav.ENTER) }
        compose.waitUntil(5_000) { c.columns.current.entries.size == 6 && c.parentEntries.isNotEmpty() }
        assertNoButtons()
        assertClickerOnly()
        assertTrue(compose.onAllNodesWithText("CANCEL", substring = true, ignoreCase = true).fetchSemanticsNodes().isEmpty())
        save(size, "main"); save(size, "browser", "clicker")
        compose.runOnIdle { c.togglePreview() }
        save(size, "main-preview")
        compose.runOnIdle { c.togglePreview() }

        // Create: from the action menu ([ ACT ] > NEW FILE / NEW FOLDER), name window, [ BACK ] [ CREATE ].
        compose.runOnIdle { c.run(MenuItem.NEW_FILE) }
        compose.runOnIdle { assertTrue(c.dialog is Dialog.Name) }
        save(size, "create")
        // Back with nothing typed leaves at once.
        compose.onNodeWithText("BACK", ignoreCase = true, substring = true).performClick()
        compose.runOnIdle { assertTrue(c.dialog == null) }
        // Typed, then Back: the discard confirmation; Keep editing stays, Discard leaves.
        compose.runOnIdle { c.run(MenuItem.NEW_FILE) }
        compose.onNode(hasSetTextAction()).performTextInput("plan.md")
        save(size, "create-file-typed")
        compose.onNodeWithText("BACK", ignoreCase = true, substring = true).performClick()
        compose.onNodeWithText("DISCARD CHANGES?").assertExists()
        saveDialog(size, "create-back-confirm")
        compose.onNodeWithText("KEEP EDITING", ignoreCase = true, substring = true).performClick()
        compose.runOnIdle { assertTrue(c.dialog is Dialog.Name) }
        compose.onNodeWithText("OK", ignoreCase = true).performClick()
        compose.waitUntil(5_000) { File(home, "Documents/plan.md").isFile }
        compose.runOnIdle { assertTrue(c.dialog == null) }

        // Rename keeps the same window (from the action menu).
        compose.runOnIdle { c.run(MenuItem.RENAME) }
        save(size, "rename")
        compose.runOnIdle { c.dialog = null }
        // Long-press on the clicker centre: the option menu right above the clicker, Settings first.
        val clicker = compose.onNodeWithContentDescription("Clicker", substring = true)
        compose.runOnIdle { c.touched() }; compose.waitForIdle()
        clicker.performTouchInput { longClick(center) }
        compose.runOnIdle { assertTrue(c.menuOpen) }
        val menu = compose.onNodeWithContentDescription("Option menu", useUnmergedTree = true).getBoundsInRoot()
        val pad = clicker.getBoundsInRoot()
        assertTrue("menu above the clicker $menu $pad", menu.bottom <= pad.top + 1.dp && pad.top - menu.bottom < 16.dp)
        // File operations first, Settings last; no select/unselect mode or copy path rows.
        compose.runOnIdle { assertEquals(MenuItem.OPEN, c.menuItems().first()); assertEquals(MenuItem.SETTINGS, c.menuItems().last()) }
        listOf("Select mode", "Unselect mode", "Copy path").forEach { compose.onNodeWithContentDescription(it, useUnmergedTree = true).assertDoesNotExist() }
        val rows = listOf("Open", "Copy").map { compose.onNodeWithContentDescription(it, useUnmergedTree = true).getBoundsInRoot().top }
        assertEquals(rows.sortedBy { it.value }, rows)
        // Opaque: the menu fill has no transparency.
        save(size, "option-menu-opaque", "clicker")
        // The clicker moves inside the menu, not the files.
        val before = compose.runOnIdle { c.columns.current.selected?.file }
        compose.runOnIdle { c.touched() }; compose.waitForIdle()
        clicker.performTouchInput { click(Offset(center.x, center.y + height * 0.35f)) } // ring ↓
        compose.runOnIdle { assertEquals(1, c.menuIndex); assertEquals(before, c.columns.current.selected?.file) }
        clicker.performTouchInput { click(Offset(center.x, center.y + height * 0.35f)) }
        clicker.performTouchInput { click(Offset(center.x - width * 0.35f, center.y)) } // ring ←: no effect on the menu
        compose.runOnIdle { assertEquals(2, c.menuIndex); assertTrue(c.menuOpen); assertEquals(before, c.columns.current.selected?.file) }
        save(size, "option-menu-highlight", "clicker")
        save(size, "action-menu"); save(size, "option-menu", "clicker")
        compose.runOnIdle { c.centre(CentreGesture.LONG_PRESS) } // long-press again closes it
        compose.runOnIdle { assertTrue(!c.menuOpen) }

        // Option menu > SETTINGS: THEME first, no dock; the system back closes it.
        compose.runOnIdle { c.openMenu() }
        compose.onNodeWithText("SETTINGS").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Page.SETTINGS, c.page) }
        compose.onNodeWithText("THEME").assertExists()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
        save(size, "settings")
        // Settings > Clicker: only the clicker (no Joystick / Arrows), HEIGHT 0..100, the three centre gesture actions.
        compose.onNodeWithText("Joystick", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Arrows", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Size").performScrollTo()
        save(size, "settings-input")
        compose.onNodeWithContentDescription("Long press action").performScrollTo()
        compose.onNodeWithText("SELECT MODE").assertExists()
        compose.onNodeWithText("UNSELECT MODE").assertExists()
        compose.onNodeWithText("OPTIONS MENU").assertExists()
        save(size, "settings-gestures", "clicker")
        // Open the double tap picker: every assignable action, current one ticked; pick Preview, then back to the default.
        compose.onNodeWithContentDescription("Double tap action").performClick()
        compose.onNodeWithText("Unselect mode (default)").assertExists()
        save(size, "settings-double-tap-picker", "clicker")
        compose.onNodeWithText("Preview").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(CentreAction.PREVIEW, c.actionFor(CentreGesture.DOUBLE_TAP)) }
        compose.onNodeWithContentDescription("Double tap action").performClick()
        compose.onNodeWithText("Unselect mode (default)").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(CentreAction.UNSELECT_MODE, c.actionFor(CentreGesture.DOUBLE_TAP)) }
        compose.runOnIdle { c.back() } // the activity's BackHandler routes the system back here
        compose.runOnIdle { assertTrue(c.page == null) }

        // HEIGHT 100: the clicker's bottom edge about a third of the window up.
        compose.runOnIdle { c.setHeight(1f) }
        save(size, "height-100", "clicker")
        compose.runOnIdle { c.setHeight(0f) }

        compose.runOnIdle { c.navigate(Nav.PARENT); c.navigate(Nav.PARENT) }
        compose.runOnIdle { assertTrue(c.atVolumes) }
        save(size, "volumes")
    }

    /** No bottom dock: no CREATE, MORE or BACK button on the page. */
    private fun assertNoDock() {
        compose.onNodeWithContentDescription("Create a folder or file").assertDoesNotExist()
        compose.onNodeWithContentDescription("More").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    /** No [ SET ] [ PRV ] [ ACT ] [ SEL ] strip: no button of the old strip is on the page. */
    private fun assertNoButtons() {
        assertNoDock()
        listOf("Settings", "Toggle preview", "Action menu", "Select mode off", "Select mode on", "Unselect mode on")
            .forEach { compose.onNodeWithContentDescription(it).assertDoesNotExist() }
    }

    /** The circle clicker is the only control, at the bottom end of the window (HEIGHT 0). */
    private fun assertClickerOnly() {
        val root = compose.onRoot().getBoundsInRoot()
        val pad = compose.onNodeWithContentDescription("Clicker", substring = true).getBoundsInRoot()
        assertTrue("clicker at the bottom", root.bottom - pad.bottom < 24.dp)
        assertTrue("clicker at the end", root.right - pad.right < 24.dp)
    }

    private fun dir(sub: String = "v2"): File? = System.getProperty("cybrfiles.screenshotDir")?.let { File(it, sub).apply { mkdirs() } }

    private fun save(size: String, name: String, sub: String = "v2") {
        compose.runOnIdle { controller?.touched() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        val d = dir(sub) ?: return
        File(d, "$size-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun saveDialog(size: String, name: String) {
        compose.waitForIdle()
        val d = dir() ?: return
        File(d, "$size-$name.png").outputStream().use { compose.onNode(isDialog()).captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h780dp-port-xhdpi") fun portrait360() = render("portrait-360")
    @Test @Config(sdk = [34], qualifiers = "w411dp-h900dp-port-xhdpi") fun portrait411() = render("portrait-411")
    @Test @Config(sdk = [34], qualifiers = "w840dp-h400dp-land-xhdpi") fun landscape() = render("landscape-840")
}
