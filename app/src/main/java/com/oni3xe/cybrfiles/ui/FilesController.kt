package com.oni3xe.cybrfiles.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.oni3xe.cybrfiles.model.CentreTapMachine
import com.oni3xe.cybrfiles.model.Clipboard
import com.oni3xe.cybrfiles.model.Columns
import com.oni3xe.cybrfiles.model.Entry
import com.oni3xe.cybrfiles.model.FileStore
import com.oni3xe.cybrfiles.model.Nav
import com.oni3xe.cybrfiles.model.PadHeight
import com.oni3xe.cybrfiles.model.PadScale
import com.oni3xe.cybrfiles.model.OkAction
import com.oni3xe.cybrfiles.model.okAction
import com.oni3xe.cybrfiles.model.PasteDecision
import com.oni3xe.cybrfiles.model.Selection
import com.oni3xe.cybrfiles.model.TapKind
import com.oni3xe.cybrfiles.model.TransferKind
import com.oni3xe.cybrfiles.model.Volume
import com.oni3xe.cybrfiles.model.volumeRootOf
import com.oni3xe.cybrfiles.model.monotonicMs
import com.oni3xe.cybrfiles.model.nameError
import com.oni3xe.cybrfiles.model.planDelete
import com.oni3xe.cybrfiles.model.planPaste
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Dialog {
    data class Name(val title: String, val initial: String, val submit: (String) -> Unit) : Dialog
    data class Overwrite(val count: Int, val clipboard: Clipboard, val ready: List<File>, val overwrite: List<File>, val directory: File) : Dialog
    data class Delete(val targets: List<File>, val refused: Int) : Dialog
}

/** Every command the clicker centre can run; [OPTION_MENU] is the subset shown in the option menu. */
enum class MenuItem(val label: String) {
    OPEN("Open"), COPY("Copy"), CUT("Cut"), PASTE("Paste"), RENAME("Rename"), NEW_FILE("New file"),
    NEW_FOLDER("New folder"), DELETE("Delete"), CLEAR("Clear selection"), PREVIEW("Preview"), SETTINGS("Settings"),
    /** Not in the menu; only reachable as a centre gesture action. */
    SELECT_MODE("Select mode"), UNSELECT_MODE("Unselect mode"), COPY_PATH("Copy path"),
}

/** Rows of the option menu, top to bottom: file operations, Preview, then Settings at the bottom. */
val OPTION_MENU = listOf(MenuItem.OPEN, MenuItem.COPY, MenuItem.CUT, MenuItem.PASTE, MenuItem.RENAME, MenuItem.NEW_FILE,
    MenuItem.NEW_FOLDER, MenuItem.DELETE, MenuItem.CLEAR, MenuItem.PREVIEW, MenuItem.SETTINGS)

/** Full-screen page over the browser: Settings (option menu > SETTINGS). The system back closes it. */
enum class Page { SETTINGS }

/** Persisted app preferences: clicker SIZE and HEIGHT, and the centre gesture actions. */
interface AppPrefs {
    var padScale: Float
    var padHeight: Float
    fun centreAction(gesture: CentreGesture): CentreAction
    fun setCentreAction(gesture: CentreGesture, action: CentreAction)
}

class MemoryPrefs(
    override var padScale: Float = PadScale.default,
    override var padHeight: Float = PadHeight.default,
    private val actions: MutableMap<CentreGesture, CentreAction> = mutableMapOf(),
) : AppPrefs {
    override fun centreAction(gesture: CentreGesture): CentreAction = actions[gesture] ?: gesture.default
    override fun setCentreAction(gesture: CentreGesture, action: CentreAction) { actions[gesture] = action }
}

class FilesController(initialVolumes: List<Volume>, private val scope: CoroutineScope, private val prefs: AppPrefs = MemoryPrefs(), private val open: (File) -> Unit) {
    constructor(root: File, scope: CoroutineScope, prefs: AppPrefs = MemoryPrefs(), open: (File) -> Unit) :
        this(listOf(Volume("Internal storage", root, removable = false, primary = true)), scope, prefs, open)

    /** Time source for centre taps; tests inject a fake. */
    var clock: () -> Long = ::monotonicMs

