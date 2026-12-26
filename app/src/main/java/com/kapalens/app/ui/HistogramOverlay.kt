package com.kapalens.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kapalens.app.engine.Clip
import com.kapalens.app.engine.Histogram
import com.kapalens.app.engine.HistogramReading

@Composable
fun ClipMarks(reading: HistogramReading?, modifier: Modifier = Modifier) {
    val overlay = remember(reading) { reading?.let(::clipBitmap) } ?: return
    Image(overlay.asImageBitmap(), contentDescription = null, modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
}

@Composable
fun HistogramGraph(reading: HistogramReading?, modifier: Modifier = Modifier) {
    val shown = reading ?: return
    Canvas(
        modifier.size(96.dp, 56.dp)
            .background(Color(0xB3000000))
            .focusable()
            .semantics { contentDescription = Histogram.label(shown) },
    ) {
        val peak = maxOf(shown.red.max(), shown.green.max(), shown.blue.max(), 1)
        fun trace(bins: IntArray, color: Color) {
            val path = Path()
            for (i in 0..255) {
                val x = size.width * i / 255f
                val y = size.height * (1f - bins[i].toFloat() / peak)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(1.5.dp.toPx()))
        }
        trace(shown.red, Color(0xFFFF5555))
        trace(shown.green, Color(0xFF55FF55))
        trace(shown.blue, Color(0xFF5599FF))
    }
}

@Composable
fun ClipToggle(on: Boolean, toggle: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (on) Chalk else Color.Transparent)
            .border(1.dp, if (on) Chalk else Edge, RoundedCornerShape(6.dp))
            .toggleable(on, role = Role.Switch, onValueChange = { toggle() })
            .padding(horizontal = 10.dp),
        Alignment.Center,
    ) {
        Text("Clip", color = if (on) Bench else Chalk, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1)
    }
}

private fun clipBitmap(reading: HistogramReading): Bitmap {
    val pixels = IntArray(reading.clips.size) { i ->
        when (reading.clips[i]) {
            Clip.SHADOW.ordinal.toByte() -> 0x800000FF.toInt()
            Clip.HIGHLIGHT.ordinal.toByte() -> 0x80FF0000.toInt()
            else -> 0
        }
    }
    return Bitmap.createBitmap(pixels, reading.width, reading.height, Bitmap.Config.ARGB_8888)
}
