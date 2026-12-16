package com.xyblu.plasticframe.data

/**
 * 感知哈希（dHash）与相似图分组。纯逻辑，不碰 Android API，可 JVM 单测。
 */
object DHashes {

    const val W = 9
    const val H = 8

    /** 由 9×8 的灰度数组算出 64 位 dHash。 */
    fun fromGrays(gray: IntArray): Long {
        require(gray.size == W * H) { "需要 ${W * H} 个灰度值，实际 ${gray.size}" }
        var hash = 0L
        var bit = 0
        for (y in 0 until H) {
            for (x in 0 until W - 1) {
                if (gray[y * W + x] > gray[y * W + x + 1]) hash = hash or (1L shl bit)
                bit++
            }
        }
        return hash
    }

    fun hamming(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** 几乎纯色的图（截图、白墙、黑屏）dHash 没有意义，不参与相似分组。 */
    fun isFlat(gray: IntArray): Boolean {
        if (gray.isEmpty()) return true
        var min = Int.MAX_VALUE
        var max = Int.MIN_VALUE
        for (v in gray) {
            if (v < min) min = v
            if (v > max) max = v
        }
        return max - min < 18
    }

    /**
     * 贪心分组：与组代表（组内第一张）距离 ≤ threshold 就并进去。
     * 只返回成员数 ≥ minSize 的组，按组大小降序。
     */
    fun <T> group(
        items: List<T>,
        hashOf: (T) -> Long,
        threshold: Int = 8,
        minSize: Int = 2,
    ): List<List<T>> {
        val groups = ArrayList<MutableList<T>>()
        val reps = ArrayList<Long>()
        for (item in items) {
            val h = hashOf(item)
            var hit = -1
            for (i in reps.indices) {
                if (hamming(reps[i], h) <= threshold) {
                    hit = i
                    break
                }
            }
            if (hit >= 0) {
                groups[hit].add(item)
            } else {
                groups.add(mutableListOf(item))
                reps.add(h)
            }
        }
        return groups.filter { it.size >= minSize }
            .sortedByDescending { it.size }
            .map { it.toList() }
    }

    fun toHex(hash: Long): String = java.lang.Long.toHexString(hash)
    fun fromHex(s: String): Long = java.lang.Long.parseUnsignedLong(s, 16)
}
