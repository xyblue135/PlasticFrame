package com.xyblu.plasticframe.data

import com.xyblu.plasticframe.desktop.DesktopCtx
import java.io.File
import java.util.Locale

/**
 * 电脑版相册：扫描用户选的文件夹（递归），维护一份 `media_index.tsv`：
 *
 *   id → 路径、文件名、大小、修改时间…
 *
 * 为什么不能直接用「路径」当编号：用户把整个相册文件夹改名/挪盘/从 D 盘移到 E 盘时路径全变了。
 * 所以每次扫描先按路径认领老编号；路径对不上的文件，再按「文件名 + 大小（+ 修改时间）」到
 * 还没认领的老编号里找——找到就沿用同一个 id，整理记录（已看 / 已完成 / 待删除）自然跟着照片走。
 * 只有真正新出现的文件才分配新 id。这份 index 同时让「在 我的 → 照片文件夹 里换一个目录」也能接上记录。
 */
class MediaRepo(private val dataDir: File) {

    companion object {
        val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "tif", "tiff", "heic", "heif", "avif")
        val VIDEO_EXTS = setOf("mp4", "mov", "m4v", "mkv", "avi", "webm", "3gp", "wmv", "flv")
    }

    data class Row(
        val id: Long,
        val path: String,
        val name: String,
        val dateMs: Long,
        val sizeBytes: Long,
        val isVideo: Boolean,
        val bucket: String,
    )

    private val indexFile = File(dataDir, "media_index.tsv")

    fun loadIndex(): MutableList<Row> {
        val out = ArrayList<Row>()
        if (!indexFile.exists()) return out
        runCatching {
            indexFile.forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val p = line.split('\t')
                if (p.size >= 7) {
                    val id = p[0].toLongOrNull() ?: return@forEachLine
                    val date = p[3].toLongOrNull() ?: 0L
                    val size = p[4].toLongOrNull() ?: 0L
                    out += Row(id, p[1], p[2], date, size, p[5] == "1", p[6])
                }
            }
        }
        return out
    }

    private fun saveIndex(rows: List<Row>) {
        runCatching {
            indexFile.parentFile?.mkdirs()
            val tmp = File(indexFile.absolutePath + ".tmp")
            tmp.bufferedWriter().use { w ->
                for (r in rows) {
                    w.write(
                        listOf(
                            r.id.toString(),
                            r.path.replace('\t', ' ').replace('\n', ' '),
                            r.name.replace('\t', ' ').replace('\n', ' '),
                            r.dateMs.toString(),
                            r.sizeBytes.toString(),
                            if (r.isVideo) "1" else "0",
                            r.bucket.replace('\t', ' ').replace('\n', ' '),
                        ).joinToString("\t"),
                    )
                    w.write("\n")
                }
            }
            if (indexFile.exists()) indexFile.delete()
            tmp.renameTo(indexFile)
        }
    }

    /** 扫描 roots（递归），返回当前存在的照片和视频，按拍摄/修改时间从新到旧。 */
    fun scan(roots: List<File>): List<Shot> {
        val old = loadIndex()
        val oldByPath = HashMap<String, Row>(old.size * 2)
        for (r in old) oldByPath[pathKey(r.path)] = r

        // 还没被路径认领的老记录，按 (文件名, 大小) 建池，供「换了位置」时找回 id
        val relocatePool = HashMap<String, ArrayDeque<Row>>()
        val oldPaths = old.map { pathKey(it.path) }.toHashSet()
        val pathMatchedOld = HashSet<String>()

        val rootPaths = roots.map { pathKey(it.absolutePath) }
        val files = ArrayList<File>(1024)
        for (root in roots) {
            if (!root.isDirectory) continue
            collect(root, files)
        }

        val matchedOldIds = HashSet<Long>()
        val pending = ArrayList<Triple<File, String, Boolean>>(files.size)
        // 先把按路径直接命中的认领掉
        val needRelocate = ArrayList<Triple<File, String, Boolean>>()
        for (f in files) {
            val key = pathKey(f.absolutePath)
            if (oldPaths.contains(key)) {
                pathMatchedOld.add(key)
            } else {
                needRelocate.add(Triple(f, key, isVideo(f)))
            }
        }
        for (r in old) {
            if (!pathMatchedOld.contains(pathKey(r.path))) {
                relocatePool.getOrPut(relocateKey(r.name, r.sizeBytes)) { ArrayDeque() }.add(r)
            }
        }

        var nextId = (old.maxOfOrNull { it.id } ?: 0L) + 1L
        val now = System.currentTimeMillis()
        val shots = ArrayList<Shot>(files.size)

        fun makeShot(f: File, id: Long, isVideo: Boolean, bucket: String): Shot {
            val date = f.lastModified().let { if (it > 0) it else now }
            return Shot(
                id = id,
                file = f,
                isVideo = isVideo,
                dateMs = date,
                bucketName = bucket,
                durationMs = 0L,
                sizeBytes = f.length(),
                name = f.name,
            )
        }

        // 路径命中：沿用 id
        for (f in files) {
            val key = pathKey(f.absolutePath)
            val hit = oldByPath[key] ?: continue
            val shot = makeShot(f, hit.id, isVideo(f), f.parentFile?.name ?: "照片")
            shots.add(shot)
            matchedOldIds.add(hit.id)
        }
        // 路径没命中：按 文件名+大小 从老记录里找（优先修改时间也一致的）；找不到就发新编号
        for ((f, _) in needRelocate) {
            val key = relocateKey(f.name, f.length())
            val pool = relocatePool[key]
            val lm = f.lastModified()
            var pick: Row? = null
            if (pool != null) {
                for (cand in pool) {
                    if (cand.id in matchedOldIds) continue
                    if (cand.dateMs == lm) {
                        pick = cand
                        break
                    }
                    if (pick == null) pick = cand
                }
            }
            if (pick != null) {
                pool?.remove(pick)
                matchedOldIds.add(pick.id)
                shots.add(makeShot(f, pick.id, pick.isVideo, f.parentFile?.name ?: pick.bucket))
            } else {
                val id = nextId++
                matchedOldIds.add(id)
                shots.add(makeShot(f, id, isVideo(f), f.parentFile?.name ?: "照片"))
            }
        }

        shots.sortByDescending { it.dateMs }

        // 写回 index：当前照片 + 暂时离线（路径仍在新 roots 下，或文件还在）的老记录
        val rows = ArrayList<Row>(shots.size + 32)
        for (s in shots) {
            rows.add(Row(s.id, s.file.absolutePath, s.name, s.dateMs, s.sizeBytes, s.isVideo, s.bucketName))
        }
        val currentKeys = shots.map { pathKey(it.file.absolutePath) }.toHashSet()
        val currentIds = shots.map { it.id }.toHashSet()
        for (r in old) {
            if (r.id in currentIds) continue
            val k = pathKey(r.path)
            if (k in currentKeys) continue
            val underRoot = rootPaths.any { k == it || k.startsWith(it.trimEnd('\\', '/') + File.separator) }
            if (underRoot || File(r.path).exists()) rows.add(r)
        }
        saveIndex(rows)
        return shots
    }

    private fun collect(dir: File, out: MutableList<File>) {
        val list = runCatching { dir.listFiles() }.getOrNull() ?: return
        val abs = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
        // 不把应用自己的数据目录/备份目录当成相册
        if (pathKey(abs).startsWith(pathKey(DesktopCtx.dataDir.absolutePath) + File.separator)) return
        if (pathKey(abs).startsWith(pathKey(DesktopCtx.backupDir.absolutePath) + File.separator)) return
        for (f in list) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                collect(f, out)
            } else if (f.isFile) {
                val ext = f.extension.lowercase(Locale.ROOT)
                if (ext in IMAGE_EXTS || ext in VIDEO_EXTS) out.add(f)
            }
        }
    }

    private fun isVideo(f: File): Boolean = f.extension.lowercase(Locale.ROOT) in VIDEO_EXTS

    private fun pathKey(p: String): String = p.lowercase(Locale.ROOT)

    private fun relocateKey(name: String, size: Long): String = name.lowercase(Locale.ROOT) + "\u0000" + size
}
