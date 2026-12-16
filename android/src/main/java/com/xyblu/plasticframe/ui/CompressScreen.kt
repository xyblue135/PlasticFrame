package com.xyblu.plasticframe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.Compressor
import com.xyblu.plasticframe.data.Fmt
import kotlinx.coroutines.launch

@Composable
fun CompressScreen(state: AppState, onBack: () -> Unit) {
    val palette = P
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var sel by remember { mutableStateOf(emptyList<Long>()) }
    var edge by remember { mutableStateOf(1920) }
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(0) }
    var savedBytes by remember { mutableStateOf(0L) }
    var finished by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    val photos = remember(state.shots) { state.shots.filter { !it.isVideo } }

    Column(Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 18.dp, top = 10.dp),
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
            Column(Modifier.weight(1f)) {
                Text("压缩腾空间", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Text(
                    "生成更小的副本，原件不覆盖不删除",
                    fontSize = 11.5.sp,
                    color = palette.sub,
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("大 2560", edge == 2560) { edge = 2560 }
            Chip("中 1920", edge == 1920) { edge = 1920 }
            Chip("小 1280", edge == 1280) { edge = 1280 }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(photos, key = { it.id }) { shot ->
                    val index = sel.indexOf(shot.id)
                    val selected = index >= 0
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clickable(enabled = !busy) {
                                sel = when {
                                    selected -> sel - shot.id
                                    sel.size >= 9 -> sel
                                    else -> sel + shot.id
                                }
                            },
                    ) {
                        ShotThumb(shot, Modifier.fillMaxSize(), 240)
                        if (selected) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.accent.copy(alpha = 0.22f))
                                    .border(2.dp, palette.accent, RoundedCornerShape(8.dp)),
                            )
                            Box(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.accent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${index + 1}", color = palette.accentOn, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }

        if (busy) {
            Column(Modifier.padding(horizontal = 18.dp)) {
                Text("正在生成副本 $done / ${sel.size}", fontSize = 11.5.sp, color = palette.sub)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (sel.isEmpty()) 0f else done.toFloat() / sel.size },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = palette.accent,
                    trackColor = palette.line,
                )
            }
        }

        if (note != null) {
            Text(
                note!!,
                fontSize = 11.5.sp,
                color = palette.sub,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (finished) "已生成 $done 份副本，省下 ${Fmt.bytes(savedBytes)}"
                else "已选 ${sel.size} / 9 · 视频压缩还没做",
                fontSize = 12.sp,
                color = palette.sub,
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                if (busy) "压缩中" else if (finished) "再来一批" else "开始压缩",
                enabled = !busy && (sel.isNotEmpty() || finished),
            ) {
                if (finished) {
                    finished = false
                    sel = emptyList()
                    note = null
                    savedBytes = 0
                    done = 0
                } else {
                    val targets = sel.mapNotNull { state.shotById(it) }.filter { !it.isVideo }
                    busy = true
                    finished = false
                    done = 0
                    savedBytes = 0
                    note = null
                    scope.launch {
                        var count = 0
                        var saved = 0L
                        for (s in targets) {
                            val r = Compressor.compress(ctx, s, edge)
                            if (r != null) {
                                count++
                                saved += (r.origBytes - r.newBytes).coerceAtLeast(0L)
                            }
                            done++
                        }
                        state.recordCompressed(count, saved)
                        busy = false
                        finished = true
                        savedBytes = saved
                        note = "副本已存到 相册 / Pictures / ${Compressor.FOLDER}"
                    }
                }
            }
        }
    }
}
