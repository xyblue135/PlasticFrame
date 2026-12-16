package com.xyblu.plasticframe.ui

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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class GlyphKind { CARDS, CHECK, DUP, USER, PLAY, CLOSE, BACK, TRASH, UNDO, ZOOM, SHIELD }

/** 自己画的图标，省掉一个图标库依赖。 */
@Composable
fun Glyph(kind: GlyphKind, tint: Color, size: Dp = 22.dp, stroke: Dp = 1.9.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val w = stroke.toPx()
        val st = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            GlyphKind.CARDS -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(s * 0.06f, s * 0.22f),
                    size = Size(s * 0.60f, s * 0.62f),
                    cornerRadius = CornerRadius(s * 0.10f),
                    style = st,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(s * 0.28f, s * 0.10f),
                    size = Size(s * 0.60f, s * 0.62f),
                    cornerRadius = CornerRadius(s * 0.10f),
                    style = st,
                )
            }
            GlyphKind.CHECK -> {
                val p = Path().apply {
                    moveTo(s * 0.20f, s * 0.52f)
                    lineTo(s * 0.42f, s * 0.74f)
                    lineTo(s * 0.82f, s * 0.28f)
                }
                drawPath(p, tint, style = st)
            }
            GlyphKind.DUP -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(s * 0.12f, s * 0.12f),
                    size = Size(s * 0.52f, s * 0.52f),
                    cornerRadius = CornerRadius(s * 0.08f),
                    style = st,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(s * 0.38f, s * 0.38f),
                    size = Size(s * 0.50f, s * 0.50f),
                    cornerRadius = CornerRadius(s * 0.08f),
                    style = st,
                )
            }
            GlyphKind.USER -> {
                drawCircle(tint, radius = s * 0.17f, center = Offset(s * 0.5f, s * 0.33f), style = st)
                val p = Path().apply {
                    moveTo(s * 0.20f, s * 0.84f)
                    cubicTo(s * 0.22f, s * 0.60f, s * 0.78f, s * 0.60f, s * 0.80f, s * 0.84f)
                }
                drawPath(p, tint, style = st)
            }
            GlyphKind.PLAY -> {
                val p = Path().apply {
                    moveTo(s * 0.36f, s * 0.24f)
                    lineTo(s * 0.78f, s * 0.50f)
                    lineTo(s * 0.36f, s * 0.76f)
                    close()
                }
                drawPath(p, tint)
            }
            GlyphKind.CLOSE -> {
                drawLine(tint, Offset(s * 0.26f, s * 0.26f), Offset(s * 0.74f, s * 0.74f), w, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.74f, s * 0.26f), Offset(s * 0.26f, s * 0.74f), w, StrokeCap.Round)
            }
            GlyphKind.BACK -> {
                val p = Path().apply {
                    moveTo(s * 0.58f, s * 0.24f)
                    lineTo(s * 0.32f, s * 0.50f)
                    lineTo(s * 0.58f, s * 0.76f)
                }
                drawPath(p, tint, style = st)
            }
            GlyphKind.TRASH -> {
                drawLine(tint, Offset(s * 0.16f, s * 0.28f), Offset(s * 0.84f, s * 0.28f), w, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.40f, s * 0.18f), Offset(s * 0.60f, s * 0.18f), w, StrokeCap.Round)
                val p = Path().apply {
                    moveTo(s * 0.26f, s * 0.30f)
                    lineTo(s * 0.32f, s * 0.84f)
                    lineTo(s * 0.68f, s * 0.84f)
                    lineTo(s * 0.74f, s * 0.30f)
                }
                drawPath(p, tint, style = st)
            }
            GlyphKind.UNDO -> {
                val p = Path().apply {
                    moveTo(s * 0.24f, s * 0.44f)
                    cubicTo(s * 0.30f, s * 0.18f, s * 0.80f, s * 0.20f, s * 0.78f, s * 0.56f)
                    cubicTo(s * 0.77f, s * 0.76f, s * 0.50f, s * 0.82f, s * 0.34f, s * 0.74f)
                }
                drawPath(p, tint, style = st)
                val a = Path().apply {
                    moveTo(s * 0.24f, s * 0.44f)
                    lineTo(s * 0.18f, s * 0.20f)
                }
                drawPath(a, tint, style = st)
            }
            GlyphKind.ZOOM -> {
                drawCircle(tint, radius = s * 0.26f, center = Offset(s * 0.42f, s * 0.42f), style = st)
                drawLine(tint, Offset(s * 0.61f, s * 0.61f), Offset(s * 0.86f, s * 0.86f), w, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.30f, s * 0.42f), Offset(s * 0.54f, s * 0.42f), w, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.42f, s * 0.30f), Offset(s * 0.42f, s * 0.54f), w, StrokeCap.Round)
            }
            GlyphKind.SHIELD -> {
                val p = Path().apply {
                    moveTo(s * 0.50f, s * 0.08f)
                    lineTo(s * 0.84f, s * 0.22f)
                    lineTo(s * 0.84f, s * 0.50f)
                    cubicTo(s * 0.84f, s * 0.70f, s * 0.68f, s * 0.86f, s * 0.50f, s * 0.94f)
                    cubicTo(s * 0.32f, s * 0.86f, s * 0.16f, s * 0.70f, s * 0.16f, s * 0.50f)
                    lineTo(s * 0.16f, s * 0.22f)
                    close()
                }
                drawPath(p, tint, style = st)
                drawLine(tint, Offset(s * 0.34f, s * 0.34f), Offset(s * 0.66f, s * 0.66f), w, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.66f, s * 0.34f), Offset(s * 0.34f, s * 0.66f), w, StrokeCap.Round)
            }
        }
    }
}
