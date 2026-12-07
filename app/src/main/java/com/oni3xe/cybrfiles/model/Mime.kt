package com.oni3xe.cybrfiles.model

const val APK_MIME = "application/vnd.android.package-archive"

/** Types the platform table sometimes lacks; consulted after [platform]. */
private val fallbackMime = mapOf(
    "md" to "text/markdown", "kt" to "text/plain", "kts" to "text/plain", "log" to "text/plain", "toml" to "text/plain",
    "yaml" to "text/plain", "yml" to "text/plain", "json" to "application/json", "mkv" to "video/x-matroska",
    "flac" to "audio/flac", "opus" to "audio/ogg", "webp" to "image/webp", "heic" to "image/heic", "7z" to "application/x-7z-compressed",
    "epub" to "application/epub+zip",
)

/**
 * MIME type for opening [name]: `.apk` is always the package-archive type (so the installer
 * handles it), then the platform's MimeTypeMap ([platform]), then a small fallback table, else the any-type wildcard.
 */
fun resolveMime(name: String, platform: (String) -> String?): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    if (ext.isEmpty() || name.startsWith(".") && name.count { it == '.' } == 1) return "*/*"
    if (ext == "apk") return APK_MIME
    return platform(ext) ?: fallbackMime[ext] ?: "*/*"
}

/** HUD line when nothing can open [name]. */
fun noAppMessage(name: String): String {
    val ext = name.substringAfterLast('.', "")
    return if (ext.isEmpty() || name.startsWith(".") && name.count { it == '.' } == 1) "// NO APP CAN OPEN THIS FILE" else "// NO APP CAN OPEN .${ext.lowercase()}"
}
