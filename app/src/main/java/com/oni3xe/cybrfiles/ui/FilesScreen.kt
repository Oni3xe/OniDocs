package com.oni3xe.cybrfiles.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.oni3xe.cybrfiles.model.FolderPreview
import com.oni3xe.cybrfiles.model.kind
import com.oni3xe.cybrfiles.model.fitPadScale
import com.oni3xe.cybrfiles.model.padLift
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.HudBackConfirmDialog
import com.oni3xe.chromekit.HudRowButton
import com.oni3xe.chromekit.HudList
import com.oni3xe.chromekit.HudListRow
import com.oni3xe.chromekit.HudSeparator
import com.oni3xe.chromekit.HudWindowButtonRow
import com.oni3xe.chromekit.hudPanel
import com.oni3xe.chromekit.rememberHudBackGuard
import com.oni3xe.chromekit.HudEmptyState
import com.oni3xe.chromekit.HudTextField
import com.oni3xe.chromekit.Tokens
import com.oni3xe.chromekit.hudPress
import com.oni3xe.chromekit.hudScreenFrame
import com.oni3xe.chromekit.rememberHudPress
import com.oni3xe.chromekit.theme.ChromekitThemeState
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.chromekit.theme.chromekitSolidSurface
import com.oni3xe.cybrfiles.model.Entry
import com.oni3xe.cybrfiles.model.Volume
import com.oni3xe.cybrfiles.model.inSampleSize
import com.oni3xe.cybrfiles.model.isImageName
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

const val APP_NAME = "OniDocs"

fun displayPath(root: File, dir: File, primary: Boolean = true): String {
    if (!primary) return dir.absolutePath
    val r = root.absolutePath.trimEnd('/')
    val p = dir.absolutePath
    return if (p == r) "~" else if (p.startsWith("$r/")) "~" + p.removePrefix(r) else p
}

/** Ellipsizes from the left by whole segments, so the current folder stays readable. */
fun fitPath(path: String, fits: (String) -> Boolean): String {
    if (fits(path)) return path
    val parts = path.split('/')
    for (drop in 1 until parts.size) {
        val c = "…/" + parts.drop(drop).joinToString("/")
        if (fits(c)) return c
    }
    return "…/" + parts.last()
}

/**
 * The window frame every screen sits in. The synced backdrop (wallpaper, glass) fills the whole
 * window edge to edge, behind the transparent system bars; the chamfered frame and its content sit
 * inside the safeDrawing insets.
 */
@Composable
fun FramedWindow(theme: ChromekitThemeState, content: @Composable BoxScope.() -> Unit) {
    val t = CybrTheme.tokens
    // The backdrop fills the whole window, behind the status and navigation bars (no insets);
    // only the frame and its content stay inside safeDrawing.
    Box(Modifier.fillMaxSize()) {
        FilesBackdrop(theme)
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(4.dp).clip(t.shapes.chamfer).hudScreenFrame()) {
            Box(Modifier.fillMaxSize().chromekitSolidSurface(t).background(t.colors.surface1)) { content() }
        }
    }
}

/** Where the pad is (root coordinates) and how visible, so the content can blur what lies under it. */
class PadBackdrop {
    var rect by mutableStateOf<Rect?>(null)
    var alpha by mutableFloatStateOf(0f)
    var round by mutableStateOf(true)
}

