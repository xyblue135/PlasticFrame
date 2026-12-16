package com.xyblu.plasticframe.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** 全局状态：相册快照、漫游队列、几份 id 记录。 */
class AppState(val ctx: Context) {

    companion object {
        /** 当前还在系统相册里的照片 / 视频 id 集合（还原时用来跳过已经不存在的 id）。 */
        fun idsInAlbum(ctx: Context): Set<Long> = runCatching { MediaRepo(ctx).load().map { it.id }.toHashSet() }
            .getOrDefault(emptySet())
    }

    /** 状态变化后立即在后台写盘的单独线程：不卡手势，也不怕处理完马上划掉应用来不及保存。 */
    private val saver = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pf-state-save").apply { isDaemon = true }
    }
    private val saveQueued = AtomicBoolean(false)

    val store = Store(ctx)
    val seen = IdFile(File(ctx.filesDir, "seen.txt"), capacity = 20000)
    val pendingDelete = IdFile(File(ctx.filesDir, "pending_delete.txt"))

    private val doneFile = File(ctx.filesDir, "done_order.txt")
    private val doneFileExisted = doneFile.exists()

    /** 完成顺序（旧 → 新）：滑走保留、或从待删除里撤回来的照片会追加到末尾。 */
    val doneOrder = IdFile(doneFile, capacity = 20000)
    val hashCache = HashCache(File(ctx.filesDir, "hashes.tsv"))
    val trash = TrashStore(ctx)

    // ---------- 相似图：扫描结果与勾选放在全局状态里，切去漫游再回来不会清空 ----------
    /** id → 64 位 dHash；null 表示还没扫过。只存 id，相册刷新/删图后自动按最新 shots 过滤。 */
    var simHashes by mutableStateOf<Map<Long, Long>?>(null)
    var simScanned by mutableStateOf(false)
    var simScanning by mutableStateOf(false)
    var simDone by mutableIntStateOf(0)
    var simTotal by mutableIntStateOf(0)
    var simLimit by mutableIntStateOf(500)
    var simThreshold by mutableIntStateOf(4)
    var simSel by mutableStateOf<Set<Long>>(emptySet())

    /** 扫描当前相册的相似图指纹；期间切页也会继续跑（调用方用 App 级 scope 启动）。 */
    suspend fun scanSimilar() {
        if (simScanning) return
        simScanning = true
        simScanned = false
        simDone = 0
        val source = if (simLimit > 0) shots.take(simLimit) else shots
        simTotal = source.size
        val out = HashMap<Long, Long>(source.size)
        var completed = false
        try {
            withContext(Dispatchers.IO) {
                var i = 0
                for (s in source) {
                    val cached = hashCache.get(s.id, s.dateMs)
                    val h = cached ?: Thumbs.hash(ctx, s)?.also { hashCache.put(s.id, s.dateMs, it) }
                    if (h != null) out[s.id] = h
                    i++
                    if (i % 16 == 0) withContext(Dispatchers.Main) { simDone = i }
                }
                hashCache.prune(shots.map { it.id }.toHashSet())
                hashCache.save()
            }
            completed = true
        } finally {
            simScanning = false
            if (completed) {
                simDone = simTotal
                simHashes = out
                // 不预选：删哪张必须由使用者亲手勾
                simSel = emptySet()
                simScanned = true
            }
        }
    }

    init {
        // 「待处理」模块已移除，清掉旧版本留下的记录文件
        File(ctx.filesDir, "pending_later.txt").delete()
        // 从 1.2.0 升级：老用户只有浏览记录，没有单独的完成顺序，按浏览先后补一份
        if (!doneFileExisted) {
            for (id in seen.all()) {
                if (!pendingDelete.contains(id)) doneOrder.add(id)
            }
        }
    }

    var shots by mutableStateOf<List<Shot>>(emptyList())
        private set

    var loading by mutableStateOf(true)
        private set

    // ---------- 漫游范围（类型 + 月份 + 相册 可叠加筛选）与顺序 ----------
    var showImages by mutableStateOf(true)
        private set

    var showVideos by mutableStateOf(true)
        private set

    /** null = 全部月份；emptySet = 一个都没勾（没有照片）；否则只显示这些 yyyy-MM。 */
    var filterMonths by mutableStateOf<Set<String>?>(null)
        private set

    /** null = 全部相册；否则只显示这些相册。 */
    var filterAlbums by mutableStateOf<Set<String>?>(null)
        private set

    /** 漫游顺序：默认按拍摄时间倒序（最新在前），可切随机 / 正序。 */
    var orderMode by mutableStateOf(RoamOrder.Mode.DESC)
        private set

    /** 每次启动应用后第一张先遮挡，防止误把隐私照片展示给别人；点一下解除，进程内一直有效。 */
    var privacyShield by mutableStateOf(true)

    var queue by mutableStateOf<List<Shot>>(emptyList())
        private set

    var cursor by mutableIntStateOf(0)
        private set

    private val history = ArrayList<Shot>()

    val current: Shot? get() = queue.getOrNull(cursor)
    val peek: Shot? get() = queue.getOrNull(cursor + 1)
    val total: Int get() = queue.size

    suspend fun refresh() {
        loading = true
        shots = withContext(Dispatchers.IO) { MediaRepo(ctx).load() }
        loading = false
        rebuild()
    }

    fun chooseOrder(mode: RoamOrder.Mode) {
        if (orderMode == mode) return
        orderMode = mode
        rebuild()
    }

    fun applyFilter(images: Boolean, videos: Boolean, months: Set<String>?, albums: Set<String>?) {
        showImages = images
        showVideos = videos
        filterMonths = months
        filterAlbums = albums
        rebuild()
    }

    fun clearFilter() = applyFilter(true, true, null, null)

    /** 是否有任何筛选条件生效（默认全选不算）。 */
    fun filterActive(): Boolean =
        !showImages || !showVideos || filterMonths != null || filterAlbums != null

    /** 单张照片是否同时满足类型 / 月份 / 相册条件。 */
    fun matches(s: Shot, images: Boolean, videos: Boolean, months: Set<String>?, albums: Set<String>?): Boolean =
        (if (s.isVideo) videos else images) &&
            (months == null || Fmt.month(s.dateMs) in months) &&
            (albums == null || s.bucketName in albums)

    /** 按给定草稿条件算符合张数（排除已标待删除的），给筛选面板实时显示用。 */
    fun matchingCount(images: Boolean, videos: Boolean, months: Set<String>?, albums: Set<String>?): Int {
        val del = pendingDelete.all().toHashSet()
        return shots.count { it.id !in del && matches(it, images, videos, months, albums) }
    }

    /** 兼容旧入口：按单类型设置（全部 / 仅图片 / 仅视频）。 */
    fun chooseKind(k: MediaKind) = when (k) {
        MediaKind.ALL -> applyFilter(true, true, filterMonths, filterAlbums)
        MediaKind.IMAGE -> applyFilter(true, false, filterMonths, filterAlbums)
        MediaKind.VIDEO -> applyFilter(false, true, filterMonths, filterAlbums)
    }

    /** 兼容旧入口：单相册筛选。 */
    fun chooseBucket(b: String?) = applyFilter(showImages, showVideos, filterMonths, b?.let { setOf(it) })

    /** 兼容旧入口：单月份筛选。 */
    fun chooseMonth(m: String?) = applyFilter(showImages, showVideos, m?.let { setOf(it) }, filterAlbums)

    fun filtered(): List<Shot> {
        val del = pendingDelete.all().toHashSet()
        return shots.filter {
            it.id !in del && matches(it, showImages, showVideos, filterMonths, filterAlbums)
        }
    }

    fun rebuild() {
        queue = RoamOrder.order(
            items = filtered(),
            idOf = { it.id },
            dateOf = { it.dateMs },
            seen = seen.all().toHashSet(),
            mode = orderMode,
        )
        cursor = 0
        history.clear()
    }

    fun buckets(): List<Pair<String, Int>> =
        shots.groupingBy { it.bucketName }.eachCount().entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }

    fun months(): List<Pair<String, Int>> =
        shots.groupingBy { Fmt.month(it.dateMs) }.eachCount().entries
            .sortedByDescending { it.key }
            .map { it.key to it.value }

    fun shotById(id: Long): Shot? = shots.firstOrNull { it.id == id }

    /** 待删除列表：最近标入的排最前；已不在相册里的旧记录自动略过。 */
    fun pendingDeleteShots(): List<Shot> =
        pendingDelete.all().asReversed().mapNotNull { shotById(it) }

    /** 浏览记录里仍留在相册里的张数（外部删掉的照片不计入显示）。 */
    fun seenLiveCount(): Int = shots.count { seen.contains(it.id) }

    private fun markCompleted(id: Long) {
        doneOrder.remove(id)
        doneOrder.add(id)
    }

    /** 滑走一张：记入已浏览，左右滑 / 下滑都算保留（已完成）。 */
    fun advance() {
        current?.let {
            seen.add(it.id)
            markCompleted(it.id)
            history.add(it)
            store.organizedTotal = store.organizedTotal + 1
            store.bumpStats()
        }
        if (cursor < queue.size) cursor++
        requestSave()
    }

    /** 上滑：标为待删除。记进 history，点「撤回」能反悔。 */
    fun toDelete(shot: Shot) {
        pendingDelete.add(shot.id)
        doneOrder.remove(shot.id)
        seen.add(shot.id)
        history.add(shot)
        store.organizedTotal = store.organizedTotal + 1
        store.bumpStats()
        if (cursor < queue.size) cursor++
        requestSave()
    }

    /** 已完成里的照片重新标记为待删除。 */
    fun markPendingDelete(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val set = ids.toHashSet()
        pendingDelete.addAll(ids)
        doneOrder.removeAll(ids)
        // 队列尾部可能还排着这些已看过的照片，顺手摘掉，别在漫游里再冒出来
        if (queue.any { it.id in set }) {
            val removedBefore = queue.take(cursor).count { it.id in set }
            queue = queue.filter { it.id !in set }
            cursor = (cursor - removedBefore).coerceIn(0, queue.size)
        }
        store.bumpStats()
        requestSave()
    }

    /** 撤销上一步：把刚才那张放回队首并清掉「已看」标记。 */
    fun undo(): Shot? {
        if (history.isEmpty()) return null
        val last = history.removeAt(history.lastIndex)
        seen.remove(last.id)
        pendingDelete.remove(last.id)
        doneOrder.remove(last.id)
        if (cursor > 0) cursor--
        store.organizedTotal = (store.organizedTotal - 1).coerceAtLeast(0)
        store.bumpStats()
        requestSave()
        return last
    }

    /** 从待删除里撤回（点 ×）：照片回到已完成，算作刚刚完成、排最前。 */
    fun dropFromPendingDelete(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        pendingDelete.removeAll(ids)
        for (id in ids) {
            if (seen.contains(id)) markCompleted(id)
        }
        store.bumpStats()
        requestSave()
    }

    fun recordDeleted(count: Int, bytes: Long) {
        store.deletedTotal = store.deletedTotal + count
        store.deletedBytes = store.deletedBytes + bytes
        store.bumpStats()
        requestSave()
    }

    fun recordCompressed(count: Int, saved: Long) {
        store.compressedTotal = store.compressedTotal + count
        store.compressedSaved = store.compressedSaved + saved
        store.bumpStats()
        requestSave()
    }

    /**
     * 每次改完记录立刻调用：统计（SharedPreferences）马上落，三份 id 文件交给后台线程原子写入。
     * 极端情况下连「处理完 → 立刻划掉应用」也不会丢刚处理的那张。
     */
    fun requestSave() {
        store.flush()
        if (saveQueued.compareAndSet(false, true)) {
            saver.execute {
                saveQueued.set(false)
                runCatching {
                    seen.flush()
                    pendingDelete.flush()
                    doneOrder.flush()
                }
            }
        }
    }

    fun flushAll() {
        store.flush()
        seen.flush()
        pendingDelete.flush()
        doneOrder.flush()
        hashCache.save()
    }

    /** 系统删完之后，把这些从内存里的相册快照和队列里摘掉（不重建队列，避免跳位）。 */
    fun removeFromAlbum(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val set = ids.toHashSet()
        shots = shots.filter { it.id !in set }
        queue = queue.filter { it.id !in set }
        if (cursor > queue.size) cursor = queue.size
        pendingDelete.removeAll(set)
        doneOrder.removeAll(set)
        store.bumpStats()
        requestSave()
    }

    fun clearSeen() {
        seen.clear()
        doneOrder.clear()
        rebuild()
        requestSave()
    }

    /** 已完成：漫游里看过并保留、且仍在相册里的照片；默认最新完成的在最前。 */
    fun completedShots(sort: Completed.Sort = Completed.Sort.COMPLETED): List<Shot> = Completed.list(
        items = shots,
        idOf = { it.id },
        dateOf = { it.dateMs },
        doneOrder = doneOrder.all(),
        pendingDelete = pendingDelete.all().toHashSet(),
        sort = sort,
        sizeOf = { it.sizeBytes },
    )

    // ---------- 备份快照 / 还原 ----------

    /** 把应用侧整理状态打成快照，写进备份包的 MANIFEST.json。 */
    fun snapshot(): BackupFormat.State = BackupFormat.State(
        pendingDelete = pendingDelete.all(),
        doneOrder = doneOrder.all(),
        seen = seen.all(),
        stats = BackupFormat.Stats(
            deletedTotal = store.deletedTotal,
            deletedBytes = store.deletedBytes,
            compressedTotal = store.compressedTotal,
            compressedSaved = store.compressedSaved,
            organizedTotal = store.organizedTotal,
            likedTotal = store.likedTotal,
        ),
        settings = BackupFormat.Settings(
            sensitivity = store.sensitivity,
            hapticOn = store.hapticOn,
            themeMode = store.themeMode,
            accentIdx = store.accentIdx,
        ),
    )

    /**
     * 还原整理状态（详见 [applyRestoreTo]）。默认把 [BackupFormat.Manifest.state] 合并回当前状态。
     * [local] 判断一个 id 现在是否还在相册里：不在的（卸载重装后 MediaStore id 会重新编号，
     * 或者照片本来就被别处删了）跳过，不写进记录，避免「幽灵待删除」。
     */
    fun applyRestore(
        manifest: BackupFormat.Manifest,
        mode: RestoreMode,
        local: (Long) -> Boolean,
    ): Exporter.RestoreReport {
        val remote = manifest.state
        var statsChanged = false
        var settingsChanged = false
        val report = applyRestoreTo(
            mode = mode,
            remotePending = remote.pendingDelete,
            remoteDone = remote.doneOrder,
            remoteSeen = remote.seen,
            remoteStats = remote.stats,
            remoteSettings = remote.settings,
            seenCapacity = 20000,
            local = local,
            currentPending = pendingDelete.all(),
            currentDone = doneOrder.all(),
            currentSeen = seen.all(),
            writePending = { list -> pendingDelete.replaceAll(list) },
            writeDone = { list -> doneOrder.replaceAll(list) },
            writeSeen = { list -> seen.replaceAll(list) },
            addSeenHead = { list, n -> seen.addHead(list, n) },
            applyStats = { st ->
                // 统计取「大的」：换签名重装后本地归零，恢复成备份值；没重装就保留本地更高的累计
                val changed = st.deletedTotal > store.deletedTotal ||
                    st.deletedBytes > store.deletedBytes ||
                    st.compressedTotal > store.compressedTotal ||
                    st.compressedSaved > store.compressedSaved ||
                    st.organizedTotal > store.organizedTotal ||
                    st.likedTotal > store.likedTotal
                if (changed) {
                    store.deletedTotal = maxOf(store.deletedTotal, st.deletedTotal)
                    store.deletedBytes = maxOf(store.deletedBytes, st.deletedBytes)
                    store.compressedTotal = maxOf(store.compressedTotal, st.compressedTotal)
                    store.compressedSaved = maxOf(store.compressedSaved, st.compressedSaved)
                    store.organizedTotal = maxOf(store.organizedTotal, st.organizedTotal)
                    store.likedTotal = maxOf(store.likedTotal, st.likedTotal)
                    store.bumpStats()
                }
                statsChanged = changed
                changed
            },
            applySettings = { se ->
                var changed = false
                if (store.sensitivity != se.sensitivity) {
                    store.sensitivity = se.sensitivity
                    changed = true
                }
                if (store.hapticOn != se.hapticOn) {
                    store.hapticOn = se.hapticOn
                    changed = true
                }
                if (store.themeMode != se.themeMode) {
                    store.themeMode = se.themeMode
                    changed = true
                }
                if (store.accentIdx != se.accentIdx) {
                    store.accentIdx = se.accentIdx
                    changed = true
                }
                settingsChanged = changed
                changed
            },
        ).copy(statsUpdated = 0, settingsApplied = false)
        requestSave()
        return report.copy(
            statsUpdated = if (statsChanged) 1 else 0,
            settingsApplied = settingsChanged,
            entries = manifest.entries.size,
            missingIds = manifest.entries.count { !local(it.id) },
        )
    }

    /** 只给渲染测试用的注入入口。 */
    @androidx.annotation.VisibleForTesting
    fun seedShotsForTest(list: List<Shot>) {
        shots = list
        loading = false
        rebuild()
    }

    /** 测试用：直接注入记录，省得一条条走手势。 */
    @androidx.annotation.VisibleForTesting
    fun seedStateForTest(pending: List<Long>, done: List<Long>, seen: List<Long>) {
        pendingDelete.replaceAll(pending)
        doneOrder.replaceAll(done)
        this.seen.replaceAll(seen)
    }
}
