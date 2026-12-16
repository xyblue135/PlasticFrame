package com.xyblu.plasticframe.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File

data class TrashEntry(
    val key: String,
    val origId: Long,
    val name: String,
    /** 原文件所在目录的绝对路径（恢复时写回这里）。 */
    val origDir: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val dateTakenMs: Long,
    val deletedAt: Long,
)

/**
 * 电脑版回收站（应用数据目录/trash）。
 * 删除前先把原文件完整拷进回收站，拷贝成功后才从相册目录里删掉原文件；
 * 恢复时按原文件名 / 原目录 / 原修改时间写回。
 */
class TrashStore(dataDir: File) {

    private val dir = File(dataDir, "trash").apply { mkdirs() }
    private val index = File(dir, "index.txt")
    private val items = ArrayList<TrashEntry>()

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
                if (p.size >= 10) {
                    items += TrashEntry(
                        key = p[0],
                        origId = p[1].toLongOrNull() ?: 0L,
                        name = p[2],
                        origDir = p[3],
                        isVideo = p[4] == "1",
                        sizeBytes = p[5].toLongOrNull() ?: 0L,
                        dateTakenMs = p[6].toLongOrNull() ?: 0L,
                        deletedAt = p[7].toLongOrNull() ?: 0L,
                    )
                } else if (p.size >= 8) {
                    // 兼容早期 8 列写法（没有 origDir）
                    items += TrashEntry(
                        key = p[0],
                        origId = p[1].toLongOrNull() ?: 0L,
                        name = p[2],
                        origDir = p[3],
                        isVideo = p[4] == "1",
                        sizeBytes = p[5].toLongOrNull() ?: 0L,
                        dateTakenMs = p[6].toLongOrNull() ?: 0L,
                        deletedAt = p[7].toLongOrNull() ?: 0L,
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
                            e.key, e.origId.toString(), e.name, e.origDir,
                            if (e.isVideo) "1" else "0", e.sizeBytes.toString(),
                            e.dateTakenMs.toString(), e.deletedAt.toString(),
                            "", "",
                        ).joinToString("\t"),
                    )
                    w.write("\n")
                }
            }
            if (index.exists()) index.delete()
            tmp.renameTo(index)
        }
    }

    fun all(): List<TrashEntry> = synchronized(items) { items.sortedByDescending { it.deletedAt } }

    fun size(): Int = synchronized(items) { items.size }

    fun totalBytes(): Long = synchronized(items) { items.sumOf { it.sizeBytes } }

    fun fileOf(entry: TrashEntry): File = File(dir, entry.key)

    /** 把一张原图完整拷进回收站。失败返回 null，调用方不得继续删除。 */
    fun put(shot: Shot): TrashEntry? = runCatching {
        val src = shot.file
        if (!src.isFile) return@runCatching null
        val key = "${shot.id}_${System.currentTimeMillis()}.bin"
        val f = File(dir, key)
        var copied = 0L
        src.inputStream().use { ins ->
            f.outputStream().use { out -> copied = ins.copyTo(out) }
        }
        if (copied < shot.sizeBytes && shot.sizeBytes > 0) {
            f.delete()
            return@runCatching null
        }
        val entry = TrashEntry(
            key = key,
            origId = shot.id,
            name = shot.name.replace('\t', ' '),
            origDir = (shot.file.parentFile?.absolutePath ?: "").replace('\t', ' '),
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

    /** 把刚拷进来的副本退回去。 */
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

    /** 恢复到原目录（原文件名、原修改时间）。同名文件已存在时自动加 (2)。 */
    fun restore(entry: TrashEntry): File? = runCatching {
        val src = File(dir, entry.key)
        if (!src.exists() || src.length() <= 0L) return@runCatching null
        val parent = File(entry.origDir.ifBlank { DesktopDirs.home }).apply { mkdirs() }
        var target = File(parent, entry.name)
        if (target.exists()) {
            val dot = entry.name.lastIndexOf('.')
            val stem = if (dot > 0) entry.name.substring(0, dot) else entry.name
            val ext = if (dot > 0) entry.name.substring(dot) else ""
            var i = 2
            while (target.exists()) {
                target = File(parent, "$stem($i)$ext")
                i++
            }
        }
        src.copyTo(target, overwrite = false)
        if (entry.dateTakenMs > 0) runCatching { target.setLastModified(entry.dateTakenMs) }
        src.delete()
        synchronized(items) { items.removeAll { it.key == entry.key } }
        saveIndex()
        stamp++
        target
    }.getOrNull()

    fun purge(entry: TrashEntry) {
        File(dir, entry.key).delete()
        synchronized(items) { items.removeAll { it.key == entry.key } }
        saveIndex()
        stamp++
    }

    fun purgeAll() {
        synchronized(items) {
            for (e in items) File(dir, e.key).delete()
            items.clear()
        }
        saveIndex()
        stamp++
    }
}

private object DesktopDirs {
    val home: String get() = System.getProperty("user.home") ?: "."
}
