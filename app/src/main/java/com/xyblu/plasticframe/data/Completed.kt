package com.xyblu.plasticframe.data

/**
 * 已完成：在漫游里滑过并决定保留、且仍留在相册里的照片。
 * 完成顺序记在 AppState.doneOrder 里（旧 → 新），默认最新完成的排最前；
 * 也可以按拍摄时间从新到旧、按文件从大到小。
 */
object Completed {

    enum class Sort { COMPLETED, CAPTURE, SIZE }

    fun <T> list(
        items: List<T>,
        idOf: (T) -> Long,
        dateOf: (T) -> Long,
        doneOrder: List<Long>,
        pendingDelete: Set<Long>,
        sort: Sort = Sort.COMPLETED,
        sizeOf: (T) -> Long = { 0L },
    ): List<T> {
        val pos = HashMap<Long, Int>(doneOrder.size * 2)
        doneOrder.forEachIndexed { i, id -> pos[id] = i }
        val hit = items.filter { item ->
            val id = idOf(item)
            pos.containsKey(id) && id !in pendingDelete
        }
        return when (sort) {
            Sort.COMPLETED -> hit.sortedByDescending { pos.getValue(idOf(it)) }
            Sort.CAPTURE -> hit.sortedByDescending { dateOf(it) }
            Sort.SIZE -> hit.sortedWith(
                compareByDescending<T> { sizeOf(it) }.thenByDescending { pos[idOf(it)] ?: -1 },
            )
        }
    }
}
