package com.oni3xe.cybrfiles.model

/** Power-of-two sampling bounded to twice the pane dimensions, including panoramic images. */
fun inSampleSize(width: Int, height: Int, requestedWidth: Int, requestedHeight: Int): Int {
    if (width <= 0 || height <= 0 || requestedWidth <= 0 || requestedHeight <= 0) return 1
    var sample = 1
    while (width.toLong() / sample > requestedWidth.toLong() * 2 || height.toLong() / sample > requestedHeight.toLong() * 2) {
        if (sample >= 1 shl 29) break
        sample *= 2
    }
    return sample
}

fun isImageName(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
