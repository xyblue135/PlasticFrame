package com.xyblu.plasticframe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.ExportScope
import com.xyblu.plasticframe.data.Fmt
import com.xyblu.plasticframe.data.Shot
import com.xyblu.plasticframe.data.TrashEntry
import com.xyblu.plasticframe.desktop.DesktopCtx
import com.xyblu.plasticframe.desktop.DesktopDialogs
import com.xyblu.plasticframe.desktop.DesktopPlay
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PlasticFrameApp() {
    val state = remember { AppState(DesktopCtx.dataDir) }

    var themeMode by remember { mutableStateOf(state.store.themeMode) }
    var accentIdx by remember { mutableIntStateOf(state.store.accentIdx) }
    var hapticOn by remember { mutableStateOf(state.store.hapticOn) }

    PlasticFrameTheme(themeMode, accentIdx) {
        AppContent(
            state = state,
            themeMode = themeMode,
            accentIdx = accentIdx,
            hapticOn = hapticOn,
            onTheme = {
                themeMode = it
                state.store.themeMode = it
                state.store.flush()
            },
            onAccent = {
                accentIdx = it
                state.store.accentIdx = it
                state.store.flush()
            },
            onHaptic = {
                hapticOn = it
                state.store.hapticOn = it
                state.store.flush()
            },
        )
    }
}

