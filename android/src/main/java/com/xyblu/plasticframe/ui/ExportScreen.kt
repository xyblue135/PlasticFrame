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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.ExportScope
import com.xyblu.plasticframe.data.Exporter
import com.xyblu.plasticframe.data.Fmt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 导出备份：选「全部照片」或「已完成照片」，打包成一个 zip 放到 Download/可塑帧/。 */
@Composable
fun ExportScreen(
    state: AppState,
    initialScope: ExportScope = ExportScope.ALL,
    onBack: () -> Unit,
    onRestore: (() -> Unit)? = null,
) {
    val palette = P
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var pick by remember { mutableStateOf(initialScope) }
    var includePhotos by remember { mutableStateOf(true) }
    val all = state.shots
    val seenStamp = state.seen.stamp
    val delStamp = state.pendingDelete.stamp
    val done = remember(seenStamp, delStamp, state.doneOrder.stamp, state.shots) { state.completedShots() }
    val chosen = if (pick == ExportScope.ALL) all else done

    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Exporter.Progress?>(null) }
    var result by remember { mutableStateOf<Exporter.Result?>(null) }
    var resultMetaOnly by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<List<Exporter.Saved>>(emptyList()) }
    var job by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(result) {
        saved = withContext(Dispatchers.IO) { Exporter.listSaved(ctx) }
    }

    // 离开页面时把还在跑的导出停掉（Exporter 会把半截 zip 删掉）
    DisposableEffect(Unit) {
        onDispose { job?.cancel() }
    }

    fun startExport() {
        if (running || chosen.isEmpty()) return
        val list = chosen
        val withPhotos = includePhotos
        running = true
        error = null
        result = null
        resultMetaOnly = !withPhotos
        progress = Exporter.Progress(0, list.size, 0L, "")
        job = scope.launch {
            try {
                val r = Exporter.exportToDownloads(ctx, state, pick, list, includePhotos = withPhotos) { p -> progress = p }
                result = r
            } catch (c: CancellationException) {
                error = "已取消，半截文件已经清掉"
            } catch (t: Throwable) {
                error = "导出失败：${t.message ?: "未知原因"}"
            } finally {
                running = false
                job = null
            }
        }
    }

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
                Text("导出备份", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Text(
                    "打包成一个 zip，方便拷到电脑或网盘备份",
                    fontSize = 11.5.sp,
                    color = palette.sub,
                )
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                "选择要导出的照片",
                fontSize = 12.sp,
                color = palette.accent,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            ScopeOption(
                title = "全部照片",
                sub = "${all.size} 项（照片 ${all.count { !it.isVideo }} · 视频 ${all.count { it.isVideo }}）· ${Fmt.bytes(all.sumOf { it.sizeBytes })}",
                selected = pick == ExportScope.ALL,
                enabled = !running,
            ) { pick = ExportScope.ALL }
            Spacer(Modifier.height(8.dp))
            ScopeOption(
                title = "已完成照片",
                sub = "${done.size} 项 · ${Fmt.bytes(done.sumOf { it.sizeBytes })}（漫游看过并保留的，不含待删除）",
                selected = pick == ExportScope.DONE,
                enabled = !running,
            ) { pick = ExportScope.DONE }

            Spacer(Modifier.height(14.dp))
            Text(
                "导出内容",
                fontSize = 12.sp,
                color = palette.accent,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            ScopeOption(
                title = "完整备份（含照片）",
                sub = "把所选 ${chosen.size} 项照片原样打包进 zip，大小约 ${Fmt.bytes(chosen.sumOf { it.sizeBytes })}",
                selected = includePhotos,
                enabled = !running,
            ) { includePhotos = true }
            Spacer(Modifier.height(8.dp))
            ScopeOption(
                title = "只导出整理记录（仅元数据，不含照片）",
                sub = "只有一份 ${Exporter.MANIFEST_NAME}，体积极小；逐张记下文件名、拍摄时间、大小、内容指纹（头尾各 64KB 的 SHA-256）和整理状态（已看 / 已完成 / 待删除 / 未整理），方便知道哪些整理过、哪些没有，也能在重装后还原记录",
                selected = !includePhotos,
                enabled = !running,
            ) { includePhotos = false }

            Spacer(Modifier.height(12.dp))
            Text(
                "保存位置：内部存储 / Download / ${Exporter.FOLDER} / 。" +
                    (if (includePhotos) "只读取原文件，不会移动或改动相册里的照片；实况照片按原始文件整份打包，内嵌视频不会丢。"
                    else "只导出整理记录：不打包照片文件，但每张会读开头和结尾各 64KB 算内容指纹（照片移动/改名后仍能对上记录）；需要照片文件请选上面的「完整备份」。") +
                    "zip 里都有 ${Exporter.MANIFEST_NAME}：本应用用它记录版本、签名指纹与整理状态，换签名重装后靠「从备份还原」读回；别的软件不读它也不影响照片。",
                fontSize = 11.5.sp,
                color = palette.sub,
                lineHeight = 18.sp,
            )
            if (onRestore != null) {
                Spacer(Modifier.height(10.dp))
                SecondaryButton("从备份还原整理记录") { onRestore() }
            }

            Spacer(Modifier.height(16.dp))
            val p = progress
            if (running && p != null) {
                Text(
                    if (!includePhotos) "正在计算内容指纹并写入整理记录…"
                    else "正在打包 ${p.done} / ${p.total} · 已写入 ${Fmt.bytes(p.bytes)}",
                    fontSize = 12.sp,
                    color = palette.text,
                )
                if (includePhotos) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { if (p.total <= 0) 0f else p.done.toFloat() / p.total },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = palette.accent,
                        trackColor = palette.line,
                    )
                    if (p.current.isNotEmpty()) {
                        Text(
                            p.current,
                            fontSize = 11.sp,
                            color = palette.sub,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            val r = result
            if (r != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surface)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text("已导出", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.accent)
                    Spacer(Modifier.height(4.dp))
                    Text(r.displayName, fontSize = 13.sp, color = palette.text)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${r.entries} 项 · ${Fmt.bytes(r.bytes)} · 内部存储/Download/${Exporter.FOLDER}/",
                        fontSize = 11.5.sp,
                        color = palette.sub,
                    )
                    Text(
                        if (resultMetaOnly)
                            "只含 ${Exporter.MANIFEST_NAME}（仅整理记录，不含照片）：记下每张照片的文件名、拍摄时间、大小和整理状态，重装后可「从备份还原」。"
                        else
                            "内含 ${Exporter.MANIFEST_NAME} 元数据文件：记录了应用版本、签名指纹与整理记录，重装后可「从备份还原」。",
                        fontSize = 11.sp,
                        color = palette.sub,
                        modifier = Modifier.padding(top = 2.dp),
                        lineHeight = 16.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            val e = error
            if (e != null) {
                Text(e, fontSize = 12.sp, color = palette.danger, modifier = Modifier.padding(bottom = 8.dp))
            }

            Spacer(Modifier.height(18.dp))
            Text(
                "这个目录里已有的备份",
                fontSize = 12.sp,
                color = palette.accent,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            if (saved.isEmpty()) {
                Text("还没有导出过备份", fontSize = 12.sp, color = palette.sub)
            } else {
                saved.forEach { s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Glyph(GlyphKind.CARDS, palette.sub, 16.dp, 1.5.dp)
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, fontSize = 12.5.sp, color = palette.text)
                            Text(
                                "${Fmt.bytes(s.sizeBytes)} · ${savedTime(s.addedSec)}",
                                fontSize = 11.sp,
                                color = palette.sub,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                if (chosen.isEmpty()) "没有可导出的照片"
                else if (!includePhotos) "将导出 ${chosen.size} 项整理记录（仅元数据，不含照片）"
                else "将导出 ${chosen.size} 项 · ${Fmt.bytes(chosen.sumOf { it.sizeBytes })}",
                fontSize = 12.sp,
                color = palette.sub,
                modifier = Modifier.weight(1f),
            )
            if (running) {
                SecondaryButton("取消") { job?.cancel() }
            }
            PrimaryButton(
                if (running) (if (includePhotos) "打包中" else "写入中") else if (result != null) "再导出一次" else "开始导出",
                enabled = !running && chosen.isNotEmpty(),
            ) { startExport() }
        }
    }
}

@Composable
private fun ScopeOption(
    title: String,
    sub: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = P
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) palette.surfaceAlt else palette.surface)
            .border(1.dp, if (selected) palette.accent else palette.line, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(16.dp)
                .clip(RoundedCornerShape(50))
                .border(1.5.dp, if (selected) palette.accent else palette.line, RoundedCornerShape(50)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.accent),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 13.5.sp,
                color = palette.text,
                fontWeight = FontWeight.Medium,
            )
            Text(
                sub,
                fontSize = 11.sp,
                color = palette.sub,
                modifier = Modifier.padding(top = 2.dp),
                lineHeight = 15.sp,
            )
        }
    }
}

private fun savedTime(sec: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(sec * 1000))
