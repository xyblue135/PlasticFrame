package com.xyblu.plasticframe

import com.xyblu.plasticframe.data.BackupFormat
import com.xyblu.plasticframe.data.Completed
import com.xyblu.plasticframe.data.ContentPrint
import com.xyblu.plasticframe.data.RestoreMode
import com.xyblu.plasticframe.data.Store
import com.xyblu.plasticframe.data.applyRestoreTo
import com.xyblu.plasticframe.data.DHashes
import com.xyblu.plasticframe.data.Exporter
import com.xyblu.plasticframe.data.Fmt
import com.xyblu.plasticframe.data.Memories
import com.xyblu.plasticframe.data.MotionXmp
import com.xyblu.plasticframe.data.LocalMedia
import com.xyblu.plasticframe.data.RestoreResolve
import com.xyblu.plasticframe.data.RoamOrder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.zip.ZipInputStream
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

data class Item(val id: Long)

class LogicTest {

    // ---------- 漫游顺序 ----------

    @Test
    fun unseenAlwaysComesFirst() {
        val items = (1L..10L).map { Item(it) }
        val seen = setOf(1L, 3L, 5L)
        val ordered = RoamOrder.order(items, { it.id }, { it.id }, seen, RoamOrder.Mode.RANDOM, Random(7))
        assertEquals(10, ordered.size)
        assertEquals(10, ordered.map { it.id }.toSet().size)
        val firstSeven = ordered.take(7).map { it.id }
        assertTrue(firstSeven.none { seen.contains(it) })
        val lastThree = ordered.takeLast(3).map { it.id }.toSet()
        assertEquals(seen, lastThree)
    }

    @Test
    fun emptyInputStaysEmpty() {
        assertEquals(0, RoamOrder.order(emptyList<Item>(), { it.id }, { it.id }, emptySet()).size)
    }

    @Test
    fun allSeenKeepsEverything() {
        val items = (1L..5L).map { Item(it) }
        val seen = items.map { it.id }.toSet()
        val ordered = RoamOrder.order(items, { it.id }, { it.id }, seen, RoamOrder.Mode.RANDOM, Random(1))
        assertEquals(5, ordered.size)
    }

    @Test
    fun defaultOrderIsNewestFirstAndCanSwitch() {
        val items = listOf(Item(1L), Item(3L), Item(2L)) // id 当时间戳用
        // 默认倒序：最新在前
        assertEquals(listOf(3L, 2L, 1L), RoamOrder.order(items, { it.id }, { it.id }, emptySet()).map { it.id })
        // 正序：最早在前
        assertEquals(
            listOf(1L, 2L, 3L),
            RoamOrder.order(items, { it.id }, { it.id }, emptySet(), RoamOrder.Mode.ASC).map { it.id },
        )
        // 随机：元素不丢不重
        assertEquals(
            setOf(1L, 2L, 3L),
            RoamOrder.order(items, { it.id }, { it.id }, emptySet(), RoamOrder.Mode.RANDOM, Random(3)).map { it.id }.toSet(),
        )
    }

    @Test
    fun seenItemsGoAfterUnseenInTimeOrder() {
        val items = listOf(Item(1L), Item(3L), Item(2L))
        val seen = setOf(3L)
        // 倒序：没看过的 [2,1] 在前且按时间倒序，看过的 [3] 排最后
        assertEquals(
            listOf(2L, 1L, 3L),
            RoamOrder.order(items, { it.id }, { it.id }, seen, RoamOrder.Mode.DESC).map { it.id },
        )
        // 正序：没看过的 [1,2] 在前且按时间正序，看过的 [3] 排最后
        assertEquals(
            listOf(1L, 2L, 3L),
            RoamOrder.order(items, { it.id }, { it.id }, seen, RoamOrder.Mode.ASC).map { it.id },
        )
    }

    // ---------- 感知哈希 ----------

    private fun ramp(): IntArray = IntArray(DHashes.W * DHashes.H) { it }

    @Test
    fun sameGraysSameHash() {
        val a = DHashes.fromGrays(ramp())
        val b = DHashes.fromGrays(ramp())
        assertEquals(a, b)
        assertEquals(0, DHashes.hamming(a, b))
    }

    @Test
    fun differentPatternDiffers() {
        val ascending = DHashes.fromGrays(ramp())
        val descending = DHashes.fromGrays(IntArray(DHashes.W * DHashes.H) { DHashes.W * DHashes.H - it })
        assertNotEquals(ascending, descending)
        assertTrue(DHashes.hamming(ascending, descending) > 30)
    }

