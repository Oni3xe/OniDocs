package com.oni3xe.cybrfiles.model

import java.io.File

/** File type for colour coding and icons. Pure: decided by folder flag and extension only. */
enum class FileKind { FOLDER, IMAGE, VIDEO, AUDIO, DOC, ARCHIVE, CODE, APK, OTHER }

private val kinds: Map<String, FileKind> = buildMap {
    fun put(kind: FileKind, vararg ext: String) = ext.forEach { put(it, kind) }
    put(FileKind.IMAGE, "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "svg", "tif", "tiff", "dng", "raw")
    put(FileKind.VIDEO, "mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "wmv", "flv")
    put(FileKind.AUDIO, "mp3", "flac", "ogg", "opus", "m4a", "aac", "wav", "wma", "mid", "midi", "m3u", "m3u8", "pls")
    put(FileKind.DOC, "pdf", "txt", "md", "doc", "docx", "odt", "ods", "odp", "xls", "xlsx", "ppt", "pptx", "rtf", "epub", "csv", "log")
    put(FileKind.ARCHIVE, "zip", "7z", "rar", "tar", "gz", "tgz", "bz2", "xz", "zst", "lz4", "iso")
    put(FileKind.CODE, "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "rs", "go", "c", "h", "cpp", "hpp", "cs", "sh", "bash",
        "zsh", "lua", "rb", "php", "html", "css", "json", "xml", "yaml", "yml", "toml", "ini", "gradle", "sql", "swift")
    put(FileKind.APK, "apk", "apks", "xapk", "aab")
}

fun fileKind(name: String, directory: Boolean): FileKind {
    if (directory) return FileKind.FOLDER
    val ext = name.substringAfterLast('.', "").lowercase()
    if (ext.isEmpty() || ext == name.lowercase().removePrefix(".")) return FileKind.OTHER
    // ".ts" counts as TypeScript (code); MPEG transport streams are rare on phones.
    return kinds[ext] ?: FileKind.OTHER
}

fun Entry.kind(): FileKind = fileKind(name, directory)

/** A read-only folder listing for the preview pane: the first [cap] items plus how many more. */
data class FolderPreview(val items: List<Entry>, val more: Int, val error: String? = null)

fun folderPreview(store: FileStore, directory: File, cap: Int = 40): FolderPreview = runCatching {
    val all = store.list(directory)
    FolderPreview(all.take(cap), (all.size - cap).coerceAtLeast(0))
}.getOrElse { FolderPreview(emptyList(), 0, it.message ?: "Cannot read folder") }