@Composable
fun FilesScreen(c: FilesController, onManageAccess: () -> Unit = {}) {
    val t = CybrTheme.tokens
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val backdrop = remember { PadBackdrop() }
    val context = LocalContext.current
    SideEffect {
        c.copyText = { path ->
            copyToClipboard(context, "path", path)
            if (Build.VERSION.SDK_INT < 33) c.toast = "// COPIED $path"
        }
    }
    // Clicker placement (px inside this window): HEIGHT 0 = at the window bottom, 100 = its bottom edge
    // a third of the window up; never above the top of the list.
    var contentTop by remember { mutableFloatStateOf(Float.NaN) }
    var padH by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    var rootTop by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { rootTop = it.positionInRoot().y }) {
        val windowH = constraints.maxHeight.toFloat()
        val listTop = if (contentTop.isNaN()) Float.NaN else contentTop - rootTop
        val padScale = fitPadScale(c.padScale, if (listTop.isNaN()) 0f else windowH - listTop, with(density) { PadBaseHeight.toPx() })
        val padTop = windowH - padH - (if (listTop.isNaN()) 0f else padLift(c.padHeight, windowH, windowH - padH - listTop))
        // OniDocs has no bottom buttons (removed Dec 4, 2026 at Oni3xe's request): the clicker is the only
        // control and its centre long-press opens the option menu (Settings, file operations, Preview...).
        Column(Modifier.fillMaxSize()) {
            GlitchHeaderBand { PathHeader(c) }
            BlurUnderPad(backdrop, Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { contentTop = it.positionInRoot().y }) {
                if (c.preview && landscape) Row(Modifier.fillMaxSize()) {
                    FileColumns(c, Modifier.weight(2f).fillMaxHeight())
                    Box(Modifier.width(1.dp).fillMaxHeight().background(t.colors.red))
                    PreviewPane(c, Modifier.weight(1f).fillMaxHeight())
                } else Column(Modifier.fillMaxSize()) {
                    FileColumns(c, Modifier.weight(2f).fillMaxWidth())
                    if (c.preview) {
                        Box(Modifier.height(1.dp).fillMaxWidth().background(t.colors.red))
                        PreviewPane(c, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
            // Status line only (no buttons), left of the clicker.
            Text(c.status, style = t.type.log, color = if (c.status.startsWith("!!")) t.colors.error else t.colors.cyan,
                maxLines = 1, softWrap = false,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = PadSize * padScale + 16.dp, top = 2.dp, bottom = 4.dp).clipToBounds())
        }
        // The option menu opens right above the clicker. It is drawn first so the clicker stays on top
        // and keeps taking touches: with the menu open the clicker drives the menu (a tap outside closes it).
        if (c.menuOpen) ActionMenu(c, c.menuItems(), bottomInset = with(density) { (windowH - padTop).toDp() } + 4.dp)
        // The clicker, end-aligned; HEIGHT lifts it, SIZE scales it (shrunk further if it would not fit).
        Box(Modifier.align(Alignment.TopEnd).padding(end = 8.dp).offset { IntOffset(0, padTop.toInt()) }) {
            InputOverlay(c, backdrop, Modifier.onSizeChanged { padH = it.height }, scale = padScale)
        }
        c.dialog?.let { DialogHost(c, it) }
        c.toast?.let { HudToast(it) { c.toast = null } }
    }
}

/**
 * Draws [content] and, on API 31+, a blurred copy of it clipped to the pad's circle (RenderEffect via
 * a graphics layer), so the pad gets a frosted background. Below 31 the pad has no background.
 */
/** Bloom radius for the pad backdrop. */
private val PadBlur = 28.dp

@Composable
private fun BlurUnderPad(backdrop: PadBackdrop, modifier: Modifier, content: @Composable () -> Unit) {
    val sharp = rememberGraphicsLayer()
    val blurred = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val bg = CybrTheme.tokens.colors.bg
    Box(modifier.onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
        val r = backdrop.rect
        if (Build.VERSION.SDK_INT >= 31 && r != null && backdrop.alpha > 0f && backdrop.round) {
            sharp.record { this@drawWithContent.drawContent() }
            drawLayer(sharp)
            blurred.renderEffect = BlurEffect(PadBlur.toPx(), PadBlur.toPx(), TileMode.Clamp)
            blurred.alpha = backdrop.alpha
            blurred.record { drawLayer(sharp) }
            clipPath(Path().apply { addOval(r.translate(-origin)) }) {
                // Opaque bg under the bloom so the sharp text never shows through the blur's edges.
                drawRect(bg.copy(alpha = backdrop.alpha))
                drawLayer(blurred)
            }
        } else drawContent()
    }) { content() }
}

fun copyToClipboard(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
}

/**
 * `// OniDocs | file: ~/path` written inside the frame, no box of its own. Tap copies the current
 * folder's absolute path (what the header shows). Android 13+ confirms clipboard writes itself, so
 * the HUD toast only shows below 13.
 */
@Composable
private fun PathHeader(c: FilesController) {
    val t = CybrTheme.tokens
    val context = LocalContext.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(flash) { if (flash) { delay(600); flash = false } }
    val dir = c.columns.current.directory
    val volume = c.currentVolume
    val count = if (c.atVolumes) "${c.volumeIndex + 1}/${c.volumes.size}" else c.columns.current.let { if (it.entries.isEmpty()) "0/0" else "${it.index + 1}/${it.entries.size}" }
    val prefix = "// $APP_NAME | ${if (c.atVolumes) "vol" else "file"}: "
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(start = 14.dp, end = 12.dp, top = 6.dp)) {
        val countW = measurer.measure(count, t.type.data).size.width
        val budget = with(density) { maxWidth.toPx() } - countW - with(density) { 16.dp.toPx() }
        val raw = if (c.atVolumes) "VOLUMES" else displayPath(c.root, dir, volume?.primary != false)
        val path = fitPath(raw) { measurer.measure(prefix + it, t.type.data).size.width <= budget }
        val pathColor = if (flash) t.colors.cyan else t.colors.text
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = t.colors.red)) { append("// $APP_NAME") }
                    withStyle(SpanStyle(color = t.colors.redDim)) { append(" | ") }
                    withStyle(SpanStyle(color = t.colors.textMuted)) { append(if (c.atVolumes) "vol: " else "file: ") }
                    withStyle(SpanStyle(color = pathColor)) { append(path) }
                },
                style = t.type.data, maxLines = 1, softWrap = false,
                modifier = Modifier.weight(1f).hudPress(rememberHudPress(), pulseGlitch = true) {
                    if (c.atVolumes) return@hudPress
                    copyToClipboard(context, "path", dir.absolutePath)
                    flash = true
                    if (Build.VERSION.SDK_INT < 33) c.toast = "// COPIED ${dir.absolutePath}"
                }.semantics { contentDescription = "Current folder ${dir.absolutePath}. Tap to copy the path." },
            )
            Text(count, style = t.type.data, color = t.colors.cyan)
        }
    }
}

