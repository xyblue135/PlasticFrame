package com.xyblu.plasticframe.data

import com.xyblu.plasticframe.desktop.DesktopCtx
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 实况照片（Motion Photo）：JPEG 尾部拼了一段 MP4，文件头 XMP 里记着视频长度。
 * 与手机版同一套解析（[MotionXmp]）；要播的时候把内嵌 MP4 抽到缓存目录交给系统播放器。
 */
object LivePhoto {

    private const val HEAD_BYTES = 256 * 1024
    private const val MAX_CACHE_FILES = 24
    internal val NONE = LiveClip(0, 0)
    private val MP4_BOXES = setOf("ftyp", "moov", "mdat", "free", "wide", "styp", "skip")

    private val cache = HashMap<Long, LiveClip>()

    /** 已经查过的结果（含「不是实况」），给界面同步读。 */
    fun cached(shot: Shot): LiveClip? = synchronized(cache) { cache[shot.id] }?.takeIf { it.isLive }

    suspend fun detect(shot: Shot): LiveClip? = withContext(Dispatchers.IO) {
        if (shot.isVideo || shot.sizeBytes < 1024) return@withContext null
        synchronized(cache) { cache[shot.id] }?.let { return@withContext it.takeIf { c -> c.isLive } }
        val clip = runCatching {
            val head = readHead(shot.file, HEAD_BYTES) ?: return@runCatching NONE
            val parsed = MotionXmp.parseHead(head, shot.sizeBytes) ?: return@runCatching NONE
            if (!looksLikeMp4(shot.file, parsed)) return@runCatching NONE
            parsed
        }.getOrDefault(NONE)
        synchronized(cache) { cache[shot.id] = clip }
        clip.takeIf { it.isLive }
    }

    private fun readHead(file: File, max: Int): ByteArray? = runCatching {
        file.inputStream().use { ins ->
            val buf = ByteArray(max)
            var off = 0
            while (off < max) {
                val n = ins.read(buf, off, max - off)
                if (n <= 0) break
                off += n
            }
            if (off == 0) null else buf.copyOf(off)
        }
    }.getOrNull()

    private fun looksLikeMp4(file: File, clip: LiveClip): Boolean = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(clip.offset)
            val h = ByteArray(12)
            val n = raf.read(h)
            if (n < 8) return@use false
            String(h, 4, 4, Charsets.ISO_8859_1) in MP4_BOXES
        }
    }.getOrDefault(false)

    /** 把内嵌的视频抽到 cacheDir/live/，交给系统默认播放器；同一张图只抽一次。 */
    suspend fun extract(shot: Shot, clip: LiveClip): File? = withContext(Dispatchers.IO) {
        if (!clip.isLive) return@withContext null
        val dir = File(DesktopCtx.cacheDir, "live").apply { mkdirs() }
        val out = File(dir, "${shot.id}_${shot.sizeBytes}.mp4")
        if (out.isFile && out.length() == clip.length) return@withContext out
        runCatching {
            RandomAccessFile(shot.file, "r").use { raf ->
                raf.seek(clip.offset)
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var left = clip.length
                    while (left > 0) {
                        val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n <= 0) break
                        os.write(buf, 0, n)
                        left -= n
                    }
                    if (left != 0L) error("实况视频不完整")
                }
            }
            prune(dir)
            out
        }.onFailure { runCatching { out.delete() } }.getOrNull()
    }

    private fun prune(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        if (files.size <= MAX_CACHE_FILES) return
        files.drop(MAX_CACHE_FILES).forEach { runCatching { it.delete() } }
    }
}
