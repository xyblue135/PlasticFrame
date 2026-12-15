package com.xyblu.plasticframe.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * 小配置 + 累计统计。
 * 所有读写先落内存，由 AppState 定时 flush 到 SharedPreferences，
 * 避免每次滑动都碰磁盘（曾因此在万张相册上卡住主线程）。
 */
class Store(ctx: Context) {

    companion object {
        /** 灵敏度档位：0 低 / 1 默认 / 2 高 / 3 很高。数字越大，滑动触发所需的距离越短。 */
        const val SENSITIVITY_MIN = 0
        const val SENSITIVITY_DEFAULT = 1
        const val SENSITIVITY_MAX = 3
        val SENSITIVITY_LABELS = listOf("低", "默认", "高", "很高")
        /** 每档对应的触发距离（dp）。默认档 84 与 1.3.0 的手感完全一致。 */
        val SENSITIVITY_DP = listOf(132f, 84f, 56f, 36f)
        fun sensitivityDp(level: Int): Float = SENSITIVITY_DP[level.coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX)]
    }

    private val sp = ctx.getSharedPreferences("plasticframe", Context.MODE_PRIVATE)
    private var dirty = false

    private var _theme = sp.getString("theme", "system") ?: "system"
    private var _accent = sp.getInt("accent", 0)
    private var _haptic = sp.getBoolean("haptic", true)
    private var _deletedTotal = sp.getInt("deleted_total", 0)
    private var _deletedBytes = sp.getLong("deleted_bytes", 0L)
    private var _compressedTotal = sp.getInt("compressed_total", 0)
    private var _compressedSaved = sp.getLong("compressed_saved", 0L)
    private var _organizedTotal = sp.getInt("organized_total", 0)
    private var _likedTotal = sp.getInt("liked_total", 0)
    private var _sensitivity = sp.getInt("sensitivity", SENSITIVITY_DEFAULT)
        .coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX)

    var themeMode: String
        get() = _theme
        set(v) {
            if (_theme != v) {
                _theme = v
                dirty = true
            }
        }

    var accentIdx: Int
        get() = _accent
        set(v) {
            if (_accent != v) {
                _accent = v
                dirty = true
            }
        }

    var hapticOn: Boolean
        get() = _haptic
        set(v) {
            if (_haptic != v) {
                _haptic = v
                dirty = true
            }
        }

    var deletedTotal: Int
        get() = _deletedTotal
        set(v) {
            _deletedTotal = v
            dirty = true
        }

    var deletedBytes: Long
        get() = _deletedBytes
        set(v) {
            _deletedBytes = v
            dirty = true
        }

    var compressedTotal: Int
        get() = _compressedTotal
        set(v) {
            _compressedTotal = v
            dirty = true
        }

    var compressedSaved: Long
        get() = _compressedSaved
        set(v) {
            _compressedSaved = v
            dirty = true
        }

    var organizedTotal: Int
        get() = _organizedTotal
        set(v) {
            _organizedTotal = v
            dirty = true
        }

    var likedTotal: Int
        get() = _likedTotal
        set(v) {
            _likedTotal = v
            dirty = true
        }

    /** 手势灵敏度档位，默认 [SENSITIVITY_DEFAULT]。 */
    var sensitivity: Int
        get() = _sensitivity
        set(v) {
            val n = v.coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX)
            if (_sensitivity != n) {
                _sensitivity = n
                dirty = true
                stamp++
            }
        }

    /** 供 UI 观察的版本号：任何统计写完 +1。 */
    var stamp by mutableIntStateOf(0)
        private set

    fun bumpStats() {
        stamp++
    }

    fun flush() {
        if (!dirty) return
        dirty = false
        runCatching {
            sp.edit()
                .putString("theme", _theme)
                .putInt("accent", _accent)
                .putBoolean("haptic", _haptic)
                .putInt("deleted_total", _deletedTotal)
                .putLong("deleted_bytes", _deletedBytes)
                .putInt("compressed_total", _compressedTotal)
                .putLong("compressed_saved", _compressedSaved)
                .putInt("organized_total", _organizedTotal)
                .putInt("liked_total", _likedTotal)
                .putInt("sensitivity", _sensitivity)
                .apply()
        }
    }
}
