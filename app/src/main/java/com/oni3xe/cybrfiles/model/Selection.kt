package com.oni3xe.cybrfiles.model

import java.io.File

/**
 * Select mode: while [mode] is on, every item the cursor passes over (keys, pad or touch) joins
 * [paths]. Turning it off keeps the selection, so you can move freely and turn it on again to add
 * more. Unselect mode ([unselect], clicker centre double tap by default) is the mirror: every item
 * passed over leaves [paths]; the two modes never run together, so entering one ends the other. Long-press on a row toggles one item regardless of mode. Paths are absolute, so a selection can span folders.
 */
data class Selection(val mode: Boolean = false, val paths: Set<String> = emptySet(), val unselect: Boolean = false) {
    /** Select mode on/off. Turning it on ends unselect mode and adds [current]; off keeps the selection. */
    fun toggleMode(current: String?): Selection =
        if (mode) copy(mode = false)
        else copy(mode = true, unselect = false, paths = if (current != null) paths + current else paths)
    /** Unselect mode on/off. Turning it on ends select mode and drops [current]; off keeps the rest. */
    fun toggleUnselect(current: String?): Selection = if (unselect) copy(unselect = false) else enterUnselect(current)
    /** Unselect mode (the mirror of select mode); leaves select mode and drops [current]. */
    fun enterUnselect(current: String?): Selection =
        copy(mode = false, unselect = true, paths = if (current != null) paths - current else paths)
    fun passOver(path: String?): Selection = when {
        path == null -> this
        mode -> copy(paths = paths + path)
        unselect -> copy(paths = paths - path)
        else -> this
    }
    fun toggle(path: String): Selection = copy(paths = if (path in paths) paths - path else paths + path)
    fun clear(): Selection = Selection(mode = mode, unselect = unselect)
    fun prune(existing: (String) -> Boolean): Selection = copy(paths = paths.filter(existing).toSet())
    /** Actions use the selection, or the current item when nothing is selected. */
    fun targets(current: File?): List<File> = if (paths.isNotEmpty()) paths.sorted().map(::File) else listOfNotNull(current)
}

data class DeletePlan(val targets: List<File>, val refused: List<Pair<File, String>>)

fun planDelete(root: File, files: List<File>): DeletePlan = planDelete(listOf(root), files)

/** Stay inside a mounted volume, never a volume root itself, skip missing items and links, drop children of selected folders. */
fun planDelete(roots: List<File>, files: List<File>): DeletePlan {
    val refused = mutableListOf<Pair<File, String>>()
    val ok = mutableListOf<File>()
    for (f in files.distinctBy { it.absolutePath }) {
        when {
            !java.nio.file.Files.exists(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) -> refused += f to "missing"
            java.nio.file.Files.isSymbolicLink(f.toPath()) -> refused += f to "symbolic link"
            volumeRootOf(roots, f) == null -> refused += f to "outside volumes"
            roots.any { it.canonicalFile == f.canonicalFile } -> refused += f to "volume root"
            else -> ok += f
        }
    }
    val canon = ok.map { it.canonicalFile }
    val targets = ok.filterIndexed { i, f -> canon.indices.none { j -> j != i && canon[i].toPath().startsWith(canon[j].toPath()) && canon[i] != canon[j] } }
    return DeletePlan(targets, refused)
}
