package com.xyblu.plasticframe.data

import java.io.File

/** id → (拍摄时间, dHash) 的本地缓存，重扫时只补新的。 */
class HashCache(private val file: File) {

    companion object {
        private const val HEADER = "#plasticframe-hash-v2"
    }

    private data class Entry(val date: Long, val hash: Long)

    private val map = HashMap<Long, Entry>()
    private var dirty = false

    init {
        if (file.exists()) {
            runCatching {
                val lines = file.readLines()
                // 规则变了（v2 起排除纯色图）就整份作废，重扫
                if (lines.firstOrNull() != HEADER) return@runCatching
                lines.drop(1).forEach { line ->
                    val p = line.split('\t')
                    if (p.size >= 3) {
                        val id = p[0].toLongOrNull()
                        val d = p[1].toLongOrNull()
                        val h = p[2].toLongOrNull()
                        if (id != null && d != null && h != null) map[id] = Entry(d, h)
                    }
                }
            }
        }
    }

    fun get(id: Long, dateMs: Long): Long? = map[id]?.takeIf { it.date == dateMs }?.hash

    fun put(id: Long, dateMs: Long, hash: Long) {
        map[id] = Entry(dateMs, hash)
        dirty = true
    }

    fun contains(id: Long, dateMs: Long): Boolean = get(id, dateMs) != null

    fun size(): Int = map.size

    /** 丢掉已经不在相册里的记录。 */
    fun prune(valid: Set<Long>) {
        val before = map.size
        map.keys.retainAll(valid)
        if (map.size != before) dirty = true
    }

    fun save() {
        if (!dirty) return
        runCatching {
            val tmp = File(file.absolutePath + ".tmp")
            tmp.bufferedWriter().use { w ->
                w.write(HEADER + "\n")
                for ((id, e) in map) {
                    w.write("$id\t${e.date}\t${e.hash}\n")
                }
            }
            if (file.exists()) file.delete()
            tmp.renameTo(file)
            dirty = false
        }
    }
}
