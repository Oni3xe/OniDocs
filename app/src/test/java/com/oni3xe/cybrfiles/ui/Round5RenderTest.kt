package com.oni3xe.cybrfiles.ui

import android.graphics.Bitmap
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.theme.ChromekitTheme
import com.oni3xe.chromekit.theme.rememberChromekitThemeState
import com.oni3xe.cybrfiles.model.Nav
import com.oni3xe.cybrfiles.model.OkAction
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

/** Round 5: SIZE / HEIGHT sliders and unselect mode, rendered headless and checked for clamping. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Round5RenderTest {
    @get:Rule val compose = createComposeRule()
    private var controller: FilesController? = null

    private fun home(): File = Files.createTempDirectory("home5").toFile().apply {
        listOf("DCIM", "Documents", "Download", "Music").forEach { File(this, it).mkdir() }
        writeDocuments(this)
        writeTestImage(File(this, "Documents/shot.png"))
    }

    /** Clicker top never above the list (under the header), bottom never below the window. */
    private fun assertClamped() {
        val pad = compose.onAllNodesWithContentDescription("Clicker", substring = true).fetchSemanticsNodes().single().boundsInRoot
        val header = compose.onNodeWithText("// OniDocs", substring = true).getBoundsInRoot()
        val root = compose.onRoot().getBoundsInRoot()
        val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
        assertTrue("pad bottom ${pad.bottom} vs window ${root.bottom.value * density}", pad.bottom <= root.bottom.value * density + 1f)
        assertTrue("pad top ${pad.top} vs header ${header.bottom.value * density}", pad.top >= header.bottom.value * density - 1f)
    }

    /** Clicker bottom edge [expectedDp] (± 24dp for the frame, insets and padding) above the window bottom. */
    private fun assertBottomGap(expectedDp: Float) {
        val pad = compose.onAllNodesWithContentDescription("Clicker", substring = true).fetchSemanticsNodes().single().boundsInRoot
        val root = compose.onRoot().getBoundsInRoot()
        val density = compose.onRoot().fetchSemanticsNode().layoutInfo.density.density
        val gap = root.bottom.value - pad.bottom / density
        assertTrue("gap ${gap}dp, want about ${expectedDp}dp", kotlin.math.abs(gap - expectedDp) < 24f)
    }

    /** No bottom buttons at all: no dock, no [ SET ] [ PRV ] [ ACT ] [ SEL ] strip. */
    private fun assertNoButtons() {
        listOf("Create a folder or file", "More", "Back", "Settings", "Toggle preview", "Action menu", "Select mode off", "Select mode on")
            .forEach { compose.onNodeWithContentDescription(it).assertDoesNotExist() }
    }

    private fun render(size: String) {
        val home = home()
        lateinit var c: FilesController
        compose.setContent {
            val scope = rememberCoroutineScope()
            val theme = rememberChromekitThemeState()
            ChromekitTheme(theme) {
                c = remember { FilesController(home, scope, MemoryPrefs()) { } }.also { controller = it }
                FramedWindow(theme) {
                    OniDocsRoot(c, theme, hasAccess = true) { }
                }
            }
        }
        compose.runOnIdle { c.reload() }
        compose.waitUntil(5_000) { c.columns.current.entries.isNotEmpty() }
        compose.runOnIdle { c.navigate(Nav.DOWN) }
        compose.runOnIdle { c.navigate(Nav.ENTER) }
        compose.waitUntil(5_000) { c.columns.current.entries.size == 7 }
        compose.runOnIdle { repeat(5) { c.navigate(Nav.DOWN) } } // shot.png
        compose.runOnIdle { c.togglePreview() }
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Preview of shot.png").fetchSemanticsNodes().isNotEmpty() }
        assertNoButtons()

        save(size, "default"); assertBottomGap(0f)
        compose.runOnIdle { c.setScale(0.1f) }
        compose.runOnIdle { assertEquals(0.75f, c.padScale) }
        save(size, "size-min"); assertClamped()
        compose.runOnIdle { c.setScale(9f) }
        compose.runOnIdle { assertEquals(1.5f, c.padScale) }
        save(size, "size-max"); assertClamped()
        // HEIGHT 100: the clicker's bottom edge about a third of the window up (the preview does not change it).
        val third = compose.onRoot().getBoundsInRoot().bottom.value / 3f
        compose.runOnIdle { c.setScale(1f); c.setHeight(1f) }
        save(size, "height-top"); assertClamped(); assertBottomGap(third)
        compose.runOnIdle { c.setHeight(0.5f) }
        save(size, "height-half"); assertClamped(); assertBottomGap(third / 2f)
        compose.runOnIdle { c.setHeight(1f); c.setScale(1.5f) }
        save(size, "height-top-size-max"); assertClamped()
        compose.runOnIdle { c.setScale(0.75f) }
        save(size, "height-top-size-min"); assertClamped()
        compose.runOnIdle { c.setScale(1f); c.setHeight(0f) }
        save(size, "height-bottom"); assertClamped(); assertBottomGap(0f)
        compose.runOnIdle { c.togglePreview(); c.setHeight(1f) }
        save(size, "height-top-no-preview"); assertClamped(); assertBottomGap(third)
        compose.runOnIdle { c.setHeight(0f); c.togglePreview() }

        // Unselect mode: select budget..report (select mode), then toggle unselect mode and walk back up.
        compose.runOnIdle { repeat(4) { c.navigate(Nav.UP) } }
        compose.runOnIdle { c.centre(CentreGesture.TAP) }
        compose.runOnIdle { repeat(3) { c.navigate(Nav.DOWN) } }
        compose.runOnIdle { assertEquals(4, c.selection.paths.size) }
        compose.runOnIdle { c.centre(CentreGesture.DOUBLE_TAP) }
        compose.runOnIdle { assertTrue(c.selection.unselect); assertTrue(!c.selection.mode); assertEquals(3, c.selection.paths.size) }
        compose.runOnIdle { c.navigate(Nav.UP) }
        compose.runOnIdle { assertEquals(2, c.selection.paths.size); assertEquals(OkAction.SELECT, c.okAction) }
        compose.onNodeWithText("> UNSELECT", substring = true).assertExists()
        compose.onNodeWithContentDescription("centre UNS", substring = true).assertExists()
        save(size, "unselect-mode")
        compose.runOnIdle { c.centre(CentreGesture.DOUBLE_TAP) }
        compose.runOnIdle { assertTrue(!c.selection.unselect && !c.selection.mode) }

        // Settings > Clicker sliders, driven through their semantics.
        compose.runOnIdle { c.centre(CentreGesture.LONG_PRESS) }
        compose.onNodeWithText("SETTINGS").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Size").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(1.27f) }
        compose.onNodeWithContentDescription("Height").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(0.42f) }
        compose.runOnIdle { assertEquals(1.25f, c.padScale); assertEquals(0.4f, c.padHeight) }
        compose.onNodeWithText("40").assertExists()
        save(size, "settings-sliders")
    }

    private fun save(size: String, name: String) {
        compose.runOnIdle { controller?.touched() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        val dir = System.getProperty("cybrfiles.screenshotDir") ?: return
        File(dir, "r5").mkdirs()
        File(dir, "r5/$size-$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(sdk = [34], qualifiers = "w360dp-h780dp-port-xhdpi") fun portrait360() = render("portrait-360")
    @Test @Config(sdk = [34], qualifiers = "w412dp-h900dp-port-xhdpi") fun portrait412() = render("portrait-412")
    @Test @Config(sdk = [34], qualifiers = "w840dp-h400dp-land-xhdpi") fun landscape() = render("landscape-840")
}