@Composable
private fun FileColumns(c: FilesController, modifier: Modifier) {
    val t = CybrTheme.tokens
    Column(modifier) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (c.atVolumes) {
                VolumeList(c.volumes, c.volumeIndex, Modifier.weight(1f).fillMaxHeight(), peek = false) { c.tapVolume(it) }
            } else {
                val parent = c.columns.parent
                if (parent != null || c.volumes.size > 1) {
                    // The previous layer is pushed aside and peeks at the edge (the volume picker above a volume root).
                    // Tappable: up one level with the cursor on the tapped entry / volume.
                    if (parent != null) EntryList(c.parentEntries, parent.selectedPath, c.selection.paths, Modifier.width(ParentWidth).fillMaxHeight(), peek = true,
                        onTap = { c.tapParent(it) }, onLong = { c.tapParent(it) })
                    else VolumeList(c.volumes, c.volumes.indexOfFirst { it.root == c.root }, Modifier.width(ParentWidth).fillMaxHeight(), peek = true) { c.tapVolumePeek(it) }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(t.colors.red))
                }
                val current = c.columns.current
                if (current.entries.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxHeight().padding(12.dp)) { HudEmptyState("// EMPTY") }
                } else EntryList(current.entries, current.selectedPath, c.selection.paths, Modifier.weight(1f).fillMaxHeight(), peek = false,
                    onTap = { c.tap(it) }, onLong = { c.longPress(it) })
            }
        }
    }
}

/** List rows: 36dp (touch height), 3dp inset so highlights never touch the frame or separators. */
const val ROW_DP = 36
private val RowInset = 3.dp
private val ListTop = 3.dp
/** Parent (peek) column width: 96dp (was 72dp), room for ~8 characters. */
private val ParentWidth = 96.dp

