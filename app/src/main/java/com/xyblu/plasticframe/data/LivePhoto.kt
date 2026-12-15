package com.xyblu.plasticframe.data

import android.content.Context
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/**
 * 实况照片（Motion Photo）：一张 JPEG/HEIC 尾部拼了一段 MP4，文件头部 XMP 里记着这段视频有多长。
 * 这里只做两件事：读文件头交给 [MotionXmp] 解析；要播的时候才把那段 MP4 抽到应用缓存里交给播放器。
 */
object LivePhoto {

    private const val HEAD_BYTES = 256 * 1024
    private const val MAX_CACHE_FILES = 24
    internal val NONE = LiveClip(0, 0)

    private val cache = object : LruCache<Long, LiveClip>(512) {}

    private val MP4_BOXES = setOf("ftyp", "moov", "mdat", "free", "wide", "styp", "skip")

    /** 已经查过的结果（含「不是实况」），给界面同步读。 */
    fun cached(shot: Shot): LiveClip? = cache.get(shot.id)?.takeIf { it.isLive }

    /** 查一张图是不是实况；结果按 id 记住。不是实况或读不了都返回 null。 */
    suspend fun detect(ctx: Context, shot: Shot): LiveClip? = withContext(Dispatchers.IO) {
        if (shot.isVideo || shot.sizeBytes < 1024) return@withContext null
        val hit = cache.get(shot.id)
        if (hit != null) return@withContext hit.takeIf { it.isLive }
        val clip = runCatching {
            val head = readHead(ctx, shot.uri, HEAD_BYTES) ?: return@runCatching NONE
            val parsed = MotionXmp.parseHead(head, shot.sizeBytes) ?: return@runCatching NONE
            if (!looksLikeMp4(ctx, shot.uri, parsed)) return@runCatching NONE
            parsed
        }.getOrDefault(NONE)
        cache.put(shot.id, clip)
        clip.takeIf { it.isLive }
    }

    private fun readHead(ctx: Context, uri: Uri, max: Int): ByteArray? {
        return ctx.contentResolver.openInputStream(uri)?.use { ins ->
            val buf = ByteArray(max)
            var off = 0
            while (off < max) {
                val n = ins.read(buf, off, max - off)
                if (n <= 0) break
                off += n
            }
            if (off == 0) null else buf.copyOf(off)
        }
    }

    /** 偏移处得真的像个 MP4 盒子（第 4~7 字节是 ftyp/moov/...），不然就别当实况。 */
    private fun looksLikeMp4(ctx: Context, uri: Uri, clip: LiveClip): Boolean {
        return ctx.contentResolver.openInputStream(uri)?.use { ins ->
            if (!skipFully(ins, clip.offset)) return@use false
            val h = ByteArray(12)
            var off = 0
            while (off < h.size) {
                val n = ins.read(h, off, h.size - off)
                if (n <= 0) break
                off += n
            }
            if (off < 8) return@use false
            String(h, 4, 4, Charsets.ISO_8859_1) in MP4_BOXES
        } ?: false
    }

    /** 把内嵌的视频抽到 `cacheDir/live/`，供 VideoView 播放；同一张图只抽一次。 */
    suspend fun extract(ctx: Context, shot: Shot, clip: LiveClip): File? = withContext(Dispatchers.IO) {
        if (!clip.isLive) return@withContext null
        val dir = File(ctx.cacheDir, "live").apply { mkdirs() }
        val out = File(dir, "${shot.id}_${shot.sizeBytes}.mp4")
        if (out.isFile && out.length() == clip.length) return@withContext out
        runCatching {
            ctx.contentResolver.openInputStream(shot.uri)?.use { ins ->
                if (!skipFully(ins, clip.offset)) error("读不到实况视频起点")
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var left = clip.length
                    while (left > 0) {
                        val n = ins.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n <= 0) break
                        os.write(buf, 0, n)
                        left -= n
                    }
                    if (left != 0L) error("实况视频不完整")
                }
            } ?: error("打不开照片")
            prune(dir)
            out
        }.onFailure { runCatching { out.delete() } }.getOrNull()
    }

    private fun skipFully(ins: InputStream, n: Long): Boolean {
        var left = n
        val buf = ByteArray(16 * 1024)
        while (left > 0) {
            val skip = ins.skip(left)
            if (skip > 0) {
                left -= skip
                continue
            }
            // skip 可能返回 0，改成读掉
            val r = ins.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r <= 0) return false
            left -= r
        }
        return true
    }

    private fun prune(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        if (files.size <= MAX_CACHE_FILES) return
        files.drop(MAX_CACHE_FILES).forEach { runCatching { it.delete() } }
    }
}
