package com.xyblu.plasticframe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import com.xyblu.plasticframe.data.DHashes
import com.xyblu.plasticframe.data.Shot
import com.xyblu.plasticframe.data.Thumbs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Hashed(val shot: Shot, val hash: Long)

@Composable
fun SimilarScreen(state: AppState, onDelete: (List<Shot>) -> Unit) {
    val palette = P
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var limit by remember { mutableStateOf(500) }
    var threshold by remember { mutableStateOf(4) }
    var scanning by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(0) }
    var total by remember { mutableStateOf(0) }
    var hashed by remember { mutableStateOf<List<Hashed>>(emptyList()) }
    var scanned by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf(emptySet<Long>()) }

    // 只对还在相册里的条目分组：删掉之后列表里立刻消失
    val liveIds = remember(state.shots) { state.shots.map { it.id }.toHashSet() }
    val allGroups = remember(hashed, threshold, liveIds) {
        DHashes.group(hashed.filter { liveIds.contains(it.shot.id) }, { it.hash }, threshold)
    }
    val selected = remember(sel, liveIds) { sel.filter { liveIds.contains(it) }.toSet() }

    fun startScan() {
        if (scanning) return
        scope.launch {
            scanning = true
            scanned = false
            val source = if (limit > 0) state.shots.take(limit) else state.shots
            total = source.size
            done = 0
            val out = ArrayList<Hashed>(source.size)
            withContext(Dispatchers.IO) {
                for (s in source) {
                    val cached = state.hashCache.get(s.id, s.dateMs)
                    val h = cached ?: Thumbs.hash(ctx, s)?.also { state.hashCache.put(s.id, s.dateMs, it) }
                    if (h != null) out += Hashed(s, h)
                    done++
                }
                state.hashCache.prune(state.shots.map { it.id }.toHashSet())
                state.hashCache.save()
            }
            hashed = out
            // 不预选：删哪张必须由使用者亲手勾
            sel = emptySet()
            scanning = false
            scanned = true
        }
    }

    Column(Modifier.fillMaxSize().background(palette.bg)) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("相似图", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                    Text(
                        if (scanned) "找到 ${allGroups.size} 组 · 共 ${allGroups.sumOf { it.size }} 张"
                        else "同一件事拍了好几张，留最好的那张",
                        fontSize = 12.sp,
                        color = palette.sub,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                PrimaryButton(if (scanning) "扫描中" else if (scanned) "重新扫描" else "开始扫描", enabled = !scanning) {
                    startScan()
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Chip("最近500张", limit == 500) { limit = 500 }
            Chip("全部", limit == 0) { limit = 0 }
            Spacer(Modifier.width(4.dp))
            Chip("严格", threshold == 4) { threshold = 4 }
            Chip("标准", threshold == 8) { threshold = 8 }
            Chip("宽松", threshold == 12) { threshold = 12 }
        }

        if (scanning) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text(
                    "正在本地比对 $done / $total",
                    fontSize = 11.5.sp,
                    color = palette.sub,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = palette.accent,
                    trackColor = palette.line,
                )
            }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            when {
                !scanned && !scanning -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph(GlyphKind.DUP, palette.line, 44.dp, 2.dp)
                        Spacer(Modifier.height(12.dp))
                        Text("先扫一遍", color = palette.text, fontSize = 14.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "只在本机比对指纹，不上传任何图片",
                            color = palette.sub,
                            fontSize = 12.sp,
                        )
                    }
                }
                scanned && allGroups.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("没找到成组的相似图", color = palette.sub, fontSize = 13.sp)
                }
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(allGroups, key = { g -> g.first().shot.id }) { group ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${group.size} 张相似",
                                    fontSize = 12.5.sp,
                                    color = palette.text,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    group.first().shot.bucketName,
                                    fontSize = 11.sp,
                                    color = palette.sub,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(group, key = { it.shot.id }) { h ->
                                    val selected = sel.contains(h.shot.id)
                                    Box(
                                        Modifier
                                            .size(96.dp)
                                            .clickable {
                                                sel = if (selected) sel - h.shot.id else sel + h.shot.id
                                            },
                                    ) {
                                        ShotThumb(h.shot, Modifier.fillMaxSize(), 240)
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    if (selected) palette.danger.copy(alpha = 0.28f)
                                                    else palette.ok.copy(alpha = 0.14f),
                                                )
                                                .border(
                                                    2.dp,
                                                    if (selected) palette.danger else palette.ok,
                                                    RoundedCornerShape(8.dp),
                                                ),
                                        )
                                        Text(
                                            if (selected) "删" else "留",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(4.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(if (selected) palette.danger else palette.ok)
                                                .padding(horizontal = 4.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (scanned) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "已选 ${selected.size} 张要删",
                    color = palette.sub,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton("全不选") { sel = emptySet() }
                Spacer(Modifier.width(8.dp))
                PrimaryButton("删除选中", enabled = selected.isNotEmpty()) {
                    val items = allGroups.flatten().filter { selected.contains(it.shot.id) }.map { it.shot }
                    onDelete(items)
                }
            }
        }
    }
}
