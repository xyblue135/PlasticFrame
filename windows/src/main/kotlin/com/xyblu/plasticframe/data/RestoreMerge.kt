package com.xyblu.plasticframe.data

/**
 * 还原备份时的状态合并规则（纯函数，好测）。
 *
 * 约定：各列表都是「旧 → 新」的插入顺序。还原到一台刚装好的新设备时本地为空，
 * 结果就是备份里的样子；还原到一台正在用的设备时：
 *  - 合并（MERGE，推荐）：本地已有的记录原样保留，并把本地新产生的排后面（更新）；
 *    只把备份里有、本地没有的缺口补上，超出容量的删最旧的，绝不清掉本地近期的整理结果。
 *  - 替换（REPLACE）：记录完全变成备份里的样子（设置与统计仍按「取大」更新）。
 */
fun applyRestoreTo(
    mode: RestoreMode,
    remotePending: List<Long>,
    remoteDone: List<Long>,
    remoteSeen: List<Long>,
    remoteStats: BackupFormat.Stats,
    remoteSettings: BackupFormat.Settings,
    seenCapacity: Int = 20000,
    local: (Long) -> Boolean,
    currentPending: List<Long>,
    currentDone: List<Long>,
    currentSeen: List<Long>,
    writePending: (List<Long>) -> Unit,
    writeDone: (List<Long>) -> Unit,
    writeSeen: (List<Long>) -> Unit,
    addSeenHead: (List<Long>, Int) -> Unit,
    applyStats: (BackupFormat.Stats) -> Boolean,
    applySettings: (BackupFormat.Settings) -> Boolean,
): Exporter.RestoreReport {
    val pendingRemote = remotePending.filter(local)
    val doneRemote = remoteDone.filter(local)
    val seenRemote = remoteSeen.filter(local)

    var pendingAdded = 0
    var pendingDropped = 0
    var doneAdded = 0
    var doneDropped = 0
    var seenAdded = 0

    if (mode == RestoreMode.REPLACE) {
        // 记录完全变成备份的样子；本地原来在 seen 里的记录（当前不在待删除/已完成里的）垫在前面（更旧），
        // 备份记录按原顺序在后，本地被丢弃的待删除/已完成也留进 seen 队尾，避免替换后被当成没看过
        val pendingSet = pendingRemote.toHashSet()
        val doneNext = doneRemote.filter { it !in pendingSet }
        val curPendingSet = currentPending.toHashSet()
        val curDoneSet = currentDone.toHashSet()
        pendingDropped = currentPending.count { it !in pendingSet }
        doneDropped = currentDone.count { it !in doneNext.toHashSet() }
        pendingAdded = pendingRemote.count { it !in curPendingSet }
        doneAdded = doneNext.count { it !in curDoneSet }
        val keptLocal = (currentPending + currentDone).filter(local)
        val keptSet = keptLocal.toHashSet()
        val seenFinal = (currentSeen.filter { it !in keptSet } + seenRemote + pendingRemote + doneNext + keptLocal)
            .distinct()
            .let { if (seenCapacity > 0 && it.size > seenCapacity) it.takeLast(seenCapacity) else it }
        seenAdded = seenFinal.count { it !in currentSeen.toHashSet() }
        writePending(pendingRemote)
        writeDone(doneNext)
        writeSeen(seenFinal)
    } else {
        val curPending = currentPending.toHashSet()
        val curDone = currentDone.toHashSet()
        val pendingSet = pendingRemote.toHashSet()
        val toPending: List<Long>
        val toDone: List<Long>
        if (currentPending.isEmpty() && currentDone.isEmpty() && currentSeen.isEmpty()) {
            // 刚装好的空设备：直接套用备份里的记录，顺序原样保留
            toPending = pendingRemote
            toDone = doneRemote.filter { it !in pendingSet }
            pendingAdded = pendingRemote.size
            doneAdded = toDone.size
            if (pendingRemote.isNotEmpty() || toDone.isNotEmpty()) {
                writePending(pendingRemote)
                writeDone(toDone)
            }
        } else {
            // 本地已有的决定一律保留（本地已完成 vs 备份待删除 → 保留完成；本地待删除 vs 备份已完成 → 保留待删除），
            // 只把备份里有、本地没有记录的缺口补上
            toPending = pendingRemote.filter { it !in curPending && it !in curDone }
            pendingAdded = toPending.size
            toDone = doneRemote.filter { it !in curDone && it !in curPending && it !in pendingSet }
            doneAdded = toDone.size
            if (toPending.isNotEmpty()) writePending(currentPending + toPending)
            if (toDone.isNotEmpty()) writeDone(currentDone + toDone)
        }
        val baseline = curPending + curDone + currentSeen.toHashSet()
        val addAll = (seenRemote + pendingRemote + doneRemote + toPending + toDone + curPending).distinct()
        val missing = addAll.filter { it !in baseline }
        seenAdded = missing.size
        if (missing.isNotEmpty() && slackOrUnlimited(seenCapacity, currentSeen.size) > 0) {
            // 只把本地 currentSeen 里还没有的新 id 插到队首（视为更旧），本地已有记录保持原顺序（更新），
            // 超出容量由 IdFile 挤掉最旧的；seenCapacity <= 0 表示不限容量
            addSeenHead(missing, slackOrUnlimited(seenCapacity, currentSeen.size))
        }
    }

    val statsUpdated = applyStats(remoteStats)
    val settingsApplied = applySettings(remoteSettings)
    return Exporter.RestoreReport(
        mode = mode.name,
        pendingAdded = pendingAdded,
        pendingDropped = pendingDropped,
        doneAdded = doneAdded,
        doneDropped = doneDropped,
        doneUpdated = 0,
        seenAdded = seenAdded,
        statsUpdated = if (statsUpdated) 1 else 0,
        settingsApplied = settingsApplied,
        entries = 0,
        missingIds = 0,
    )
}

private fun slackOrUnlimited(capacity: Int, current: Int): Int =
    if (capacity <= 0) Int.MAX_VALUE else (capacity - current).coerceAtLeast(0)
