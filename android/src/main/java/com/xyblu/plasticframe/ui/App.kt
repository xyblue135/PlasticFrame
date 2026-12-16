package com.xyblu.plasticframe.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.ExportScope
import com.xyblu.plasticframe.data.Fmt
import com.xyblu.plasticframe.data.Perms
import com.xyblu.plasticframe.data.Shot
import com.xyblu.plasticframe.data.TrashEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

private class SilentHaptic : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {}
}

@Composable
fun PlasticFrameApp() {
    val ctx = LocalContext.current
    val state = remember { AppState(ctx) }

    var themeMode by remember { mutableStateOf(state.store.themeMode) }
    var accentIdx by remember { mutableIntStateOf(state.store.accentIdx) }
    var hapticOn by remember { mutableStateOf(state.store.hapticOn) }

    val realHaptic = LocalHapticFeedback.current
    val haptic = remember(hapticOn) { if (hapticOn) realHaptic else SilentHaptic() }

    PlasticFrameTheme(themeMode, accentIdx) {
        CompositionLocalProvider(LocalHapticFeedback provides haptic) {
            AppContent(
                state = state,
                themeMode = themeMode,
                accentIdx = accentIdx,
                hapticOn = hapticOn,
                onTheme = {
                    themeMode = it
                    state.store.themeMode = it
                },
                onAccent = {
                    accentIdx = it
                    state.store.accentIdx = it
                },
                onHaptic = {
                    hapticOn = it
                    state.store.hapticOn = it
                },
            )
        }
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
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var granted by remember { mutableStateOf(Perms.has(ctx)) }
    var tab by remember { mutableIntStateOf(0) }
    var compressOpen by remember { mutableStateOf(false) }
    var trashOpen by remember { mutableStateOf(false) }
    var memoryOpen by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }
    var restoreOpen by remember { mutableStateOf(false) }
    var exportScope by remember { mutableStateOf(ExportScope.ALL) }
    var reviewTab by remember { mutableStateOf(ReviewTab.DELETE) }
    var scopeOpen by remember { mutableStateOf(false) }
    var pendingDeleteShots by remember { mutableStateOf<List<Shot>>(emptyList()) }
    var pendingDeleteEntries by remember { mutableStateOf<List<TrashEntry>>(emptyList()) }
    var backingUp by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted = Perms.has(ctx) }

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { res ->
        val gone = pendingDeleteShots
        val entries = pendingDeleteEntries
        pendingDeleteShots = emptyList()
        pendingDeleteEntries = emptyList()
        if (res.resultCode == Activity.RESULT_OK) {
            // 系统确认已把照片移出相册；副本还留在应用内回收站，可随时恢复
            state.recordDeleted(gone.size, gone.sumOf { it.sizeBytes })
            state.removeFromAlbum(gone.map { it.id })
            toast = "已移入回收站 ${gone.size} 项，可在「我的 → 回收站」恢复"
        } else {
            // 用户取消了系统确认框：把刚拷进回收站的副本退掉，不留垃圾
            state.trash.rollback(entries)
            toast = "已取消，什么都没删"
        }
    }

    val likeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            state.recordLiked()
            toast = "已收藏"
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
                toast = "备份失败，已取消删除"
                return@launch
            }
            pendingDeleteShots = list
            pendingDeleteEntries = entries
            backingUp = false
            runCatching {
                val pi = MediaStore.createDeleteRequest(ctx.contentResolver, list.map { it.uri })
                deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            }.onFailure {
                state.trash.rollback(entries)
                pendingDeleteShots = emptyList()
                pendingDeleteEntries = emptyList()
                toast = "系统拒绝了这次删除请求"
            }
        }
    }

    fun requestLike(shot: Shot) {
        runCatching {
            val pi = MediaStore.createFavoriteRequest(ctx.contentResolver, listOf(shot.uri), true)
            likeLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        }.onFailure { toast = "这台设备不支持写入系统收藏" }
    }

    LaunchedEffect(granted) {
        if (granted) state.refresh()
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

    Box(
        Modifier
            .fillMaxSize()
            .background(palette.bg)
            .statusBarsPadding(),
    ) {
        when {
            !granted -> PermissionScreen { permLauncher.launch(Perms.needed()) }
            compressOpen -> {
                Box(Modifier.navigationBarsPadding()) {
                    CompressScreen(state) { compressOpen = false }
                }
            }
            trashOpen -> {
                Box(Modifier.navigationBarsPadding()) {
                    TrashScreen(
                        state = state,
                        onBack = { trashOpen = false },
                        onChanged = { scope.launch { state.refresh() } },
                    )
                }
            }
            memoryOpen -> {
                Box(Modifier.navigationBarsPadding()) {
                    TodayMemoryScreen(state = state, onBack = { memoryOpen = false })
                }
            }
            // restoreOpen 必须排在 exportOpen 前面：从导出页点「从备份还原整理记录」时 exportOpen 仍是 true，
            // 若导出分支先命中，还原页永远打不开；还原页返回（restoreOpen=false）后自然回到导出页。
            restoreOpen -> {
                Box(Modifier.navigationBarsPadding()) {
                    RestoreScreen(
                        state = state,
                        onBack = { restoreOpen = false },
                        onDone = { msg ->
                            toast = msg
                            scope.launch { state.refresh() }
                        },
                    )
                }
            }
            exportOpen -> {
                Box(Modifier.navigationBarsPadding()) {
                    ExportScreen(
                        state = state,
                        initialScope = exportScope,
                        onBack = { exportOpen = false },
                        onRestore = { restoreOpen = true },
                    )
                }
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
                                // 用 App 级 scope：扫描中切去漫游也会继续跑，回来结果还在
                                onScan = { scope.launch { state.scanSimilar() } },
                            )
                            2 -> ReviewScreen(
                                state = state,
                                onDelete = { requestDelete(it) },
                                onShare = { list -> shareFiles(ctx, list) },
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
private fun PermissionScreen(onAsk: () -> Unit) {
    val palette = P
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 30.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Glyph(GlyphKind.CARDS, palette.accent, 52.dp, 2.2.dp)
        Spacer(Modifier.height(18.dp))
        Text(
            "先让我看一眼相册",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.text,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "只用读取权限。整理和压缩都在本机完成，应用没有联网权限，照片不会被传走。",
            fontSize = 12.5.sp,
            color = palette.sub,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(22.dp))
        PrimaryButton("授权访问照片和视频", onClick = onAsk)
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
            .navigationBarsPadding()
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
                .navigationBarsPadding()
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

private fun shareFiles(ctx: Context, shots: List<Shot>) {
    if (shots.isEmpty()) return
    val uris = ArrayList(shots.map { it.uri })
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        ctx.startActivity(
            Intent.createChooser(send, "分享").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
