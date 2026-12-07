package com.oni3xe.cybrfiles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.oni3xe.chromekit.theme.CybrTheme
import com.oni3xe.cybrfiles.model.SliderSpec

/**
 * HUD slider (UI standard v1.1: square, no rounded Material track): `LABEL ........ VALUE`, then
 * `[-]` track `[+]`. The track is a 1dp line with quarter ticks, a 2dp filled run and a square
 * thumb; tap or drag sets the value, the keys step it. All values pass through [spec].clamp.
 */
@Composable
fun HudSlider(label: String, value: Float, spec: SliderSpec, readout: (Float) -> String, onChange: (Float) -> Unit) {
    val t = CybrTheme.tokens
    val change by rememberUpdatedState(onChange)
    val current by rememberUpdatedState(value)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label.uppercase(), style = t.type.label, color = t.colors.red)
            Spacer(Modifier.weight(1f))
            Text(readout(value), style = t.type.data, color = t.colors.cyan)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HudKey("−", "Decrease $label", enabled = value > spec.min) { change(spec.clamp(current - spec.step)) }
            Canvas(
                Modifier.weight(1f).height(48.dp)
                    .semantics {
                        contentDescription = label
                        stateDescription = readout(value)
                        progressBarRangeInfo = ProgressBarRangeInfo(value, spec.min..spec.max, ((spec.max - spec.min) / spec.step).toInt() - 1)
                        setProgress { v -> change(spec.clamp(v)); true }
                    }
                    .pointerInput(spec) { detectTapGestures { p -> change(spec.fromFraction(p.x / size.width)) } }
                    .pointerInput(spec) { detectHorizontalDragGestures { ch, _ -> ch.consume(); change(spec.fromFraction(ch.position.x / size.width)) } },
            ) {
                val thumbW = 8.dp.toPx()
                val left = thumbW / 2
                val w = size.width - thumbW
                val y = size.height / 2
                drawLine(t.colors.redDim, Offset(left, y), Offset(left + w, y), 1.dp.toPx())
                for (i in 0..4) {
                    val x = left + w * i / 4f
                    drawLine(t.colors.redDim, Offset(x, y - 5.dp.toPx()), Offset(x, y + 5.dp.toPx()), 1.dp.toPx())
                }
                val x = left + w * spec.fraction(value)
                drawLine(t.colors.red, Offset(left, y), Offset(x, y), 2.dp.toPx())
                val th = 22.dp.toPx()
                drawRect(t.colors.red, Offset(x - thumbW / 2, y - th / 2), Size(thumbW, th))
                drawRect(t.colors.redBright, Offset(x - thumbW / 2, y - th / 2), Size(thumbW, th), style = Stroke(1.dp.toPx()))
            }
            HudKey("+", "Increase $label", enabled = value < spec.max) { change(spec.clamp(current + spec.step)) }
        }
    }
}
