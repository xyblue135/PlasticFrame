package com.xyblu.plasticframe.data

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 备份包里的元数据文件（zip 根目录下的 MANIFEST.json）。
 *
 * 为什么要有它：照片本身可以靠通用 EXIF / 文件名读，但「可塑帧」自己的整理记录
 * （哪些标了待删除、完成顺序、已看记录、统计次数、收藏次数）只存在应用私有目录里。
 * 一旦换签名（本地调试签名 ≠ 以后云端 GitHub 构建签名）就无法覆盖安装，只能卸载重装，
 * 私有目录会被清空。把这些记录写进备份包里的这个纯文本文件，重装后「从备份还原」
 * 读回来即可恢复；别的软件不读它也不受影响，删掉也不影响照片。
 *
 * 兼容约定：
 *  - format 固定 "plasticframe-backup"（旧名「拾影漫游」1.4.0 及以前导出的 shiyin-backup 仍可读取），
 *    formatVersion 递增；读的时候字段名大小写不敏感，
 *    不认识的字段一律忽略（白名单式读取），缺失字段用默认值；
 *  - 任何一步不合法都抛 [BadBackupException]，message 是可以直接给用户看的中文；
 *  - 包内条目名只接受 zip 内相对路径，拒绝 ".." 和绝对路径（防 zip slip）。
 */
object BackupFormat {

    const val FILE_NAME = "MANIFEST.json"
    const val FORMAT = "plasticframe-backup"
    /** 旧名「拾影漫游」时期（1.4.0 及以前）备份包里的 format 值，仅作兼容读取。 */
    private val LEGACY_FORMATS = setOf("shiyin-backup")
    const val FORMAT_VERSION = 1

    /** 元数据文件的读取上限，防止有人塞一个大文件进来卡死。 */
    const val MAX_BYTES = 32 * 1024 * 1024

    /** 进入 zip 的照片条目目录。 */
    const val PHOTO_DIR = "photos"

    class BadBackupException(message: String) : Exception(message)

    /** 备份包来源：应用版本、签名证书、导出范围。只作说明用途，不参与校验。 */
    data class Origin(
        val appVersion: String = "",
        val versionCode: Int = 0,
        val certSha256: String = "",
        val scope: String = "",
        val exportedAt: Long = 0L,
    )

    /** 应用侧整理状态快照，id 均指 MediaStore 里的 _ID。 */
    data class State(
        val pendingDelete: List<Long> = emptyList(),
        val doneOrder: List<Long> = emptyList(),
        val seen: List<Long> = emptyList(),
        val stats: Stats = Stats(),
        val settings: Settings = Settings(),
    )

    data class Stats(
        val deletedTotal: Int = 0,
        val deletedBytes: Long = 0L,
        val compressedTotal: Int = 0,
        val compressedSaved: Long = 0L,
        val organizedTotal: Int = 0,
        val likedTotal: Int = 0,
    )

    data class Settings(
        val sensitivity: Int = Store.SENSITIVITY_DEFAULT,
        val hapticOn: Boolean = true,
        val themeMode: String = "system",
        val accentIdx: Int = 0,
    )

    data class Entry(
        /** zip 里的相对路径（photos/xxx）。「只导出整理记录」的包里没有照片，这里为空串。 */
        val file: String,
        val id: Long,
        val name: String,
        val isVideo: Boolean,
        val dateMs: Long,
        val bucket: String,
        val sizeBytes: Long,
        val durationMs: Long,
        /** 导出时的整理状态（给人看的冗余字段）：untouched / seen / done / pending_delete。 */
        val status: String = "",
    )

    data class Manifest(
        val format: String = FORMAT,
        val formatVersion: Int = FORMAT_VERSION,
        val origin: Origin = Origin(),
        val state: State = State(),
        val entries: List<Entry> = emptyList(),
        /** false = 只导出整理记录（元数据），zip 里没有照片；老备份没有这个字段，按 true 处理。 */
        val photosIncluded: Boolean = true,
    )

