package com.xyblu.plasticframe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.xyblu.plasticframe.data.Completed
import com.xyblu.plasticframe.data.ExportScope
import com.xyblu.plasticframe.data.Fmt
import com.xyblu.plasticframe.data.Shot
import kotlinx.coroutines.delay

enum class ReviewTab { DELETE, DONE }

private enum class DoneSort(val label: String) {
    COMPLETED("最新完成"),
    CAPTURE("按拍摄时间"),
    SIZE("按大小"),
}

private fun DoneSort.toSort(): Completed.Sort = when (this) {
    DoneSort.COMPLETED -> Completed.Sort.COMPLETED
    DoneSort.CAPTURE -> Completed.Sort.CAPTURE
    DoneSort.SIZE -> Completed.Sort.SIZE
}

@Composable
fun ReviewScreen(
    state: AppState,
    onDelete: (List<Shot>) -> Unit,
    onShare: (List<Shot>) -> Unit,
    onExport: (ExportScope) -> Unit = {},
    initialTab: ReviewTab = ReviewTab.DELETE,
    onTabChange: (ReviewTab) -> Unit = {},
) {
    val palette = P
    var tab by remember { mutableStateOf(initialTab) }
    var sel by remember { mutableStateOf(emptySet<Long>()) }
    var doneSort by remember { mutableStateOf(DoneSort.COMPLETED) }
    var viewing by remember { mutableStateOf<Shot?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(note) {
        if (note != null) {
            delay(1800)
            note = null
        }
    }

    fun switchTab(t: ReviewTab) {
        tab = t
        sel = emptySet()
        onTabChange(t)
    }

    val viewingShot = viewing
    if (viewingShot != null) {
        MemoryViewer(viewingShot) { viewing = null }
        return
    }

    // 订阅 id 记录 + 相册快照，任何一份变化都能刷新计数和列表
    val delStamp = state.pendingDelete.stamp
    val doneStamp = state.doneOrder.stamp
    val deleteItems = remember(delStamp, state.shots) { state.pendingDeleteShots() }
    val delCount = deleteItems.size
    val completed = remember(delStamp, doneStamp, state.shots) { state.completedShots() }
    val doneCount = completed.size
    val doneItems = remember(delStamp, doneStamp, state.shots, doneSort) {
        state.completedShots(doneSort.toSort())
    }
    val gridItems = if (tab == ReviewTab.DONE) doneItems else deleteItems

    Column(Modifier.fillMaxSize().background(palette.bg)) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp)) {
            Text(
                "待办",
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
            )
            Text(
                when (tab) {
                    ReviewTab.DELETE -> "最近标入的排最前 · 复核后移入回收站，随时可以恢复"
                    ReviewTab.DONE -> "最新完成的排最前 · 勾左上角可重新标记为待删除"
                },
                fontSize = 12.sp,
                color = palette.sub,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("待删除 $delCount", tab == ReviewTab.DELETE) { switchTab(ReviewTab.DELETE) }
            Chip("已完成 $doneCount", tab == ReviewTab.DONE) { switchTab(ReviewTab.DONE) }
        }

        if (tab == ReviewTab.DONE) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("排序", fontSize = 11.5.sp, color = palette.sub)
                DoneSort.entries.forEach { s ->
                    Chip(s.label, doneSort == s) { doneSort = s }
                }
            }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (gridItems.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph(
                            if (tab == ReviewTab.DELETE) GlyphKind.TRASH else GlyphKind.CHECK,
                            palette.line,
                            42.dp,
                            2.dp,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (tab == ReviewTab.DELETE) "还没有待移入回收站的" else "还没有已完成的照片",
                            color = palette.text,
                            fontSize = 14.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (tab == ReviewTab.DELETE) "漫游时上滑，照片会先放进来"
                            else "漫游时左右滑保留的照片会出现在这里",
                            color = palette.sub,
                            fontSize = 12.sp,
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(gridItems, key = { it.id }) { shot ->
                        val selected = sel.contains(shot.id)
                        Box(
                            Modifier
                                .aspectRatio(1f)
                                .clickable {
                                    if (tab == ReviewTab.DONE) {
                                        viewing = shot
                                    } else {
                                        sel = if (selected) sel - shot.id else sel + shot.id
                                    }
                                },
                        ) {
                            ShotThumb(
                                shot = shot,
                                modifier = Modifier.fillMaxSize(),
                                px = 240,
                                badge = Fmt.dayShort(shot.dateMs),
                            )
                            if (selected) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.accent.copy(alpha = 0.22f))
                                        .border(2.dp, palette.accent, RoundedCornerShape(8.dp)),
                                )
                            }
                            if (tab == ReviewTab.DONE) {
                                // 已完成：左上角勾选，勾中的可重新标记为待删除；点图片仍看大图
                                Box(
                                    Modifier
                                        .align(Alignment.TopStart)
                                        .padding(3.dp)
                                        .size(21.dp)
                                        .testTag("done-pick-${shot.id}")
                                        .clip(RoundedCornerShape(50))
                                        .background(if (selected) palette.accent else Color(0x77000000))
                                        .border(
                                            1.dp,
                                            if (selected) palette.accent else Color(0x99FFFFFF),
                                            RoundedCornerShape(50),
                                        )
                                        .clickable {
                                            sel = if (selected) sel - shot.id else sel + shot.id
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Glyph(GlyphKind.CHECK, palette.accentOn, 11.dp, 1.8.dp)
                                    }
                                }
                            } else {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(3.dp)
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0x99000000))
                                        .clickable {
                                            state.dropFromPendingDelete(listOf(shot.id))
                                            sel = sel - shot.id
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Glyph(GlyphKind.CLOSE, Color.White, 11.dp, 1.6.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (tab) {
                ReviewTab.DELETE -> {
                    Text(
                        "共 ${deleteItems.size} 项 · ${Fmt.bytes(deleteItems.sumOf { it.sizeBytes })}",
                        color = palette.sub,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    PrimaryButton("移入回收站", enabled = deleteItems.isNotEmpty()) {
                        onDelete(deleteItems)
                    }
                }
                ReviewTab.DONE -> {
                    val msg = note
                    Text(
                        when {
                            msg != null -> msg
                            sel.isNotEmpty() -> "已选 ${sel.size} 项"
                            else -> "共 ${doneItems.size} 项 · ${Fmt.bytes(doneItems.sumOf { it.sizeBytes })}"
                        },
                        color = if (msg != null) palette.accent else palette.sub,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (sel.isNotEmpty()) {
                        SecondaryButton("移入待删除") {
                            val n = sel.size
                            state.markPendingDelete(sel)
                            sel = emptySet()
                            note = "已把 $n 项移回待删除"
                        }
                    }
                    PrimaryButton("导出备份", enabled = doneItems.isNotEmpty()) {
                        onExport(ExportScope.DONE)
                    }
                }
            }
        }
    }
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = P
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) palette.accent else palette.line)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(
            text,
            color = if (enabled) palette.accentOn else palette.sub,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun SecondaryButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = P
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, if (enabled) palette.line else palette.line.copy(alpha = 0.4f), RoundedCornerShape(50))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(
            text,
            color = if (enabled) palette.text else palette.line,
            fontSize = 13.sp,
        )
    }
}
