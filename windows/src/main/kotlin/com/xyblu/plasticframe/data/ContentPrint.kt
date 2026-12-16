package com.xyblu.plasticframe.data

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * 内容指纹：只取文件开头 64KB + 结尾 64KB（不足 128KB 取全部）连同文件大小算 SHA-256，
 * 取前 32 位十六进制（128 位）。用来在照片换目录/改名后认出「同一份文件」。
 *
 * 纯内容指纹，不是加密；只读一小段，大视频也几乎瞬间完成。
 */
object ContentPrint {

    const val SAMPLE = 64 * 1024
    private const val HEX_LEN = 32

    /** 由总大小与抽样的头/尾字节算出指纹；空文件或无内容返回空串。 */
    fun fromParts(size: Long, head: ByteArray, tail: ByteArray): String {
        if (size <= 0 || head.isEmpty()) return ""
        val md = MessageDigest.getInstance("SHA-256")
        md.update(ByteBuffer.allocate(8).putLong(size).array())
        md.update(head)
        if (tail.isNotEmpty()) md.update(tail)
        return md.digest().joinToString("") { "%02x".format(it) }.take(HEX_LEN)
    }

    fun of(file: File): String = runCatching {
        if (!file.isFile) return ""
        val size = file.length()
        if (size <= 0) return ""
        RandomAccessFile(file, "r").use { raf ->
            if (size <= 2L * SAMPLE) {
                val all = ByteArray(size.toInt())
                raf.readFully(all)
                fromParts(size, all, ByteArray(0))
            } else {
                val head = ByteArray(SAMPLE)
                raf.readFully(head)
                raf.seek(size - SAMPLE)
                val tail = ByteArray(SAMPLE)
                raf.readFully(tail)
                fromParts(size, head, tail)
            }
        }
    }.getOrDefault("")
}
