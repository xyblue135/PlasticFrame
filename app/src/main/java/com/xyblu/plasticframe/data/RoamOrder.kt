package com.xyblu.plasticframe.data

import kotlin.random.Random

/**
 * 漫游顺序：没看过的先出现（随机），看过的排后面。
 * 纯函数，泛型化以便脱离 Android 单测。
 */
object RoamOrder {

    fun <T> order(
        items: List<T>,
        idOf: (T) -> Long,
        seen: Set<Long>,
        rnd: Random = Random.Default,
    ): List<T> {
        if (items.isEmpty()) return emptyList()
        val unseen = ArrayList<T>(items.size)
        val seenList = ArrayList<T>()
        for (it in items) if (seen.contains(idOf(it))) seenList += it else unseen += it
        unseen.shuffle(rnd)
        seenList.shuffle(rnd)
        return unseen + seenList
    }
}