private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)
fun humanSize(bytes: Long): String = when {
    bytes < 1024 -> "${bytes}B"
    bytes < 1024 * 1024 -> "%.1fK".format(Locale.ROOT, bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1fM".format(Locale.ROOT, bytes / 1048576.0)
    else -> "%.1fG".format(Locale.ROOT, bytes / 1073741824.0)
}

@Composable
private fun KeepVisible(state: androidx.compose.foundation.lazy.LazyListState, index: Int, size: Int) {
    LaunchedEffect(index, size) {
        if (index >= 0) {
            val visible = state.layoutInfo.visibleItemsInfo
            if (visible.none { it.index == index } || visible.lastOrNull()?.index == index) state.scrollToItem((index - 3).coerceAtLeast(0))
        }
    }
}

@Composable
private fun VolumeList(volumes: List<Volume>, index: Int, modifier: Modifier, peek: Boolean, onTap: (Int) -> Unit) {
    val t = CybrTheme.tokens
    val state = rememberLazyListState()
    KeepVisible(state, index, volumes.size)
    val indexed = remember(volumes) { volumes.withIndex().toList() }
    HudList(indexed, modifier, key = { it.value.root.path }, state = state, scrollbar = !peek, contentPadding = PaddingValues(top = ListTop)) { (i, v) ->
        val tag = if (v.primary) "INT" else if (v.removable) "EXT" else "VOL"
        if (!peek) {
            // The full volume picker is a plain kit row: cursor = selected, free space trailing, path ellipsized.
            HudListRow("[$tag] ${v.label}", subtitle = v.root.absolutePath, subtitleEllipsis = true, selected = i == index,
                trailing = { Text("${humanSize(v.root.freeSpace)} FREE", style = t.type.log, color = t.colors.cyan) }) { onTap(i) }
        } else run {
            val cursor = i == index
            val fg = if (cursor) t.colors.bg else t.colors.red
            Row(
                Modifier.fillMaxWidth().padding(horizontal = RowInset).heightIn(min = ROW_DP.dp)
                    .hudPress(rememberHudPress()) { onTap(i) }
                    .background(if (cursor) t.colors.red else Color.Transparent)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(tag, style = t.type.data, color = fg, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun EntryList(entries: List<Entry>, selectedPath: String?, marked: Set<String>, modifier: Modifier, peek: Boolean, onTap: (Int) -> Unit, onLong: (Int) -> Unit) {
    val t = CybrTheme.tokens
    val state = rememberLazyListState()
    val index = entries.indexOfFirst { it.file.path == selectedPath }
    KeepVisible(state, index, entries.size)
    // Same top padding and row height in both columns, so parent and current rows line up.
    val indexed = remember(entries) { entries.withIndex().toList() }
    HudList(indexed, modifier, key = { it.value.file.path }, state = state, scrollbar = !peek, contentPadding = PaddingValues(top = ListTop)) { (i, e) ->
        run {
            val cursor = i == index
            val chosen = e.file.path in marked
            val kind = e.kind()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = RowInset).height(ROW_DP.dp)
                    .hudRowPress(onLongClick = { onLong(i) }) { onTap(i) }
                    .background(when { cursor -> t.colors.red; chosen -> t.colors.gold.copy(alpha = 0.12f); else -> Color.Transparent })
                    .padding(horizontal = if (peek) 4.dp else 9.dp)
                    .semantics { if (chosen) contentDescription = "${e.name}, selected" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (peek) 4.dp else 6.dp),
            ) {
                // Selected = gold, the theme's "special" token; the cursor bar keeps its red fill.
                val fg = when { cursor -> t.colors.bg; chosen -> t.colors.gold; else -> kindColor(kind, t.colors) }
                if (chosen && !peek) Text("|", style = t.type.data, color = fg)
                KindIcon(kind, fg, if (peek) 12.dp else 14.dp)
                Text(if (e.directory) "${e.name}/" else e.name, style = t.type.data, color = fg, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                if (!peek) Text(if (e.directory) "DIR" else humanSize(e.bytes), style = t.type.log, color = if (cursor) t.colors.bg else if (chosen) t.colors.gold else t.colors.textMuted)
            }
        }
    }
}

@Composable
private fun PreviewPane(c: FilesController, modifier: Modifier) {
    val t = CybrTheme.tokens
    val selected = if (c.atVolumes) null else c.columns.current.selected
    BoxWithConstraints(modifier.pointerInput(Unit) { detectTapGestures { c.touched() } }.padding(8.dp)) {
        var previewFailed by remember(selected?.file?.path) { mutableStateOf(false) }
        val density = LocalDensity.current
        val w = with(density) { maxWidth.roundToPx() }
        val h = with(density) { maxHeight.roundToPx() }
        val path = selected?.file?.path
        // Keyed on the selection: a new selection cancels the running decode or listing.
        val image by produceState<ImageBitmap?>(null, path, w, h) {
            value = null
            val file = selected?.file ?: return@produceState
            if (selected.directory || !isImageName(file.name)) return@produceState
            value = withContext(Dispatchers.IO) {
                val result = runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, bounds)
                    ensureActive()
                    val opts = BitmapFactory.Options().apply { inSampleSize = inSampleSize(bounds.outWidth, bounds.outHeight, w, h) }
                    BitmapFactory.decodeFile(file.path, opts)?.also { ensureActive() }?.asImageBitmap()
                }
                ensureActive()
                result.getOrNull()
            }
            previewFailed = value == null
        }
        // As many 20dp rows as fit under the title, the rest counted as `+N more`.
        val rows = ((maxHeight - 40.dp) / 20.dp).toInt().coerceAtLeast(1)
        val folder by produceState<FolderPreview?>(null, path, c.columns.current.entries, rows) {
            value = null
            if (selected?.directory == true) value = withContext(Dispatchers.IO) { c.folderPreview(selected.file, rows) }
        }
        when {
            selected == null -> Text(if (c.atVolumes) "// PICK A VOLUME" else "// NOTHING SELECTED", style = t.type.data, color = t.colors.textMuted)
            image != null -> Image(image!!, contentDescription = "Preview of ${selected.name}", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            selected.directory -> FolderListing(selected.name, folder)
            else -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    KindIcon(selected.kind(), kindColor(selected.kind(), t.colors))
                    Text(selected.name, style = t.type.data, color = kindColor(selected.kind(), t.colors))
                }
                Text(humanSize(selected.bytes), style = t.type.log, color = t.colors.cyan)
                Text(stamp.format(Date(selected.modified)), style = t.type.log, color = t.colors.textMuted)
                if (isImageName(selected.name)) Text(if (previewFailed) "// PREVIEW UNAVAILABLE" else "LOADING…", style = t.type.log, color = t.colors.textMuted)
            }
        }
    }
}

/** Read-only folder contents in the preview: not selectable, capped with `+N more`. */
@Composable
private fun FolderListing(name: String, preview: FolderPreview?) {
    val t = CybrTheme.tokens
    Column(Modifier.fillMaxSize().semantics { contentDescription = "Contents of $name" }) {
        Text("// $name/", style = t.type.log, color = t.colors.textMuted, maxLines = 1, softWrap = false)
        when {
            preview == null -> Text("LOADING…", style = t.type.log, color = t.colors.textMuted)
            preview.error != null -> Text("!! ${preview.error}", style = t.type.log, color = t.colors.error)
            preview.items.isEmpty() -> Text("// EMPTY", style = t.type.log, color = t.colors.textMuted)
            else -> {
                // Plain Column, not a list: nothing here takes focus or a press.
                Column(Modifier.weight(1f, fill = false).clipToBounds()) {
                    preview.items.forEach { e ->
                        val k = e.kind()
                        Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            KindIcon(k, kindColor(k, t.colors), 12.dp)
                            Text(if (e.directory) "${e.name}/" else e.name, style = t.type.log, color = kindColor(k, t.colors), maxLines = 1, softWrap = false)
                        }
                    }
                }
                if (preview.more > 0) Text("+${preview.more} more", style = t.type.log, color = t.colors.cyan)
            }
        }
    }
}

/** Option menu width: fits UNSELECT MODE: OFF and CLEAR SELECTION (5) with the 12dp gutters. */
private val MenuWidth = 220.dp

/**
 * The option menu, anchored right above the clicker ([bottomInset] from the window bottom), end-aligned
 * with it: the kit More-menu look (2dp accent border, separator rows, 48dp rows) on a fully opaque
 * background, plus the ring-driven highlight ([FilesController.menuIndex]), which the list scrolls to
 * keep in view. Settings is the last row. It scrolls when it is taller than the room above the
 * clicker; a tap outside closes it.
 */
@Composable
private fun ActionMenu(c: FilesController, items: List<MenuItem>, bottomInset: androidx.compose.ui.unit.Dp) {
    val t = CybrTheme.tokens
    Box(Modifier.fillMaxSize().hudPress(rememberHudPress(), role = null) { c.menuOpen = false }.padding(top = 36.dp, end = 8.dp, bottom = bottomInset), contentAlignment = Alignment.BottomEnd) {
        val scroll = rememberScrollState()
        var viewport by remember { mutableIntStateOf(0) }
        val rowPx = with(LocalDensity.current) { 49.dp.toPx() }
        LaunchedEffect(c.menuIndex, viewport, items.size) {
            val top = c.menuIndex * rowPx
            val bottom = top + rowPx
            if (top < scroll.value) scroll.scrollTo(top.toInt())
            else if (viewport > 0 && bottom > scroll.value + viewport) scroll.scrollTo((bottom - viewport).toInt())
        }
        Column(Modifier.width(MenuWidth).background(t.colors.bg.copy(alpha = 1f)).border(Tokens.Shape.FOCUS_RING_DP.dp, t.colors.red)
            .onSizeChanged { viewport = it.height }
            .verticalScroll(scroll).semantics { contentDescription = "Option menu" }) {
            val n = c.selection.targets(c.columns.current.selected?.file).size
            items.forEachIndexed { i, item ->
                val press = rememberHudPress()
                val highlighted = i == c.menuIndex
                val label = when (item) {
                    MenuItem.COPY, MenuItem.CUT, MenuItem.DELETE -> if (c.selection.paths.isNotEmpty()) "${item.label} ($n)" else item.label
                    MenuItem.PREVIEW -> "${item.label}: ${if (c.preview) "on" else "off"}"
                    else -> item.label
                }
                Box(Modifier.fillMaxWidth().height(48.dp).background(if (highlighted) t.colors.red else androidx.compose.ui.graphics.Color.Transparent).hudPress(press) { c.run(item) }
                    .padding(horizontal = 12.dp).semantics { contentDescription = item.label }, contentAlignment = Alignment.CenterStart) {
                    Text(label.uppercase(), style = t.type.label, color = if (highlighted) t.colors.bg else t.colors.red)
                }
                if (i < items.lastIndex) HudSeparator()
            }
        }
    }
}

/** Toast: bottom, above the bar; scrim fill, red.dim frame, chamfer, cyan text; toastMs on screen. */
@Composable
private fun BoxScope.HudToast(text: String, onDone: () -> Unit) {
    val t = CybrTheme.tokens
    LaunchedEffect(text) { delay(Tokens.Motion.TOAST_MS); onDone() }
    Box(Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 140.dp)
        .background(t.colors.scrim, t.shapes.chamfer).border(1.dp, t.colors.redDim, t.shapes.chamfer).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(text, style = t.type.data, color = t.colors.cyan)
    }
}

