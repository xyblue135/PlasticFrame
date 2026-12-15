package com.xyblu.plasticframe.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * 生成更小的副本，原件一律保留、不覆盖、不删除。
 * 输出到 相册/Pictures/可塑帧/。
 */
object Compressor {

    data class Result(val uri: Uri, val origBytes: Long, val newBytes: Long)

    const val FOLDER = "可塑帧"

    suspend fun compress(
        ctx: Context,
        shot: Shot,
        maxEdge: Int,
        quality: Int = 82,
    ): Result? = withContext(Dispatchers.IO) {
        runCatching {
            val src = ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(ctx.contentResolver, shot.uri),
            ) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longEdge = max(info.size.width, info.size.height)
                if (longEdge > maxEdge) {
                    val scale = maxEdge.toFloat() / longEdge
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "plasticframe_${shot.id}_$maxEdge.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/" + FOLDER,
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val outUri = ctx.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values,
            ) ?: return@runCatching null

            val ok = ctx.contentResolver.openOutputStream(outUri)?.use { out ->
                src.compress(Bitmap.CompressFormat.JPEG, quality, out)
            } ?: false
            src.recycle()

            if (!ok) {
                ctx.contentResolver.delete(outUri, null, null)
                return@runCatching null
            }

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            ctx.contentResolver.update(outUri, values, null, null)

            val newSize = ctx.contentResolver.query(
                outUri,
                arrayOf(MediaStore.Images.Media.SIZE),
                null,
                null,
                null,
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else 0L } ?: 0L

            Result(outUri, shot.sizeBytes, newSize)
        }.getOrNull()
    }
}