    /** 本应用签名证书的 SHA-256（小写十六进制，64 位）；拿不到时返回空串。 */
    fun currentCert(ctx: android.content.Context): String = runCatching {
        // targetSdk 33+ 上 getPackageInfo(pkg, 0) 的 signatures 是 null，必须走 GET_SIGNING_CERTIFICATES
        //（否则真机上永远「读取不到」，导出时 certSha256 也写空）
        val pm = ctx.packageManager
        val info = pm.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        val sigs = info.signingInfo?.apkContentsSigners
        sigs?.firstOrNull()?.toByteArray()?.let { sha256Hex(it) }
    }.getOrNull() ?: ""

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun nowIso(ms: Long): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date(ms))
    }

    fun parseIso(s: String): Long = runCatching {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        f.parse(s)?.time ?: 0L
    }.getOrDefault(0L)

    // ---------- 写 ----------

    fun encode(m: Manifest): String {
        val exportedAt = if (m.origin.exportedAt > 0) m.origin.exportedAt else System.currentTimeMillis()
        val root = linkedMapOf<String, Any?>(
            "format" to m.format,
            "formatVersion" to m.formatVersion,
            "exportedAt" to nowIso(exportedAt),
            "appVersion" to m.origin.appVersion,
            "versionCode" to m.origin.versionCode,
            "certSha256" to m.origin.certSha256,
            "scope" to m.origin.scope,
            "photosIncluded" to m.photosIncluded,
            "state" to linkedMapOf(
                "pendingDelete" to m.state.pendingDelete,
                "doneOrder" to m.state.doneOrder,
                "seen" to m.state.seen,
                "stats" to linkedMapOf(
                    "deletedTotal" to m.state.stats.deletedTotal,
                    "deletedBytes" to m.state.stats.deletedBytes,
                    "compressedTotal" to m.state.stats.compressedTotal,
                    "compressedSaved" to m.state.stats.compressedSaved,
                    "organizedTotal" to m.state.stats.organizedTotal,
                    "likedTotal" to m.state.stats.likedTotal,
                ),
                "settings" to linkedMapOf(
                    "sensitivity" to m.state.settings.sensitivity,
                    "hapticOn" to m.state.settings.hapticOn,
                    "themeMode" to m.state.settings.themeMode,
                    "accentIdx" to m.state.settings.accentIdx,
                ),
            ),
            "entries" to m.entries.map { e ->
                linkedMapOf(
                    "file" to e.file,
                    "id" to e.id,
                    "name" to e.name,
                    "kind" to if (e.isVideo) "video" else "image",
                    "dateMs" to e.dateMs,
                    "bucket" to e.bucket,
                    "sizeBytes" to e.sizeBytes,
                    "durationMs" to e.durationMs,
                    "status" to e.status,
                )
            },
        )
        return StringBuilder(4096).also { writeJson(it, root, 0) }.append('\n').toString()
    }

    private fun writeJson(out: StringBuilder, v: Any?, indent: Int) {
        when (v) {
            null -> out.append("null")
            is String -> writeString(out, v)
            is Boolean -> out.append(v)
            is Int, is Long -> out.append(v.toString())
            is Number -> out.append(v.toString())
            is Map<*, *> -> {
                if (v.isEmpty()) { out.append("{}"); return }
                out.append("{\n")
                var first = true
                for ((k, value) in v) {
                    if (!first) out.append(",\n")
                    first = false
                    pad(out, indent + 1)
                    writeString(out, k.toString())
                    out.append(": ")
                    writeJson(out, value, indent + 1)
                }
                out.append('\n')
                pad(out, indent)
                out.append('}')
            }
            is List<*> -> {
                if (v.isEmpty()) { out.append("[]"); return }
                val allPrim = v.all { it is Number || it is String || it is Boolean || it == null }
                if (allPrim) {
                    out.append('[')
                    v.forEachIndexed { i, e ->
                        if (i > 0) out.append(", ")
                        writeJson(out, e, indent)
                    }
                    out.append(']')
                } else {
                    out.append("[\n")
                    v.forEachIndexed { i, e ->
                        if (i > 0) out.append(",\n")
                        pad(out, indent + 1)
                        writeJson(out, e, indent + 1)
                    }
                    out.append('\n')
                    pad(out, indent)
                    out.append(']')
                }
            }
            else -> writeString(out, v.toString())
        }
    }

    private fun pad(out: StringBuilder, level: Int) {
        repeat(level) { out.append("  ") }
    }

    private fun writeString(out: StringBuilder, s: String) {
        out.append('"')
        for (c in s) {
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (c < ' ') out.append("\\u%04x".format(c.code)) else out.append(c)
            }
        }
        out.append('"')
    }

    // ---------- 读 ----------

    /** 解析并校验元数据文本。任何问题都抛 [BadBackupException]（中文可直接展示）。 */
    fun decode(text: String): Manifest {
        val root = try {
            JsonParser(text).parse()
        } catch (e: BadBackupException) {
            throw e
        } catch (e: Exception) {
            throw BadBackupException("元数据文件不是合法的 JSON")
        }
        val map = root as? Map<*, *> ?: throw BadBackupException("元数据文件格式不对")
        val fields = ci(map)
        val format = fields.str("format")
        if (format != FORMAT && format !in LEGACY_FORMATS) {
            throw BadBackupException("这不是「可塑帧」的备份（缺少 format=plasticframe-backup）")
        }
        val ver = fields.long("formatVersion")?.toInt()
            ?: throw BadBackupException("元数据文件缺少版本号")
        if (ver < 1) throw BadBackupException("元数据文件版本号不合法：$ver")
        if (ver > FORMAT_VERSION) {
            throw BadBackupException("这个备份来自更新版本的可塑帧（格式 v$ver），当前只支持到 v$FORMAT_VERSION，请先升级应用")
        }

        val origin = Origin(
            appVersion = fields.str("appVersion") ?: "",
            versionCode = fields.long("versionCode")?.toInt() ?: 0,
            certSha256 = fields.str("certSha256")?.lowercase(Locale.ROOT) ?: "",
            scope = fields.str("scope") ?: "",
            exportedAt = fields.str("exportedAt")?.let { parseIso(it) } ?: fields.long("exportedAt") ?: 0L,
        )

        val stateMap = fields.obj("state")?.let { ci(it) }
        val state = State(
            pendingDelete = stateMap?.ids("pendingDelete") ?: emptyList(),
            doneOrder = stateMap?.ids("doneOrder") ?: emptyList(),
            seen = stateMap?.ids("seen") ?: emptyList(),
            stats = stateMap?.obj("stats")?.let { st ->
                val s = ci(st)
                Stats(
                    deletedTotal = s.long("deletedTotal")?.toInt() ?: 0,
                    deletedBytes = s.long("deletedBytes") ?: 0L,
                    compressedTotal = s.long("compressedTotal")?.toInt() ?: 0,
                    compressedSaved = s.long("compressedSaved") ?: 0L,
                    organizedTotal = s.long("organizedTotal")?.toInt() ?: 0,
                    likedTotal = s.long("likedTotal")?.toInt() ?: 0,
                )
            } ?: Stats(),
            settings = stateMap?.obj("settings")?.let { se ->
                val s = ci(se)
                Settings(
                    sensitivity = (s.long("sensitivity")?.toInt() ?: Store.SENSITIVITY_DEFAULT)
                        .coerceIn(Store.SENSITIVITY_MIN, Store.SENSITIVITY_MAX),
                    hapticOn = s.bool("hapticOn") ?: true,
                    themeMode = s.str("themeMode")?.takeIf { it == "system" || it == "light" || it == "dark" } ?: "system",
                    accentIdx = (s.long("accentIdx")?.toInt() ?: 0).coerceIn(0, 4),
                )
            } ?: Settings(),
        )

        val entriesRaw = fields.get("entries")
        val entries = ArrayList<Entry>()
        if (entriesRaw is List<*>) {
            for (raw in entriesRaw) {
                val em = raw as? Map<*, *> ?: continue
                val e = ci(em)
                val file = e.str("file") ?: continue
                val id = e.long("id") ?: continue
                entries += Entry(
                    file = file,
                    id = id,
                    name = e.str("name") ?: file.substringAfterLast('/'),
                    isVideo = (e.str("kind") ?: "image").equals("video", ignoreCase = true),
                    dateMs = e.long("dateMs") ?: 0L,
                    bucket = e.str("bucket") ?: "",
                    sizeBytes = e.long("sizeBytes") ?: 0L,
                    durationMs = e.long("durationMs") ?: 0L,
                    status = e.str("status") ?: "",
                )
            }
        }
        return Manifest(
            format = FORMAT,
            formatVersion = ver,
            origin = origin,
            state = state,
            entries = entries,
            photosIncluded = fields.bool("photosIncluded") ?: true,
        )
    }

    /** zip 条目名安全检查：拒绝绝对路径、盘符和 ".."；统一成 '/' 分隔。 */
    fun safeEntryName(name: String): String? {
        val n = name.replace('\\', '/').trim().trimStart('/')
        if (n.isEmpty() || n.startsWith("/") || n.contains(':')) return null
        val parts = n.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
        return n
    }

    // ---- 大小写不敏感的字段访问 ----

    private class Fields(private val map: Map<*, *>) {
        private val lower = HashMap<String, Any?>()
        init {
            for ((k, v) in map) if (k is String) lower[k.lowercase(Locale.ROOT)] = v
        }
        fun get(key: String): Any? = lower[key.lowercase(Locale.ROOT)]
        fun str(key: String): String? = get(key) as? String
        fun bool(key: String): Boolean? = get(key) as? Boolean
        fun long(key: String): Long? = when (val v = get(key)) {
            is Number -> v.toLong()
            is String -> v.trim().toLongOrNull()
            else -> null
        }
        fun obj(key: String): Map<*, *>? = get(key) as? Map<*, *>
        fun ids(key: String): List<Long> {
            val raw = get(key) as? List<*> ?: return emptyList()
            val out = ArrayList<Long>(raw.size)
            val seen = HashSet<Long>()
            for (it in raw) {
                val id = when (it) {
                    is Number -> it.toLong()
                    is String -> it.trim().toLongOrNull()
                    else -> null
                }
                if (id != null && id > 0 && seen.add(id)) out += id
            }
            return out
        }
    }

    private fun ci(m: Map<*, *>) = Fields(m)

    /** 很小的递归下降 JSON 解析器：对象 → LinkedHashMap，数组 → List，数字 → Long/Double。 */
    private class JsonParser(private val s: String) {
        private var i = 0

        fun parse(): Any? {
            skipWs()
            if (i >= s.length) throw BadBackupException("元数据文件是空的")
            val v = value(0)
            skipWs()
            if (i < s.length) throw BadBackupException("元数据文件末尾有多余内容")
            return v
        }

        private fun skipWs() {
            while (i < s.length && s[i].let { it == ' ' || it == '\n' || it == '\r' || it == '\t' }) i++
        }

        private fun value(depth: Int): Any? {
            if (depth > 64) throw BadBackupException("元数据文件嵌套过深")
            skipWs()
            if (i >= s.length) throw BadBackupException("元数据文件不完整")
            return when (s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> num()
            }
        }

        private fun literal(word: String, value: Any?): Any? {
            if (!s.startsWith(word, i)) throw BadBackupException("元数据文件格式不对")
            i += word.length
            return value
        }

        private fun obj(depth: Int): Map<String, Any?> {
            i++ // {
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (true) {
                skipWs()
                if (i >= s.length || s[i] != '"') throw BadBackupException("元数据文件格式不对")
                val k = str()
                skipWs()
                if (i >= s.length || s[i] != ':') throw BadBackupException("元数据文件格式不对")
                i++
                out[k] = value(depth + 1)
                skipWs()
                if (i >= s.length) throw BadBackupException("元数据文件不完整")
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return out }
                    else -> throw BadBackupException("元数据文件格式不对")
                }
            }
        }

        private fun arr(depth: Int): List<Any?> {
            i++ // [
            val out = ArrayList<Any?>()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (true) {
                out += value(depth + 1)
                skipWs()
                if (i >= s.length) throw BadBackupException("元数据文件不完整")
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return out }
                    else -> throw BadBackupException("元数据文件格式不对")
                }
            }
        }

        private fun str(): String {
            i++ // "
            val out = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (i >= s.length) break
                        when (val e = s[i++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) throw BadBackupException("元数据文件转义不完整")
                                val code = s.substring(i, i + 4).toIntOrNull(16)
                                    ?: throw BadBackupException("元数据文件转义不合法")
                                out.append(code.toChar())
                                i += 4
                            }
                            else -> throw BadBackupException("元数据文件转义不合法：$e")
                        }
                    }
                    else -> out.append(c)
                }
            }
            throw BadBackupException("元数据文件里的字符串没有闭合")
        }

        private fun num(): Any {
            val start = i
            if (i < s.length && s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            val t = s.substring(start, i)
            if (t.isEmpty()) throw BadBackupException("元数据文件格式不对")
            if (t.contains('.') || t.contains('e') || t.contains('E')) {
                return t.toDoubleOrNull() ?: throw BadBackupException("元数据文件里的数字不合法")
            }
            return t.toLongOrNull() ?: throw BadBackupException("元数据文件里的数字不合法")
        }
    }
}