@Composable
private fun DialogHost(c: FilesController, d: Dialog) {
    val t = CybrTheme.tokens
    Box(Modifier.fillMaxSize().background(t.colors.scrim).hudPress(rememberHudPress(), role = null) { }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(24.dp).fillMaxWidth().hudPanel().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (d) {
                is Dialog.Name -> NameWindow(c, "// ${d.title.uppercase()}", d.initial, d.title, "OK", d.submit)
                is Dialog.Overwrite -> {
                    Text("// OVERWRITE", style = t.type.header, color = t.colors.red)
                    val names = d.overwrite.take(3).joinToString(", ") { it.name } + if (d.overwrite.size > 3) " +${d.overwrite.size - 3}" else ""
                    Text("${d.count} item(s) already exist here: $names. Replace them?", style = t.type.body, color = t.colors.text)
                    HudWindowButtonRow(listOf(
                        HudRowButton("Back", contentDescription = "Back, keep the files") { c.dialog = null },
                        HudRowButton("! Overwrite") { c.transfer(d.clipboard, d.ready, d.overwrite, d.directory) },
                    ), Modifier.fillMaxWidth())
                }
                is Dialog.Delete -> {
                    Text("// DELETE", style = t.type.header, color = t.colors.red)
                    val names = d.targets.take(3).joinToString(", ") { it.name } + if (d.targets.size > 3) " +${d.targets.size - 3}" else ""
                    Text("! DELETE ${d.targets.size} ITEM${if (d.targets.size == 1) "" else "S"}", style = t.type.label, color = t.colors.warning)
                    Text("$names. Folders are deleted with everything inside. This cannot be undone.", style = t.type.body, color = t.colors.text)
                    if (d.refused > 0) Text("! ${d.refused} skipped (outside volumes, links or missing)", style = t.type.caption, color = t.colors.warning)
                    HudWindowButtonRow(listOf(
                        HudRowButton("Back", contentDescription = "Back, delete nothing") { c.dialog = null },
                        HudRowButton("! Delete ${d.targets.size}") { c.confirmDelete(d) },
                    ), Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/**
 * Name window (rename, new file, new folder). Back replaces Cancel: it closes at once when nothing was
 * typed and asks (HudBackGuard) when it was.
 */
@Composable
private fun NameWindow(c: FilesController, title: String, initial: String, validateAs: String, confirm: String, submit: (String) -> Unit) {
    val t = CybrTheme.tokens
    var text by remember(title, initial) { mutableStateOf(initial) }
    val error = if (text.isEmpty() && initial.isEmpty()) null else c.validate(text, validateAs)
    val go = { if (c.validate(text, validateAs) == null) submit(text) }
    val guard = rememberHudBackGuard(dirty = text != initial, onBack = { c.dialog = null })
    Text(title, style = t.type.header, color = t.colors.red)
    HudTextField(text, { text = it }, label = "Name", error = error != null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go() }))
    if (error != null) Text("!! $error", style = t.type.caption, color = t.colors.error)
    HudWindowButtonRow(listOf(
        HudRowButton("Back") { guard.request() },
        HudRowButton(confirm, enabled = text.isNotEmpty() && error == null) { go() },
    ), Modifier.fillMaxWidth())
    HudBackConfirmDialog(guard)
}
