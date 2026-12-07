package com.oni3xe.cybrfiles.model

/**
 * What hardware OK (Enter, D-pad centre) does right now. [code] is its 3-letter label; the
 * clicker centre shows RUN and BSY from here.
 */
enum class OkAction(val code: String) {
    /** Enter the folder, open the file, or enter the volume under the cursor. */
    OPEN("OP"),
    /** Select or unselect mode on, item not selected: add it. */
    SELECT("SEL"),
    /** Select or unselect mode on, item already selected: remove it. */
    UNSELECT("UNS"),
    /** Action menu open: run the highlighted item. */
    RUN("RUN"),
    /** A file operation is running. */
    BUSY("BSY"),
    /** Nothing under the cursor. */
    NONE("---"),
}

fun okAction(
    busy: Boolean,
    menuOpen: Boolean,
    atVolumes: Boolean,
    current: Entry?,
    selection: Selection,
): OkAction = when {
    busy -> OkAction.BUSY
    menuOpen -> OkAction.RUN
    atVolumes -> OkAction.OPEN
    current == null -> OkAction.NONE
    selection.mode || selection.unselect -> if (current.file.path in selection.paths) OkAction.UNSELECT else OkAction.SELECT
    else -> OkAction.OPEN
}

/** Keys that mean OK (D-pad centre, Enter, numpad Enter), as opposed to → which always steps in. */
fun isOkKey(code: Int): Boolean = code == 23 || code == 66 || code == 160
