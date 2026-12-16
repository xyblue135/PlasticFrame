package com.xyblu.plasticframe.data

import kotlin.random.Random

/**
 * 漫游顺序：
 * - DESC 倒序：按拍摄时间从新到旧（默认）
 * - ASC 正序：按拍摄时间从旧到新
 * - RANDOM 随机：没看过的先出现（打乱），看过的排后面（打乱）
 * 纯函数，泛型化以便脱离 Android 单测。
 */
object RoamOrder {

    enum class Mode(val label: String) {
        DESC("倒序"),
        RANDOM("随机"),
        ASC("正序"),
    }

    fun <T> order(
        items: List<T>,
        idOf: (T) -> Long,
        dateOf: (T) -> Long,
        seen: Set<Long>,
        mode: Mode = Mode.DESC,
        rnd: Random = Random.Default,
    ): List<T> {
        if (items.isEmpty()) return emptyList()
        return when (mode) {
            Mode.DESC -> items.sortedByDescending(dateOf)
            Mode.ASC -> items.sortedBy(dateOf)
            Mode.RANDOM -> {
                val unseen = ArrayList<T>(items.size)
                val seenList = ArrayList<T>()
                for (it in items) if (seen.contains(idOf(it))) seenList += it else unseen += it
                unseen.shuffle(rnd)
                seenList.shuffle(rnd)
                unseen + seenList
            }
        }
    }
}
