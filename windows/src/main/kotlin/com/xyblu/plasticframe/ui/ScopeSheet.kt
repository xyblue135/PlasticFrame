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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import kotlin.math.max
import kotlin.math.min

/**
 * 复合范围筛选面板：类型（图片 / 视频）+ 月份（全部 / 区间 / 任意多月）+ 相册（多选）可叠加。
 * 面板里改的是草稿，点「应用」才写回 [AppState] 并重建漫游队列。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScopeSheet(state: AppState, onDismiss: () -> Unit) {
    val palette = P
    val monthPairs = remember(state.shots) { state.months() }
    val allMonths = remember(monthPairs) { monthPairs.map { it.first }.sorted() }
    val monthCounts = remember(monthPairs) { monthPairs.toMap() }
    val albumPairs = remember(state.shots) { state.buckets() }
    val allAlbums = remember(albumPairs) { albumPairs.map { it.first } }
    val albumCounts = remember(albumPairs) { albumPairs.toMap() }
    val imageCount = remember(state.shots) { state.shots.count { !it.isVideo } }
    val videoCount = remember(state.shots) { state.shots.count { it.isVideo } }

    var images by remember { mutableStateOf(state.showImages) }
    var videos by remember { mutableStateOf(state.showVideos) }
    var months by remember { mutableStateOf(state.filterMonths?.toSet() ?: allMonths.toSet()) }
    var albums by remember { mutableStateOf(state.filterAlbums?.toSet() ?: allAlbums.toSet()) }
    var pickerOpen by remember { mutableStateOf(false) }
    var fromMonth by remember { mutableStateOf(allMonths.firstOrNull() ?: "") }
    var toMonth by remember { mutableStateOf(allMonths.lastOrNull() ?: "") }

    val allMonthSet = remember(allMonths) { allMonths.toSet() }
    val allAlbumSet = remember(allAlbums) { allAlbums.toSet() }
    val matching = remember(images, videos, months, albums, state.shots, state.pendingDelete.stamp) {
        state.matchingCount(
            images = images,
            videos = videos,
            months = if (months == allMonthSet) null else months,
            albums = if (albums == allAlbumSet) null else albums,
        )
    }

    fun resetDraft() {
        images = true
        videos = true
        months = allMonthSet
        albums = allAlbumSet
        pickerOpen = false
    }

    fun applyDraft() {
        state.applyFilter(
            images = images,
            videos = videos,
            months = if (months == allMonthSet) null else months.toSet(),
            albums = if (albums == allAlbumSet) null else albums.toSet(),
        )
        onDismiss()
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x66000000))
                .clickable { onDismiss() },
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(palette.surface)
                .testTag("scope-sheet")
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("筛选范围", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                    Text(
                        "类型、月份、相册可任意组合叠加，默认全部",
                        fontSize = 11.sp,
                        color = palette.sub,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(
                    "取消",
                    fontSize = 12.5.sp,
                    color = palette.sub,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onDismiss() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                // ① 类型：图片 / 视频 勾选
                ScopeSectionTitle("类型", if (images && videos) "图片 + 视频（全部）" else if (images) "只看图片" else if (videos) "只看视频" else "未选任何类型")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CheckPill(
                        text = "图片 · $imageCount",
                        checked = images,
                        modifier = Modifier.testTag("scope-type-image"),
                    ) { images = !images }
                    CheckPill(
                        text = "视频 · $videoCount",
                        checked = videos,
                        modifier = Modifier.testTag("scope-type-video"),
                    ) { videos = !videos }
                }

                Spacer(Modifier.height(18.dp))

                // ② 月份：默认全部；点旁边按钮选月份
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("月份", fontSize = 12.5.sp, color = palette.text, fontWeight = FontWeight.Medium)
                        Text(
                            monthSummary(months, allMonths),
                            fontSize = 11.sp,
                            color = palette.sub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    ScopePillButton(
                        text = if (pickerOpen) "收起月份" else "选择月份",
                        active = pickerOpen || months != allMonthSet,
                        modifier = Modifier.testTag("scope-months-pick"),
                    ) { pickerOpen = !pickerOpen }
                }

                if (pickerOpen) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.surfaceAlt)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        if (allMonths.isEmpty()) {
                            Text("相册里还没有照片", fontSize = 11.5.sp, color = palette.sub)
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("从", fontSize = 11.sp, color = palette.sub)
                                MonthDropdown(
                                    value = fromMonth,
                                    months = allMonths,
                                    modifier = Modifier.testTag("scope-month-from"),
                                ) { fromMonth = it }
                                Text("到", fontSize = 11.sp, color = palette.sub)
                                MonthDropdown(
                                    value = toMonth,
                                    months = allMonths,
                                    modifier = Modifier.testTag("scope-month-to"),
                                ) { toMonth = it }
                                Spacer(Modifier.weight(1f))
                                ScopeMiniAction(
                                    "选中这段",
                                    modifier = Modifier.testTag("scope-month-range-apply"),
                                ) {
                                    months = monthsInRange(allMonths, fromMonth, toMonth)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "或单独勾选（可多选）",
                                    fontSize = 10.5.sp,
                                    color = palette.sub,
                                    modifier = Modifier.weight(1f),
                                )
                                ScopeMiniAction("全选", modifier = Modifier.testTag("scope-months-all")) { months = allMonthSet }
                                Spacer(Modifier.width(4.dp))
                                ScopeMiniAction("全不选", modifier = Modifier.testTag("scope-months-none")) { months = emptySet() }
                            }
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                allMonths.reversed().forEach { m ->
                                    CheckPill(
                                        text = "$m · ${monthCounts[m] ?: 0}",
                                        checked = m in months,
                                        compact = true,
                                        modifier = Modifier.testTag("scope-month-$m"),
                                    ) {
                                        months = if (m in months) months - m else months + m
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // ③ 相册：来自手机 / 电脑相册图集，多选
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("相册", fontSize = 12.5.sp, color = palette.text, fontWeight = FontWeight.Medium)
                        Text(
                            albumSummary(albums, allAlbums),
                            fontSize = 11.sp,
                            color = palette.sub,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (allAlbums.isNotEmpty()) {
                        ScopeMiniAction("全选", modifier = Modifier.testTag("scope-albums-all")) { albums = allAlbumSet }
                        Spacer(Modifier.width(4.dp))
                        ScopeMiniAction("全不选", modifier = Modifier.testTag("scope-albums-none")) { albums = emptySet() }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (allAlbums.isEmpty()) {
                    Text("还没有读到相册", fontSize = 11.5.sp, color = palette.sub)
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        allAlbums.forEach { name ->
                            CheckPill(
                                text = "$name · ${albumCounts[name] ?: 0}",
                                checked = name in albums,
                                modifier = Modifier.testTag("scope-album-$name"),
                            ) {
                                albums = if (name in albums) albums - name else albums + name
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (matching > 0) "符合条件 $matching 张" else "没有符合条件的照片",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (matching > 0) palette.text else palette.danger,
                    )
                    Text(
                        draftSummary(images, videos, months, albums, allMonthSet, allAlbumSet),
                        fontSize = 10.5.sp,
                        color = palette.sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SecondaryButton("重置", modifier = Modifier.testTag("scope-reset")) { resetDraft() }
                Spacer(Modifier.width(8.dp))
                PrimaryButton(
                    "应用",
                    enabled = matching > 0 || state.shots.isEmpty(),
                    modifier = Modifier.testTag("scope-apply"),
                ) { applyDraft() }
            }
        }
    }
}

@Composable
private fun ScopeSectionTitle(title: String, status: String) {
    val palette = P
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(title, fontSize = 12.5.sp, color = palette.text, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(8.dp))
        Text(status, fontSize = 11.sp, color = palette.sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CheckPill(
    text: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = P
    Row(
        modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (checked) palette.accent.copy(alpha = 0.14f) else palette.surfaceAlt)
            .border(1.dp, if (checked) palette.accent else palette.line, RoundedCornerShape(9.dp))
            .clickable { onClick() }
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(14.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (checked) palette.accent else Color.Transparent)
                .border(1.5.dp, if (checked) palette.accent else palette.sub, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Glyph(GlyphKind.CHECK, palette.accentOn, 11.dp, 2.2.dp)
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            fontSize = if (compact) 11.sp else 12.sp,
            color = if (checked) palette.text else palette.sub,
            fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun ScopePillButton(text: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = P
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) palette.accent else palette.surfaceAlt)
            .border(1.dp, if (active) palette.accent else palette.line, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) palette.accentOn else palette.text,
        )
    }
}

@Composable
private fun ScopeMiniAction(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = P
    Text(
        text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = palette.accent,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 4.dp),
    )
}

@Composable
private fun MonthDropdown(
    value: String,
    months: List<String>,
    modifier: Modifier = Modifier,
    onPick: (String) -> Unit,
) {
    val palette = P
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(palette.surface)
                .border(1.dp, palette.line, RoundedCornerShape(8.dp))
                .clickable { open = true }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (value.isEmpty()) "选择" else value,
                fontSize = 11.sp,
                color = palette.text,
                maxLines = 1,
            )
            Spacer(Modifier.width(2.dp))
            Text("▾", fontSize = 10.sp, color = palette.sub)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            months.forEach { m ->
                DropdownMenuItem(
                    text = {
                        Text(
                            m,
                            fontSize = 12.sp,
                            color = if (m == value) palette.accent else palette.text,
                            fontWeight = if (m == value) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        onPick(m)
                        open = false
                    },
                )
            }
        }
    }
}

/** 从 all（升序 yyyy-MM）里取 [from, to] 闭区间内的月份；from/to 反着填也按区间处理。 */
fun monthsInRange(all: List<String>, from: String, to: String): Set<String> {
    val i = all.indexOf(from)
    val j = all.indexOf(to)
    if (i < 0 || j < 0) return emptySet()
    return all.subList(min(i, j), max(i, j) + 1).toSet()
}

