package com.oni3xe.cybrfiles.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.theme.CybrColors
import com.oni3xe.cybrfiles.R
import com.oni3xe.cybrfiles.model.FileKind

/**
 * File-type colours, derived in the app from the active theme's tokens (chromekit has no file-type
 * tokens). Mixes stay inside the theme, so every theme recolours them. Candidates for the kit if a
 * second app needs them.
 */
fun kindColor(kind: FileKind, c: CybrColors): Color = when (kind) {
    FileKind.FOLDER -> c.red
    FileKind.IMAGE -> c.cyan
    FileKind.VIDEO -> lerp(c.red, c.text, 0.45f)
    FileKind.AUDIO -> lerp(c.cyan, c.green, 0.6f)
    FileKind.DOC -> c.text
    FileKind.ARCHIVE -> lerp(c.red, c.gold, 0.55f)
    FileKind.CODE -> lerp(c.green, c.text, 0.45f)
    FileKind.APK -> c.green
    FileKind.OTHER -> c.textMuted
}

fun kindIcon(kind: FileKind): Int = when (kind) {
    FileKind.FOLDER -> R.drawable.ic_kind_folder
    FileKind.IMAGE -> R.drawable.ic_kind_image
    FileKind.VIDEO -> R.drawable.ic_kind_video
    FileKind.AUDIO -> R.drawable.ic_kind_audio
    FileKind.DOC -> R.drawable.ic_kind_doc
    FileKind.ARCHIVE -> R.drawable.ic_kind_archive
    FileKind.CODE -> R.drawable.ic_kind_code
    FileKind.APK -> R.drawable.ic_kind_apk
    FileKind.OTHER -> R.drawable.ic_kind_other
}

@Composable
fun KindIcon(kind: FileKind, tint: Color, size: Dp = 14.dp) {
    Image(painterResource(kindIcon(kind)), contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(size))
}
