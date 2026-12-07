package com.oni3xe.cybrfiles.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.HudWindowButton
import com.oni3xe.chromekit.theme.ChromekitSettingsContent
import com.oni3xe.chromekit.theme.BackgroundMode
import com.oni3xe.cybrfiles.model.PadHeight
import com.oni3xe.cybrfiles.model.PadScale
import androidx.compose.foundation.layout.Column
import com.oni3xe.chromekit.theme.ChromekitSection
import com.oni3xe.chromekit.theme.ChromekitThemeState
import com.oni3xe.chromekit.theme.ChromekitToggleRow
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.chromekit.theme.LauncherThemeContract
import com.oni3xe.chromekit.theme.chromekitGlassBackground
import com.oni3xe.chromekit.views.BlurStyle
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.oni3xe.chromekit.hudPress
import com.oni3xe.chromekit.rememberHudPress
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** No bundled photo: local theme draws bg; launcher IMPORT (including shared DEFAULT) draws its wallpaper. */
@Composable
fun FilesBackdrop(state: ChromekitThemeState) {
    val tokens = state.tokens
    val mode = LauncherThemeContract.effectiveBackground(state.background, state.wallpaperUri)
    val following = state.followingLauncher
    val wallpaper = produceState<ImageBitmap?>(null, following, mode, state.wallpaperUri) {
        value = null
        if (following && mode == BackgroundMode.IMPORT) value = withContext(Dispatchers.IO) {
            runCatching { state.openSharedWallpaper()?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
        }
    }
    val layer = Modifier.fillMaxSize().chromekitGlassBackground(tokens)
    val image = wallpaper.value
    if (image != null) Image(image, null, layer, contentScale = ContentScale.Crop) else Box(layer.background(tokens.colors.bg))
}

/**
 * Settings (Layout v2): THEME first (the kit's [ChromekitSettingsContent]), then the app's sections.
 * No dock: the way out is the system back (OniDocs exception to layout v2). Settings apply at once,
 * so there is never an unsaved edit to confirm.
 */
@Composable
fun SettingsScreen(c: FilesController, state: ChromekitThemeState, hasAccess: Boolean, onManageAccess: () -> Unit) {
    val t = CybrTheme.tokens
    Column(Modifier.fillMaxSize()) {
        GlitchHeader("// $APP_NAME · SETTINGS")
        ChromekitSettingsContent(state, modifier = Modifier.weight(1f), appOptions = {
            ChromekitSection("Glass style") {
                if (state.followLauncher && !state.followingLauncher) Text("! LAUNCHER IS NOT SHARING A THEME; USING LOCAL", style = t.type.label, color = t.colors.warning)
                ChromekitToggleRow("Glass blur style (bloom and grain on Android 13+)", state.blurStyle == BlurStyle.GLASS) {
                    state.useBlurStyle(if (it) BlurStyle.GLASS else BlurStyle.PLAIN)
                }
            }
            ButtonStyleSection(state)
            ChromekitSection("Clicker") {
                Text("The circle clicker is the only on-screen control: ring quarters step (hold to repeat), the centre runs the actions below. Hardware keys and the D-pad also work.", style = t.type.log, color = t.colors.textMuted)
                HudSlider("Size", c.padScale, PadScale, { "%.2fx".format(java.util.Locale.ROOT, it) }) { c.setScale(it) }
                Text("Size of the clicker. 1.00x is the standard look.", style = t.type.log, color = t.colors.textMuted)
                HudSlider("Height", c.padHeight, PadHeight, { (it * 100).roundToInt().toString() }) { c.setHeight(it) }
                Text("0 = the clicker at the bottom of the window; 100 = its bottom edge a third of the way up the window.", style = t.type.log, color = t.colors.textMuted)
                CentreGesture.entries.forEach { g -> CentreActionPicker(g, c.actionFor(g)) { c.setAction(g, it) } }
            }
            ChromekitSection("Storage") {
                Text(if (hasAccess) "All files access: granted" else "! ALL FILES ACCESS: NOT GRANTED", style = t.type.body, color = if (hasAccess) t.colors.cyan else t.colors.warning)
                c.volumes.forEach { v -> Text("${if (v.primary) "INT" else "EXT"}  ${v.label}  ${v.root.absolutePath}", style = t.type.log, color = t.colors.textMuted) }
                HudWindowButton("Manage access", onClick = onManageAccess)
            }
            ChromekitSection("About") {
                Text("$APP_NAME is offline: no internet permission, no telemetry. Inspired by yazi.", style = t.type.body, color = t.colors.text)
            }
        })
    }
}

/** Which page shows: Settings over everything, the access explanation until it is granted, else the browser. */
@Composable
fun OniDocsRoot(c: FilesController, state: ChromekitThemeState, hasAccess: Boolean, onManageAccess: () -> Unit) {
    when {
        c.page == Page.SETTINGS -> SettingsScreen(c, state, hasAccess, onManageAccess)
        !hasAccess -> GrantScreen(c, onManageAccess)
        else -> FilesScreen(c, onManageAccess)
    }
}

/** No access yet: the explanation and two in-page buttons, [ GRANT ] and [ SET ]. No dock (OniDocs exception to layout v2). */
@Composable
fun GrantScreen(c: FilesController, onGrant: () -> Unit) {
    val t = CybrTheme.tokens
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("// $APP_NAME", style = t.type.header, color = t.colors.red)
        Text("! ALL FILES ACCESS NEEDED", style = t.type.label, color = t.colors.warning)
        Text("A file manager needs to browse, copy, move, rename, create and delete items anywhere in shared storage, including SD cards and USB drives. Android grants that through All files access. $APP_NAME has no internet permission and sends nothing anywhere.", style = t.type.body, color = t.colors.text)
        Text("Tap Grant, enable \"Allow access to manage all files\", then return here.", style = t.type.body, color = t.colors.textMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudWindowButton("Grant", contentDescription = "Grant all files access", onClick = onGrant)
            HudWindowButton("Set", contentDescription = "Settings") { c.page = Page.SETTINGS }
        }
    }
}

/**
 * `SINGLE TAP ...... SELECT MODE [+]`: one clicker centre gesture and its action. A tap opens the
 * choice list below it (`[x]` rows, the kit toggle style); picking one saves it and closes the list.
 */
@Composable
fun CentreActionPicker(gesture: CentreGesture, current: CentreAction, onPick: (CentreAction) -> Unit) {
    val t = CybrTheme.tokens
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).hudPress(rememberHudPress(), role = Role.Button) { open = !open }
                .semantics { contentDescription = "${gesture.label} action"; stateDescription = current.label },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${gesture.label} action".uppercase(), style = t.type.label, color = t.colors.red)
            Spacer(Modifier.weight(1f))
            Text(current.label.uppercase(), style = t.type.data, color = t.colors.cyan)
            Text(if (open) "  [-]" else "  [+]", style = t.type.data, color = t.colors.red)
        }
        if (open) Column(Modifier.padding(start = 12.dp)) {
            CentreAction.entries.forEach { a ->
                ChromekitToggleRow(a.label + if (a == gesture.default) " (default)" else "", a == current) { onPick(a); open = false }
            }
        }
    }
}
