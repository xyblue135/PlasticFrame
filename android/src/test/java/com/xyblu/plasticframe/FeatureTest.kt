package com.xyblu.plasticframe

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.RoamOrder
import com.xyblu.plasticframe.data.Shot
import com.xyblu.plasticframe.ui.PlasticFrameTheme
import com.xyblu.plasticframe.ui.RoamScreen
import com.xyblu.plasticframe.ui.ScopeSheet
import com.xyblu.plasticframe.ui.SimilarScreen
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 新需求回归：隐私遮挡、顺序模式、预览放大入口、复合筛选、相似图整组全选/删除。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeatureTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun at(y: Int, m: Int, d: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(y, m - 1, d, 12, 0, 0)
        }.timeInMillis

    private fun shot(
        id: Long,
        video: Boolean = false,
        dateMs: Long,
        album: String = "相机",
    ): Shot = Shot(
        id = id,
        uri = Uri.parse("content://media/external/images/media/$id"),
        isVideo = video,
        dateMs = dateMs,
        bucketId = 1,
        bucketName = album,
        durationMs = if (video) 5_000 else 0,
        sizeBytes = 1_000_000,
        name = "IMG_$id.jpg",
        path = "/storage/emulated/0/Pictures/$album/IMG_$id.jpg",
    )

    private fun basicShots(): List<Shot> = listOf(
        shot(1, dateMs = at(2025, 1, 10)),
        shot(2, dateMs = at(2025, 3, 10)),
        shot(3, dateMs = at(2025, 2, 10)),
    )

    @Test
    fun roamShowsPrivacyShieldFirstThenTapReveals() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(basicShots())
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {}, onPreview = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("已遮挡第一张").assertExists()
        compose.onNodeWithText("点击解除遮挡").assertExists()
        compose.onNodeWithTag("roam-card").assertDoesNotExist()
        compose.onNodeWithText("双击 收藏").assertDoesNotExist()

        compose.onNodeWithTag("privacy-shield").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("privacy-shield").assertDoesNotExist()
        compose.onNodeWithTag("roam-card").assertExists()
        compose.onNodeWithTag("roam-preview").assertExists()
        compose.onNodeWithText("双击 预览").assertExists()
        assertFalse(s.privacyShield)
    }

    @Test
    fun roamOrderDefaultsToNewestFirstAndChipsSwitchModes() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(basicShots())
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {})
            }
        }
        compose.waitForIdle()
        assertEquals(RoamOrder.Mode.DESC, s.orderMode)
        assertEquals(listOf(2L, 3L, 1L), s.queue.map { it.id })

        compose.onNodeWithText("正序").performClick()
        compose.waitForIdle()
        assertEquals(RoamOrder.Mode.ASC, s.orderMode)
        assertEquals(listOf(1L, 3L, 2L), s.queue.map { it.id })

        compose.onNodeWithText("随机").performClick()
        compose.waitForIdle()
        assertEquals(RoamOrder.Mode.RANDOM, s.orderMode)
        assertEquals(setOf(1L, 2L, 3L), s.queue.map { it.id }.toSet())

        compose.onNodeWithText("倒序").performClick()
        compose.waitForIdle()
        assertEquals(RoamOrder.Mode.DESC, s.orderMode)
        assertEquals(listOf(2L, 3L, 1L), s.queue.map { it.id })
    }

    @Test
    fun processedPhotosStayProcessedAfterRestart() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(basicShots()) // 倒序 [2, 3, 1]
        s.advance() // 处理最新一张 2（保留 / 已完成）
        assertTrue(s.seen.contains(2L))
        assertTrue(s.doneOrder.contains(2L))

        // 不手动调用 flushAll：等后台保存线程自动落盘（模拟处理完立刻划掉应用）
        val seenFile = java.io.File(compose.activity.filesDir, "seen.txt")
        val doneFile = java.io.File(compose.activity.filesDir, "done_order.txt")
        val deadline = System.currentTimeMillis() + 3000
        fun saved(f: java.io.File): Boolean =
            f.exists() && runCatching { f.readText().lineSequence().any { it.trim() == "2" } }.getOrDefault(false)
        while (System.currentTimeMillis() < deadline && !(saved(seenFile) && saved(doneFile))) {
            Thread.sleep(20)
        }
        assertTrue("seen.txt 未自动落盘", saved(seenFile))
        assertTrue("done_order.txt 未自动落盘", saved(doneFile))

        // 模拟划掉应用后重启：新建一份状态，从同一目录读回记录
        val s2 = AppState(compose.activity)
        assertTrue(s2.seen.contains(2L))
        assertTrue(s2.doneOrder.contains(2L))
        s2.seedShotsForTest(basicShots())
        // 已处理过的 2 排到未处理之后，重开从还没处理的照片继续
        assertEquals(listOf(3L, 1L, 2L), s2.queue.map { it.id })
    }

    @Test
    fun roamPreviewButtonOpensPreviewCallback() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(basicShots())
        s.privacyShield = false
        var previewed: Long? = null
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {}, onPreview = { previewed = it.id })
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("roam-preview").performClick()
        compose.waitForIdle()
        assertEquals(s.current!!.id, previewed)
    }

    @Test
    fun scopeSheetCombinesTypeMonthAlbumChecks() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(
            listOf(
                shot(1, dateMs = at(2025, 1, 10), album = "相机"),
                shot(2, video = true, dateMs = at(2025, 2, 10), album = "相机"),
                shot(3, dateMs = at(2025, 3, 10), album = "截图"),
                shot(4, dateMs = at(2025, 4, 10), album = "相机"),
            ),
        )
        var closed = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                ScopeSheet(s, onDismiss = { closed = true })
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("符合条件 4 张").assertExists()
        compose.onNodeWithText("全部月份（4 个月）").assertExists()
        compose.onNodeWithText("全部相册（2 个）").assertExists()

        // 取消勾选视频 → 只剩 3 张图片
        compose.onNodeWithTag("scope-type-video").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("符合条件 3 张").assertExists()

        // 打开月份选择，取消 2025-04 → 剩 2 张（1 月、3 月）
        compose.onNodeWithTag("scope-months-pick").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("scope-month-from").assertExists()
        compose.onNodeWithTag("scope-month-to").assertExists()
        compose.onNodeWithTag("scope-month-range-apply").assertExists()
        compose.onNodeWithTag("scope-month-2025-04").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("符合条件 2 张").assertExists()

        // 取消相册「截图」→ 只剩 1 月的相机图片
        compose.onNodeWithTag("scope-album-截图").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("符合条件 1 张").assertExists()

        compose.onNodeWithTag("scope-apply").performClick()
        compose.waitForIdle()
        assertTrue(closed)
        assertTrue(s.showImages)
        assertFalse(s.showVideos)
        assertEquals(setOf("2025-01", "2025-02", "2025-03"), s.filterMonths)
        assertEquals(setOf("相机"), s.filterAlbums)
        assertEquals(listOf(1L), s.filtered().map { it.id })
        assertEquals(1, s.queue.size)
        assertEquals(1L, s.queue.first().id)
    }

    @Test
    fun scopeSheetResetClearsDraftFilters() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(
            listOf(
                shot(1, dateMs = at(2025, 1, 10), album = "相机"),
                shot(2, video = true, dateMs = at(2025, 2, 10), album = "截图"),
            ),
        )
        s.applyFilter(images = true, videos = false, months = setOf("2025-01"), albums = setOf("相机"))
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                ScopeSheet(s, onDismiss = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("符合条件 1 张").assertExists()
        compose.onNodeWithTag("scope-reset").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("符合条件 2 张").assertExists()
        compose.onNodeWithTag("scope-apply").performClick()
        compose.waitForIdle()
        assertEquals(null, s.filterMonths)
        assertEquals(null, s.filterAlbums)
        assertTrue(s.showImages && s.showVideos)
        assertFalse(s.filterActive())
    }

    @Test
    fun similarGroupSelectAllDeleteAllAndPreview() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(
            listOf(
                shot(1, dateMs = at(2025, 1, 1)),
                shot(2, dateMs = at(2025, 1, 2)),
                shot(3, dateMs = at(2025, 2, 1)),
                shot(4, dateMs = at(2025, 2, 2)),
            ),
        )
        val h1 = 0x1111111111111111L
        val h2 = 0x2222222222222222L
        s.simHashes = mapOf(1L to h1, 2L to h1, 3L to h2, 4L to h2)
        s.simScanned = true
        s.simThreshold = 8
        var deleted: List<Long>? = null
        var previewed: Long? = null
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                SimilarScreen(
                    state = s,
                    onDelete = { deleted = it.map { sh -> sh.id } },
                    onPreview = { previewed = it.id },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("找到 2 组 · 共 4 张").assertExists()

        // 全选本组 1（1、2）
        compose.onNodeWithTag("sim-group-select-1").performClick()
        compose.waitForIdle()
        assertEquals(setOf(1L, 2L), s.simSel)
        compose.onNodeWithText("已选 2 张要删").assertExists()

        // 单独预览第 3 张：只触发预览，不动勾选
        compose.onNodeWithTag("sim-preview-3").performClick()
        compose.waitForIdle()
        assertEquals(3L, previewed)
        assertEquals(setOf(1L, 2L), s.simSel)

        // 整组全部删除：一次把组 1 两张交给删除流程
        compose.onNodeWithTag("sim-group-delete-1").performClick()
        compose.waitForIdle()
        assertEquals(listOf(1L, 2L), deleted)

        // 底部全选
        compose.onNodeWithTag("sim-select-all").performClick()
        compose.waitForIdle()
        assertEquals(setOf(1L, 2L, 3L, 4L), s.simSel)

        // 再点组 1 的「取消本组」→ 只剩组 2
        compose.onNodeWithTag("sim-group-select-1").performClick()
        compose.waitForIdle()
        assertEquals(setOf(3L, 4L), s.simSel)
    }
}