    @Test
    fun graysSizeIsChecked() {
        try {
            DHashes.fromGrays(IntArray(10))
            throw AssertionError("应该抛异常")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("72"))
        }
    }

    @Test
    fun flatImagesAreRejected() {
        assertTrue(DHashes.isFlat(IntArray(DHashes.W * DHashes.H) { 120 }))
        assertTrue(DHashes.isFlat(IntArray(DHashes.W * DHashes.H) { if (it % 2 == 0) 100 else 110 }))
        assertTrue(!DHashes.isFlat(ramp()))
    }

    @Test
    fun groupClustersNearHashesAndDropsSingles() {
        val base = DHashes.fromGrays(ramp())
        val near1 = base xor 0b1L
        val near2 = base xor 0b11L
        val far = base.inv()
        val data = listOf(
            base to 1L,
            near1 to 2L,
            near2 to 3L,
            far to 4L,
        )
        val groups = DHashes.group(data, { it.first }, threshold = 8)
        assertEquals(1, groups.size)
        assertEquals(3, groups[0].size)
        assertTrue(groups[0].all { it.second != 4L })
    }

    @Test
    fun strictThresholdSplits() {
        val base = DHashes.fromGrays(ramp())
        val near = base xor 0b111L
        val data = listOf(base to 1L, near to 2L)
        assertEquals(0, DHashes.group(data, { it.first }, threshold = 2).size)
        assertEquals(1, DHashes.group(data, { it.first }, threshold = 3).size)
    }

    // ---------- 格式化 ----------

    @Test
    fun bytesFormatting() {
        assertEquals("0 B", Fmt.bytes(0))
        assertEquals("999 B", Fmt.bytes(999))
        assertEquals("1.0 KB", Fmt.bytes(1024))
        assertEquals("1.5 MB", Fmt.bytes((1.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun durationFormatting() {
        assertEquals("0:00", Fmt.duration(0))
        assertEquals("0:09", Fmt.duration(9_800))
        assertEquals("1:05", Fmt.duration(65_000))
    }

    @Test
    fun monthLabelParsing() {
        assertEquals("2024年5月", Fmt.monthLabel("2024-05"))
        assertEquals("坏数据", Fmt.monthLabel("坏数据"))
    }

    private fun at(y: Int, m: Int, d: Int, h: Int = 12): Long =
        Calendar.getInstance().apply {
            clear()
            set(y, m - 1, d, h, 0, 0)
        }.timeInMillis

    @Test
    fun sameMonthDayIgnoresYear() {
        assertTrue(Fmt.sameMonthDay(at(2024, 12, 14), at(2026, 12, 14)))
        assertTrue(!Fmt.sameMonthDay(at(2024, 12, 14), at(2026, 12, 15)))
        assertEquals(2024, Fmt.year(at(2024, 12, 14)))
    }

    // ---------- 实况照片 XMP ----------

    @Test
    fun motionPhotoLegacyOffset() {
        val xmp = """<rdf:Description GCamera:MicroVideo="1" GCamera:MicroVideoVersion="1" GCamera:MicroVideoOffset="5000"/>"""
        val clip = MotionXmp.parseXmp(xmp, 100_000)
        assertEquals(95_000L, clip?.offset)
        assertEquals(5_000L, clip?.length)
        assertTrue(clip!!.isLive)
    }

    @Test
    fun motionPhotoContainerDirectory() {
        val xmp = """
            <Container:Directory><rdf:Seq><rdf:li rdf:parseType="Resource">
            <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="90000"/></rdf:li>
            <rdf:li rdf:parseType="Resource"><Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="6000"/></rdf:li>
            </rdf:Seq></Container:Directory>
        """.trimIndent()
        val clip = MotionXmp.parseXmp(xmp, 100_000)
        assertEquals(94_000L, clip?.offset)
        assertEquals(6_000L, clip?.length)
    }

    @Test
    fun motionPhotoLengthBeforeSemantic() {
        val xmp = """<Container:Item Item:Length="7000" Item:Mime="video/mp4" Item:Semantic="MotionPhoto"/>"""
        val clip = MotionXmp.parseXmp(xmp, 100_000)
        assertEquals(93_000L, clip?.offset)
        assertEquals(7_000L, clip?.length)
    }

    @Test
    fun nonMotionPhotoIsRejected() {
        assertNull(MotionXmp.parseXmp("""<rdf:Description dc:title="hello"/>""", 100_000))
        assertNull(MotionXmp.parseXmp("""<GCamera:MicroVideoOffset="0"/>""", 100_000))
        assertNull(MotionXmp.parseXmp("""<GCamera:MicroVideoOffset="200000"/>""", 100_000))
        assertNull(MotionXmp.parseXmp("""<Item:Semantic="MotionPhoto" Item:Length="999999"/>""", 100_000))
        assertNull(MotionXmp.parseXmp("""<GCamera:MicroVideo="1" GCamera:MicroVideoOffset="5000"/>""", 500))
        assertNull(MotionXmp.parseHead(ByteArray(0), 100_000))
    }

    @Test
    fun motionHeadParsesFromBytes() {
        val xmp = """<x:xmpmeta GCamera:MicroVideo="1" GCamera:MicroVideoOffset="4096"/>"""
        val head = ByteArray(64) + xmp.toByteArray(Charsets.ISO_8859_1)
        val clip = MotionXmp.parseHead(head, 50_000)
        assertEquals(45_904L, clip?.offset)
        assertEquals(4_096L, clip?.length)
    }

    // ---------- 今日回忆 ----------

    private data class Dated(val id: Long, val at: Long)

    @Test
    fun onThisDayKeepsOnlyPastYearsSameMonthDay() {
        val now = at(2026, 12, 14)
        val list = listOf(
            Dated(1, at(2025, 12, 14, 9)),
            Dated(2, at(2025, 12, 14, 20)),
            Dated(3, at(2024, 12, 14, 10)),
            Dated(4, at(2025, 12, 13, 10)), // 昨天，不算
            Dated(5, at(2026, 12, 14, 8)),  // 今年今天，不算
            Dated(6, at(2023, 12, 14, 10)),
        )
        val groups = Memories.group(list, { it.at }, now)
        assertEquals(listOf(2025, 2024, 2023), groups.map { it.year })
        assertEquals(listOf(1, 2, 3), groups.map { it.yearsAgo })
        // 同一年内按拍摄时间倒序
        assertEquals(listOf(2L, 1L), groups[0].items.map { it.id })
        assertEquals(listOf(3L), groups[1].items.map { it.id })
    }

    @Test
    fun onThisDayEmptyWhenNoPastMatch() {
        val now = at(2026, 12, 14)
        val onlyToday = listOf(Dated(1, at(2026, 12, 14)), Dated(2, at(2025, 12, 13)))
        assertEquals(0, Memories.group(onlyToday, { it.at }, now).size)
        assertEquals(0, Memories.group(emptyList<Dated>(), { it.at }, now).size)
    }

    // ---------- 已完成 ----------

    private data class DoneItem(val id: Long, val at: Long, val size: Long)

    @Test
    fun completedSortsByLatestCompletionAndSupportsOtherSorts() {
        val list = listOf(
            DoneItem(1, 100, 50),
            DoneItem(2, 300, 10),
            DoneItem(3, 200, 70),
            DoneItem(4, 400, 90),
            DoneItem(5, 500, 999),
        )
        // 完成顺序（旧 → 新）：1 最早，4 最新；5 从没完成过；3 已重新标成待删除
        val order = listOf(1L, 3L, 2L, 4L)
        val out = Completed.list(
            items = list,
            idOf = { it.id },
            dateOf = { it.at },
            doneOrder = order,
            pendingDelete = setOf(3L),
        )
        assertEquals(listOf(4L, 2L, 1L), out.map { it.id })

        val byCapture = Completed.list(
            items = list,
            idOf = { it.id },
            dateOf = { it.at },
            doneOrder = order,
            pendingDelete = setOf(3L),
            sort = Completed.Sort.CAPTURE,
        )
        assertEquals(listOf(4L, 2L, 1L), byCapture.map { it.id })

        val bySize = Completed.list(
            items = list,
            idOf = { it.id },
            dateOf = { it.at },
            doneOrder = order,
            pendingDelete = emptySet(),
            sort = Completed.Sort.SIZE,
            sizeOf = { it.size },
        )
        assertEquals(listOf(4L, 3L, 1L, 2L), bySize.map { it.id })

        assertTrue(Completed.list(emptyList<DoneItem>(), { it.id }, { it.at }, order, emptySet()).isEmpty())
    }

    // ---------- 导出备份 ----------

    @Test
    fun uniqueNameAvoidsDuplicatesAndBadChars() {
        val taken = HashSet<String>()
        assertEquals("a.jpg", Exporter.uniqueName("a.jpg", taken))
        assertEquals("a(2).jpg", Exporter.uniqueName("a.jpg", taken))
        assertEquals("a(3).jpg", Exporter.uniqueName("a.jpg", taken))
        assertEquals("无后缀", Exporter.uniqueName("无后缀", taken))
        assertEquals("无后缀(2)", Exporter.uniqueName("无后缀", taken))
        assertEquals("a_b.jpg", Exporter.uniqueName("a/b.jpg", taken))
        assertEquals("file", Exporter.uniqueName("   ", taken))
    }

    @Test
    fun zipWritesAllEntriesAndReportsProgress() = runBlocking {
        val data1 = ByteArray(100_000) { (it % 251).toByte() }
        val data2 = "hello".toByteArray()
        val sources = listOf(
            Exporter.Source("a.jpg") { ByteArrayInputStream(data1) },
            Exporter.Source("a.jpg") { ByteArrayInputStream(data2) },
            Exporter.Source("empty.bin") { null },
        )
        val progress = ArrayList<Exporter.Progress>()
        val bos = ByteArrayOutputStream()
        val bytes = Exporter.zip(bos, sources) { progress += it }
        assertEquals((data1.size + data2.size).toLong(), bytes)
        assertEquals(3, progress.size)
        assertEquals(3, progress.last().done)
        assertEquals(3, progress.last().total)
        assertEquals("a(2).jpg", progress[1].current)

        val zin = ZipInputStream(ByteArrayInputStream(bos.toByteArray()))
        val got = LinkedHashMap<String, ByteArray>()
        while (true) {
            val e = zin.nextEntry ?: break
            got[e.name] = zin.readBytes()
        }
        assertEquals(listOf("a.jpg", "a(2).jpg", "empty.bin"), got.keys.toList())
        assertArrayEquals(data1, got["a.jpg"])
        assertArrayEquals(data2, got["a(2).jpg"])
        assertEquals(0, got["empty.bin"]!!.size)
    }

    // ---------- 备份元数据 MANIFEST.json ----------

    private fun sampleManifest() = BackupFormat.Manifest(
        origin = BackupFormat.Origin(
            appVersion = "1.0.0",
            versionCode = 1,
            certSha256 = "ab".repeat(32),
            scope = "ALL",
            exportedAt = 1765756800000L,
        ),
        state = BackupFormat.State(
            pendingDelete = listOf(3L, 8L),
            doneOrder = listOf(1L, 2L, 5L),
            seen = listOf(1L, 2L, 3L, 5L, 8L),
            stats = BackupFormat.Stats(deletedTotal = 2, deletedBytes = 4096, compressedTotal = 1, compressedSaved = 100, organizedTotal = 12, likedTotal = 3),
            settings = BackupFormat.Settings(sensitivity = 2, hapticOn = false, themeMode = "dark", accentIdx = 3),
        ),
        entries = listOf(
            BackupFormat.Entry("photos/IMG_2026 \"夏天\".jpg", 1, "IMG_2026 \"夏天\".jpg", false, 1765000000000L, "相机", 123456L, "11112222333344445555666677778888"),
            BackupFormat.Entry("photos/VID_1.mp4", 2, "VID_1.mp4", true, 1765000001000L, "屏幕录制", 999999L, ""),
        ),
    )

    @Test
    fun manifestRoundTripsThroughJson() {
        val m = sampleManifest()
        val text = BackupFormat.encode(m)
        assertTrue(text.contains("\"format\": \"plasticframe-backup\""))
        val back = BackupFormat.decode(text)
        assertEquals("1.0.0", back.origin.appVersion)
        assertEquals(1, back.origin.versionCode)
        assertEquals("ab".repeat(32), back.origin.certSha256)
        assertEquals("ALL", back.origin.scope)
        assertEquals(1765756800000L, back.origin.exportedAt)
        assertEquals(listOf(3L, 8L), back.state.pendingDelete)
        assertEquals(listOf(1L, 2L, 5L), back.state.doneOrder)
        assertEquals(5, back.state.seen.size)
        assertEquals(12, back.state.stats.organizedTotal)
        assertEquals(3, back.state.stats.likedTotal)
        assertEquals(2, back.state.settings.sensitivity)
        assertTrue(!back.state.settings.hapticOn)
        assertEquals("dark", back.state.settings.themeMode)
        assertEquals(3, back.state.settings.accentIdx)
        assertEquals(2, back.entries.size)
        assertEquals(m.entries[0], back.entries[0])
        assertEquals(m.entries[1], back.entries[1])
    }

    @Test
    fun decodeIsCaseInsensitiveAndIgnoresUnknownFields() {
        val text = """
            { "FMT": 1, "FORMAT": "plasticframe-backup", "formatversion": 1,
              "ExtraFromFuture": {"a": [1, 2, {"b": null}]},
              "STATE": { "PendingDelete": ["5", 6], "futureList": [1,2], "Seen": [5, 6, 6, -1, 0] },
              "entries": [ { "FILE": "photos/a.jpg", "ID": 7, "kind": "video", "unknown": true } ]
            }
        """.trimIndent()
        val m = BackupFormat.decode(text)
        assertEquals(listOf(5L, 6L), m.state.pendingDelete)
        assertEquals(listOf(5L, 6L), m.state.seen)
        assertEquals(1, m.entries.size)
        assertEquals("photos/a.jpg", m.entries[0].file)
        val e = m.entries[0]
        assertEquals("a.jpg", e.name)
        assertTrue(e.isVideo)
        assertEquals(Store.SENSITIVITY_DEFAULT, m.state.settings.sensitivity)
    }

    @Test
    fun badBackupsGiveReadableErrors() {
        fun bad(text: String): String = try {
            BackupFormat.decode(text)
            throw AssertionError("应该拒绝")
        } catch (e: BackupFormat.BadBackupException) {
            e.message ?: ""
        }
        assertTrue(bad("{").contains("不"))
        assertTrue(bad("[1,2,3]").contains("格式不对"))
        assertTrue(bad("""{"format":"other"}""").contains("不是"))
        assertTrue(bad("""{"format":"plasticframe-backup"}""").contains("版本号"))
        assertTrue(bad("""{"format":"plasticframe-backup","formatVersion":99}""").contains("更新版本"))
        assertTrue(bad("""{"format":"plasticframe-backup","formatVersion":1,"x":}""").contains("不"))
    }

    @Test
    fun legacyShiyinBackupFormatStillDecodes() {
        // 旧名「拾影漫游」1.4.0 及以前导出的备份 format 是 shiyin-backup，仍要能读回来
        val m = BackupFormat.decode("""{"format":"shiyin-backup","formatVersion":1,"state":{"pendingDelete":[3,8]}}""")
        assertEquals(listOf(3L, 8L), m.state.pendingDelete)
        assertTrue(BackupFormat.decode("""{"format":"plasticframe-backup","formatVersion":1}""").state.pendingDelete.isEmpty())
    }

    @Test
    fun safeEntryNameRejectsZipSlip() {
        assertEquals("photos/a.jpg", BackupFormat.safeEntryName("photos\\a.jpg"))
        assertEquals("MANIFEST.json", BackupFormat.safeEntryName("/MANIFEST.json"))
        assertNull(BackupFormat.safeEntryName("../evil.txt"))
        assertNull(BackupFormat.safeEntryName("a/../../b"))
        assertNull(BackupFormat.safeEntryName("C:/Windows/x.dll"))
        assertNull(BackupFormat.safeEntryName(""))
        assertNull(BackupFormat.safeEntryName("/"))
    }

    @Test
    fun zipWithMetaWritesManifestFirstAndKeepsBytesExact() = runBlocking {
        val m = sampleManifest()
        val text = BackupFormat.encode(m)
        val data = ByteArray(5000) { it.toByte() }
        val buf = ByteArrayOutputStream()
        val bytes = Exporter.zip(
            buf,
            listOf(Exporter.Source("photos/a.jpg") { ByteArrayInputStream(data) }),
            Exporter.MetaFile(Exporter.MANIFEST_NAME, text),
        )
        assertEquals(data.size.toLong(), bytes)
        val zin = ZipInputStream(ByteArrayInputStream(buf.toByteArray()))
        val names = ArrayList<String>()
        val got = LinkedHashMap<String, ByteArray>()
        while (true) {
            val e = zin.nextEntry ?: break
            names += e.name
            got[e.name] = zin.readBytes()
        }
        assertEquals(listOf(Exporter.MANIFEST_NAME, "photos/a.jpg"), names)
        assertEquals(text, got[Exporter.MANIFEST_NAME]!!.toString(Charsets.UTF_8))
        assertArrayEquals(data, got["photos/a.jpg"])
    }

    @Test
    fun planEntryNamesAreUniqueAndAvoidManifestCollision() {
        val names = Exporter.planEntryNames(emptyList(), listOf("a.jpg", "a.jpg", "MANIFEST.json"))
        assertEquals(listOf("photos/a.jpg", "photos/a(2).jpg", "photos/MANIFEST.json"), names)
        assertEquals(3, names.toSet().size)
    }

    // ---------- 还原合并规则 ----------

    private class MergeHarness(val mode: RestoreMode) {
        var pending = mutableListOf<Long>()
        var done = mutableListOf<Long>()
        var seen = mutableListOf<Long>()
        var stats = BackupFormat.Stats()
        var settings = BackupFormat.Settings()
        var statsCalled = false
        var settingsCalled = false

        fun run(
            remotePending: List<Long>,
            remoteDone: List<Long>,
            remoteSeen: List<Long>,
            local: (Long) -> Boolean = { true },
            capacity: Int = 0,
        ): Exporter.RestoreReport = applyRestoreTo(
            mode = mode,
            remotePending = remotePending,
            remoteDone = remoteDone,
            remoteSeen = remoteSeen,
            remoteStats = BackupFormat.Stats(organizedTotal = 9),
            remoteSettings = BackupFormat.Settings(sensitivity = 3),
            seenCapacity = if (capacity <= 0) 0 else capacity,
            local = local,
            currentPending = pending.toList(),
            currentDone = done.toList(),
            currentSeen = seen.toList(),
            writePending = { pending = it.toMutableList() },
            writeDone = { done = it.toMutableList() },
            writeSeen = { seen = it.toMutableList() },
            addSeenHead = { list, n ->
                // 与 IdFile.addHead 一致：去重后取备份里最新的 n 个，插到本地记录前面
                val merged = (list.distinct().takeLast(n) + seen).distinct().toMutableList()
                if (capacity > 0 && merged.size > capacity) {
                    while (merged.size > capacity) merged.removeAt(0)
                }
                seen = merged
            },
            applyStats = { stats = it; statsCalled = true; true },
            applySettings = { settings = it; settings = it; true },
        )
    }

    @Test
    fun mergeIntoFreshInstallRestoresEverything() {
        val h = MergeHarness(RestoreMode.MERGE)
        val r = h.run(listOf(3L, 8L), listOf(1L, 2L, 5L), listOf(1L, 2L, 3L, 5L, 8L))
        assertEquals(listOf(3L, 8L), h.pending)
        assertEquals(listOf(1L, 2L, 5L), h.done)
        assertEquals(listOf(1L, 2L, 3L, 5L, 8L), h.seen)
        assertEquals(2, r.pendingAdded)
        assertEquals(3, r.doneAdded)
        assertEquals(5, r.seenAdded)
        assertEquals(3, h.settings.sensitivity)
        assertEquals(9, h.stats.organizedTotal)
    }

    @Test
    fun mergeKeepsLocalProgressAndOnlyFillsGaps() {
        // 本地正在用：已看 9，已完成 [5, 9]（9 是新完成的，排最后），待删除 [6]
        val h = MergeHarness(RestoreMode.MERGE)
        h.seen = mutableListOf(1L, 5L, 9L)
        h.done = mutableListOf(5L, 9L)
        h.pending = mutableListOf(6L)
        val r = h.run(
            remotePending = listOf(3L, 8L),
            remoteDone = listOf(1L, 2L, 5L),
            remoteSeen = listOf(1L, 2L, 3L, 5L),
            capacity = 20000,
        )
        // 本地新标了待删除的 6 保留
        assertEquals(listOf(6L, 3L, 8L), h.pending)
        // 5 已在本地完成，不重复；本地新完成的 9 仍在最后（最新）
        assertEquals(listOf(5L, 9L, 1L, 2L), h.done)
        // 备份补进来的在前（更旧），本地原有的 [1, 5, 9] 原顺序接在后面；本地待删除的 6 靠 pending 保住不重复
        assertEquals(listOf(2L, 3L, 8L, 1L, 5L, 9L), h.seen)
        assertEquals(2, r.pendingAdded)
        assertEquals(2, r.doneAdded) // 只补了 1、2
        assertEquals(3, h.settings.sensitivity)
    }

    @Test
    fun mergeRespectsLocalPendingDeleteOverRemoteDone() {
        val h = MergeHarness(RestoreMode.MERGE)
        h.seen = mutableListOf(2L)
        h.pending = mutableListOf(2L)
        h.run(remotePending = emptyList(), remoteDone = listOf(1L, 2L), remoteSeen = listOf(1L, 2L))
        // 2 本地新标了待删除，不能因为备份里是已完成就加回已完成
        assertEquals(listOf(2L), h.pending)
        assertEquals(listOf(1L), h.done)
    }

    @Test
    fun mergeRemotePendingBeatsLocalDoneAndSkipsMissingIds() {
        val h = MergeHarness(RestoreMode.MERGE)
        h.seen = mutableListOf(4L)
        h.done = mutableListOf(4L)
        val r = h.run(
            remotePending = listOf(4L, 99L),
            remoteDone = listOf(98L),
            remoteSeen = listOf(4L, 99L, 98L),
            local = { it != 98L && it != 99L },
        )
        // 本地新完成、备份里是待删除 → 合并模式保留本地决定
        assertEquals(emptyList<Long>(), h.pending)
        assertEquals(listOf(4L), h.done)
        // 不在相册里的 98、99 被跳过；本地已标待删除的 4 保留
        assertEquals(listOf(4L), h.seen)
        assertEquals(0, r.pendingAdded)
        assertEquals(0, r.doneAdded)
    }

    @Test
    fun mergeSeenRespectsCapacityByDroppingOldest() {
        val h = MergeHarness(RestoreMode.MERGE)
        h.seen = mutableListOf(30L, 31L) // 本地最新的两条
        h.run(remotePending = emptyList(), remoteDone = emptyList(), remoteSeen = listOf(10L, 11L, 12L), capacity = 4)
        // 只剩 2 个空位：备份里更旧的 10 被挤掉，11、12 排在本地 30、31 前面
        assertEquals(listOf(11L, 12L, 30L, 31L), h.seen)
    }

    @Test
    fun replaceModeOverwritesRecordsWithBackup() {
        val h = MergeHarness(RestoreMode.REPLACE)
        h.seen = mutableListOf(6L, 9L)
        h.done = mutableListOf(9L)
        h.pending = mutableListOf(6L)
        val r = h.run(
            remotePending = listOf(3L, 8L),
            remoteDone = listOf(1L, 2L, 5L, 8L), // 8 同时在待删除里 → 不进已完成
            remoteSeen = listOf(1L, 2L, 3L, 5L),
            capacity = 20000,
        )
        assertEquals(listOf(3L, 8L), h.pending)
        assertEquals(listOf(1L, 2L, 5L), h.done)
        // 备份的 seen + 待删除 + 已完成按顺序在前，本地被替换掉的待删除 6 / 已完成 9 留在队尾
        assertEquals(listOf(1L, 2L, 3L, 5L, 8L, 6L, 9L), h.seen)
        assertEquals(listOf(6L, 9L), h.seen.takeLast(2))
        assertEquals(1, r.pendingDropped)
        assertEquals(1, r.doneDropped)
    }

    // ---------- 仅元数据导出 + 换位置重新关联 ----------

    @Test
    fun metadataOnlyManifestRoundTripsAndDefaultsForOldBackups() {
        val m = sampleManifest().copy(
            photosIncluded = false,
            entries = listOf(
                BackupFormat.Entry("", 7, "IMG_7.jpg", false, 1765000000000L, "相机", 1234L, "aa11bb22cc33dd44ee55ff6677889900"),
                BackupFormat.Entry("", 8, "VID_8.mp4", true, 1765000001000L, "屏幕录制", 5678L, ""),
            ),
        )
        val text = BackupFormat.encode(m)
        assertTrue(text.contains("\"photosIncluded\": false"))
        assertTrue(text.contains("\"print\": \"aa11bb22cc33dd44ee55ff6677889900\""))
        assertFalse(text.contains("\"status\""))
        assertFalse(text.contains("\"durationMs\""))
        val back = BackupFormat.decode(text)
        assertEquals(false, back.photosIncluded)
        assertEquals(2, back.entries.size)
        assertEquals("", back.entries[0].file)
        assertEquals("IMG_7.jpg", back.entries[0].name)
        assertEquals("aa11bb22cc33dd44ee55ff6677889900", back.entries[0].print)
        assertEquals("", back.entries[1].print)

        // 老备份没有 photosIncluded 字段，按 true（含照片）处理
        val old = BackupFormat.decode("""{"format":"plasticframe-backup","formatVersion":1,"entries":[]}""")
        assertTrue(old.photosIncluded)
        // 仅元数据条目 file 为空也要能读
        val meta = BackupFormat.decode(
            """{"format":"plasticframe-backup","formatVersion":1,"photosIncluded":false,"entries":[{"file":"","id":3,"name":"a.jpg","dateMs":10,"sizeBytes":20}]}""",
        )
        assertEquals(1, meta.entries.size)
        assertEquals("", meta.entries[0].file)
        assertEquals("a.jpg", meta.entries[0].name)
    }

    private fun entry(id: Long, name: String, date: Long, size: Long, print: String = "") =
        BackupFormat.Entry("", id, name, false, date, "相机", size, print)

    @Test
    fun resolveKeepsSameIdAndRematchesMovedOrCopiedPhotos() {
        val manifest = sampleManifest().copy(
            photosIncluded = false,
            entries = listOf(
                entry(10, "a.jpg", 1000, 500),
                entry(20, "b.jpg", 2000, 600),
                entry(30, "c.jpg", 3000, 700),
                entry(40, "d.jpg", 4000, 800),
            ),
            state = BackupFormat.State(
                pendingDelete = listOf(10L, 20L),
                doneOrder = listOf(30L, 40L),
                seen = listOf(10L, 20L, 30L, 40L, 99L),
            ),
        )
        val local = listOf(
            LocalMedia(10, "a.jpg", 1000, 500), // 同一张（即使换了相册目录，ID 没变）
            LocalMedia(500, "b.jpg", 9999, 1), // 同名干扰项
            LocalMedia(200, "b.jpg", 2000, 600), // 换了位置/重新入库，ID 变了
            LocalMedia(400, "d.jpg", 4000, 999), // 文件名+拍摄时间对上，大小略有差异
            // c.jpg 不在本机
        )
        val r = RestoreResolve.resolve(manifest, local)
        assertEquals(3, r.matched)
        assertEquals(2, r.rematched)
        assertEquals(1, r.missing)
        assertEquals(listOf(10L, 200L), r.manifest.state.pendingDelete)
        assertEquals(listOf(400L), r.manifest.state.doneOrder)
        assertEquals(listOf(10L, 200L, 400L), r.manifest.state.seen)
    }

    @Test
    fun resolveSameIdWinsEvenIfNameChangedAndUnrelatedSameNameIsIgnored() {
        val manifest = sampleManifest().copy(
            entries = listOf(
                entry(1, "old_name.jpg", 1000, 500),
                entry(2, "same.jpg", 1000, 500),
                entry(3, "same.jpg", 5000, 900), // 只是同名，时间大小都对不上
            ),
            state = BackupFormat.State(pendingDelete = listOf(1L, 2L, 3L)),
        )
        val local = listOf(
            LocalMedia(1, "renamed.jpg", 1000, 500), // 同一 ID，文件被改名
            LocalMedia(2, "same.jpg", 1000, 500),
            LocalMedia(7, "same.jpg", 7777, 777), // 同名但无关
        )
        val r = RestoreResolve.resolve(manifest, local)
        assertEquals(listOf(1L, 2L), r.manifest.state.pendingDelete)
        assertEquals(2, r.matched)
        assertEquals(1, r.missing)
    }

    @Test
    fun resolveMatchesRenamedMovedPhotoBySizeAndContentPrint() {
        val manifest = sampleManifest().copy(
            photosIncluded = false,
            entries = listOf(
                BackupFormat.Entry("", 70, "old_name.jpg", false, 1000, "相机", 500, "print-70"),
                BackupFormat.Entry("", 71, "x.jpg", false, 2000, "相机", 600, "print-71"),
                BackupFormat.Entry("", 72, "no_print.jpg", false, 3000, "相机", 700, ""),
            ),
            state = BackupFormat.State(pendingDelete = listOf(70L, 71L, 72L)),
        )
        val local = listOf(
            LocalMedia(700, "new_name.jpg", 9999, 500), // 改了名也换了位置，只能靠大小+内容指纹
            LocalMedia(701, "x.jpg", 2000, 600), // 同名+时间直接对上，不需要读指纹
            LocalMedia(702, "other.jpg", 3000, 500),
        )
        val reads = mutableListOf<Long>()
        val prints = mapOf(700L to "print-70", 702L to "print-zzz")
        val r = RestoreResolve.resolve(manifest, local) { lm ->
            reads += lm.id
            prints[lm.id]
        }
        assertEquals(listOf(700L, 701L), r.manifest.state.pendingDelete)
        assertEquals(2, r.matched)
        assertEquals(1, r.byPrint)
        assertEquals(1, r.missing)
        assertTrue(700L in reads)
        assertFalse(701L in reads) // 已经按文件名对上的不读文件
    }

    @Test
    fun contentPrintIsStableAndDistinguishesMiddleOnlyChanges() {
        val head = ByteArray(ContentPrint.SAMPLE) { 1 }
        val tail = ByteArray(ContentPrint.SAMPLE) { 2 }
        val a = ContentPrint.fromParts(1_000_000L, head, tail)
        assertEquals(32, a.length)
        assertEquals(a, ContentPrint.fromParts(1_000_000L, head, tail))
        assertTrue(a != ContentPrint.fromParts(1_000_000L, head, ByteArray(ContentPrint.SAMPLE) { 3 }))
        assertTrue(a != ContentPrint.fromParts(999_999L, head, tail))
        assertEquals("", ContentPrint.fromParts(0L, ByteArray(0), ByteArray(0)))
    }

    @Test
    fun resolveWithoutEntriesFallsBackToSameIds() {
        val manifest = sampleManifest().copy(
            entries = emptyList(),
            state = BackupFormat.State(pendingDelete = listOf(5L, 6L), seen = listOf(5L, 6L, 7L)),
        )
        val r = RestoreResolve.resolve(manifest, listOf(LocalMedia(5, "x.jpg", 1, 1), LocalMedia(6, "y.jpg", 2, 2)))
        assertEquals(0, r.matched)
        assertEquals(0, r.missing)
        assertEquals(listOf(5L, 6L), r.manifest.state.pendingDelete)
        assertEquals(listOf(5L, 6L), r.manifest.state.seen)
    }
}
