package com.cybrdelic.antigravity.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Crisp 24x24 geometric vector icon canvas matching CybrRemote's exact icon vocabulary. */
@Composable
fun CybrIcon(
    name: String,
    tint: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val semMod = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else modifier

    Canvas(modifier = semMod.size(size)) {
        val u = this.size.minDimension / 24f
        val stroke = Stroke(width = 1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawGlyph(name, tint, u, stroke)
    }
}

private fun DrawScope.drawGlyph(name: String, c: Color, u: Float, st: Stroke) {
    fun pt(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(c, pt(x1, y1), pt(x2, y2), strokeWidth = st.width, cap = StrokeCap.Round)

    when (name) {
        "close" -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        "plus" -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        "chevron_left" -> drawPath(Path().apply { moveTo(15f * u, 6f * u); lineTo(9f * u, 12f * u); lineTo(15f * u, 18f * u) }, c, style = st)
        "chevron_right" -> drawPath(Path().apply { moveTo(9f * u, 6f * u); lineTo(15f * u, 12f * u); lineTo(9f * u, 18f * u) }, c, style = st)
        "chevron_down" -> drawPath(Path().apply { moveTo(6f * u, 9f * u); lineTo(12f * u, 15f * u); lineTo(18f * u, 9f * u) }, c, style = st)
        "chevron_up" -> drawPath(Path().apply { moveTo(6f * u, 15f * u); lineTo(12f * u, 9f * u); lineTo(18f * u, 15f * u) }, c, style = st)
        "arrow_down" -> { line(12f, 5f, 12f, 19f); drawPath(Path().apply { moveTo(6f * u, 13f * u); lineTo(12f * u, 19f * u); lineTo(18f * u, 13f * u) }, c, style = st) }
        "arrow_up", "send" -> { line(12f, 19f, 12f, 5f); drawPath(Path().apply { moveTo(6f * u, 11f * u); lineTo(12f * u, 5f * u); lineTo(18f * u, 11f * u) }, c, style = st) }
        "stop" -> drawRoundRect(c, topLeft = pt(7f, 7f), size = Size(10f * u, 10f * u), cornerRadius = CornerRadius(2.5f * u, 2.5f * u), style = Fill)
        "check", "check_circle" -> drawPath(Path().apply { moveTo(5f * u, 12.5f * u); lineTo(10f * u, 17.5f * u); lineTo(19f * u, 7f * u) }, c, style = st)
        "search" -> { drawCircle(c, radius = 6.5f * u, center = pt(10.5f, 10.5f), style = st); line(15.5f, 15.5f, 20f, 20f) }
        "refresh" -> {
            drawArc(c, startAngle = -40f, sweepAngle = 290f, useCenter = false, topLeft = pt(4.5f, 4.5f), size = Size(15f * u, 15f * u), style = st)
            drawPath(Path().apply { moveTo(17f * u, 4f * u); lineTo(20f * u, 8f * u); lineTo(15.5f * u, 9f * u) }, c, style = st)
        }
        "more" -> {
            drawCircle(c, 1.7f * u, pt(6f, 12f))
            drawCircle(c, 1.7f * u, pt(12f, 12f))
            drawCircle(c, 1.7f * u, pt(18f, 12f))
        }
        "settings", "sliders" -> {
            line(4f, 7f, 20f, 7f); line(4f, 12f, 20f, 12f); line(4f, 17f, 20f, 17f)
            drawCircle(c, 2f * u, pt(9f, 7f))
            drawCircle(c, 2f * u, pt(15f, 12f))
            drawCircle(c, 2f * u, pt(10f, 17f))
        }
        "filter" -> drawPath(Path().apply {
            moveTo(4f * u, 6f * u); lineTo(20f * u, 6f * u); lineTo(14f * u, 13f * u)
            lineTo(14f * u, 19f * u); lineTo(10f * u, 17f * u); lineTo(10f * u, 13f * u); close()
        }, c, style = st)
        "folder" -> drawPath(Path().apply {
            moveTo(3.5f * u, 7f * u); lineTo(9.5f * u, 7f * u); lineTo(11.5f * u, 9f * u)
            lineTo(20.5f * u, 9f * u); lineTo(20.5f * u, 18.5f * u); lineTo(3.5f * u, 18.5f * u); close()
        }, c, style = st)
        "doc", "book" -> {
            drawRoundRect(c, topLeft = pt(5.5f, 3.5f), size = Size(13f * u, 17f * u), cornerRadius = CornerRadius(2f * u, 2f * u), style = st)
            line(9f, 9f, 15f, 9f); line(9f, 13f, 15f, 13f); line(9f, 17f, 13f, 17f)
        }
        "code" -> {
            drawPath(Path().apply { moveTo(8.5f * u, 7f * u); lineTo(3.5f * u, 12f * u); lineTo(8.5f * u, 17f * u) }, c, style = st)
            drawPath(Path().apply { moveTo(15.5f * u, 7f * u); lineTo(20.5f * u, 12f * u); lineTo(15.5f * u, 17f * u) }, c, style = st)
            line(13.5f, 5.5f, 10.5f, 18.5f)
        }
        "terminal" -> {
            drawRoundRect(c, topLeft = pt(3.5f, 5f), size = Size(17f * u, 14f * u), cornerRadius = CornerRadius(2.5f * u, 2.5f * u), style = st)
            drawPath(Path().apply { moveTo(7.5f * u, 9.5f * u); lineTo(10.5f * u, 12f * u); lineTo(7.5f * u, 14.5f * u) }, c, style = st)
            line(12.5f, 14.5f, 16.5f, 14.5f)
        }
        "diff" -> { line(8f, 6f, 8f, 12f); line(5f, 9f, 11f, 9f); line(13f, 16f, 19f, 16f) }
        "globe" -> {
            drawCircle(c, 8.5f * u, pt(12f, 12f), style = st)
            line(3.5f, 12f, 20.5f, 12f)
            drawOval(c, topLeft = pt(8.5f, 3.5f), size = Size(7f * u, 17f * u), style = st)
        }
        "gauge" -> {
            drawArc(c, 150f, 240f, false, topLeft = pt(4f, 4.5f), size = Size(16f * u, 16f * u), style = st)
            line(12f, 13f, 16.5f, 8.5f)
        }
        "attach" -> drawPath(Path().apply {
            moveTo(15.5f * u, 6.5f * u); lineTo(8.5f * u, 13.5f * u)
            cubicTo(6.5f * u, 15.5f * u, 9.5f * u, 18.5f * u, 11.5f * u, 16.5f * u)
            lineTo(18f * u, 10f * u)
            cubicTo(20.5f * u, 7.5f * u, 16.5f * u, 3.5f * u, 14f * u, 6f * u)
            lineTo(6.5f * u, 13.5f * u)
        }, c, style = st)
        "copy" -> {
            drawRoundRect(c, pt(9f, 9f), Size(10f * u, 10f * u), CornerRadius(2f * u, 2f * u), style = st)
            drawPath(Path().apply { moveTo(15f * u, 9f * u); lineTo(15f * u, 5f * u); lineTo(5f * u, 5f * u); lineTo(5f * u, 15f * u); lineTo(9f * u, 15f * u) }, c, style = st)
        }
        "edit" -> {
            drawPath(Path().apply { moveTo(4f * u, 20f * u); lineTo(8.5f * u, 19f * u); lineTo(19f * u, 8.5f * u); lineTo(15.5f * u, 5f * u); lineTo(5f * u, 15.5f * u); close() }, c, style = st)
        }
        "trash" -> {
            line(4.5f, 7f, 19.5f, 7f); line(9.5f, 4.5f, 14.5f, 4.5f)
            drawPath(Path().apply { moveTo(6.5f * u, 7f * u); lineTo(7.5f * u, 19.5f * u); lineTo(16.5f * u, 19.5f * u); lineTo(17.5f * u, 7f * u) }, c, style = st)
        }
        "share" -> {
            drawCircle(c, 2.2f * u, pt(17f, 6f), style = st)
            drawCircle(c, 2.2f * u, pt(7f, 12f), style = st)
            drawCircle(c, 2.2f * u, pt(17f, 18f), style = st)
            line(9f, 11f, 15f, 7f); line(9f, 13f, 15f, 17f)
        }
        "download" -> {
            line(12f, 4f, 12f, 15f)
            drawPath(Path().apply { moveTo(7.5f * u, 11f * u); lineTo(12f * u, 15.5f * u); lineTo(16.5f * u, 11f * u) }, c, style = st)
            line(5f, 19.5f, 19f, 19.5f)
        }
        "pin", "pin_filled" -> {
            line(12f, 14f, 12f, 20f)
            drawPath(Path().apply { moveTo(7f * u, 14f * u); lineTo(17f * u, 14f * u); lineTo(15f * u, 9f * u); lineTo(15f * u, 5f * u); lineTo(9f * u, 5f * u); lineTo(9f * u, 9f * u); close() }, c, style = if (name == "pin_filled") Fill else st)
        }
        "star", "star_filled" -> drawPath(Path().apply {
            moveTo(12f * u, 3.5f * u); lineTo(14.6f * u, 9f * u); lineTo(20.5f * u, 9.7f * u)
            lineTo(16.2f * u, 13.8f * u); lineTo(17.3f * u, 19.6f * u); lineTo(12f * u, 16.8f * u)
            lineTo(6.7f * u, 19.6f * u); lineTo(7.8f * u, 13.8f * u); lineTo(3.5f * u, 9.7f * u)
            lineTo(9.4f * u, 9f * u); close()
        }, c, style = if (name == "star_filled") Fill else st)
        "archive" -> {
            drawRoundRect(c, pt(3.5f, 5f), Size(17f * u, 4f * u), CornerRadius(1.5f * u, 1.5f * u), style = st)
            drawPath(Path().apply { moveTo(5f * u, 9f * u); lineTo(5f * u, 19f * u); lineTo(19f * u, 19f * u); lineTo(19f * u, 9f * u) }, c, style = st)
            line(10f, 13f, 14f, 13f)
        }
        "subagent", "fork" -> {
            drawCircle(c, 2.2f * u, pt(7f, 6f), style = st)
            drawCircle(c, 2.2f * u, pt(17f, 6f), style = st)
            drawCircle(c, 2.2f * u, pt(12f, 18f), style = st)
            line(7f, 8.2f, 12f, 15.8f); line(17f, 8.2f, 12f, 15.8f)
        }
        "play" -> drawPath(Path().apply { moveTo(7.5f * u, 5f * u); lineTo(19f * u, 12f * u); lineTo(7.5f * u, 19f * u); close() }, c, style = Fill)
        "pause" -> { line(8.5f, 6f, 8.5f, 18f); line(15.5f, 6f, 15.5f, 18f) }
        "rewind" -> {
            drawPath(Path().apply { moveTo(11f * u, 7f * u); lineTo(5f * u, 12f * u); lineTo(11f * u, 17f * u) }, c, style = st)
            drawPath(Path().apply { moveTo(18f * u, 7f * u); lineTo(12f * u, 12f * u); lineTo(18f * u, 17f * u) }, c, style = st)
        }
        "fast_forward" -> {
            drawPath(Path().apply { moveTo(6f * u, 7f * u); lineTo(12f * u, 12f * u); lineTo(6f * u, 17f * u) }, c, style = st)
            drawPath(Path().apply { moveTo(13f * u, 7f * u); lineTo(19f * u, 12f * u); lineTo(13f * u, 17f * u) }, c, style = st)
        }
        "repeat" -> {
            drawPath(Path().apply { moveTo(17f * u, 4f * u); lineTo(20f * u, 7f * u); lineTo(17f * u, 10f * u) }, c, style = st)
            drawPath(Path().apply { moveTo(4f * u, 11f * u); lineTo(4f * u, 7f * u); lineTo(20f * u, 7f * u) }, c, style = st)
            drawPath(Path().apply { moveTo(7f * u, 20f * u); lineTo(4f * u, 17f * u); lineTo(7f * u, 14f * u) }, c, style = st)
            drawPath(Path().apply { moveTo(20f * u, 13f * u); lineTo(20f * u, 17f * u); lineTo(4f * u, 17f * u) }, c, style = st)
        }
        "volume_on", "audio" -> {
            drawPath(Path().apply { moveTo(4f * u, 10f * u); lineTo(8f * u, 10f * u); lineTo(13f * u, 6f * u); lineTo(13f * u, 18f * u); lineTo(8f * u, 14f * u); lineTo(4f * u, 14f * u); close() }, c, style = st)
            drawArc(c, -45f, 90f, false, pt(13f, 8f), Size(6f * u, 8f * u), style = st)
        }
        "volume_off" -> {
            drawPath(Path().apply { moveTo(4f * u, 10f * u); lineTo(8f * u, 10f * u); lineTo(13f * u, 6f * u); lineTo(13f * u, 18f * u); lineTo(8f * u, 14f * u); lineTo(4f * u, 14f * u); close() }, c, style = st)
            line(16.5f, 9.5f, 20.5f, 14.5f); line(20.5f, 9.5f, 16.5f, 14.5f)
        }
        "image" -> {
            drawRoundRect(c, pt(4f, 5f), Size(16f * u, 14f * u), CornerRadius(2.5f * u, 2.5f * u), style = st)
            drawCircle(c, 1.5f * u, pt(9f, 9.5f))
            drawPath(Path().apply { moveTo(5f * u, 17f * u); lineTo(10f * u, 12.5f * u); lineTo(13.5f * u, 15.5f * u); lineTo(16.5f * u, 12f * u); lineTo(19f * u, 16f * u) }, c, style = st)
        }
        "video" -> {
            drawRoundRect(c, pt(3.5f, 6.5f), Size(12.5f * u, 11f * u), CornerRadius(2f * u, 2f * u), style = st)
            drawPath(Path().apply { moveTo(16f * u, 10f * u); lineTo(20.5f * u, 7.5f * u); lineTo(20.5f * u, 16.5f * u); lineTo(16f * u, 14f * u) }, c, style = st)
        }
        "gemini" -> drawPath(Path().apply {
            moveTo(12f * u, 3f * u); quadraticTo(12f * u, 12f * u, 21f * u, 12f * u)
            quadraticTo(12f * u, 12f * u, 12f * u, 21f * u)
            quadraticTo(12f * u, 12f * u, 3f * u, 12f * u)
            quadraticTo(12f * u, 12f * u, 12f * u, 3f * u); close()
        }, c, style = Fill)
        "codex" -> {
            drawCircle(c, 8f * u, pt(12f, 12f), style = st)
            drawPath(Path().apply { moveTo(9.5f * u, 9.5f * u); lineTo(12.5f * u, 12f * u); lineTo(9.5f * u, 14.5f * u) }, c, style = st)
            line(13.5f, 14.5f, 15.5f, 14.5f)
        }
        "claude" -> {
            for (deg in 0 until 360 step 45) {
                val rad = Math.toRadians(deg.toDouble())
                val dx = kotlin.math.cos(rad).toFloat()
                val dy = kotlin.math.sin(rad).toFloat()
                line(12f + dx * 3.2f, 12f + dy * 3.2f, 12f + dx * 8.2f, 12f + dy * 8.2f)
            }
        }
        "switch_arrows" -> {
            line(4f, 8.5f, 19f, 8.5f)
            drawPath(Path().apply { moveTo(15.5f * u, 5f * u); lineTo(19f * u, 8.5f * u); lineTo(15.5f * u, 12f * u) }, c, style = st)
            line(20f, 15.5f, 5f, 15.5f)
            drawPath(Path().apply { moveTo(8.5f * u, 12f * u); lineTo(5f * u, 15.5f * u); lineTo(8.5f * u, 19f * u) }, c, style = st)
        }
        "eye" -> {
            drawPath(Path().apply {
                moveTo(3f * u, 12f * u); quadraticTo(12f * u, 5f * u, 21f * u, 12f * u)
                quadraticTo(12f * u, 19f * u, 3f * u, 12f * u)
            }, c, style = st)
            drawCircle(c, 2.5f * u, pt(12f, 12f), style = st)
        }
        "eye_off" -> {
            line(4f, 4f, 20f, 20f)
            drawPath(Path().apply { moveTo(3f * u, 12f * u); quadraticTo(12f * u, 6f * u, 21f * u, 12f * u) }, c, style = st)
        }
        "link" -> {
            drawArc(c, 90f, 180f, false, pt(4f, 8f), Size(7f * u, 8f * u), style = st)
            drawArc(c, -90f, 180f, false, pt(13f, 8f), Size(7f * u, 8f * u), style = st)
            line(9f, 12f, 15f, 12f)
        }
        "list" -> {
            line(8f, 7f, 20f, 7f); line(8f, 12f, 20f, 12f); line(8f, 17f, 20f, 17f)
            drawCircle(c, 1.2f * u, pt(4.5f, 7f))
            drawCircle(c, 1.2f * u, pt(4.5f, 12f))
            drawCircle(c, 1.2f * u, pt(4.5f, 17f))
        }
        "clock" -> {
            drawCircle(c, 8.5f * u, pt(12f, 12f), style = st)
            line(12f, 7.5f, 12f, 12f); line(12f, 12f, 15.5f, 14f)
        }
        "mic" -> {
            drawRoundRect(c, pt(9f, 4f), Size(6f * u, 10f * u), CornerRadius(3f * u, 3f * u), style = st)
            drawArc(c, 0f, 180f, false, pt(6.5f, 8.5f), Size(11f * u, 9f * u), style = st)
            line(12f, 17.5f, 12f, 20.5f)
            line(9f, 20.5f, 15f, 20.5f)
        }
        "overview" -> {
            drawRoundRect(c, pt(4f, 4.5f), Size(16f * u, 15f * u), CornerRadius(2.5f * u, 2.5f * u), style = st)
            line(14.5f, 4.5f, 14.5f, 19.5f)
            line(7.5f, 9f, 11.5f, 9f)
            line(7.5f, 13f, 11.5f, 13f)
        }
        "info" -> {
            drawCircle(c, 8.5f * u, pt(12f, 12f), style = st)
            line(12f, 11f, 12f, 16f)
            drawCircle(c, 1f * u, pt(12f, 8f))
        }
        "warning" -> {
            drawPath(Path().apply {
                moveTo(12f * u, 4f * u); lineTo(20.5f * u, 19f * u); lineTo(3.5f * u, 19f * u); close()
            }, c, style = st)
            line(12f, 10f, 12f, 14f)
            drawCircle(c, 0.9f * u, pt(12f, 16.6f))
        }
        "circle_outline" -> drawCircle(c, 7.5f * u, pt(12f, 12f), style = st)
        "back" -> {
            line(19f, 12f, 5f, 12f)
            drawPath(Path().apply { moveTo(11f * u, 6f * u); lineTo(5f * u, 12f * u); lineTo(11f * u, 18f * u) }, c, style = st)
        }
        else -> drawCircle(c, 6f * u, pt(12f, 12f), style = st)
    }
}
