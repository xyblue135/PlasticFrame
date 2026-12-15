package com.xyblu.plasticframe.data

import com.xyblu.plasticframe.desktop.DesktopCtx
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface

/**
 * 生成更小的副本，原件一律保留、不覆盖、不删除。
 * 输出到 图片/Pictures/可塑帧/。
 */
object Compressor {

    data class Result(val file: File, val origBytes: Long, val newBytes: Long)

    const val FOLDER = "可塑帧"

    suspend fun compress(
        shot: Shot,
        maxEdge: Int,
        quality: Int = 82,
    ): Result? = withContext(Dispatchers.IO) {
        runCatching {
            if (shot.isVideo) return@runCatching null
            val img = Image.makeFromEncoded(shot.file.readBytes())
            val w = img.width
            val h = img.height
            if (w <= 0 || h <= 0) return@runCatching null
            val long = max(w, h)
            val scale = if (long > maxEdge) maxEdge.toFloat() / long else 1f
            val tw = max(1, (w * scale).roundToInt())
            val th = max(1, (h * scale).roundToInt())
            val surface = Surface.makeRasterN32Premul(tw, th)
            val canvas = surface.canvas
            canvas.scale(tw.toFloat() / w, th.toFloat() / h)
            canvas.drawImage(img, 0f, 0f)
            val snap = surface.makeImageSnapshot()
            val data = snap.encodeToData(EncodedImageFormat.JPEG, quality) ?: return@runCatching null
            val dir = File(DesktopCtx.picturesDir, FOLDER).apply { mkdirs() }
            val out = File(dir, "plasticframe_${shot.id}_$maxEdge.jpg")
            out.writeBytes(data.bytes)
            if (out.length() <= 0L) return@runCatching null
            Result(out, shot.sizeBytes, out.length())
        }.getOrNull()
    }
}
