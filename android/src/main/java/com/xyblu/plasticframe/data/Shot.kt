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
    /** 相册里的原始文件名（DISPLAY_NAME），备份条目和换位置后重新匹配都靠它。 */
    val name: String = "",
    /** 本机绝对路径（/storage/emulated/0/...），只用于界面展示。 */
    val path: String = "",
)
