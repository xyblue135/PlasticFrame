package com.xyblu.plasticframe.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Fmt {

    fun bytes(n: Long): String {
        if (n <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = n.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) {
            v /= 1024
            i++
        }
        return if (i == 0) "${v.toInt()} ${units[i]}" else String.format(Locale.CHINA, "%.1f %s", v, units[i])
    }

    fun day(ms: Long): String = SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(ms))

    fun dayShort(ms: Long): String = SimpleDateFormat("M月d日", Locale.CHINA).format(Date(ms))

    fun month(ms: Long): String = SimpleDateFormat("yyyy-MM", Locale.CHINA).format(Date(ms))

    fun monthLabel(key: String): String {
        val parts = key.split("-")
        if (parts.size != 2) return key
        val y = parts[0].toIntOrNull() ?: return key
        val m = parts[1].toIntOrNull() ?: return key
        return "${y}年${m}月"
    }

    fun duration(ms: Long): String {
        val total = ms / 1000
        val m = total / 60
        val s = total % 60
        return String.format(Locale.CHINA, "%d:%02d", m, s)
    }

    fun sameDay(a: Long, b: Long): Boolean {
        val f = SimpleDateFormat("yyyyMMdd", Locale.CHINA)
        return f.format(Date(a)) == f.format(Date(b))
    }

    /** 只看月日不看年份（去重「12月14日」这种）。 */
    fun sameMonthDay(a: Long, b: Long): Boolean {
        val f = SimpleDateFormat("MMdd", Locale.CHINA)
        return f.format(Date(a)) == f.format(Date(b))
    }

    fun year(ms: Long): Int = SimpleDateFormat("yyyy", Locale.CHINA).format(Date(ms)).toIntOrNull() ?: 1970

    fun monthDay(ms: Long): String = SimpleDateFormat("M月d日", Locale.CHINA).format(Date(ms))
}