    var volumes by mutableStateOf(initialVolumes.ifEmpty { error("No storage volume") }); private set
    /** The volume picker (root column) is showing instead of a folder. */
    var atVolumes by mutableStateOf(false); private set
    var volumeIndex by mutableIntStateOf(0); private set
    private val roots: List<File> get() = volumes.map { it.root }
    private val store = FileStore { roots }
    var columns by mutableStateOf(Columns(volumes.first().root)); private set
    /** The current volume root: the "stay inside" guard for navigation. */
    val root: File get() = columns.root
    val currentVolume: Volume? get() = volumes.firstOrNull { it.root == columns.root }
    var parentEntries by mutableStateOf(emptyList<Entry>()); private set
    var status by mutableStateOf("> READY"); private set
    var clipboard by mutableStateOf<Clipboard?>(null); private set
    var selection by mutableStateOf(Selection()); private set
    var preview by mutableStateOf(false)
    var menuOpen by mutableStateOf(false)
    var menuIndex by mutableIntStateOf(0)
    var dialog by mutableStateOf<Dialog?>(null)
    var page by mutableStateOf<Page?>(null)
    var busy by mutableStateOf(false); private set
    /** Clicker centre gesture actions (Settings > Clicker). */
    var centreActions by mutableStateOf(CentreGesture.entries.associateWith { prefs.centreAction(it) }); private set
    /** Writes text to the system clipboard; the screen sets it (it needs a Context). */
    var copyText: (String) -> Unit = {}
    /** Bumped on every pad or preview touch: the pad shows and its 2s hide timer restarts. */
    var inputTick by mutableIntStateOf(0); private set
    var toast by mutableStateOf<String?>(null)
    /** Double-tap window in ms (the screen sets it from ViewConfiguration.doubleTapTimeoutMillis). */
    var doubleTapWindowMs = 300L
    private val tapMachine = CentreTapMachine { doubleTapWindowMs }
    private var loadJob: Job? = null
    private val loadGen = AtomicInteger(0)

    val modal: Boolean get() = dialog != null || page != null

    /** Back is ours while something can close or there is a level to go up; otherwise the app exits. */
    val canGoBack: Boolean get() = dialog != null || menuOpen || page != null ||
        (!atVolumes && (columns.layers.size > 1 || volumes.size > 1))

    fun back() {
        when {
            dialog != null -> dialog = null
            menuOpen -> menuOpen = false
            page != null -> page = null
            else -> navigate(Nav.PARENT)
        }
    }

    /** Mount/unmount refresh. If the current volume vanished, fall back to the picker. */
    fun updateVolumes(fresh: List<Volume>) {
        if (fresh.isEmpty() || fresh == volumes) return
        val stillThere = fresh.any { it.root == columns.root }
        volumes = fresh
        if (!stillThere) {
            columns = Columns(fresh.first().root)
            atVolumes = fresh.size > 1
            volumeIndex = 0
            status = "! VOLUME REMOVED"
            clipboard = clipboard?.let { c -> c.copy(sources = c.sources.filter { s -> volumeRootOf(roots, s) != null }) }?.takeIf { it.sources.isNotEmpty() }
            selection = selection.prune { volumeRootOf(roots, File(it)) != null }
            reload()
        } else {
            volumeIndex = volumeIndex.coerceIn(0, fresh.lastIndex)
            status = "> VOLUMES: ${fresh.size}"
        }
    }

    fun enterVolume(index: Int) {
        val v = volumes.getOrNull(index) ?: return
        atVolumes = false
        if (v.root != columns.root) { columns = Columns(v.root); parentEntries = emptyList() }
        reload()
    }

    /** Folder preview listing; call off the main thread. */
    fun folderPreview(dir: File, cap: Int): com.oni3xe.cybrfiles.model.FolderPreview = com.oni3xe.cybrfiles.model.folderPreview(store, dir, cap)

    /** Settings > Clicker > SIZE (clicker size), clamped and persisted. */
    var padScale by mutableFloatStateOf(PadScale.clamp(prefs.padScale)); private set
    /** Settings > Clicker > HEIGHT (clicker lift: 0 = window bottom, 1 = bottom edge a third up), clamped and persisted. */
    var padHeight by mutableFloatStateOf(PadHeight.clamp(prefs.padHeight)); private set
    fun setScale(v: Float) { padScale = PadScale.clamp(v); prefs.padScale = padScale; touched() }
    fun setHeight(v: Float) { padHeight = PadHeight.clamp(v); prefs.padHeight = padHeight; touched() }

