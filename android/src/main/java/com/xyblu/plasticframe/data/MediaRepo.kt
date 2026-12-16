package com.xyblu.plasticframe.data

import android.content.ContentUris
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import kotlin.math.max

/** 把 MediaStore 的 RELATIVE_PATH + 文件名拼成可读的本机路径。 */
internal fun joinMediaPath(relativePath: String?, name: String): String {
    if (name.isBlank()) return ""
    val root = runCatching { Environment.getExternalStorageDirectory().absolutePath }
        .getOrNull().orEmpty().trimEnd('/')
        .ifEmpty { "/storage/emulated/0" }
    val rel = relativePath.orEmpty().trim('/')
    return if (rel.isEmpty()) "$root/$name" else "$root/$rel/$name"
}

/** 从 MediaStore 读相册。只读，不改任何文件。 */
class MediaRepo(private val ctx: Context) {

    fun load(): List<Shot> {
        val out = ArrayList<Shot>(2048)
        runCatching { out += queryImages() }
        runCatching { out += queryVideos() }
        out.sortByDescending { it.dateMs }
        return out
    }

    private fun queryImages(): List<Shot> {
        val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val res = ArrayList<Shot>(1024)
        ctx.contentResolver.query(base, proj, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val taken = c.getLong(1)
                val added = c.getLong(2)
                val bucketId = c.getLong(3)
                val bucket = c.getString(4) ?: "相机"
                val size = c.getLong(5)
                val name = c.getString(6) ?: ""
                val rel = c.getString(7)
                res += Shot(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    isVideo = false,
                    dateMs = if (taken > 0) taken else added * 1000L,
                    bucketId = bucketId,
                    bucketName = bucket,
                    durationMs = 0L,
                    sizeBytes = max(0L, size),
                    name = name,
                    path = joinMediaPath(rel, name),
                )
            }
        }
        return res
    }

    private fun queryVideos(): List<Shot> {
        val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DATE_TAKEN,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val res = ArrayList<Shot>(256)
        ctx.contentResolver.query(base, proj, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val taken = c.getLong(1)
                val added = c.getLong(2)
                val bucketId = c.getLong(3)
                val bucket = c.getString(4) ?: "视频"
                val size = c.getLong(5)
                val name = c.getString(6) ?: ""
                val dur = c.getLong(7)
                val rel = c.getString(8)
                res += Shot(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    isVideo = true,
                    dateMs = if (taken > 0) taken else added * 1000L,
                    bucketId = bucketId,
                    bucketName = bucket,
                    durationMs = max(0L, dur),
                    sizeBytes = max(0L, size),
                    name = name,
                    path = joinMediaPath(rel, name),
                )
            }
        }
        return res
    }
}
