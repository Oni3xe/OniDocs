package com.oni3xe.cybrfiles.model

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Round3Test {
    @Test fun classification() {
        assertEquals(FileKind.FOLDER, fileKind("Music", directory = true))
        assertEquals(FileKind.FOLDER, fileKind("photo.jpg", directory = true))
        mapOf(
            "IMG_0001.JPG" to FileKind.IMAGE, "a.webp" to FileKind.IMAGE, "clip.mp4" to FileKind.VIDEO, "film.MKV" to FileKind.VIDEO,
            "song.flac" to FileKind.AUDIO, "list.m3u" to FileKind.AUDIO, "cv.pdf" to FileKind.DOC, "notes.md" to FileKind.DOC,
            "budget.ods" to FileKind.DOC, "backup.tar.gz" to FileKind.ARCHIVE, "x.7z" to FileKind.ARCHIVE, "Main.kt" to FileKind.CODE,
            "app.ts" to FileKind.CODE, "conf.toml" to FileKind.CODE, "OniDocs.apk" to FileKind.APK, "bundle.xapk" to FileKind.APK,
            "README" to FileKind.OTHER, ".bashrc" to FileKind.OTHER, "weird." to FileKind.OTHER, "data.bin" to FileKind.OTHER,
        ).forEach { (name, kind) -> assertEquals(name, kind, fileKind(name, directory = false)) }
    }

    @Test fun folderPreviewCapsAndCounts() {
        val root = Files.createTempDirectory("fp").toFile()
        val dir = File(root, "notes").apply { mkdir() }
        File(dir, "sub").mkdir()
        (1..12).forEach { File(dir, "n%02d.txt".format(it)).writeText("x") }
        File(dir, ".cybr-transfer-tmp").mkdir()
        val store = FileStore(root)
        val p = folderPreview(store, dir, cap = 5)
        assertEquals(listOf("sub", "n01.txt", "n02.txt", "n03.txt", "n04.txt"), p.items.map { it.name })
        assertEquals(8, p.more)
        val all = folderPreview(store, dir, cap = 40)
        assertEquals(13, all.items.size)
        assertEquals(0, all.more)
        assertTrue(folderPreview(store, File(root, "empty").apply { mkdir() }).items.isEmpty())
        assertNotNull(folderPreview(store, File(root, "missing")).error)
        assertNotNull(folderPreview(store, Files.createTempDirectory("elsewhere").toFile()).error)
    }
}
