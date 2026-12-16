package com.xyblu.plasticframe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.DHashes
import com.xyblu.plasticframe.data.Shot
import kotlinx.coroutines.launch

private data class Hashed(val shot: Shot, val hash: Long)

/**
 * 相似图：本地 dHash 找成组的相似照片，手动勾选「删 / 留」。
 * 扫描结果、范围/阈值、勾选都放在 [AppState] 里，切去漫游再回来不会清空。
 * 每张缩略图右上角有放大预览按钮；每组支持「全选本组」与「全部删除」。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SimilarScreen(
    state: AppState,
    onDelete: (List<Shot>) -> Unit,
    onScan: (() -> Unit)? = null,
    onPreview: ((Shot) -> Unit)? = null,
) {
    val palette = P
    val scope = rememberCoroutineScope()
    var showHow by remember { mutableStateOf(false) }

    val hashes = state.simHashes
    val shotsNow = state.shots
    val hashed = remember(hashes, shotsNow) {
        if (hashes == null) emptyList()
        else shotsNow.mapNotNull { s -> hashes[s.id]?.let { Hashed(s, it) } }
    }
    val allGroups = remember(hashed, state.simThreshold) {
        DHashes.group(hashed, { it.hash }, state.simThreshold)
    }
    val liveIds = remember(shotsNow) { shotsNow.map { it.id }.toHashSet() }
    val selectedIds = remember(state.simSel, liveIds) { state.simSel.filter { liveIds.contains(it) }.toSet() }

    fun startScan() {
        if (state.simScanning) return
        val run: () -> Unit = { scope.launch { state.scanSimilar() } }
        if (onScan != null) onScan() else run()
    }

    Column(Modifier.fillMaxSize().background(palette.bg)) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("相似图", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                    Text(
                        when {
                            state.simScanning -> "正在本地比对 ${state.simDone} / ${state.simTotal}"
                            state.simScanned -> "找到 ${allGroups.size} 组 · 共 ${allGroups.sumOf { it.size }} 张"
                            else -> "同一件事拍了好几张，留最好的那张"
                        },
                        fontSize = 12.sp,
                        color = palette.sub,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                PrimaryButton(
                    if (state.simScanning) "扫描中" else if (state.simScanned) "重新扫描" else "开始扫描",
                    enabled = !state.simScanning,
                ) {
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
            Chip("最近500张", state.simLimit == 500) { state.simLimit = 500 }
            Chip("全部", state.simLimit == 0) { state.simLimit = 0 }
            Spacer(Modifier.width(4.dp))
            Chip("严格", state.simThreshold == 4) { state.simThreshold = 4 }
            Chip("标准", state.simThreshold == 8) { state.simThreshold = 8 }
            Chip("宽松", state.simThreshold == 12) { state.simThreshold = 12 }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { showHow = !showHow }
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "怎么比较的？",
                    fontSize = 11.5.sp,
                    color = palette.accent,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(4.dp))
                Text(if (showHow) "收起" else "展开", fontSize = 10.5.sp, color = palette.sub)
            }
            Spacer(Modifier.weight(1f))
            Text("dHash 感知哈希 · 仅本机比对", fontSize = 10.sp, color = palette.sub)
        }

        if (showHow) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceAlt)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    "用什么比的：dHash 感知哈希",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.text,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "每张图缩成 9×8 灰度，比较左右相邻像素的明暗，得到 64 位指纹（64 个 0/1）。" +
                        "两张图指纹差多少位叫「汉明距离」，距离 ≤ 阈值（严格 4 / 标准 8 / 宽松 12）就归为一组；" +
                        "几乎纯色的图（截图、白墙、黑屏）没有纹理，直接跳过。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = palette.sub,
                )
                Spacer(Modifier.height(6.dp))
                Text("优点", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.ok)
                Text(
                    "全本地算，不联网、不上传；只看明暗结构，对缩放、压缩、轻微亮度变化不敏感；指纹有缓存，重复扫描很快。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = palette.sub,
                )
                Spacer(Modifier.height(4.dp))
                Text("劣势", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.danger)
                Text(
                    "只看明暗、不看颜色和内容，认不出「画面不同但意思相近」；镜像、旋转、大幅裁剪或换构图后指纹会变；" +
                        "阈值放宽可能把无关照片凑成一组，删除前要自己确认。",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = palette.sub,
                )
            }
        }

        if (state.simScanning) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Spacer(Modifier.height(2.dp))
                LinearProgressIndicator(
                    progress = { if (state.simTotal == 0) 0f else state.simDone.toFloat() / state.simTotal },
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
                !state.simScanned && !state.simScanning -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
                state.simScanned && allGroups.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("没找到成组的相似图", color = palette.sub, fontSize = 13.sp)
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(allGroups, key = { g -> g.first().shot.id }) { group ->
                        Column {
                            val groupIds = group.map { it.shot.id }
                            val allGroupSelected = groupIds.all { selectedIds.contains(it) }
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
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                SimilarMiniAction(
                                    text = if (allGroupSelected) "取消本组" else "全选本组",
                                    modifier = Modifier.testTag("sim-group-select-${group.first().shot.id}"),
                                ) {
                                    val ids = groupIds.toSet()
                                    state.simSel = if (allGroupSelected) state.simSel - ids else state.simSel + ids
                                }
                                Spacer(Modifier.width(2.dp))
                                SimilarMiniAction(
                                    text = "全部删除",
                                    color = palette.danger,
                                    modifier = Modifier.testTag("sim-group-delete-${group.first().shot.id}"),
                                ) {
                                    onDelete(group.map { it.shot })
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            // 不用嵌套横向 LazyRow：组内自动换行，竖向只保留外层一个 LazyColumn，滑动不再被横向抢手势
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                group.forEach { h ->
                                    val id = h.shot.id
                                    val selected = selectedIds.contains(id)
                                    Column(Modifier.width(108.dp)) {
                                        Box(
                                            Modifier
                                                .size(108.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    state.simSel = if (selected) state.simSel - id else state.simSel + id
                                                },
                                        ) {
                                            ShotThumb(
                                                shot = h.shot,
                                                modifier = Modifier.fillMaxSize(),
                                                px = 240,
                                                radius = 8.dp,
                                            )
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
                                            // 单独放大预览按钮：点它只开预览，不会切换勾选
                                            if (onPreview != null) {
                                                Box(
                                                    Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(3.dp)
                                                        .size(24.dp)
                                                        .clip(RoundedCornerShape(50))
                                                        .background(Color(0xAA000000))
                                                        .testTag("sim-preview-$id")
                                                        .clickable { onPreview(h.shot) },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Glyph(GlyphKind.ZOOM, Color.White, 13.dp, 1.7.dp)
                                                }
                                            }
                                        }
                                        val label = h.shot.path.ifBlank { h.shot.name }
                                        if (label.isNotEmpty()) {
                                            MarqueeText(
                                                text = label,
                                                color = palette.sub,
                                                fontSize = 9.sp,
                                                lineHeight = 11.5.sp,
                                                speedDpPerSec = 18f,
                                                gap = 18.dp,
                                                startPauseMs = 1200L,
                                                modifier = Modifier.fillMaxWidth().padding(top = 3.dp, start = 1.dp, end = 1.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.simScanned) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "已选 ${selectedIds.size} 张要删",
                    color = palette.sub,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                SimilarMiniAction(
                    text = "全选",
                    modifier = Modifier.testTag("sim-select-all"),
                ) {
                    state.simSel = state.simSel + allGroups.flatten().map { it.shot.id }
                }
                Spacer(Modifier.width(4.dp))
                SecondaryButton("全不选") { state.simSel = emptySet() }
                Spacer(Modifier.width(6.dp))
                PrimaryButton("删除选中", enabled = selectedIds.isNotEmpty()) {
                    val items = allGroups.flatten().filter { selectedIds.contains(it.shot.id) }.map { it.shot }
                    onDelete(items)
                }
            }
        }
    }
}

@Composable
private fun SimilarMiniAction(
    text: String,
    modifier: Modifier = Modifier,
    color: Color? = null,
    onClick: () -> Unit,
) {
    val palette = P
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = color ?: palette.accent,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 5.dp),
    )
}
