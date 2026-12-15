package com.xyblu.plasticframe.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class TrashEntry(
    val key: String,
    val origId: Long,
    val name: String,
    val mime: String,
    val relativePath: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val dateTakenMs: Long,
    val deletedAt: Long,
)

/**
 * 应用内回收站。
 * 删除前先把原始字节完整拷进 filesDir/trash，拷贝成功后才允许从相册摘掉；
 * 恢复时按原文件名 / 原目录 / 原拍摄时间重新写回 MediaStore。
 */
class TrashStore(ctx: Context) {

    private val ctx: Context = ctx.applicationContext
    private val dir = File(ctx.filesDir, "trash").apply { mkdirs() }
    private val index = File(dir, "index.txt")
    private val items = ArrayList<TrashEntry>()

    /** 变化计数，供 Compose 订阅。 */
    var stamp by mutableIntStateOf(0)
        private set

    init {
        load()
    }

    private fun load() {
        if (!index.exists()) return
        runCatching {
            index.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 9) {
                    items += TrashEntry(
                        key = p[0],
                        origId = p[1].toLongOrNull() ?: 0L,
                        name = p[2],
                        mime = p[3],
                        relativePath = p[4],
                        isVideo = p[5] == "1",
                        sizeBytes = p[6].toLongOrNull() ?: 0L,
                        dateTakenMs = p[7].toLongOrNull() ?: 0L,
                        deletedAt = p[8].toLongOrNull() ?: 0L,
                    )
                }
            }
        }
    }

    private fun saveIndex() {
        runCatching {
            val tmp = File(index.absolutePath + ".tmp")
            tmp.bufferedWriter().use { w ->
                for (e in items) {
                    w.write(
                        listOf(
                            e.key, e.origId.toString(), e.name, e.mime, e.relativePath,
                            if (e.isVideo) "1" else "0", e.sizeBytes.toString(),
                            e.dateTakenMs.toString(), e.deletedAt.toString(),
                        ).joinToString("\t"),
                    )
                    w.write("\n")
                }
            }
            if (index.exists()) index.delete()
            tmp.renameTo(index)
        }
    }

    fun all(): List<TrashEntry> = items.sortedByDescending { it.deletedAt }

    fun size(): Int = items.size

    fun totalBytes(): Long = items.sumOf { it.sizeBytes }

    fun fileOf(entry: TrashEntry): File = File(dir, entry.key)

    /** 把一张原始内容完整拷进回收站。失败返回 null，调用方不得继续删除。 */
    suspend fun put(shot: Shot): TrashEntry? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = ctx.contentResolver
            var name = "plasticframe_${shot.id}"
            var mime = if (shot.isVideo) "video/mp4" else "image/jpeg"
            var rel = if (shot.isVideo) "Movies/" else "DCIM/"
            runCatching {
                resolver.query(
                    shot.uri,
                    arrayOf(
                        MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.MIME_TYPE,
                        MediaStore.MediaColumns.RELATIVE_PATH,
                    ),
                    null, null, null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.let { name = it }
                        c.getString(1)?.let { mime = it }
                        c.getString(2)?.let { rel = it }
                    }
                }
            }
            val key = "${shot.id}_${System.currentTimeMillis()}.bin"
            val f = File(dir, key)
            var copied = 0L
            val input = resolver.openInputStream(shot.uri) ?: return@runCatching null
            input.use { ins ->
                f.outputStream().use { out ->
                    copied = ins.copyTo(out)
                }
            }
            // 少拷了一个字节都不算成功
            if (copied < shot.sizeBytes && shot.sizeBytes > 0) {
                f.delete()
                return@runCatching null
            }
            val entry = TrashEntry(
                key = key,
                origId = shot.id,
                name = name.replace('\t', ' '),
                mime = mime.replace('\t', ' '),
                relativePath = rel.replace('\t', ' '),
                isVideo = shot.isVideo,
                sizeBytes = copied,
                dateTakenMs = shot.dateMs,
                deletedAt = System.currentTimeMillis(),
            )
            synchronized(items) { items.add(entry) }
            saveIndex()
            stamp++
            entry
        }.getOrNull()
    }

    /** 系统确认删除被取消时，把刚拷进来的副本退回去。 */
    fun rollback(entries: List<TrashEntry>) {
        if (entries.isEmpty()) return
        synchronized(items) {
            for (e in entries) {
                File(dir, e.key).delete()
                items.removeAll { it.key == e.key }
            }
        }
        saveIndex()
        stamp++
    }

    /** 恢复到相册（原目录、原文件名、原拍摄时间）。 */
    suspend fun restore(entry: TrashEntry): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(dir, entry.key)
            if (!src.exists() || src.length() <= 0L) return@runCatching null

            val collection = if (entry.isVideo) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, entry.name)
                put(MediaStore.MediaColumns.MIME_TYPE, entry.mime)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    entry.relativePath.ifBlank { if (entry.isVideo) "Movies/" else "DCIM/" },
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            runCatching {
                values.put(MediaStore.MediaColumns.DATE_TAKEN, entry.dateTakenMs)
            }

            val out = ctx.contentResolver.insert(collection, values) ?: return@runCatching null
            src.inputStream().use { ins ->
                ctx.contentResolver.openOutputStream(out)?.use { outs -> ins.copyTo(outs) }
                    ?: return@runCatching null
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            ctx.contentResolver.update(out, values, null, null)

            src.delete()
            synchronized(items) { items.removeAll { it.key == entry.key } }
            saveIndex()
            stamp++
            out
        }.getOrNull()
    }

    fun purge(entry: TrashEntry) {
        File(dir, entry.key).delete()
        synchronized(items) { items.removeAll { it.key == entry.key } }
        saveIndex()
        stamp++
    }

    fun purgeAll() {
        for (e in synchronized(items) { items.toList() }) {
            File(dir, e.key).delete()
        }
        synchronized(items) { items.clear() }
        saveIndex()
        stamp++
    }
}
