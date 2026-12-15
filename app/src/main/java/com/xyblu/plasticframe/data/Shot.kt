package com.xyblu.plasticframe.data

import android.net.Uri

/** 相册里的一张图 / 一条视频。 */
data class Shot(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val dateMs: Long,
    val bucketId: Long,
    val bucketName: String,
    val durationMs: Long,
    val sizeBytes: Long,
)
