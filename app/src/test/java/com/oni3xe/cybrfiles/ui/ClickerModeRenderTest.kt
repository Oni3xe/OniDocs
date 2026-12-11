package com.oni3xe.cybrfiles.ui

import android.graphics.Bitmap
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import com.oni3xe.chromekit.Tokens
import com.oni3xe.chromekit.theme.ChromekitTheme
import com.oni3xe.chromekit.theme.rememberChromekitThemeState
import com.oni3xe.cybrfiles.model.Nav
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The clicker centre lit by mode: SELECT cyan, UNSELECT primary red (#FF646D). Renders headless and counts lit pixels in the clicker corner. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-port-xhdpi")
class ClickerModeRenderTest {
    @get:Rule val compose = createComposeRule()
    private var controller: FilesController? = null

    private fun count(bmp: Bitmap, argb: Int): Int {
        var n = 0
        // Only the clicker corner (bottom right): the status line and list rows use cyan and red too.
        for (y in bmp.height * 4 / 5 until bmp.height) for (x in bmp.width * 11 / 20 until bmp.width) if (bmp.getPixel(x, y) == argb) n++
        return n
    }

    private fun shot(name: String): Bitmap {
        compose.runOnIdle { controller?.touched() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        System.getProperty("cybrfiles.screenshotDir")?.let { dir ->
            File(dir, "clicker").mkdirs()
            File(dir, "clicker/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return bmp
    }

    @Test fun selectIsCyanUnselectIsRed() {
        val home = Files.createTempDirectory("clkmode").toFile().apply { listOf("a", "b", "c").forEach { File(this, "$it.txt").writeText(it) } }
        lateinit var c: FilesController
        compose.setContent {
            val scope = rememberCoroutineScope()
            val theme = rememberChromekitThemeState()
            ChromekitTheme(theme) {
                c = remember { FilesController(home, scope, MemoryPrefs()) { } }.also { controller = it }
                FramedWindow(theme) { OniDocsRoot(c, theme, hasAccess = true) { } }
            }
        }
        compose.runOnIdle { c.reload() }
        compose.waitUntil(5_000) { c.columns.current.entries.size == 3 }
        compose.onAllNodesWithContentDescription("Clicker", substring = true).fetchSemanticsNodes().single()
        val cyan = Tokens.Color.CYAN.toInt()
        val red = Tokens.Color.RED.toInt()
        val normal = shot("normal")
        compose.runOnIdle { c.centreTap() } // SELECT
        val select = shot("select")
        compose.runOnIdle { c.exitModes(); c.navigate(Nav.DOWN); c.toggleUnselectMode() }
        val unselect = shot("unselect")
        // Cyan stays rare in normal and unselect, and shows up in select; red grows in unselect (thick lit ring + label).
        assertTrue("select lights cyan", count(select, cyan) > count(normal, cyan) + 50)
        assertTrue("unselect has no extra cyan", count(unselect, cyan) <= count(normal, cyan) + 10)
        assertTrue("unselect lights red", count(unselect, red) > count(normal, red) + 50)
    }
}
