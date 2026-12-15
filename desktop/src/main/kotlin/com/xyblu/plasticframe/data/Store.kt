package com.xyblu.plasticframe.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Properties

/**
 * 电脑版的小配置 + 累计统计 + 照片文件夹，存到 dataDir/store.properties。
 * 和手机版字段一致，方便备份互通；所有读写先落内存，由 AppState 定时 flush。
 */
class Store(dataDir: File) {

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

    private val file = File(dataDir, "store.properties")
    private val p = Properties()
    private var dirty = false

    init {
        if (file.exists()) runCatching { file.inputStream().use { p.load(it) } }
    }

    private fun str(key: String, def: String): String = p.getProperty(key) ?: def
    private fun int(key: String, def: Int): Int = p.getProperty(key)?.trim()?.toIntOrNull() ?: def
    private fun long(key: String, def: Long): Long = p.getProperty(key)?.trim()?.toLongOrNull() ?: def
    private fun bool(key: String, def: Boolean): Boolean = p.getProperty(key)?.trim()?.toBooleanStrictOrNull() ?: def

    private var _theme = str("theme", "system")
    private var _accent = int("accent", 0)
    private var _haptic = bool("haptic", true)
    private var _deletedTotal = int("deleted_total", 0)
    private var _deletedBytes = long("deleted_bytes", 0L)
    private var _compressedTotal = int("compressed_total", 0)
    private var _compressedSaved = long("compressed_saved", 0L)
    private var _organizedTotal = int("organized_total", 0)
    private var _likedTotal = int("liked_total", 0)
    private var _sensitivity = int("sensitivity", SENSITIVITY_DEFAULT)
        .coerceIn(SENSITIVITY_MIN, SENSITIVITY_MAX)
    private var _folders: List<String> = str("folders", "")
        .split('\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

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

    /** 要扫描的照片文件夹（保存绝对路径）。 */
    var folders: List<String>
        get() = _folders
        set(v) {
            val n = v.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (_folders != n) {
                _folders = n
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
            p.setProperty("theme", _theme)
            p.setProperty("accent", _accent.toString())
            p.setProperty("haptic", _haptic.toString())
            p.setProperty("deleted_total", _deletedTotal.toString())
            p.setProperty("deleted_bytes", _deletedBytes.toString())
            p.setProperty("compressed_total", _compressedTotal.toString())
            p.setProperty("compressed_saved", _compressedSaved.toString())
            p.setProperty("organized_total", _organizedTotal.toString())
            p.setProperty("liked_total", _likedTotal.toString())
            p.setProperty("sensitivity", _sensitivity.toString())
            p.setProperty("folders", _folders.joinToString("\n"))
            file.parentFile?.mkdirs()
            val tmp = File(file.absolutePath + ".tmp")
            tmp.outputStream().use { p.store(it, "PlasticFrame desktop settings") }
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
    }
}
