package com.oni3xe.cybrfiles.ui

/** The three clicker centre gestures, each with a persisted, assignable [CentreAction]. */
enum class CentreGesture(val id: String, val label: String, val default: CentreAction) {
    TAP("tap", "Single tap", CentreAction.SELECT_MODE),
    DOUBLE_TAP("double_tap", "Double tap", CentreAction.UNSELECT_MODE),
    LONG_PRESS("long_press", "Long press", CentreAction.OPTIONS),
}

/**
 * What a clicker centre gesture does. [code] is the 3-letter label drawn in the clicker centre;
 * [item] is the option-menu command it runs, if it is one.
 */
enum class CentreAction(val id: String, val label: String, val code: String, val item: MenuItem? = null) {
    SELECT_MODE("select_mode", "Select mode", "SEL", MenuItem.SELECT_MODE),
    UNSELECT_MODE("unselect_mode", "Unselect mode", "UNS", MenuItem.UNSELECT_MODE),
    OPTIONS("options", "Options menu", "OPT"),
    PREVIEW("preview", "Preview", "PRV", MenuItem.PREVIEW),
    SETTINGS("settings", "Settings", "SET", MenuItem.SETTINGS),
    OPEN("open", "Open", "OP", MenuItem.OPEN),
    COPY("copy", "Copy", "CPY", MenuItem.COPY),
    CUT("cut", "Cut", "CUT", MenuItem.CUT),
    PASTE("paste", "Paste", "PST", MenuItem.PASTE),
    RENAME("rename", "Rename", "REN", MenuItem.RENAME),
    NEW_FILE("new_file", "New file", "NWF", MenuItem.NEW_FILE),
    NEW_FOLDER("new_folder", "New folder", "NWD", MenuItem.NEW_FOLDER),
    DELETE("delete", "Delete", "DEL", MenuItem.DELETE),
    CLEAR("clear", "Clear selection", "CLR", MenuItem.CLEAR),
    COPY_PATH("copy_path", "Copy path", "PTH", MenuItem.COPY_PATH),
    NONE("none", "Nothing", "---"),
    ;
    companion object {
        fun fromId(id: String?, fallback: CentreAction): CentreAction = entries.firstOrNull { it.id == id } ?: fallback
    }
}
