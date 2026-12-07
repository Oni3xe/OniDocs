package com.oni3xe.cybrfiles.model

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.UUID

/** All callers run this blocking layer on Dispatchers.IO. No following symbolic links. */
class FileStore(private val roots: () -> List<File>) {
    constructor(root: File) : this({ listOf(root) })

    private fun checked(file: File): File {
        require(volumeRootOf(roots(), file) != null) { "Outside the mounted volumes" }
        require(!Files.isSymbolicLink(file.toPath())) { "Symbolic links are not supported" }
        return file
    }
    fun list(directory: File): List<Entry> {
        checked(directory)
        val files = directory.listFiles() ?: throw IOException("Cannot read ${directory.path}; check storage access")
        return files.filter { !it.name.startsWith(".cybr-transfer-") }.map {
            Entry(it, it.isDirectory, it.length(), it.lastModified())
        }.sortedWith(compareByDescending<Entry> { it.directory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.name })
    }
    fun rename(file: File, name: String) {
        checked(file)
        require(nameError(name) == null) { nameError(name)!! }
        val dest = checked(File(file.parentFile, name))
        require(!dest.exists()) { "A file or folder with that name already exists" }
        // No REPLACE_EXISTING: a racing new target must not be overwritten.
        Files.move(file.toPath(), dest.toPath())
    }
    fun create(directory: File, name: String, folder: Boolean) {
        checked(directory)
        require(nameError(name) == null) { nameError(name)!! }
        val dest = checked(File(directory, name))
        if (folder) Files.createDirectory(dest.toPath()) else Files.createFile(dest.toPath())
    }
    /** Deletes one planned target. Links are removed as links (walkFileTree never follows them). */
    fun delete(target: File) {
        checked(target)
        require(roots().none { it.canonicalFile == target.canonicalFile }) { "Refusing to delete a volume root" }
        Files.walkFileTree(target.toPath(), object : java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
            override fun visitFile(file: java.nio.file.Path, attrs: java.nio.file.attribute.BasicFileAttributes): java.nio.file.FileVisitResult {
                Files.delete(file); return java.nio.file.FileVisitResult.CONTINUE
            }
            override fun postVisitDirectory(dir: java.nio.file.Path, exc: IOException?): java.nio.file.FileVisitResult {
                if (exc != null) throw exc
                Files.delete(dir); return java.nio.file.FileVisitResult.CONTINUE
            }
        })
    }

    fun paste(source: File, kind: TransferKind, directory: File, overwrite: Boolean) {
        checked(source)
        checked(directory)
        val decision = planPaste(roots(), source, directory)
        require(decision == PasteDecision.READY || (overwrite && decision == PasteDecision.CONFIRM_OVERWRITE)) { "Paste not permitted: $decision" }
        val dest = checked(File(directory, source.name))
        val originalTarget = if (dest.exists()) fingerprint(dest) else null
        val originalSource = fingerprint(source)
        val cross = crossesVolume(roots(), source, directory)
        if (kind == TransferKind.CUT && !cross) {
            // Same volume, one filesystem: move atomically instead of copy/delete, so a live tree never
            // loses children created during a copy. If atomic replacement is unsupported, fail.
            if (overwrite && originalTarget != null) {
                Files.move(source.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } else {
                Files.move(source.toPath(), dest.toPath())
            }
            return
        }
        val temp = File(directory, ".cybr-transfer-${UUID.randomUUID()}")
        try {
            copyTree(source, temp)
            require(fingerprint(source) == originalSource) { "Source changed; please retry" }
            require((if (dest.exists()) fingerprint(dest) else null) == originalTarget) { "Target changed; please confirm again" }
            if (overwrite && originalTarget != null) {
                // Same filesystem atomic replacement: original survives a failed copy or failed move.
                Files.move(temp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } else {
                Files.move(temp.toPath(), dest.toPath())
            }
            if (kind == TransferKind.CUT) {
                // Across volumes a move is copy, then delete of the source after the copy landed.
                delete(source)
            }
        } finally {
            if (temp.exists()) temp.deleteRecursively()
        }
    }
    private fun fingerprint(file: File): String = "${file.canonicalPath}:${file.length()}:${file.lastModified()}:${file.isDirectory}"
    private fun copyTree(source: File, target: File) {
        checked(source)
        if (Thread.currentThread().isInterrupted) throw IOException("Transfer interrupted")
        if (source.isDirectory) {
            Files.createDirectory(target.toPath())
            (source.listFiles() ?: throw IOException("Unreadable folder: ${source.path}")).forEach { copyTree(it, File(target, it.name)) }
        } else {
            require(Files.isRegularFile(source.toPath(), LinkOption.NOFOLLOW_LINKS)) { "Not a regular file" }
            Files.copy(source.toPath(), target.toPath())
        }
    }
}
