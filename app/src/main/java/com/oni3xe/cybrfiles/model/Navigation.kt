package com.oni3xe.cybrfiles.model

import java.io.File

/** Canonical containment, not a vulnerable string-prefix check. Symlinks cannot escape HOME. */
fun within(root: File, file: File): Boolean =
    file.canonicalFile.toPath().startsWith(root.canonicalFile.toPath())

data class Entry(val file: File, val directory: Boolean, val bytes: Long, val modified: Long) {
    val name: String get() = file.name
}

data class Column(val directory: File, val entries: List<Entry> = emptyList(), val selectedPath: String? = null) {
    val index: Int get() = entries.indexOfFirst { it.file.path == selectedPath }
    val selected: Entry? get() = entries.getOrNull(index)
    fun select(index: Int): Column = copy(selectedPath = entries.getOrNull(index)?.file?.path)
    fun step(delta: Int): Column = if (entries.isEmpty()) copy(selectedPath = null)
        else select((index.coerceAtLeast(0) + delta).coerceIn(0, entries.lastIndex))
    fun refresh(fresh: List<Entry>): Column = copy(entries = fresh,
        selectedPath = fresh.firstOrNull { it.file.path == selectedPath }?.file?.path ?: fresh.firstOrNull()?.file?.path)
}

/** Each level remembers selection. Only the current level and a narrow parent peek are drawn. */
data class Columns(val root: File, val layers: List<Column> = listOf(Column(root))) {
    val current: Column get() = layers.last()
    val parent: Column? get() = layers.dropLast(1).lastOrNull()
    fun replace(column: Column): Columns = copy(layers = layers.dropLast(1) + column)
    fun enter(entry: Entry): Columns {
        require(entry.directory && within(root, entry.file)) { "Folder is outside HOME" }
        require(entry.file.canonicalFile.parentFile == current.directory.canonicalFile) { "Not a direct child" }
        return copy(layers = layers + Column(entry.file))
    }
    fun up(): Columns = if (layers.size > 1) copy(layers = layers.dropLast(1)) else this

    /**
     * Tap on the parent column (yazi-style): go up one level with the cursor on [path], one of the
     * parent folder's entries ([entries], the parent listing, replaces the remembered one when given).
     * Tapping the entry that is the current folder is plain "up, cursor on it". Unchanged when there
     * is no parent level or [path] is not a direct child of the parent folder.
     */
    fun upFocus(path: String, entries: List<Entry> = emptyList()): Columns {
        val parent = parent ?: return this
        val target = File(path)
        if (target.canonicalFile.parentFile != parent.directory.canonicalFile) return this
        return copy(layers = layers.dropLast(2) + parent.copy(entries = entries.ifEmpty { parent.entries }, selectedPath = target.path))
    }
}

enum class Nav { UP, DOWN, PARENT, ENTER }
/** Android keycodes kept as numbers so this mapping can be tested without Android. */
fun keyNavigation(code: Int): Nav? = when (code) {
    19 -> Nav.UP // DPAD_UP
    20 -> Nav.DOWN
    21, 4, 111 -> Nav.PARENT // LEFT, BACK, ESCAPE
    22, 23, 66, 160 -> Nav.ENTER // RIGHT, CENTER, ENTER, NUMPAD_ENTER
    else -> null
}

fun nameError(name: String): String? = when {
    name.isBlank() -> "Name cannot be empty"
    name == "." || name == ".." -> "Reserved name"
    name != name.trim() -> "No leading or trailing spaces"
    name.any { it == '/' || it == '\\' || it.code < 32 || it.code == 127 } -> "No separators or control characters"
    name.toByteArray(Charsets.UTF_8).size > 255 -> "Name exceeds 255 UTF-8 bytes"
    else -> null
}

enum class TransferKind { COPY, CUT }
data class Clipboard(val sources: List<File>, val kind: TransferKind)
enum class PasteDecision { READY, CONFIRM_OVERWRITE, SAME_FILE, INTO_SELF, TYPE_CONFLICT, OUTSIDE_VOLUME, MISSING_SOURCE }

/** A storage volume root (internal shared storage, SD card, USB OTG). */
data class Volume(val label: String, val root: File, val removable: Boolean, val primary: Boolean)

/** The volume root containing [file], or null when it is outside every mounted volume. */
fun volumeRootOf(roots: List<File>, file: File): File? = roots.filter { within(it, file) }.maxByOrNull { it.canonicalPath.length }

/** Moves inside one volume may rename; across volumes they must copy, then delete the source. */
fun crossesVolume(roots: List<File>, source: File, destinationDirectory: File): Boolean {
    val a = volumeRootOf(roots, source) ?: return true
    val b = volumeRootOf(roots, destinationDirectory) ?: return true
    return a.canonicalFile != b.canonicalFile
}

fun planPaste(root: File, source: File, destinationDirectory: File): PasteDecision = planPaste(listOf(root), source, destinationDirectory)

fun planPaste(roots: List<File>, source: File, destinationDirectory: File): PasteDecision {
    val dest = File(destinationDirectory, source.name)
    if (volumeRootOf(roots, source) == null || volumeRootOf(roots, destinationDirectory) == null || volumeRootOf(roots, dest) == null) return PasteDecision.OUTSIDE_VOLUME
    if (!source.exists()) return PasteDecision.MISSING_SOURCE
    if (source.canonicalFile == dest.canonicalFile) return PasteDecision.SAME_FILE
    if (source.isDirectory && within(source, destinationDirectory)) return PasteDecision.INTO_SELF
    if (!dest.exists()) return PasteDecision.READY
    // No implicit recursive merges or directory replacement; these need a separate UX.
    if (source.isDirectory || dest.isDirectory) return PasteDecision.TYPE_CONFLICT
    return PasteDecision.CONFIRM_OVERWRITE
}
