package com.xyblu.plasticframe.data

import com.xyblu.plasticframe.desktop.DesktopCtx
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

enum class ExportScope { ALL, DONE }

/**
 * 电脑版导出 / 还原备份，zip 格式与手机版完全互通：
 *  - 完整备份：MANIFEST.json + photos/ 原文件；
 *  - 仅元数据：只有 MANIFEST.json（不含照片字节），逐张记录文件名/时间/大小/整理状态。
 * 备份文件写到 下载/可塑帧/。还原只读 MANIFEST.json 并用 [RestoreResolve] 把记录对回本机照片，
 * 不改动任何照片文件。
 */
object Exporter {

    const val FOLDER = "可塑帧"
    const val SAVE_LABEL = "下载/可塑帧"
    const val NAME_PREFIX = "可塑帧备份-"
    const val META_PREFIX = "可塑帧元数据-"
    const val MANIFEST_NAME = BackupFormat.FILE_NAME
    private const val BUF = 64 * 1024

    data class Progress(val done: Int, val total: Int, val bytes: Long, val current: String)

    data class Result(val file: File, val displayName: String, val entries: Int, val bytes: Long)

    data class Saved(val file: File, val name: String, val sizeBytes: Long, val addedSec: Long)

    class Source(val name: String, val open: () -> InputStream?)
    class MetaFile(val name: String, val text: String)

    data class RestorePreview(
        val manifest: BackupFormat.Manifest,
        val zipEntries: Int,
        val missingIds: Int,
        val missingPending: Int,
        val missingDone: Int,
        val sameCert: Boolean,
        val matched: Int = 0,
        val rematched: Int = 0,
        val byPrint: Int = 0,
    ) {
        val metadataOnly: Boolean get() = !manifest.photosIncluded
    }

    data class RestoreReport(
        val mode: String,
        val pendingAdded: Int,
        val pendingDropped: Int,
        val doneAdded: Int,
        val doneDropped: Int,
        val doneUpdated: Int,
        val seenAdded: Int,
        val statsUpdated: Int,
        val settingsApplied: Boolean,
        val entries: Int,
        val missingIds: Int,
    )

    // ---------- 打包 ----------

    fun uniqueName(raw: String, taken: MutableSet<String>): String {
        val base = raw.trim().ifEmpty { "file" }.replace('/', '_').replace('\\', '_')
        if (taken.add(base)) return base
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        val ext = if (dot > 0) base.substring(dot) else ""
        var i = 2
        while (true) {
            val cand = "$stem($i)$ext"
            if (taken.add(cand)) return cand
            i++
        }
    }

    suspend fun zip(
        out: OutputStream,
        sources: List<Source>,
        meta: MetaFile? = null,
        onProgress: (Progress) -> Unit = {},
    ): Long {
        var bytes = 0L
        val buf = ByteArray(BUF)
        val taken = HashSet<String>()
        val zos = ZipOutputStream(BufferedOutputStream(out, BUF))
        zos.setLevel(Deflater.NO_COMPRESSION)
        zos.use { z ->
            if (meta != null) {
                z.putNextEntry(ZipEntry(meta.name))
                z.write(meta.text.toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
            sources.forEachIndexed { idx, src ->
                currentCoroutineContext().ensureActive()
                val name = if (src.name.contains('/')) src.name else uniqueName(src.name, taken)
                z.putNextEntry(ZipEntry(name))
                src.open()?.use { ins ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = ins.read(buf)
                        if (n <= 0) break
                        z.write(buf, 0, n)
                        bytes += n
                    }
                }
                z.closeEntry()
                onProgress(Progress(idx + 1, sources.size, bytes, name))
            }
        }
        return bytes
    }

    fun planEntryNames(names: List<String>): List<String> {
        val taken = HashSet<String>()
        val prefix = BackupFormat.PHOTO_DIR + "/"
        return names.map { name ->
            val local = name.substringAfterLast('/').ifEmpty { "file" }
            prefix + uniqueName(local, taken)
        }
    }

    fun buildManifest(
        state: AppState,
        scope: ExportScope,
        exportedAt: Long,
        entryPairs: List<Pair<Shot, String>>,
        photosIncluded: Boolean = true,
        prints: Map<Long, String> = emptyMap(),
    ): String {
        val snap = state.snapshot()
        val m = BackupFormat.Manifest(
            format = BackupFormat.FORMAT,
            formatVersion = BackupFormat.FORMAT_VERSION,
            origin = BackupFormat.Origin(
                appVersion = DesktopCtx.VERSION + "-desktop",
                versionCode = 10000 + DesktopCtx.VERSION.substringAfterLast('.').toIntOrNull().let { it ?: 0 },
                certSha256 = BackupFormat.currentCert(),
                scope = scope.name,
                exportedAt = exportedAt,
            ),
            state = snap,
            entries = entryPairs.map { (s, file) ->
                BackupFormat.Entry(
                    file = if (photosIncluded) file else "",
                    id = s.id,
                    name = s.name,
                    isVideo = s.isVideo,
                    dateMs = s.dateMs,
                    bucket = s.bucketName,
                    sizeBytes = s.sizeBytes,
                    print = prints[s.id].orEmpty(),
                )
            },
            photosIncluded = photosIncluded,
        )
        return BackupFormat.encode(m)
    }

    fun backupName(now: Long = System.currentTimeMillis()): String =
        NAME_PREFIX + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date(now)) + ".zip"