private fun monthSummary(selected: Set<String>, all: List<String>): String {
    if (all.isEmpty()) return "相册里还没有照片"
    if (selected.size == all.size && all.all { it in selected }) return "全部月份（${all.size} 个月）"
    if (selected.isEmpty()) return "未选任何月份"
    val picked = all.filter { it in selected }
    if (picked.size == 1) return picked.first()
    val idxs = all.indices.filter { all[it] in selected }
    if (idxs.isNotEmpty() && idxs.last() - idxs.first() + 1 == idxs.size) {
        return "${all[idxs.first()]} ~ ${all[idxs.last()]}（${picked.size} 个月）"
    }
    return "已选 ${picked.size} 个月"
}

private fun albumSummary(selected: Set<String>, all: List<String>): String {
    if (all.isEmpty()) return "还没有读到相册"
    if (selected.size == all.size && all.all { it in selected }) return "全部相册（${all.size} 个）"
    if (selected.isEmpty()) return "未选任何相册"
    val picked = all.filter { it in selected }
    if (picked.size == 1) return picked.first()
    return "已选 ${picked.size} 个相册"
}

private fun draftSummary(
    images: Boolean,
    videos: Boolean,
    months: Set<String>,
    albums: Set<String>,
    allMonths: Set<String>,
    allAlbums: Set<String>,
): String {
    val parts = ArrayList<String>(3)
    parts += when {
        images && videos -> "图片+视频"
        images -> "仅图片"
        videos -> "仅视频"
        else -> "未选类型"
    }
    parts += when {
        months == allMonths -> "全部月份"
        months.isEmpty() -> "未选月份"
        months.size == 1 -> months.first()
        else -> "${months.size} 个月"
    }
    parts += when {
        albums == allAlbums -> "全部相册"
        albums.isEmpty() -> "未选相册"
        albums.size == 1 -> albums.first()
        else -> "${albums.size} 个相册"
    }
    return parts.joinToString(" · ")
}
