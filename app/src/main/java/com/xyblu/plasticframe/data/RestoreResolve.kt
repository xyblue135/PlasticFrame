package com.xyblu.plasticframe.data

import java.util.Locale

/** 还原时用来做匹配的本机照片最小信息（纯数据，不依赖 Android）。 */
data class LocalMedia(
    val id: Long,
    val name: String,
    val dateMs: Long,
    val sizeBytes: Long,
)

/** [RestoreResolve.resolve] 的结果：重映射后的清单 + 匹配统计。 */
data class ResolvedManifest(
    val manifest: BackupFormat.Manifest,
    /** 备份条目里能在本机相册找到对应照片的数量。 */
    val matched: Int,
    /** 其中相册编号变了、靠文件名+拍摄时间/大小重新对上的数量。 */
    val rematched: Int,
    /** 备份条目里在本机相册找不到的数量。 */
    val missing: Int,
)

/**
 * 备份记录 ↔ 本机照片的关联解析。
 *
 * 备份里的整理状态（待删除 / 完成顺序 / 已看）存的是导出那台设备的 MediaStore ID。
 * 同一台设备上通常直接按 ID 命中；但下面这些情况 ID 会变、但照片还是同一张：
 *  - 照片被复制/移动到别的相册目录（部分文件管理器会重新入库，拿到新 ID）；
 *  - 换了一台手机、或清空相册重新入库后再还原备份。
 * 所以 MANIFEST.json 的 entries 里除了 id 还记了文件名、拍摄时间、大小：
 * 先按 ID 找，找不到就在本机相册里按「文件名 + 拍摄时间 + 大小」找最能对上的那一张，
 * 把状态里的旧 ID 换成新 ID；实在找不到的才跳过，绝不误配到别的照片上。
 */
object RestoreResolve {

    fun resolve(manifest: BackupFormat.Manifest, local: List<LocalMedia>): ResolvedManifest {
        val localById = HashMap<Long, LocalMedia>(local.size * 2)
        val byName = HashMap<String, MutableList<LocalMedia>>()
        for (m in local) {
            localById[m.id] = m
            val key = nameKey(m.name)
            if (key.isNotEmpty()) byName.getOrPut(key) { ArrayList(2) }.add(m)
        }

        val claimed = HashSet<Long>()
        val oldToNew = HashMap<Long, Long>()
        var matched = 0
        var rematched = 0

        for (e in manifest.entries) {
            if (e.id in oldToNew) continue // 重复条目只认第一条
            val direct = localById[e.id]
            if (direct != null && direct.id !in claimed) {
                oldToNew[e.id] = direct.id
                claimed.add(direct.id)
                matched++
                continue
            }
            val key = nameKey(e.name)
            val candidates = if (key.isEmpty()) emptyList() else byName[key].orEmpty().filter { it.id !in claimed }
            if (candidates.isEmpty()) continue
            val pick = if (candidates.size == 1) {
                // 只有一个同名文件：至少时间或大小要对上一个，避免把恰好同名的别的照片认成它
                val c = candidates[0]
                val hit = (e.dateMs > 0 && c.dateMs == e.dateMs) ||
                    (e.sizeBytes > 0 && c.sizeBytes == e.sizeBytes) ||
                    (e.dateMs <= 0 && e.sizeBytes <= 0)
                if (hit) c else null
            } else {
                candidates.maxByOrNull { c ->
                    var score = 0
                    if (e.dateMs > 0 && c.dateMs == e.dateMs) score += 2
                    if (e.sizeBytes > 0 && c.sizeBytes == e.sizeBytes) score += 1
                    score
                }?.takeIf { c ->
                    (e.dateMs > 0 && c.dateMs == e.dateMs) || (e.sizeBytes > 0 && c.sizeBytes == e.sizeBytes)
                }
            }
            if (pick != null) {
                oldToNew[e.id] = pick.id
                claimed.add(pick.id)
                matched++
                if (pick.id != e.id) rematched++
            }
        }

        fun mapId(old: Long): Long? = oldToNew[old] ?: run {
            val direct = localById[old]
            if (direct != null && direct.id !in claimed) direct.id else null
        }

        fun remap(ids: List<Long>): List<Long> {
            if (oldToNew.isEmpty() && ids.all { it in localById }) return ids
            val out = LinkedHashSet<Long>(ids.size)
            for (id in ids) mapId(id)?.let { out.add(it) }
            return out.toList()
        }

        val st = manifest.state
        val resolved = manifest.copy(
            state = st.copy(
                pendingDelete = remap(st.pendingDelete),
                doneOrder = remap(st.doneOrder),
                seen = remap(st.seen),
                // stats/settings 与照片无关，原样保留
            ),
        )
        return ResolvedManifest(
            manifest = resolved,
            matched = matched,
            rematched = rematched,
            missing = manifest.entries.count { it.id !in oldToNew },
        )
    }

    private fun nameKey(s: String): String = s.trim().lowercase(Locale.ROOT)
}
