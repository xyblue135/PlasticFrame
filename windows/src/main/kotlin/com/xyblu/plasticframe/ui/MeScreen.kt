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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.BackupFormat
import com.xyblu.plasticframe.data.Fmt
import com.xyblu.plasticframe.data.Store
import com.xyblu.plasticframe.desktop.DesktopCtx

@Composable
fun MeScreen(
    state: AppState,
    themeMode: String,
    accentIdx: Int,
    hapticOn: Boolean,
    onTheme: (String) -> Unit,
    onAccent: (Int) -> Unit,
    onHaptic: (Boolean) -> Unit,
    onCompress: () -> Unit,
    onTrash: () -> Unit,
    onExport: () -> Unit,
    onClearSeen: () -> Unit,
    onRestore: (() -> Unit)? = null,
    onPickFolder: (() -> Unit)? = null,
) {
    val palette = P
    var sensitivity by remember { mutableIntStateOf(state.store.sensitivity) }
    state.store.stamp // 订阅统计更新
    state.trash.stamp // 订阅回收站变化
    val seenStamp = state.seen.stamp
    val seenLive = remember(seenStamp, state.shots) { state.seenLiveCount() }
    val folderStamp = state.store.stamp
    val folders = remember(folderStamp) { state.store.folders }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 20.dp),
    ) {
        Text("我的", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
        Text(
            "全程本地处理 · 应用没有联网权限",
            fontSize = 12.sp,
            color = palette.sub,
            modifier = Modifier.padding(top = 2.dp),
        )

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("已整理", "${state.store.organizedTotal}", "张", Modifier.weight(1f))
            StatCard("累计删除", "${state.store.deletedTotal}", "张", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("释放空间", Fmt.bytes(state.store.deletedBytes), "", Modifier.weight(1f))
            StatCard("压缩省下", Fmt.bytes(state.store.compressedSaved), "", Modifier.weight(1f))
        }

        Spacer(Modifier.height(22.dp))
        SectionTitle("整理")
        if (onPickFolder != null) {
            RowItem(
                "照片文件夹",
                if (folders.isEmpty()) "还没选照片文件夹，点这里选择"
                else folders.joinToString("；") + " · 换位置后按文件名+大小自动接回整理记录",
                onClick = onPickFolder,
            )
            Spacer(Modifier.height(8.dp))
        }
        RowItem("压缩腾空间", "生成小副本，原件保留", onClick = onCompress)
        Spacer(Modifier.height(8.dp))
        RowItem(
            "回收站",
            "删掉的照片先放这儿，可恢复 · ${state.trash.size()} 项 · ${Fmt.bytes(state.trash.totalBytes())}",
            onClick = onTrash,
        )
        Spacer(Modifier.height(8.dp))
        RowItem(
            "导出备份",
            "全部或已完成的照片打包成 zip，也可只导出整理记录（不含照片）",
            onClick = onExport,
        )
        if (onRestore != null) {
            Spacer(Modifier.height(8.dp))
            RowItem(
                "从备份还原",
                "换签名 / 重装后用备份包里的元数据恢复整理记录",
                onClick = onRestore,
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionTitle("手势")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("滑动灵敏度", fontSize = 13.5.sp, color = palette.text)
                Text(
                    "数字越大，轻轻一滑就会翻页；默认保持原样",
                    fontSize = 11.sp,
                    color = palette.sub,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Store.SENSITIVITY_LABELS.forEachIndexed { i, label ->
                val sel = sensitivity == i
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) palette.accent else palette.surface)
                        .border(1.dp, if (sel) palette.accent else palette.line, RoundedCornerShape(50))
                        .clickable {
                            sensitivity = i
                            state.store.sensitivity = i
                            state.store.flush()
                        }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 12.5.sp,
                        color = if (sel) palette.accentOn else palette.sub,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "当前档位：${Store.SENSITIVITY_LABELS[sensitivity]}（触发距离约 ${Store.sensitivityDp(sensitivity).toInt()} dp）",
            fontSize = 11.sp,
            color = palette.sub,
        )

        Spacer(Modifier.height(20.dp))
        SectionTitle("外观")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("主题", fontSize = 13.5.sp, color = palette.text, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("跟随系统", themeMode == "system") { onTheme("system") }
                Chip("浅色", themeMode == "light") { onTheme("light") }
                Chip("深色", themeMode == "dark") { onTheme("dark") }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("主题色", fontSize = 13.5.sp, color = palette.text, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Accents.forEachIndexed { i, c ->
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(50))
                            .background(c)
                            .then(
                                if (i == accentIdx) {
                                    Modifier.border(2.dp, palette.text, RoundedCornerShape(50))
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onAccent(i) },
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("单击震动", fontSize = 13.5.sp, color = palette.text)
                Text("整理时的轻微反馈", fontSize = 11.sp, color = palette.sub)
            }
            Switch(
                checked = hapticOn,
                onCheckedChange = onHaptic,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.accentOn,
                    checkedTrackColor = palette.accent,
                ),
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionTitle("记录")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("浏览记录", fontSize = 13.5.sp, color = palette.text)
                Text(
                    "已记 $seenLive 张，清空后全部重新随机",
                    fontSize = 11.sp,
                    color = palette.sub,
                )
            }
            SecondaryButton("清空") { onClearSeen() }
        }

        Spacer(Modifier.height(22.dp))
        SectionTitle("关于")
        Text(
            "可塑帧（PlasticFrame）\n" +
                "本地优先的相册整理工具：卡片式整理、删除先进回收站、相似图本地分组、备份带 MANIFEST.json 元数据可在重装或换位置后还原、滑动灵敏度可调。\n" +
                "这是 Windows 电脑版：直接整理本机文件夹里的照片，全程不联网；手机版是 Android 应用，两边的备份 zip 可以互通。",
            fontSize = 11.5.sp,
            color = palette.sub,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(8.dp))
        val cert = remember { BackupFormat.currentCert() }
        Text(
            "来源指纹：" + cert.chunked(16).joinToString(" "),
            fontSize = 10.5.sp,
            color = palette.sub,
            lineHeight = 16.sp,
        )
        Text("应用版本：${DesktopCtx.VERSION}（Windows 电脑版）", fontSize = 10.5.sp, color = palette.sub)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = P.accent,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun StatCard(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    val palette = P
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label, fontSize = 11.sp, color = palette.sub)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
            if (unit.isNotEmpty()) {
                Text(
                    unit,
                    fontSize = 11.sp,
                    color = palette.sub,
                    modifier = Modifier.padding(start = 3.dp, bottom = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun RowItem(title: String, sub: String, onClick: () -> Unit) {
    val palette = P
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surface)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, color = palette.text)
            Text(sub, fontSize = 11.sp, color = palette.sub)
        }
        Text("›", fontSize = 17.sp, color = palette.sub)
    }
}
