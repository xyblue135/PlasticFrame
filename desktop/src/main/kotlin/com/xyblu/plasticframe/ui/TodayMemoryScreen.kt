package com.xyblu.plasticframe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.Fmt
import com.xyblu.plasticframe.data.Memories
import com.xyblu.plasticframe.data.Shot

/** 今日回忆：往年今天拍的照片，按「N 年前的今天」分组；点开可以看大图 / 播视频 / 播实况。 */
@Composable
fun TodayMemoryScreen(
    state: AppState,
    nowMs: Long = System.currentTimeMillis(),
    onBack: () -> Unit,
) {
    val palette = P
    val groups = remember(state.shots, nowMs) { Memories.onThisDay(state.shots, nowMs) }
    var viewing by remember { mutableStateOf<Shot?>(null) }

    Box(Modifier.fillMaxSize().background(palette.bg)) {
        val v = viewing
        if (v != null) {
            MemoryViewer(v) { viewing = null }
        } else {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 18.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onBack() }
                            .padding(10.dp),
                    ) {
                        Glyph(GlyphKind.BACK, palette.text, 20.dp)
                    }
                    Column(Modifier.padding(start = 2.dp)) {
                        Text(
                            "今日回忆",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.text,
                        )
                        Text(
                            if (groups.isEmpty()) "${Fmt.monthDay(nowMs)} · 往年今天"
                            else "${Fmt.monthDay(nowMs)} · 往年今天共 ${groups.sumOf { it.items.size }} 张",
                            fontSize = 12.sp,
                            color = palette.sub,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }

                if (groups.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Glyph(GlyphKind.CARDS, palette.line, 44.dp, 2.dp)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                "往年今天还没拍过照片",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.text,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "明年的今天再回来看看",
                                fontSize = 12.sp,
                                color = palette.sub,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 26.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        groups.forEach { g ->
                            item(span = { GridItemSpan(3) }, key = "h-${g.year}") {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    Text(
                                        "${g.yearsAgo} 年前的今天",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.text,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "${g.year} · ${g.items.size} 张",
                                        fontSize = 11.sp,
                                        color = palette.sub,
                                    )
                                }
                            }
                            items(g.items, key = { it.id }) { s ->
                                ShotThumb(
                                    shot = s,
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clickable { viewing = s },
                                    px = 300,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MemoryViewer(shot: Shot, onClose: () -> Unit) {
    val palette = P
    var playing by remember(shot.id) { mutableStateOf(false) }
    val liveClip = rememberLiveClip(shot)
    // 双指放大：只看大图页；Scale/Offset 只作用在 ShotVisual 的图片上（按钮和文字不跟着放大）
    var scale by remember(shot.id) { mutableFloatStateOf(1f) }
    var offset by remember(shot.id) { mutableStateOf(Offset.Zero) }
    val photo = !shot.isVideo

    Column(Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 18.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { onClose() }
                    .padding(10.dp),
            ) {
                Glyph(GlyphKind.BACK, palette.text, 20.dp)
            }
            Column(Modifier.padding(start = 2.dp).weight(1f)) {
                Text(
                    Fmt.day(shot.dateMs),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.text,
                )
                Text(
                    shot.bucketName,
                    fontSize = 11.5.sp,
                    color = palette.sub,
                    modifier = Modifier.padding(top = 1.dp),
                )
                val pathLabel = shot.path.ifBlank { shot.name }
                if (pathLabel.isNotEmpty()) {
                    Text(
                        pathLabel,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        color = palette.sub,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (photo) {
                Text(
                    if (scale > 1.01f) "双击还原" else "双指放大 · 双击还原",
                    fontSize = 10.sp,
                    color = palette.sub,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(16.dp))
                .testTag("memory-viewer")
                .pointerInput(shot.id, photo) {
                    if (!photo) return@pointerInput
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        if (playing) return@detectTransformGestures
                        val old = scale
                        val ns = (old * zoom).coerceIn(1f, 5f)
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val c = centroid - center
                        var o = c - (c - offset) * (ns / old) + pan
                        if (ns <= 1.0001f) {
                            o = Offset.Zero
                        } else {
                            val maxX = size.width * (ns - 1f) / 2f
                            val maxY = size.height * (ns - 1f) / 2f
                            o = Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
                        }
                        scale = ns
                        offset = o
                    }
                }
                .pointerInput(shot.id, photo) {
                    if (!photo) return@pointerInput
                    detectTapGestures(
                        onDoubleTap = {
                            if (!playing) {
                                if (scale > 1.01f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                    offset = Offset.Zero
                                }
                            }
                        },
                    )
                },
        ) {
            ShotVisual(
                shot = shot,
                playing = playing,
                onTogglePlay = {
                    playing = !playing
                    if (playing) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                },
                modifier = Modifier.fillMaxSize(),
                liveClip = liveClip,
                zoomScale = scale,
                zoomOffset = offset,
                showPath = false,
            )
        }
    }
}