@Composable
private fun AppContent(
    state: AppState,
    themeMode: String,
    accentIdx: Int,
    hapticOn: Boolean,
    onTheme: (String) -> Unit,
    onAccent: (Int) -> Unit,
    onHaptic: (Boolean) -> Unit,
) {
    val palette = P
    val scope = rememberCoroutineScope()

    val folderStamp = state.store.stamp
    val folders = remember(folderStamp) { state.store.folders }

    var tab by remember { mutableIntStateOf(0) }
    var compressOpen by remember { mutableStateOf(false) }
    var trashOpen by remember { mutableStateOf(false) }
    var memoryOpen by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }
    var restoreOpen by remember { mutableStateOf(false) }
    var exportScope by remember { mutableStateOf(ExportScope.ALL) }
    var reviewTab by remember { mutableStateOf(ReviewTab.DELETE) }
    var scopeOpen by remember { mutableStateOf(false) }
    var backingUp by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

    fun applyFolder(dir: File) {
        state.store.folders = listOf(dir.absolutePath)
        state.store.flush()
        scope.launch { state.refresh() }
    }

    // 首次进入 / 换文件夹：重新扫描
    LaunchedEffect(folderStamp) {
        if (folders.isNotEmpty()) state.refresh() else state.clearShotsForNoFolder()
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(3000)
            state.flushAll()
        }
    }

    DisposableEffect(Unit) {
        onDispose { state.flushAll() }
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(1800)
            toast = null
        }
    }

    fun requestDelete(list: List<Shot>) {
        if (list.isEmpty() || backingUp) return
        backingUp = true
        toast = "先备份到回收站…"
        scope.launch {
            val entries = withContext(Dispatchers.IO) {
                list.mapNotNull { runCatching { state.trash.put(it) }.getOrNull() }
            }
            // 没备全就整体回滚，绝不出现「已删但恢复不了」
            if (entries.size != list.size) {
                state.trash.rollback(entries)
                backingUp = false
                toast = "备份到回收站失败，已取消删除"
                return@launch
            }
            // 全部拷进回收站后，再把原文件从相册目录挪走（删除）
            val gone = withContext(Dispatchers.IO) {
                list.filter { runCatching { it.file.delete() }.getOrDefault(false) }
            }
            val goneIds = gone.map { it.id }.toHashSet()
            state.trash.rollback(entries.filter { it.origId !in goneIds })
            backingUp = false
            if (gone.isEmpty()) {
                toast = "删除失败，原文件没有被改动"
                return@launch
            }
            state.recordDeleted(gone.size, gone.sumOf { it.sizeBytes })
            state.removeFromAlbum(gone.map { it.id })
            toast = "已移入回收站 ${gone.size} 项，可在「我的 → 回收站」恢复"
        }
    }

    fun requestLike(shot: Shot) {
        state.recordLiked()
        toast = "已收藏"
    }

    val effectiveFolders = remember(state.store.stamp, state.store.folders) { state.store.folders }
    if (effectiveFolders.isEmpty()) {
        FolderSetupScreen(
            onUsePictures = { applyFolder(DesktopCtx.defaultPictures) },
            onPick = { DesktopDialogs.chooseFolder()?.let { applyFolder(it) } },
        )
        return
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(palette.bg),
    ) {
        when {
            compressOpen -> {
                CompressScreen(state) { compressOpen = false }
            }
            trashOpen -> {
                TrashScreen(
                    state = state,
                    onBack = { trashOpen = false },
                    onChanged = { scope.launch { state.refresh() } },
                )
            }
            memoryOpen -> {
                TodayMemoryScreen(state = state, onBack = { memoryOpen = false })
            }
            // restoreOpen 必须排在 exportOpen 前面：从导出页点「从备份还原整理记录」时 exportOpen 仍是 true
            restoreOpen -> {
                RestoreScreen(
                    state = state,
                    onBack = { restoreOpen = false },
                    onDone = { msg ->
                        toast = msg
                        scope.launch { state.refresh() }
                    },
                )
            }
            exportOpen -> {
                ExportScreen(
                    state = state,
                    initialScope = exportScope,
                    onBack = { exportOpen = false },
                    onRestore = { restoreOpen = true },
                )
            }
            else -> {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            0 -> RoamScreen(
                                state = state,
                                onLike = { requestLike(it) },
                                onOpenScope = { scopeOpen = true },
                                onOpenMemories = { memoryOpen = true },
                            )
                            1 -> SimilarScreen(
                                state = state,
                                onDelete = { requestDelete(it) },
                                onScan = { scope.launch { state.scanSimilar() } },
                            )
                            2 -> ReviewScreen(
                                state = state,
                                onDelete = { requestDelete(it) },
                                onShare = { list ->
                                    DesktopPlay.showInExplorer(list.map { it.file })
                                    toast = "已在资源管理器里打开所在文件夹"
                                },
                                onExport = { sc ->
                                    exportScope = sc
                                    exportOpen = true
                                },
                                initialTab = reviewTab,
                                onTabChange = { reviewTab = it },
                            )
                            else -> MeScreen(
                                state = state,
                                themeMode = themeMode,
                                accentIdx = accentIdx,
                                hapticOn = hapticOn,
                                onTheme = onTheme,
                                onAccent = onAccent,
                                onHaptic = onHaptic,
                                onCompress = { compressOpen = true },
                                onTrash = { trashOpen = true },
                                onExport = {
                                    exportScope = ExportScope.ALL
                                    exportOpen = true
                                },
                                onRestore = { restoreOpen = true },
                                onClearSeen = {
                                    state.clearSeen()
                                    toast = "浏览记录已清空"
                                },
                                onPickFolder = {
                                    DesktopDialogs.chooseFolder(File(effectiveFolders.firstOrNull() ?: ""))?.let {
                                        applyFolder(it)
                                        toast = "照片文件夹已更换，正在重新扫描…"
                                    }
                                },
                            )
                        }
                        if (state.loading) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(palette.bg.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("正在读相册…", color = palette.sub, fontSize = 13.sp)
                            }
                        }
                    }
                    BottomNav(tab) { tab = it }
                }
            }
        }

        if (scopeOpen) {
            ScopeSheet(
                state = state,
                onDismiss = { scopeOpen = false },
            )
        }

        if (toast != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 78.dp)
                    .clip(RoundedCornerShape(50))
                    .background(palette.text.copy(alpha = 0.92f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(toast!!, color = palette.bg, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
private fun FolderSetupScreen(onUsePictures: () -> Unit, onPick: () -> Unit) {
    val palette = P
    Column(
        Modifier
            .fillMaxSize()
            .background(palette.bg)
            .padding(horizontal = 30.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Glyph(GlyphKind.CARDS, palette.accent, 52.dp, 2.2.dp)
        Spacer(Modifier.height(18.dp))
        Text(
            "先选一个照片文件夹",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.text,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "只会读取这个文件夹（含子文件夹）里的照片和视频。整理记录存在本机应用数据目录，全程不联网，照片不会被传走。",
            fontSize = 12.5.sp,
            color = palette.sub,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(22.dp))
        PrimaryButton("使用「图片」文件夹（推荐）", onClick = onUsePictures)
        Spacer(Modifier.height(10.dp))
        SecondaryButton("选择别的文件夹…", onClick = onPick)
        Spacer(Modifier.height(14.dp))
        Text(
            "以后想换文件夹：我的 → 照片文件夹。换位置后按文件名+大小自动接回整理记录。",
            fontSize = 11.sp,
            color = palette.sub,
            textAlign = TextAlign.Center,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun BottomNav(tab: Int, onSelect: (Int) -> Unit) {
    val palette = P
    val items = listOf(
        GlyphKind.CARDS to "漫游",
        GlyphKind.DUP to "相似",
        GlyphKind.CHECK to "待办",
        GlyphKind.USER to "我的",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .background(palette.bg)
            .padding(top = 6.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        items.forEachIndexed { i, (kind, label) ->
            val on = i == tab
            Column(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(i) }
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Glyph(kind, if (on) palette.accent else palette.sub, 21.dp, 1.8.dp)
                Spacer(Modifier.height(3.dp))
                Text(
                    label,
                    fontSize = 10.5.sp,
                    color = if (on) palette.accent else palette.sub,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun ScopeSheet(state: AppState, onDismiss: () -> Unit) {
    val palette = P
    val buckets = remember(state.shots) { state.buckets().take(24) }
    val months = remember(state.shots) { state.months().take(24) }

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
                .fillMaxHeight(0.72f)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(palette.surface)
                .padding(bottom = 8.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("只看一部分", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Spacer(Modifier.weight(1f))
                PrimaryButton("全部") {
                    state.chooseBucket(null)
                    state.chooseMonth(null)
                    onDismiss()
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                if (state.bucket != null || state.month != null) {
                    Text(
                        "当前：${state.bucket ?: Fmt.monthLabel(state.month!!)}",
                        fontSize = 11.5.sp,
                        color = palette.accent,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                Text("按相册", fontSize = 12.sp, color = palette.sub, modifier = Modifier.padding(vertical = 6.dp))
                buckets.forEach { (name, count) ->
                    SheetRow(name, "$count 项", state.bucket == name) {
                        state.chooseBucket(name)
                        state.chooseMonth(null)
                        onDismiss()
                    }
                }
                Text(
                    "按月份",
                    fontSize = 12.sp,
                    color = palette.sub,
                    modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
                )
                months.forEach { (key, count) ->
                    SheetRow(Fmt.monthLabel(key), "$count 项", state.month == key) {
                        state.chooseMonth(key)
                        state.chooseBucket(null)
                        onDismiss()
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SheetRow(title: String, trailing: String, selected: Boolean, onClick: () -> Unit) {
    val palette = P
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) palette.surfaceAlt else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            fontSize = 13.5.sp,
            color = if (selected) palette.accent else palette.text,
            modifier = Modifier.weight(1f),
        )
        Text(trailing, fontSize = 11.5.sp, color = palette.sub)
    }
}
