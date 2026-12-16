package com.xyblu.plasticframe.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 一组 id 的本地记录。保持插入顺序（待删除 / 已完成顺序需要），
 * 纯文本一行一个，重启后原样恢复。
 * 读写可能跨线程（后台立即落盘 + 主线程手势修改），公开方法都加锁；
 * 写盘用临时文件 + 原子替换，进程在改名瞬间被杀也不会丢整份文件。
 */
class IdFile(
    private val file: File,
    private val capacity: Int = 0,
) {
    private val ids = LinkedHashSet<Long>()
    private var dirty = false

    /** 变化计数：Compose 读它即可订阅更新。 */
    var stamp by mutableIntStateOf(0)
        private set

    init {
        load()
    }

    private fun load() {
        if (!file.exists()) return
        runCatching {
            file.forEachLine { line ->
                line.trim().toLongOrNull()?.let { ids += it }
            }
        }
    }

    @Synchronized
    fun contains(id: Long): Boolean = ids.contains(id)

    @Synchronized
    fun add(id: Long) {
        if (ids.add(id)) changed()
    }

    @Synchronized
    fun remove(id: Long) {
        if (ids.remove(id)) changed()
    }

    @Synchronized
    fun addAll(list: Collection<Long>) {
        var any = false
        for (id in list) if (ids.add(id)) any = true
        if (any) changed()
    }

    /** 按给定顺序整份重写（还原备份用）；返回是否有变化。 */
    @Synchronized
    fun replaceAll(list: Collection<Long>): Boolean {
        val next = LinkedHashSet<Long>(list)
        if (next == ids) return false
        ids.clear()
        ids.addAll(next)
        changed()
        return true
    }

    @Synchronized
    fun removeAll(list: Collection<Long>) {
        var any = false
        for (id in list) if (ids.remove(id)) any = true
        if (any) changed()
    }

    @Synchronized
    fun clear() {
        if (ids.isNotEmpty()) {
            ids.clear()
            changed()
        }
    }

    @Synchronized
    fun all(): List<Long> = ids.toList()

    @Synchronized
    fun size(): Int = ids.size

    /**
     * 从队首（最早的那端）挤掉最旧的 [count] 个。
     * 还原备份时用：备份里的记录按「旧 → 新」给出，当前本地已有的新记录接在后面，
     * 超出容量的删掉最旧的，保证「最近看到的」不会被还原冲掉。
     */
    @Synchronized
    fun addHead(list: Collection<Long>, count: Int) {
        if (count <= 0 || list.isEmpty()) return
        // 去重后保留「最新的」count 个（列表是旧 → 新），插到现有记录前面
        val pick = list.distinct().filter { !ids.contains(it) }.takeLast(count)
        if (pick.isEmpty()) return
        val next = LinkedHashSet<Long>(ids.size + pick.size)
        next.addAll(pick)
        next.addAll(ids)
        ids.clear()
        ids.addAll(next)
        changed()
    }

    private fun changed() {
        if (capacity > 0 && ids.size > capacity) {
            val it = ids.iterator()
            while (ids.size > capacity && it.hasNext()) {
                it.next()
                it.remove()
            }
        }
        dirty = true
        stamp++
    }

    /** 写盘（先写临时文件再原子替换，写一半被杀不会留下半截文件）。 */
    @Synchronized
    fun flush() {
        if (!dirty) return
        runCatching {
            val tmp = File(file.absolutePath + ".tmp")
            tmp.bufferedWriter().use { w ->
                for (id in ids) {
                    w.write(id.toString())
                    w.write("\n")
                }
            }
            try {
                Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Throwable) {
                if (file.exists()) file.delete()
                tmp.renameTo(file)
            }
            dirty = false
        }
    }
}
