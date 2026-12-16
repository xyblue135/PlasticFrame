package com.xyblu.plasticframe.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.Fmt
import com.xyblu.plasticframe.data.TrashEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun TrashScreen(state: AppState, onBack: () -> Unit, onChanged: () -> Unit) {
    val palette = P
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val trash = state.trash
    val stampRead = trash.stamp
    val entries = remember(stampRead) { trash.all() }

    var confirmEmpty by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(confirmEmpty) {
        if (confirmEmpty) {
            delay(3500)
            confirmEmpty = false
        }
    }
    LaunchedEffect(note) {
        if (note != null) {
            delay(1800)
            note = null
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
                Text("回收站", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                Text(
                    "${entries.size} 项 · ${Fmt.bytes(trash.totalBytes())} · 删除前已把原图完整复制进来，可恢复",
                    fontSize = 11.5.sp,
                    color = palette.sub,
                )
            }
        }

        if (entries.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("恢复全部", enabled = !busy) {
                    if (busy) return@SecondaryButton
                    busy = true
                    scope.launch {
                        var ok = 0
                        for (e in entries) {
                            if (trash.restore(e) != null) ok++
                        }
                        busy = false
                        note = "已恢复 $ok 项到相册"
                        onChanged()
                    }
                }
                if (confirmEmpty) {
                    PrimaryButton("再点一次确认清空", enabled = !busy) {
                        busy = true
                        scope.launch {
                            withContext(Dispatchers.IO) { trash.purgeAll() }
                            busy = false
                            confirmEmpty = false
                            note = "回收站已清空"
                            onChanged()
                        }
                    }
                } else {
                    SecondaryButton("清空", enabled = !busy) { confirmEmpty = true }
                }
            }
        }

        if (note != null) {
            Text(
                note!!,
                fontSize = 11.5.sp,
                color = palette.accent,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }

        if (entries.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Glyph(GlyphKind.TRASH, palette.line, 44.dp, 2.dp)
                    Spacer(Modifier.height(12.dp))
                    Text("回收站是空的", color = palette.text, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("删掉的照片会先放这儿，确认不要了再清空", color = palette.sub, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(entries, key = { it.key }) { e ->
                    TrashRow(
                        entry = e,
                        file = trash.fileOf(e),
                        busy = busy,
                        onRestore = {
                            if (busy) return@TrashRow
                            busy = true
                            scope.launch {
                                val ok = trash.restore(e) != null
                                busy = false
                                note = if (ok) "已恢复到相册" else "恢复失败，原件还在回收站"
                                onChanged()
                            }
                        },
                        onPurge = {
                            if (busy) return@TrashRow
                            scope.launch {
                                withContext(Dispatchers.IO) { trash.purge(e) }
                                note = "已彻底删除"
                                onChanged()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrashRow(
    entry: TrashEntry,
    file: File,
    busy: Boolean,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
) {
    val palette = P
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surface)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileThumb(file, entry.isVideo, Modifier.size(56.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, fontSize = 12.5.sp, color = palette.text, maxLines = 1)
            Text(
                "${Fmt.bytes(entry.sizeBytes)} · ${Fmt.day(entry.dateTakenMs)}",
                fontSize = 11.sp,
                color = palette.sub,
            )
            Text(
                "移入于 ${Fmt.dayShort(entry.deletedAt)}",
                fontSize = 10.5.sp,
                color = palette.sub,
            )
        }
        PrimaryButton("恢复", enabled = !busy, onClick = onRestore)
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .clickable(enabled = !busy) { onPurge() }
                .padding(8.dp),
        ) {
            Glyph(GlyphKind.CLOSE, palette.sub, 14.dp, 1.6.dp)
        }
    }
}

@Composable
private fun FileThumb(file: File, isVideo: Boolean, modifier: Modifier = Modifier) {
    val palette = P
    var bmp by remember(file.path) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.path) {
        bmp = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = com.xyblu.plasticframe.data.Thumbs.sampleSize(bounds.outWidth, bounds.outHeight, 160)
                }
                BitmapFactory.decodeFile(file.path, opts)
            }.getOrNull()
        }
    }
    val image = remember(bmp) { bmp?.asImageBitmap() }
    Box(
        modifier.clip(RoundedCornerShape(8.dp)).background(palette.surfaceAlt),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (isVideo) Glyph(GlyphKind.PLAY, androidx.compose.ui.graphics.Color.White, 16.dp, 1.4.dp)
    }
}
