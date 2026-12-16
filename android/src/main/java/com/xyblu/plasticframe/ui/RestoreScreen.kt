package com.xyblu.plasticframe.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.BackupFormat
import com.xyblu.plasticframe.data.Exporter
import com.xyblu.plasticframe.data.Fmt
import com.xyblu.plasticframe.data.RestoreMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 从备份还原：选一个「可塑帧备份-*.zip」（Download/可塑帧 里已导出的，或用系统文件选择器扫盘找），
 * 先只读校验元数据给人看清楚，再确认把整理记录写回（合并或替换）。
 * 整个流程只改动应用自己的记录文件，不删、不改相册里的任何照片。
 */
@Composable
fun RestoreScreen(
    state: AppState,
    onBack: () -> Unit,
    onDone: (String) -> Unit = {},
) {
    val palette = P
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var saved by remember { mutableStateOf<List<Exporter.Saved>>(emptyList()) }
    var pickedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var pickedName by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<Exporter.RestorePreview?>(null) }
    var inspecting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(RestoreMode.MERGE) }
    var report by remember { mutableStateOf<Exporter.RestoreReport?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        saved = withContext(Dispatchers.IO) { Exporter.listSaved(ctx, limit = 30) }
    }

    fun inspect(uri: android.net.Uri, fallbackName: String) {
        pickedUri = uri
        pickedName = fallbackName
        preview = null
        report = null
        error = null
        inspecting = true
        scope.launch {
            try {
                // 系统文件选择器给的 uri 的 lastPathSegment 可能只是个数字 id，优先用真实文件名
                val real = withContext(Dispatchers.IO) { displayName(ctx, uri) } ?: fallbackName
                pickedName = real
                preview = Exporter.inspect(ctx, uri)
            } catch (e: BackupFormat.BadBackupException) {
                error = e.message ?: "这个备份读不了"
            } catch (t: Throwable) {
                error = "读取失败：${t.message ?: "未知原因"}"
            } finally {
                inspecting = false
            }
        }
    }

    // 文件选择器返回的 uri 要立刻走和列表点击一样的校验流程，否则预览永远不出来、确认按钮一直是灰的
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "所选文件"
            inspect(uri, name)
        }
    }

    fun startRestore() {
        val uri = pickedUri ?: return
        if (busy || preview == null) return
        busy = true
        error = null
        scope.launch {
            try {
                val r = Exporter.restoreState(ctx, state, uri, mode)
                report = r
                onDone("已还原：待删除 +${r.pendingAdded}、已完成 +${r.doneAdded}、已看 +${r.seenAdded}")
            } catch (e: BackupFormat.BadBackupException) {
                error = e.message ?: "这个备份读不了"
            } catch (t: Throwable) {
                error = "还原失败：${t.message ?: "未知原因"}"
            } finally {
                busy = false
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
                Text("从备份还原", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Text(
                    "只读备份里的 MANIFEST.json，恢复整理记录；不改动相册照片",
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
            // 本机签名指纹：和备份里的对比一下
            val myCert = remember { BackupFormat.currentCert(ctx) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surface)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text("本机安装包的签名指纹", fontSize = 12.sp, color = palette.text)
                Text(
                    if (myCert.isNotEmpty()) myCert.chunked(16).joinToString(" ") else "读取不到",
                    fontSize = 10.5.sp,
                    color = palette.sub,
                    modifier = Modifier.padding(top = 2.dp),
                    lineHeight = 16.sp,
                )
                Text(
                    "备份里的签名如果和这里不同，说明它来自另一把签名 key（本地调试版或旧版）：整理记录照样能还原，但两个安装包不能互相覆盖，只能卸载重装后再还原。",
                    fontSize = 11.sp,
                    color = palette.sub,
                    modifier = Modifier.padding(top = 4.dp),
                    lineHeight = 16.sp,
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                "第一步：选一个备份 zip",
                fontSize = 12.sp,
                color = palette.accent,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            SecondaryButton("用文件选择器挑一个 zip") { picker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
            Spacer(Modifier.height(10.dp))
            Text(
                "或选 Download/${Exporter.FOLDER}/ 里已有的备份",
                fontSize = 11.5.sp,
                color = palette.sub,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            if (saved.isEmpty()) {
                Text("这个目录里还没有备份", fontSize = 12.sp, color = palette.sub)
            } else {
                saved.forEach { s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !busy) { inspect(s.uri, s.name) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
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
                        if (pickedName == s.name && pickedUri != null) {
                            Text("已选", fontSize = 11.sp, color = palette.accent)
                        }
                    }
                }
            }

            if (pickedUri != null) {
                Spacer(Modifier.height(12.dp))
                if (inspecting) {
                    Text("正在校验备份…", fontSize = 12.sp, color = palette.sub)
                }
                val p = preview
                if (p != null) {
                    val m = p.manifest
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surface)
                            .border(1.dp, if (p.sameCert) palette.line else palette.warn, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Text(
                            "备份信息",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(pickedName, fontSize = 12.5.sp, color = palette.text)
                        InfoLine("导出时间", if (m.origin.exportedAt > 0) savedTime(m.origin.exportedAt / 1000) else "未知")
                        InfoLine("来源版本", "${m.origin.appVersion.ifEmpty { "?" }}（v${m.origin.versionCode}） · 范围 ${scopeLabel(m.origin.scope)} · 格式 v${m.formatVersion}")
                        InfoLine(
                            "导出内容",
                            if (p.metadataOnly) "仅整理记录（不含照片，${m.entries.size} 条照片记录）"
                            else "${m.entries.size} 项照片" + if (p.zipEntries != m.entries.size) "（zip 里共 ${p.zipEntries} 个文件）" else "",
                        )
                        InfoLine(
                            "签名",
                            if (p.sameCert) "与本机相同"
                            else "与本机不同（${m.origin.certSha256.take(16).ifEmpty { "未记录" }}…）——可还原记录，但不能覆盖安装",
                        )
                        InfoLine("整理记录", "待删除 ${m.state.pendingDelete.size} · 已完成 ${m.state.doneOrder.size} · 已看 ${m.state.seen.size}")
                        InfoLine(
                            "本机匹配",
                            "${p.matched} / ${m.entries.size} 项" + when {
                                p.byPrint > 0 && p.rematched > p.byPrint ->
                                    "（其中 ${p.byPrint} 项靠内容指纹、${p.rematched - p.byPrint} 项按文件名+时间+大小重新对上）"
                                p.byPrint > 0 -> "（其中 ${p.byPrint} 项改了名或换了位置，靠内容指纹对上）"
                                p.rematched > 0 -> "（其中 ${p.rematched} 项编号变了，按文件名+时间+大小重新对上）"
                                else -> ""
                            },
                        )
                        if (p.missingIds > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "有 ${p.missingIds} 项照片在本机相册里找不到对应文件（可能已删除、改名或换了设备），关联的待删除/完成记录会跳过，不会误删别的照片。",
                                fontSize = 11.sp,
                                color = palette.warn,
                                lineHeight = 16.sp,
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        "第二步：还原方式",
                        fontSize = 12.sp,
                        color = palette.accent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    ModeOption(
                        title = "合并（推荐）",
                        sub = "本地已有的记录保留并排在新位置，只把备份里缺的补上",
                        selected = mode == RestoreMode.MERGE,
                    ) { mode = RestoreMode.MERGE }
                    Spacer(Modifier.height(8.dp))
                    ModeOption(
                        title = "替换",
                        sub = "记录完全变成备份里的样子（设置与统计仍取较大的那份）",
                        selected = mode == RestoreMode.REPLACE,
                    ) { mode = RestoreMode.REPLACE }

                    Spacer(Modifier.height(14.dp))
                    val r = report
                    if (r != null) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surface)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Text("已还原", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.accent)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "待删除 +${r.pendingAdded} / -${r.pendingDropped} · 已完成 +${r.doneAdded} / -${r.doneDropped}" +
                                    " · 已看 +${r.seenAdded}" +
                                    (if (r.settingsApplied) " · 设置已同步" else "") +
                                    (if (r.missingIds > 0) " · 跳过 ${r.missingIds} 项不在相册里的" else ""),
                                fontSize = 11.5.sp,
                                color = palette.sub,
                                lineHeight = 17.sp,
                            )
                        }
                    }
                }
            }

            val e = error
            if (e != null) {
                Spacer(Modifier.height(10.dp))
                Text(e, fontSize = 12.sp, color = palette.danger, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "说明：整理记录靠「照片编号（MediaStore ID）」关联，MANIFEST.json 里还逐张记了文件名、拍摄时间、大小。" +
                    "同一台设备上编号不变就直接对上；照片被移到别的相册目录、换了设备或重新入库导致编号变了，会按文件名+拍摄时间+大小重新匹配。" +
                    "对不上的自动跳过，不会误删任何照片。备份可以是完整包，也可以只有 MANIFEST.json（仅整理记录，不含照片）；" +
                    "完整包里的照片原样躺在 zip 里，需要的话直接用系统相册/文件管理器解压即可。",
                fontSize = 11.sp,
                color = palette.sub,
                lineHeight = 17.sp,
            )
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
                when {
                    inspecting -> "正在校验…"
                    preview == null -> "先选一个备份"
                    else -> "将把备份里的整理记录还原到本机"
                },
                fontSize = 12.sp,
                color = palette.sub,
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                if (busy) "还原中" else "确认还原",
                enabled = !busy && !inspecting && preview != null,
                modifier = Modifier.testTag("restore-confirm"),
            ) { startRestore() }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    val palette = P
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(label, fontSize = 11.5.sp, color = palette.sub, modifier = Modifier.width(68.dp))
        Text(value, fontSize = 11.5.sp, color = palette.text, modifier = Modifier.weight(1f), lineHeight = 17.sp)
    }
}

@Composable
private fun ModeOption(title: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    val palette = P
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) palette.surfaceAlt else palette.surface)
            .border(1.dp, if (selected) palette.accent else palette.line, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .padding(end = 10.dp)
                .clip(RoundedCornerShape(50))
                .border(1.5.dp, if (selected) palette.accent else palette.line, RoundedCornerShape(50))
                .padding(4.dp),
        ) {
            if (selected) {
                Box(
                    Modifier
                        .background(palette.accent, RoundedCornerShape(50))
                        .padding(4.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = palette.text, fontWeight = FontWeight.Medium)
            Text(sub, fontSize = 11.sp, color = palette.sub, lineHeight = 15.sp)
        }
    }
}

private fun scopeLabel(scope: String): String = when (scope) {
    "ALL" -> "全部照片"
    "DONE" -> "已完成照片"
    else -> scope.ifEmpty { "未记录" }
}

private fun savedTime(sec: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(sec * 1000))

private fun displayName(ctx: android.content.Context, uri: android.net.Uri): String? = runCatching {
    ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { c -> if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null }
}.getOrNull()
