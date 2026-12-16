package com.xyblu.plasticframe.data

import java.io.File

enum class MediaKind { ALL, IMAGE, VIDEO }

/** 电脑版相册里的一张图 / 一条视频。id 由本机 index 分配并跟着文件走（见 [MediaRepo]）。 */
data class Shot(
    val id: Long,
    val file: File,
    val isVideo: Boolean,
    val dateMs: Long,
    val bucketName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    /** 原始文件名（含扩展名），备份条目和换目录后重新关联都靠它。 */
    val name: String,
) {
    /** 文件在本机的绝对路径，只用于界面展示。 */
    val path: String get() = file.absolutePath
}
