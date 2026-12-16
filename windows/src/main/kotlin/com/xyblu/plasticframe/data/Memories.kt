package com.xyblu.plasticframe.data

/** 今日回忆：往年今天拍的照片。 */
object Memories {

    data class YearGroup<T>(val year: Int, val yearsAgo: Int, val items: List<T>)

    /** 只取往年（不含今年）同月同日的；年份从近到远，同一年内按拍摄时间倒序。 */
    fun onThisDay(shots: List<Shot>, nowMs: Long): List<YearGroup<Shot>> =
        group(shots, { it.dateMs }, nowMs)

    /** 泛型版本，不依赖 Shot，方便单测。 */
    fun <T> group(items: List<T>, dateOf: (T) -> Long, nowMs: Long, tail: (T) -> Long = dateOf): List<YearGroup<T>> {
        val thisYear = Fmt.year(nowMs)
        val hit = items.filter { item ->
            val d = dateOf(item)
            Fmt.sameMonthDay(d, nowMs) && Fmt.year(d) != thisYear
        }
        if (hit.isEmpty()) return emptyList()
        return hit.groupBy { Fmt.year(dateOf(it)) }
            .toSortedMap(reverseOrder())
            .map { (year, list) ->
                YearGroup(
                    year = year,
                    yearsAgo = thisYear - year,
                    items = list.sortedByDescending { tail(it) },
                )
            }
    }
}