    fun metaName(now: Long = System.currentTimeMillis()): String =
        META_PREFIX + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date(now)) + ".zip"

    /**
     * 导出备份到 下载/可塑帧/；失败或取消会删掉半截文件。
     * [includePhotos] = false 时只写 MANIFEST.json，不读取照片字节。
     */
    suspend fun exportTo(
        state: AppState,
        scope: ExportScope,
        shots: List<Shot>,
        includePhotos: Boolean = true,
        onProgress: (Progress) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        if (shots.isEmpty()) throw IllegalArgumentException("没有可导出的照片")
        val dir = DesktopCtx.backupDir.apply { mkdirs() }
        val now = System.currentTimeMillis()
        val wanted = if (includePhotos) backupName(now) else metaName(now)
        val target = uniqueZipFile(dir, wanted)
        val tmp = File(dir, ".${target.name}.part")
        try {
            if (!includePhotos) {
                val prints = HashMap<Long, String>(shots.size * 2)
                shots.forEachIndexed { i, s ->
                    currentCoroutineContext().ensureActive()
                    prints[s.id] = ContentPrint.of(s.file)
                    if (i == 0 || (i + 1) % 25 == 0 || i == shots.lastIndex) {
                        onProgress(Progress(i + 1, shots.size, 0L, "内容指纹"))
                    }
                }
                val meta = MetaFile(
                    MANIFEST_NAME,
                    buildManifest(state, scope, now, shots.map { it to "" }, photosIncluded = false, prints = prints),
                )
                onProgress(Progress(0, shots.size, 0L, "整理记录"))
                val bytes = tmp.outputStream().use { out -> zip(out, emptyList(), meta) }
                onProgress(Progress(shots.size, shots.size, bytes, MANIFEST_NAME))
                finish(tmp, target)
                return@withContext Result(target, target.name, shots.size, target.length())
            }
            val files = planEntryNames(shots.map { it.name })
            val prints = HashMap<Long, String>(shots.size * 2)
            shots.forEach { s -> currentCoroutineContext().ensureActive(); prints[s.id] = ContentPrint.of(s.file) }
            val meta = MetaFile(MANIFEST_NAME, buildManifest(state, scope, now, shots.zip(files), prints = prints))
            val sources = shots.mapIndexed { i, s ->
                Source(files[i]) { runCatching { s.file.inputStream() }.getOrNull() }
            }
            val bytes = tmp.outputStream().use { out -> zip(out, sources, meta, onProgress) }
            finish(tmp, target)
            Result(target, target.name, shots.size, if (target.length() > 0) target.length() else bytes)
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            runCatching { target.delete() }
            throw t
        }
    }

    private fun finish(tmp: File, target: File) {
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun uniqueZipFile(dir: File, wanted: String): File {
        var f = File(dir, wanted)
        if (!f.exists()) return f
        val dot = wanted.lastIndexOf('.')
        val stem = if (dot > 0) wanted.substring(0, dot) else wanted
        val ext = if (dot > 0) wanted.substring(dot) else ""
        var i = 2
        while (true) {
            f = File(dir, "$stem($i)$ext")
            if (!f.exists()) return f
            i++
        }
    }

    /** 下载/可塑帧 里已经导出过的备份（完整备份和仅元数据都在内），最新的在前。 */
    fun listSaved(limit: Int = 30): List<Saved> {
        val dir = DesktopCtx.backupDir
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return emptyList()
        return files.filter {
            it.isFile && it.name.endsWith(".zip", ignoreCase = true) &&
                (it.name.startsWith(NAME_PREFIX) || it.name.startsWith(META_PREFIX))
        }.sortedByDescending { it.lastModified() }
            .take(limit)
            .map { Saved(it, it.name, it.length(), it.lastModified() / 1000) }
    }

    // ---------- 还原 ----------

    private fun localMedia(state: AppState): List<LocalMedia> =
        state.shots.map { LocalMedia(it.id, it.name, it.dateMs, it.sizeBytes) }

    suspend fun inspect(state: AppState, file: File): RestorePreview = withContext(Dispatchers.IO) {
        val manifest = readManifest(file)
        val byId = state.shots.associateBy { it.id }
        val resolved = RestoreResolve.resolve(manifest, localMedia(state)) { lm ->
            byId[lm.id]?.let { ContentPrint.of(it.file) }
        }
        val m = resolved.manifest
        val localIds = state.shots.map { it.id }.toHashSet()
        RestorePreview(
            manifest = m,
            zipEntries = if (m.photosIncluded) m.entries.size else 0,
            missingIds = resolved.missing,
            missingPending = m.state.pendingDelete.count { it !in localIds },
            missingDone = m.state.doneOrder.count { it !in localIds },
            sameCert = BackupFormat.currentCert().equals(manifest.origin.certSha256, ignoreCase = true),
            matched = resolved.matched,
            rematched = resolved.rematched,
            byPrint = resolved.byPrint,
        )
    }

    fun readManifest(file: File): BackupFormat.Manifest {
        if (!file.isFile) throw BackupFormat.BadBackupException("打不开这个文件")
        try {
            ZipFile(file).use { zf ->
                val entry = zf.entries().asSequence()
                    .firstOrNull { BackupFormat.safeEntryName(it.name)?.equals(BackupFormat.FILE_NAME, ignoreCase = true) == true }
                    ?: throw BackupFormat.BadBackupException("压缩包里没有 ${BackupFormat.FILE_NAME}，不是「可塑帧」的备份，或是旧版本导出的老备份")
                val buf = ByteArrayOutputStream()
                zf.getInputStream(entry).use { ins ->
                    val chunk = ByteArray(8192)
                    while (true) {
                        val n = ins.read(chunk)
                        if (n <= 0) break
                        if (buf.size() + n > BackupFormat.MAX_BYTES) {
                            throw BackupFormat.BadBackupException("元数据文件太大，不像正常的备份")
                        }
                        buf.write(chunk, 0, n)
                    }
                }
                return BackupFormat.decode(buf.toString("UTF-8"))
            }
        } catch (e: BackupFormat.BadBackupException) {
            throw e
        } catch (e: java.util.zip.ZipException) {
            throw BackupFormat.BadBackupException("这个文件不是 zip 压缩包，读不了")
        }
    }

    suspend fun restoreState(state: AppState, file: File, mode: RestoreMode): RestoreReport =
        withContext(Dispatchers.IO) {
            val manifest = readManifest(file)
            val local = localMedia(state)
            val byId = state.shots.associateBy { it.id }
            val resolved = RestoreResolve.resolve(manifest, local) { lm ->
                byId[lm.id]?.let { ContentPrint.of(it.file) }
            }
            val localIds = local.map { it.id }.toHashSet()
            val report = state.applyRestore(resolved.manifest, mode) { it in localIds }
            state.rebuild()
            state.flushAll()
            report.copy(entries = manifest.entries.size, missingIds = resolved.missing)
        }
}

/** 还原方式：合并保留本地已有的新记录（推荐）；替换为备份里的样子。 */
enum class RestoreMode { MERGE, REPLACE }
