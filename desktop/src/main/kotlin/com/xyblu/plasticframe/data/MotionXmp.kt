package com.xyblu.plasticframe.data

/** 实况照片里嵌着的那段视频在文件里的位置。length == 0 表示不是实况。 */
data class LiveClip(val offset: Long, val length: Long) {
    val isLive: Boolean get() = length > 0
}

/**
 * 实况照片（Motion Photo）XMP 解析。纯计算、不碰 Android API，方便单测。
 *
 * 兼容两代格式：
 *  - `GCamera:MicroVideo="1" GCamera:MicroVideoOffset="N"`（视频占文件末尾 N 字节）
 *  - `GCamera:MotionPhoto="1"` + `Container:Directory` 里 `Item:Semantic="MotionPhoto" Item:Length="N"`
 */
object MotionXmp {

    private val OFFSET_RE = Regex("MicroVideoOffset\\s*=\\s*[\"'](\\d+)[\"']")
    private val LENGTH_RE = Regex("Length\\s*=\\s*[\"'](\\d+)[\"']")

    fun parseHead(head: ByteArray, fileSize: Long): LiveClip? {
        if (head.isEmpty()) return null
        return parseXmp(String(head, Charsets.ISO_8859_1), fileSize)
    }

    fun parseXmp(xmp: String, fileSize: Long): LiveClip? {
        if (fileSize < 1024) return null
        val mentionsMotion = xmp.contains("MotionPhoto") || xmp.contains("MicroVideo")
        if (!mentionsMotion) return null

        OFFSET_RE.find(xmp)?.let { m ->
            val len = m.groupValues[1].toLongOrNull()
            if (len != null) return validClip(fileSize, len)
        }

        // 找 Semantic="MotionPhoto" 所在的那个 <...Item ...> 标签，再取标签里的 Length
        val marker = listOf("Semantic=\"MotionPhoto\"", "Semantic='MotionPhoto'")
            .map { xmp.indexOf(it) }
            .firstOrNull { it >= 0 } ?: return null
        val tagStart = xmp.lastIndexOf('<', marker)
        val tagEnd = xmp.indexOf('>', marker)
        if (tagStart < 0 || tagEnd <= tagStart) return null
        val tag = xmp.substring(tagStart, tagEnd)
        val len = LENGTH_RE.find(tag)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        return validClip(fileSize, len)
    }

    private fun validClip(fileSize: Long, len: Long): LiveClip? {
        if (len < 512 || len >= fileSize) return null
        val offset = fileSize - len
        if (offset < 1024) return null
        return LiveClip(offset, len)
    }
}
