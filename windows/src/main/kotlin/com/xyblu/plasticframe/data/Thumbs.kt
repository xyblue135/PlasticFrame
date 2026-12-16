package com.xyblu.plasticframe.data

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface

/**
 * 电脑版缩略图 / 预览图加载 + 内存缓存 + 感知哈希，全部本机解码（Skia，支持 jpg/png/webp/gif 等）。
 * 与手机版 [Thumbs] 职责一致，只是 Bitmap 换成 Compose 的 ImageBitmap。
 */
object Thumbs {

    private val cache = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > 160
    }

    fun cached(id: Long, px: Int): ImageBitmap? = synchronized(cache) { cache[key(id, px)] }

    private fun key(id: Long, px: Int): String = "$id@$px"

    private fun put(key: String, bmp: ImageBitmap) {
        synchronized(cache) { cache[key] = bmp }
    }

    /** 直接按文件缓存（回收站里的副本用）。 */
    fun loadFile(file: File, px: Int): ImageBitmap? {
        val key = "file:${file.absolutePath}:${file.lastModified()}:$px"
        synchronized(cache) { cache[key] }?.let { return it }
        val bmp = runCatching { decodeScaled(file, px) }.getOrNull() ?: return null
        put(key, bmp)
        return bmp
    }

    fun load(shot: Shot, px: Int): ImageBitmap? {
        cached(shot.id, px)?.let { return it }
        val bmp = runCatching { decodeScaled(shot.file, px) }.getOrNull() ?: return null
        put(key(shot.id, px), bmp)
        return bmp
    }

    /** 把图片字节解码并缩到长边不超过 px（不放大），转成 Compose ImageBitmap。 */
    fun decodeScaled(file: File, px: Int): ImageBitmap? {
        if (!file.isFile || file.length() <= 0L) return null
        val bytes = file.readBytes()
        return decodeScaled(bytes, px)
    }

    fun decodeScaled(bytes: ByteArray, px: Int): ImageBitmap? {
        val img = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return null
        val w = img.width
        val h = img.height
        if (w <= 0 || h <= 0) return null
        val long = max(w, h)
        val scale = if (px > 0 && long > px) px.toFloat() / long else 1f
        val tw = max(1, (w * scale).roundToInt())
        val th = max(1, (h * scale).roundToInt())
        if (tw == w && th == h) return runCatching { img.toComposeImageBitmap() }.getOrNull()
        return runCatching {
            val surface = Surface.makeRasterN32Premul(tw, th)
            val canvas = surface.canvas
            canvas.scale(tw.toFloat() / w, th.toFloat() / h)
            canvas.drawImage(img, 0f, 0f)
            surface.makeImageSnapshot().toComposeImageBitmap()
        }.getOrNull()
    }

    fun sampleSize(w: Int, h: Int, target: Int): Int {
        if (w <= 0 || h <= 0 || target <= 0) return 1
        var s = 1
        while (max(w, h) / (s * 2) >= target) s *= 2
        return s
    }

    /** 9×8 灰度 dHash（和手机版同一个算法，备份/相似分组结果口径一致）。 */
    fun hash(shot: Shot): Long? {
        val bmp = load(shot, 64) ?: return null
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        runCatching { bmp.readPixels(pixels) }.getOrNull() ?: return null
        val gray = IntArray(DHashes.W * DHashes.H)
        for (y in 0 until DHashes.H) {
            val sy = (y * (h - 1) / (DHashes.H - 1)).coerceIn(0, h - 1)
            for (x in 0 until DHashes.W) {
                val sx = (x * (w - 1) / (DHashes.W - 1)).coerceIn(0, w - 1)
                val c = pixels[sy * w + sx]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                gray[y * DHashes.W + x] = (r * 299 + g * 587 + b * 114) / 1000
            }
        }
        if (DHashes.isFlat(gray)) return null
        return DHashes.fromGrays(gray)
    }
}
