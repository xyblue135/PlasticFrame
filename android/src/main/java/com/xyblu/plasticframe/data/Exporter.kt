package com.xyblu.plasticframe.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

enum class ExportScope { ALL, DONE }

/**
 * 导出 / 还原备份。
 *
 * 导出：把一批照片 / 视频原样打成一个 zip，写到 内部存储/Download/可塑帧/。
 * 只读原文件，不移动、不修改相册里的内容；实况照片按原始 JPEG 整份打包，内嵌视频不丢。
 * zip 根目录另带一个 MANIFEST.json（见 [BackupFormat]）：记录应用版本、签名证书指纹、
 * 导出范围、每张照片在包里的位置和导出时的整理状态，以及待删除 / 完成顺序 / 已看 / 统计 / 设置
 * 这些应用侧整理状态，方便换签名（卸载重装）后靠它把记录读回来。
 *
 * 也可以只导出元数据（[includePhotos] = false）：zip 里只有 MANIFEST.json，不含照片字节，
 * 体积很小；用来备份/查看「哪些照片整理过、哪些还没有」，还原时同样能把记录读回来。
 *
 * 还原：读回同样的 zip，把应用侧状态以「合并」方式写回 AppState，绝不覆盖相册里的照片。
 * 备份里的 ID 先按 MediaStore ID 匹配，对不上时按 entries 里的 文件名+拍摄时间+大小 重新匹配
 * （见 [RestoreResolve]），所以照片换了相册目录或换了设备也有机会接回记录。
 */
object Exporter {

    const val FOLDER = "可塑帧"
    const val RELATIVE_DIR = "Download/可塑帧"
    const val NAME_PREFIX = "可塑帧备份-"
    const val META_PREFIX = "可塑帧元数据-"
    private const val BUF = 64 * 1024
    /** 包里的元数据文件名（小写开头，按规范突出）。读的时候大小写不敏感。 */
    const val MANIFEST_NAME = BackupFormat.FILE_NAME

    data class Progress(val done: Int, val total: Int, val bytes: Long, val current: String)

    data class Result(val uri: Uri, val displayName: String, val entries: Int, val bytes: Long)

    data class Saved(val uri: Uri, val name: String, val sizeBytes: Long, val addedSec: Long)

    /** 一个待打包的源：显示名 + 每次调用返回一份新的输入流。 */
    class Source(val name: String, val open: () -> InputStream?)

    /** 打包时除了字节流还要写进去的元数据文件（纯文本）。 */
    class MetaFile(val name: String, val text: String)

    // ---------- 还原结果 ----------