    fun actionFor(gesture: CentreGesture): CentreAction = centreActions.getValue(gesture)
    fun setAction(gesture: CentreGesture, action: CentreAction) {
        centreActions = centreActions + (gesture to action); prefs.setCentreAction(gesture, action)
    }
    fun touched() { inputTick++ }

    fun reload() {
        loadJob?.cancel()
        val target = columns
        val gen = loadGen.incrementAndGet()
        loadJob = scope.launch {
            try {
                val (list, parentList) = withContext(Dispatchers.IO) {
                    store.list(target.current.directory) to target.parent?.let { store.list(it.directory) }.orEmpty()
                }
                if (gen != loadGen.get()) return@launch
                if (columns.current.directory == target.current.directory) {
                    columns = columns.replace(columns.current.refresh(list)); parentEntries = parentList
                    selection = selection.passOver(columns.current.selected?.file?.path)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (gen == loadGen.get()) status = "!! ${e.message ?: "Cannot read folder"}"
            }
        }
    }

    /** One navigation step. [repeated] steps never open files (a held → only walks into folders). */
    fun navigate(nav: Nav, repeated: Boolean = false) {
        tapMachine.reset(); tapUndo = null // ring input ends a pending centre tap
        if (busy) return
        if (atVolumes) {
            when (nav) {
                Nav.UP -> volumeIndex = (volumeIndex - 1).coerceAtLeast(0)
                Nav.DOWN -> volumeIndex = (volumeIndex + 1).coerceAtMost(volumes.lastIndex)
                Nav.ENTER -> if (!repeated) enterVolume(volumeIndex)
                Nav.PARENT -> Unit
            }
            return
        }
        if (nav == Nav.PARENT && columns.layers.size == 1 && volumes.size > 1) {
            volumeIndex = volumes.indexOfFirst { it.root == columns.root }.coerceAtLeast(0)
            atVolumes = true
            return
        }
        when (nav) {
            Nav.UP, Nav.DOWN -> {
                columns = columns.replace(columns.current.step(if (nav == Nav.UP) -1 else 1))
                selection = selection.passOver(columns.current.selected?.file?.path)
                if (selection.unselect) status = unselectStatus()
            }
            Nav.PARENT -> if (columns.layers.size > 1) { columns = columns.up(); reload() }
            Nav.ENTER -> {
                val selected = columns.current.selected ?: return
                if (selected.directory) {
                    runCatching { columns = columns.enter(selected) }.onSuccess { reload() }.onFailure { status = "!! ${it.message}" }
                } else if (!repeated) open(selected.file)
            }
        }
    }

    /** What OK does now; drives the clicker centre label. */
    val okAction: OkAction get() = okAction(busy, menuOpen, atVolumes, if (atVolumes) null else columns.current.selected, selection)

    /** Label in the clicker centre: the running mode while one is on, else what a single tap does. */
    val centreCode: String get() = when {
        busy -> OkAction.BUSY.code
        menuOpen -> OkAction.RUN.code
        selection.unselect -> "UNS"
        selection.mode -> "SEL"
        else -> actionFor(CentreGesture.TAP).code
    }

    /** Select or unselect mode is latched on (the clicker centre shows it lit). */
    val modeLatched: Boolean get() = selection.mode || selection.unselect

    /**
     * A physical centre tap, resolved with no wait (see [CentreTapMachine]). The tap acts at once:
     *  - normal mode: the TAP action runs (default: enter SELECT, the item under the cursor joins);
     *  - SELECT or UNSELECT mode: the tap leaves the mode and the selection stays (whatever TAP is assigned to);
     *  - option menu open: it runs the highlighted row, and nothing waits for a second tap.
     * A second tap within the double-tap window first undoes the mode change of the first tap, then
     * runs the DOUBLE_TAP action (default: UNSELECT on, or off when it was already on), so
     * NONE→SELECT→double = UNSELECT, SELECT→double = UNSELECT, UNSELECT→double = normal.
     * Only a mode change is undone; another action assigned to TAP has already run and stays done.
     * [downMs]/[upMs] are the press times in [monotonicMs] units.
     */
    fun centreTap(downMs: Long = clock(), upMs: Long = downMs) {
        if (busy || menuOpen) { tapMachine.reset(); tapUndo = null; centre(CentreGesture.TAP); return }
        val before = selection
        when (tapMachine.onTap(downMs, upMs)) {
            TapKind.SINGLE -> { centre(CentreGesture.TAP); tapUndo = before to selection }
            TapKind.DOUBLE -> {
                tapUndo?.let { (was, after) -> if (selection == after) selection = was }
                tapUndo = null
                centre(CentreGesture.DOUBLE_TAP)
            }
        }
    }

    /** Selection before and after the last single tap, so a quick second tap can take its mode change back. */
    private var tapUndo: Pair<Selection, Selection>? = null

    /**
     * A clicker centre gesture. With the option menu open a tap (or double tap) runs the highlighted
     * item and a long-press closes the menu; otherwise the gesture's assigned action runs.
     */
    fun centre(gesture: CentreGesture) {
        if (busy) return
        if (menuOpen) {
            if (gesture == CentreGesture.LONG_PRESS) menuOpen = false else menuKey(Nav.ENTER, menuItems())
            return
        }
        // One tap is the way out of select or unselect mode, whatever the tap is assigned to.
        if (gesture == CentreGesture.TAP && modeLatched) { exitModes(); return }
        if (gesture == CentreGesture.LONG_PRESS) {
            tapMachine.reset(); tapUndo = null
            // Opening the menu ends select/unselect mode (the selection stays for the menu's actions).
            if (actionFor(gesture) == CentreAction.OPTIONS && modeLatched) exitModes()
        }
        perform(actionFor(gesture))
    }

    /** Back to normal mode; the selection stays. */
    fun exitModes() {
        if (!modeLatched) return
        val was = if (selection.unselect) "UNSELECT" else "SELECT"
        selection = selection.copy(mode = false, unselect = false)
        status = "> $was OFF · ${selection.paths.size} KEPT"
    }

    fun perform(action: CentreAction) {
        when {
            action == CentreAction.OPTIONS -> if (menuOpen) menuOpen = false else openMenu()
            action == CentreAction.NONE -> Unit
            else -> action.item?.let(::run)
        }
    }

    fun togglePreview() { preview = !preview; touched() }

    fun openSettings() { menuOpen = false; page = Page.SETTINGS }

    /** Copies the absolute path of the item under the cursor (the folder when it is empty; the volume root on the picker). */
    fun copyPath() {
        val path = (if (atVolumes) volumes.getOrNull(volumeIndex)?.root else columns.current.selected?.file ?: columns.current.directory)?.absolutePath ?: return
        copyText(path)
        status = "> PATH COPIED: $path"
    }

    /** OK: Enter, D-pad centre (hardware keys). In select mode it toggles the current item. */
    fun ok() {
        when (okAction) {
            OkAction.OPEN -> navigate(Nav.ENTER)
            OkAction.RUN -> menuKey(Nav.ENTER, menuItems())
            OkAction.SELECT, OkAction.UNSELECT -> {
                columns.current.selected?.let { selection = selection.toggle(it.file.path) }
                status = "> SELECTED ${selection.paths.size}"
            }
            OkAction.BUSY, OkAction.NONE -> Unit
        }
    }

    /**
     * Tap in the parent column: up one level with the cursor on the tapped entry (the middle column
     * becomes the parent folder; the preview shows the tapped item). Selection follows the ← rule:
     * the entry the cursor lands on counts as passed over (added in select mode, removed in unselect
     * mode, untouched otherwise); nothing else changes.
     */
    fun tapParent(index: Int) {
        if (busy || modal) return
        val entry = parentEntries.getOrNull(index) ?: return
        val before = columns
        columns = columns.upFocus(entry.file.path, parentEntries)
        if (columns === before) return
        touched()
        selection = selection.passOver(columns.current.selected?.file?.path)
        showSelection()
        reload()
    }

    /**
     * Tap in the VOLUMES peek (left of a volume root): same model as the parent column, so it goes
     * up to the VOLUMES list with the cursor on the tapped volume; tapping it there enters its root.
     * Selection is untouched (volumes are never selected).
     */
    fun tapVolumePeek(index: Int) {
        if (busy || modal || volumes.getOrNull(index) == null || columns.layers.size != 1) return
        touched()
        volumeIndex = index
        atVolumes = true
    }

    fun tapVolume(index: Int) {
        if (volumeIndex == index) enterVolume(index) else volumeIndex = index
    }

    fun tap(index: Int) {
        val c = columns.current
        if (c.index == index && !selection.mode) navigate(Nav.ENTER) else {
            columns = columns.replace(c.select(index))
            selection = selection.passOver(columns.current.selected?.file?.path)
        }
        showSelection()
    }

    fun longPress(index: Int) {
        columns = columns.replace(columns.current.select(index))
        columns.current.selected?.let { selection = selection.toggle(it.file.path) }
        showSelection()
    }

    /** Select mode on/off (clicker centre single tap by default). Turning it on ends unselect mode. */
    fun toggleSelectMode() {
        selection = selection.toggleMode(if (atVolumes) null else columns.current.selected?.file?.path)
        status = if (selection.mode) "> SELECT ON · ${selection.paths.size}" else "> SELECT OFF · ${selection.paths.size} KEPT"
    }

    /** Unselect mode on/off (clicker centre double tap by default): every item the cursor passes over is unselected. Turning it on ends select mode. */
    fun toggleUnselectMode() {
        selection = selection.toggleUnselect(if (atVolumes) null else columns.current.selected?.file?.path)
        status = if (selection.unselect) unselectStatus() else "> UNSELECT OFF · ${selection.paths.size} KEPT"
    }

    /** Unselect mode on (stays on if it already is). */
    fun enterUnselectMode() {
        selection = selection.enterUnselect(if (atVolumes) null else columns.current.selected?.file?.path)
        status = unselectStatus()
    }

    private fun unselectStatus() = "> UNSELECT · ${selection.paths.size} LEFT"

    private fun showSelection() {
        if (selection.unselect) status = unselectStatus()
        else if (selection.mode || selection.paths.isNotEmpty()) status = "> SELECTED ${selection.paths.size}"
    }

    fun menuItems(): List<MenuItem> = OPTION_MENU.filter { it != MenuItem.CLEAR || selection.paths.isNotEmpty() }

    fun menuKey(nav: Nav, items: List<MenuItem>) {
        when (nav) {
            Nav.UP -> menuIndex = (menuIndex - 1).coerceAtLeast(0)
            Nav.DOWN -> menuIndex = (menuIndex + 1).coerceAtMost(items.lastIndex)
            Nav.PARENT -> Unit // left/right do nothing in the menu; long-press, back or a tap outside closes it
            Nav.ENTER -> if (menuIndex in items.indices) run(items[menuIndex]) else menuOpen = false
        }
    }

    fun openMenu() { menuIndex = 0; menuOpen = true }

    fun run(item: MenuItem) {
        menuOpen = false
        val selected = columns.current.selected
        val dir = columns.current.directory
        val targets = selection.targets(selected?.file)
        when (item) {
            MenuItem.SETTINGS -> openSettings()
            MenuItem.OPEN -> if (atVolumes || selected != null) navigate(Nav.ENTER)
            MenuItem.COPY, MenuItem.CUT -> if (targets.isEmpty()) status = "! SELECT AN ITEM" else {
                clipboard = Clipboard(targets, if (item == MenuItem.COPY) TransferKind.COPY else TransferKind.CUT)
                status = "> ${item.label.uppercase()} ${targets.size}: ${targets.first().name}${if (targets.size > 1) " +${targets.size - 1}" else ""}"
            }
            MenuItem.PASTE -> paste(dir)
            MenuItem.RENAME -> if (selected != null) dialog = Dialog.Name("Rename", selected.name) { name -> op("RENAMED", onDone = { selection = Selection() }) { store.rename(selected.file, name) } }
            MenuItem.NEW_FILE -> dialog = Dialog.Name("New file", "") { name -> op("CREATED") { store.create(dir, name, folder = false) } }
            MenuItem.NEW_FOLDER -> dialog = Dialog.Name("New folder", "") { name -> op("CREATED") { store.create(dir, name, folder = true) } }
            MenuItem.DELETE -> requestDelete(targets)
            MenuItem.CLEAR -> { selection = selection.clear(); status = "> SELECTION CLEARED" }
            MenuItem.PREVIEW -> togglePreview()
            MenuItem.SELECT_MODE -> toggleSelectMode()
            MenuItem.UNSELECT_MODE -> toggleUnselectMode()
            MenuItem.COPY_PATH -> copyPath()
        }
    }

    fun requestDelete(targets: List<File>) {
        if (targets.isEmpty()) { status = "! SELECT AN ITEM"; return }
        busy = true
        scope.launch {
            val plan = withContext(Dispatchers.IO) { planDelete(roots, targets) }
            busy = false
            if (plan.targets.isEmpty()) status = "!! NOTHING TO DELETE (${plan.refused.size} REFUSED: ${plan.refused.firstOrNull()?.second})"
            else dialog = Dialog.Delete(plan.targets, plan.refused.size)
        }
    }

    fun confirmDelete(d: Dialog.Delete) {
        dialog = null
        busy = true
        scope.launch {
            val failed = withContext(Dispatchers.IO) { d.targets.mapNotNull { f -> runCatching { store.delete(f) }.exceptionOrNull()?.let { f to it } } }
            busy = false
            val done = d.targets.size - failed.size
            status = if (failed.isEmpty() && d.refused == 0) "> DELETED $done"
                else "!! DELETED $done, FAILED ${failed.size + d.refused}${failed.firstOrNull()?.let { ": ${it.first.name} (${it.second.message})" } ?: ""}"
            selection = selection.prune { File(it).exists() }
            reload()
        }
    }

    fun validate(name: String, title: String): String? {
        nameError(name)?.let { return it }
        val base = if (title == "Rename") columns.current.selected?.file?.parentFile else columns.current.directory
        return if (base != null && File(base, name).exists() && name != columns.current.selected?.name.takeIf { title == "Rename" }) "Name already exists" else null
    }

    private fun paste(dir: File) {
        val clip = clipboard ?: run { status = "! CLIPBOARD EMPTY"; return }
        busy = true
        scope.launch {
            val plans = withContext(Dispatchers.IO) { clip.sources.map { it to planPaste(roots, it, dir) } }
            busy = false
            val ready = plans.filter { it.second == PasteDecision.READY }.map { it.first }
            val over = plans.filter { it.second == PasteDecision.CONFIRM_OVERWRITE }.map { it.first }
            val blocked = plans.filter { it.second != PasteDecision.READY && it.second != PasteDecision.CONFIRM_OVERWRITE }
            if (ready.isEmpty() && over.isEmpty()) { status = "!! PASTE BLOCKED: ${blocked.firstOrNull()?.second?.name?.replace('_', ' ')}"; return@launch }
            if (over.isNotEmpty()) dialog = Dialog.Overwrite(over.size, clip, ready, over, dir)
            else transfer(clip, ready, emptyList(), dir, blocked.size)
        }
    }

    fun transfer(clip: Clipboard, ready: List<File>, overwrite: List<File>, dir: File, skipped: Int = clip.sources.size - ready.size - overwrite.size) {
        dialog = null
        busy = true
        scope.launch {
            val failed = withContext(Dispatchers.IO) {
                (ready.map { it to false } + overwrite.map { it to true }).mapNotNull { (f, ow) ->
                    runCatching { store.paste(f, clip.kind, dir, ow) }.exceptionOrNull()?.let { f to it }
                }
            }
            busy = false
            val done = ready.size + overwrite.size - failed.size
            status = if (failed.isEmpty() && skipped == 0) "> PASTED $done" else "!! PASTED $done, SKIPPED $skipped, FAILED ${failed.size}${failed.firstOrNull()?.let { ": ${it.second.message}" } ?: ""}"
            if (clip.kind == TransferKind.CUT) clipboard = null
            selection = Selection() // a finished paste ends the selection and select/unselect mode
            reload()
        }
    }

    private fun op(done: String, onDone: () -> Unit = {}, block: () -> Unit) {
        dialog = null
        busy = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { block() } }
                .onSuccess { status = "> $done"; onDone() }
                .onFailure { status = "!! ${it.message ?: "Operation failed"}" }
            busy = false
            reload()
        }
    }
}
