package com.xyblu.plasticframe.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/** 缩略图 / 预览图加载 + 内存缓存 + 感知哈希。全都本地解码。 */
object Thumbs {

    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun key(id: Long, px: Int): String = "$id@$px"

    fun cached(id: Long, px: Int): Bitmap? = cache.get(key(id, px))

    suspend fun load(ctx: Context, shot: Shot, px: Int): Bitmap? = withContext(Dispatchers.IO) {
        cache.get(key(shot.id, px))?.let { return@withContext it }
        val bmp = runCatching {
            if (shot.isVideo) {
                ctx.contentResolver.loadThumbnail(shot.uri, Size(px, px), null)
            } else {
                loadImage(ctx, shot, px)
            }
        }.getOrNull()
        if (bmp != null) cache.put(key(shot.id, px), bmp)
        bmp
    }

    private fun loadImage(ctx: Context, shot: Shot, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(shot.uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val sample = sampleSize(bounds.outWidth, bounds.outHeight, px)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return ctx.contentResolver.openInputStream(shot.uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }

    fun sampleSize(w: Int, h: Int, target: Int): Int {
        if (w <= 0 || h <= 0 || target <= 0) return 1
        var s = 1
        while (max(w, h) / (s * 2) >= target) s *= 2
        return s
    }

    /** 9×8 灰度 dHash。 */
    suspend fun hash(ctx: Context, shot: Shot): Long? = withContext(Dispatchers.IO) {
        val src = runCatching {
            ctx.contentResolver.loadThumbnail(shot.uri, Size(64, 64), null)
        }.getOrNull() ?: return@withContext null
        val small = Bitmap.createScaledBitmap(src, DHashes.W, DHashes.H, true)
        val pixels = IntArray(DHashes.W * DHashes.H)
        small.getPixels(pixels, 0, DHashes.W, 0, 0, DHashes.W, DHashes.H)
        val gray = IntArray(pixels.size) { i ->
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            (r * 299 + g * 587 + b * 114) / 1000
        }
        if (small !== src) small.recycle()
        src.recycle()
        // 纯色 / 低信息量的图不参与比对，避免把无关截图凑成一组
        if (DHashes.isFlat(gray)) null else DHashes.fromGrays(gray)
    }
}