    data class RestorePreview(
        val manifest: BackupFormat.Manifest,
        val zipEntries: Int,
        val missingIds: Int,
        val missingPending: Int,
        val missingDone: Int,
        val sameCert: Boolean,
        /** entries 里能在本机相册找到对应照片的条数。 */
        val matched: Int = 0,
        /** 其中相册编号变了、靠 文件名+拍摄时间+大小 重新对上的条数。 */
        val rematched: Int = 0,
        /** 其中靠内容指纹（头尾各 64KB 的 SHA-256）对上的条数。 */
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

    /** 压缩包里重名时自动改成 a(2).jpg、a(3).jpg；顺手把路径分隔符换掉。 */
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

    /**
     * 把一批源流写成 zip（照片/视频本来已经压缩过，这里用存储模式，速度快很多）。
     * 传了 [meta] 就先在 zip 根目录写这个文本文件（不压缩、不计入原始字节数）。
     * 每个照片文件写完回调一次进度，读流期间检查取消；返回写入的原始字节总数。
     */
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
                // 已经带目录前缀的规范名（如 photos/a.jpg）直接采用，调用方负责去重；
                // 裸文件名才走 uniqueName 自动改名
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

    /** 提前给每张照片分配 zip 内名字（与 [zip] 的 uniqueName 规则一致），用于写进元数据。 */
    fun planEntryNames(shots: List<Shot>, names: List<String>): List<String> {
        val taken = HashSet<String>()
        val prefix = BackupFormat.PHOTO_DIR + "/"
        return names.map { name ->
            // 只对文件名本身去重（a.jpg → a(2).jpg），目录前缀 photos/ 保留斜杠
            val local = name.substringAfterLast('/').ifEmpty { "file" }
            prefix + uniqueName(local, taken)
        }
    }

    /**
     * 把导出范围、来源信息、状态快照和条目表组装成元数据文本。
     * [photosIncluded] = false 时 entries 只记录关联信息（不带包内路径）。
     */
    fun buildManifest(
        ctx: Context,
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
                appVersion = appVersion(ctx),
                versionCode = versionCode(ctx),
                certSha256 = BackupFormat.currentCert(ctx),
                scope = scope.name,
                exportedAt = exportedAt,
            ),
            state = snap,
            entries = entryPairs.map { (s, file) ->
                BackupFormat.Entry(
                    file = if (photosIncluded) file else "",
                    id = s.id,
                    name = s.name.ifBlank { file.substringAfterLast('/') }.ifBlank { fallbackName(s) },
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

    private fun fallbackName(s: Shot): String =
        if (s.isVideo) "video_${s.id}.mp4" else "photo_${s.id}.jpg"

    private fun appVersion(ctx: Context): String = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    }.getOrNull() ?: ""

    private fun versionCode(ctx: Context): Int = runCatching {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION")
        info.versionCode
    }.getOrNull() ?: 0

    /**
     * 打包并写入系统「下载」目录；中途取消或失败会把半截文件删掉，不留垃圾。
     * [includePhotos] = false 时只写 MANIFEST.json（只导出整理记录，不读取照片字节）。
     */
    suspend fun exportToDownloads(
        ctx: Context,
        state: AppState,
        scope: ExportScope,
        shots: List<Shot>,
        includePhotos: Boolean = true,
        onProgress: (Progress) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        if (shots.isEmpty()) throw IllegalArgumentException("没有可导出的照片")
        val resolver = ctx.contentResolver
        val now = System.currentTimeMillis()
        val name = if (includePhotos) backupName(now) else metaName(now)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("无法在 Download 目录里创建文件")
        try {
            if (!includePhotos) {
                // 只写元数据：每张只读头尾各 64KB 算内容指纹，不打包照片文件
                val prints = HashMap<Long, String>(shots.size * 2)
                shots.forEachIndexed { i, s ->
                    currentCoroutineContext().ensureActive()
                    prints[s.id] = ContentPrint.of(ctx, s.uri, s.sizeBytes)
                    if (i == 0 || (i + 1) % 25 == 0 || i == shots.lastIndex) {
                        onProgress(Progress(i + 1, shots.size, 0L, "内容指纹"))
                    }
                }
                val meta = MetaFile(
                    MANIFEST_NAME,
                    buildManifest(ctx, state, scope, now, shots.map { it to "" }, photosIncluded = false, prints = prints),
                )
                onProgress(Progress(0, shots.size, 0L, "整理记录"))
                val bytes = resolver.openOutputStream(uri)?.use { out ->
                    zip(out, emptyList(), meta)
                } ?: throw IllegalStateException("无法写入导出文件")
                onProgress(Progress(shots.size, shots.size, bytes, MANIFEST_NAME))
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                val size = querySize(resolver, uri)
                return@withContext Result(uri, name, shots.size, if (size > 0) size else bytes)
            }
            val origNames = shots.map { resolveName(resolver, it) }
            val files = planEntryNames(shots, origNames)
            val prints = HashMap<Long, String>(shots.size * 2)
            shots.forEach { s -> currentCoroutineContext().ensureActive(); prints[s.id] = ContentPrint.of(ctx, s.uri, s.sizeBytes) }
            val meta = MetaFile(MANIFEST_NAME, buildManifest(ctx, state, scope, now, shots.zip(files), prints = prints))
            val sources = shots.mapIndexed { i, s ->
                // zip 里实际的条目名就是 files[i]（photos/xxx，已由 planEntryNames 去重）
                Source(files[i]) { resolver.openInputStream(s.uri) }
            }
            val bytes = resolver.openOutputStream(uri)?.use { out ->
                zip(out, sources, meta, onProgress)
            } ?: throw IllegalStateException("无法写入导出文件")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            val size = querySize(resolver, uri)
            Result(uri, name, shots.size, if (size > 0) size else bytes)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    fun backupName(now: Long = System.currentTimeMillis()): String =
        NAME_PREFIX + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date(now)) + ".zip"

    fun metaName(now: Long = System.currentTimeMillis()): String =
        META_PREFIX + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date(now)) + ".zip"

    /** 这个目录里已经导出过的备份（完整备份和只含整理记录的都在内），最新的在前。 */
    fun listSaved(ctx: Context, limit: Int = 20): List<Saved> = runCatching {
        val resolver = ctx.contentResolver
        val base = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val cols = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.SIZE,
            MediaStore.Downloads.DATE_ADDED,
        )
        val out = ArrayList<Saved>()
        resolver.query(
            base,
            cols,
            "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND (${MediaStore.Downloads.DISPLAY_NAME} LIKE ? OR ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?)",
            arrayOf("$RELATIVE_DIR/%", "$NAME_PREFIX%", "$META_PREFIX%"),
            "${MediaStore.Downloads.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                out += Saved(
                    uri = ContentUris.withAppendedId(base, c.getLong(0)),
                    name = c.getString(1) ?: "备份.zip",
                    sizeBytes = c.getLong(2),
                    addedSec = c.getLong(3),
                )
            }
        }
        out
    }.getOrDefault(emptyList())

    // ---------- 还原：读 ----------

    private fun localMedia(ctx: Context): List<LocalMedia> =
        MediaRepo(ctx).load().map { LocalMedia(it.id, it.name, it.dateMs, it.sizeBytes) }

    /**
     * 只读备份里除了照片以外的内容：校验元数据、统计条目、把备份 ID 对到本机照片上。
     * 没有 MANIFEST.json 的老备份（1.3.0 及以前导出的）给出明确提示。
     */
    suspend fun inspect(ctx: Context, uri: Uri): RestorePreview = withContext(Dispatchers.IO) {
        val manifest = readManifest(ctx, uri)
        val shots = MediaRepo(ctx).load()
        val local = shots.map { LocalMedia(it.id, it.name, it.dateMs, it.sizeBytes) }
        val byId = shots.associateBy { it.id }
        val resolved = RestoreResolve.resolve(manifest, local) { lm ->
            byId[lm.id]?.let { ContentPrint.of(ctx, it.uri, it.sizeBytes) }
        }
        val m = resolved.manifest
        val localIds = local.map { it.id }.toHashSet()
        RestorePreview(
            manifest = m,
            // 不再整包扫描数 zip 条目：1GB+ 的备份顺序读一遍要很久，而条目数以元数据为准即可
            //（MANIFEST.json 由本应用写在 zip 最前面，readManifest 找到即停）
            zipEntries = if (m.photosIncluded) m.entries.size else 0,
            missingIds = resolved.missing,
            missingPending = m.state.pendingDelete.count { it !in localIds },
            missingDone = m.state.doneOrder.count { it !in localIds },
            sameCert = BackupFormat.currentCert(ctx).equals(manifest.origin.certSha256, ignoreCase = true),
            matched = resolved.matched,
            rematched = resolved.rematched,
            byPrint = resolved.byPrint,
        )
    }

    private fun readManifest(ctx: Context, uri: Uri): BackupFormat.Manifest {
        val ins = ctx.contentResolver.openInputStream(uri)
            ?: throw BackupFormat.BadBackupException("打不开这个文件")
        ins.use { input ->
            val zin = ZipInputStream(input)
            var count = 0
            while (true) {
                val e = zin.nextEntry ?: break
                if (++count > 100_000) throw BackupFormat.BadBackupException("压缩包里的条目太多")
                val base = e.name.replace('\\', '/').trimStart('/')
                if (base.equals(BackupFormat.FILE_NAME, ignoreCase = true)) {
                    val buf = ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    while (true) {
                        val n = zin.read(chunk)
                        if (n <= 0) break
                        if (buf.size() + n > BackupFormat.MAX_BYTES) {
                            throw BackupFormat.BadBackupException("元数据文件太大，不像正常的备份")
                        }
                        buf.write(chunk, 0, n)
                    }
                    return BackupFormat.decode(buf.toString("UTF-8"))
                }
            }
        }
        throw BackupFormat.BadBackupException("压缩包里没有 ${BackupFormat.FILE_NAME}，不是「可塑帧」的备份，或是旧版本导出的老备份")
    }

    /** 把备份里的整理状态合并回 AppState（不碰相册照片，只改应用侧记录与设置）。 */
    suspend fun restoreState(ctx: Context, state: AppState, uri: Uri, mode: RestoreMode): RestoreReport =
        withContext(Dispatchers.IO) {
            val manifest = readManifest(ctx, uri)
            val shots = MediaRepo(ctx).load()
            val local = shots.map { LocalMedia(it.id, it.name, it.dateMs, it.sizeBytes) }
            val byId = shots.associateBy { it.id }
            val resolved = RestoreResolve.resolve(manifest, local) { lm ->
                byId[lm.id]?.let { ContentPrint.of(ctx, it.uri, it.sizeBytes) }
            }
            val localIds = local.map { it.id }.toHashSet()
            val report = state.applyRestore(resolved.manifest, mode) { it in localIds }
            state.rebuild()
            state.flushAll()
            report.copy(entries = manifest.entries.size, missingIds = resolved.missing)
        }

    /** 外部存储 + 能打开 zip 的 uri 直接当备份读。 */
    fun looksLikeBackupName(name: String): Boolean =
        name.lowercase(Locale.ROOT).let { it.endsWith(".zip") }

    private fun resolveName(resolver: ContentResolver, shot: Shot): String {
        if (shot.name.isNotBlank()) return shot.name
        return runCatching {
            resolver.query(
                shot.uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull() ?: fallbackName(shot)
    }

    private fun querySize(resolver: ContentResolver, uri: Uri): Long = runCatching {
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        } ?: 0L
    }.getOrDefault(0L)
}

/** 还原方式：合并保留本地已有的新记录（推荐）；替换为备份里的样子。 */
enum class RestoreMode { MERGE, REPLACE }
