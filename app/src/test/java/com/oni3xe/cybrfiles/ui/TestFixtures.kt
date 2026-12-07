package com.oni3xe.cybrfiles.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.oni3xe.cybrfiles.model.Volume
import java.io.File

/** Fixtures the render tests share. */

/** The six files every render test puts in `Documents/`. */
internal fun writeDocuments(home: File) {
    listOf("budget.ods", "cv.pdf", "keys.txt", "letter.odt", "report-2026.pdf", "todo.txt")
        .forEach { File(home, "Documents/$it").writeText(it) }
}

/** A 1200x800 PNG (a cyan circle on dark blue) for image previews. */
internal fun writeTestImage(file: File) {
    val bmp = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888).apply {
        val canvas = Canvas(this)
        canvas.drawColor(Color.rgb(20, 40, 60))
        canvas.drawCircle(600f, 400f, 300f, Paint().apply { color = Color.rgb(102, 209, 217) })
    }
    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

/** Internal storage at [home] plus a removable SD card at [sd]. */
internal fun testVolumes(home: File, sd: File): List<Volume> = listOf(
    Volume("Internal shared storage", home, removable = false, primary = true),
    Volume("SanDisk SD card", sd, removable = true, primary = false),
)
