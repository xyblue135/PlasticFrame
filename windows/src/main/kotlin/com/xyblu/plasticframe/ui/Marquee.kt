package com.xyblu.plasticframe.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * 单行路径文字：一行放得下就静止显示；放不下就缓慢、无缝地循环滚动，
 * 滚到后面接上开头（原文字后补一个副本），不会一眼看不全。
 *
 * 用 InfiniteTransition 而不是 while + delay：Compose 测试的 idling 会按
 * InfiniteAnimationPolicy 暂停无限动画，不会把 waitForIdle 拖住。
 */
@OptIn(ExperimentalTextApi::class)
@Composable
fun MarqueeText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    speedDpPerSec: Float = 26f,
    gap: Dp = 24.dp,
    startPauseMs: Long = 900L,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = remember(color, fontSize, lineHeight, fontWeight) {
        TextStyle(color = color, fontSize = fontSize, lineHeight = lineHeight, fontWeight = fontWeight)
    }
    val layout = remember(text, style, measurer) {
        measurer.measure(text = text, style = style, maxLines = 1, softWrap = false)
    }
    val textW = layout.size.width.toFloat()
    var boxW by remember(text) { mutableIntStateOf(0) }
    val overflow = boxW > 0 && textW > boxW + 1f
    val gapPx = with(density) { gap.toPx() }
    val total = textW + gapPx
    val heightDp = with(density) { layout.size.height.toDp() }

    val x: Float = if (overflow) {
        val travelMs = ((total / density.density / speedDpPerSec) * 1000f).toLong().coerceAtLeast(1200L)
        val cycleMs = startPauseMs + travelMs
        val pauseFraction = startPauseMs.toFloat() / cycleMs
        val transition = rememberInfiniteTransition(label = "marquee")
        val progress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(cycleMs.toInt(), easing = LinearEasing)),
            label = "marquee-progress",
        )
        val travel = ((progress - pauseFraction) / (1f - pauseFraction)).coerceIn(0f, 1f)
        -total * travel
    } else {
        0f
    }

    Canvas(
        modifier
            .onSizeChanged { boxW = it.width }
            .semantics { this.text = AnnotatedString(text) }
            .height(heightDp),
    ) {
        val y = (size.height - layout.size.height) / 2f
        drawText(layout, topLeft = Offset(x, y))
        if (overflow) {
            drawText(layout, topLeft = Offset(x + total, y))
        }
    }
}
