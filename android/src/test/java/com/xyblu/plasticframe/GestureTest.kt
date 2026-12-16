package com.xyblu.plasticframe

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.Completed
import com.xyblu.plasticframe.data.Shot
import com.xyblu.plasticframe.data.Store
import com.xyblu.plasticframe.ui.RoamScreen
import com.xyblu.plasticframe.ui.PlasticFrameTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GestureTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shots(): List<Shot> {
        val now = System.currentTimeMillis()
        return (1L..4L).map { i ->
            Shot(i, Uri.parse("content://media/external/images/media/$i"), false, now - i * 1000, 1, "相机", 0, 3_000_000)
        }
    }

    @Test
    fun swipeLeftAdvances() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {})
            }
        }
        compose.waitForIdle()
        assertEquals(0, s.cursor)
        compose.onNodeWithTag("roam-card").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(1, s.cursor)
    }

    @Test
    fun swipeUpAddsToPendingDelete() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("roam-card").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals(1, s.pendingDelete.size())
        assertTrue(s.cursor >= 1)
    }

    @Test
    fun undoAfterSwipeUpRestoresPendingDeleteAndCursor() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("roam-card").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals(1, s.pendingDelete.size())
        assertEquals(1, s.cursor)
        assertTrue(s.undo() != null)
        assertEquals(0, s.pendingDelete.size())
        assertEquals(0, s.pendingDeleteShots().size)
        assertEquals(0, s.cursor)
        assertEquals(0, s.seen.size())
        assertEquals(0, s.completedShots().size)
    }

    @Test
    fun pendingDeleteShowsLatestMarkedFirst() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        s.toDelete(s.shotById(1L)!!)
        s.toDelete(s.shotById(3L)!!)
        s.toDelete(s.shotById(2L)!!)
        assertEquals(listOf(2L, 3L, 1L), s.pendingDeleteShots().map { it.id })
        assertEquals(listOf(2L, 3L, 1L), s.pendingDelete.all().asReversed())
    }

    @Test
    fun completedRanksByLatestCompletionAndCanBeRemarked() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        // shots() 里 1 拍摄最新、2 更早
        val s1 = s.shotById(1L)!!
        val s2 = s.shotById(2L)!!
        s.toDelete(s1)
        s.dropFromPendingDelete(listOf(1L)) // 1 撤回 → 算完成
        s.toDelete(s2)
        s.dropFromPendingDelete(listOf(2L)) // 2 更晚完成 → 排最前
        assertEquals(listOf(2L, 1L), s.completedShots().map { it.id })
        assertEquals(listOf(1L, 2L), s.completedShots(Completed.Sort.CAPTURE).map { it.id })

        // 已完成里重新标记为待删除：从已完成消失，出现在待删除最前
        s.markPendingDelete(listOf(2L))
        assertEquals(listOf(1L), s.completedShots().map { it.id })
        assertEquals(listOf(2L), s.pendingDeleteShots().map { it.id })
        assertTrue(s.pendingDelete.contains(2L))

        // 再从待删除撤回 → 变回最新完成的，排最前
        s.dropFromPendingDelete(listOf(2L))
        assertEquals(listOf(2L, 1L), s.completedShots().map { it.id })
        assertEquals(0, s.pendingDelete.size())
    }

    @Test
    fun swipeDownKeepsAndAdvances() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("roam-card").performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals(0, s.pendingDelete.size())
        assertEquals(1, s.cursor)
        // 下滑不再进「待处理」，而是算保留（已完成）
        assertEquals(1, s.completedShots().size)
    }

    @Test
    fun headerButtonOpensMemories() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        var opened = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(
                    s,
                    onOpenScope = {},
                    onOpenMemories = { opened = true },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("今日回忆").performClick()
        compose.waitForIdle()
        assertTrue(opened)
    }

    @Test
    fun scopeChipShowsPrefixAfterChoosing() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots().map { it.copy(bucketName = "qq") })
        s.privacyShield = false
        s.chooseBucket("qq")
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("scope-button").assertExists()
        compose.onNodeWithText("已筛：qq").assertExists()
        assertEquals(setOf("qq"), s.filterAlbums)
    }

    @Test
    fun scopeChipShowsPrefixForMonth() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        s.privacyShield = false
        val m = com.xyblu.plasticframe.data.Fmt.month(s.shots.first().dateMs)
        s.chooseMonth(m)
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("scope-button").assertExists()
        compose.onNodeWithText("已筛：$m").assertExists()
    }

    @Test
    fun undoButtonHasTextAndWorksAfterSwipe() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {})
            }
        }
        compose.waitForIdle()
        // 撤销按钮是「图标 + 文字」
        compose.onNodeWithText("撤销").assertExists()
        compose.onNodeWithTag("roam-card").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(1, s.cursor)
        compose.onNodeWithTag("undo-button").performClick()
        compose.waitForIdle()
        assertEquals(0, s.cursor)
        assertEquals(0, s.seen.size())
    }

    @Test
    fun defaultSensitivityKeepsOriginalThresholdAndHigherIsMoreResponsive() {
        assertEquals(84f, Store.sensitivityDp(Store.SENSITIVITY_DEFAULT))
        assertEquals(Store.SENSITIVITY_DEFAULT, Store.SENSITIVITY_MIN + 1)
        assertTrue(Store.sensitivityDp(2) < Store.sensitivityDp(1))
        assertTrue(Store.sensitivityDp(0) > Store.sensitivityDp(1))

        // 默认档（84dp）下约 70dp 的小上滑不触发；设成「高」（56dp）后同样的滑动触发待删除
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {})
            }
        }
        compose.waitForIdle()
        val smallUp = 70f
        compose.onNodeWithTag("roam-card").performTouchInput {
            swipe(start = Offset(centerX, centerY), end = Offset(centerX, centerY - smallUp * density), durationMillis = 200)
        }
        compose.waitForIdle()
        assertEquals(0, s.pendingDelete.size())
        assertEquals(0, s.cursor)

        compose.runOnIdle { s.store.sensitivity = 2 } // 高 → 触发距离 56dp
        compose.waitForIdle()
        // 高灵敏度下 140dp（约 420px > 触发距离 168px；但小于默认档的 252px），用默认 swipeUp 的整段距离
        compose.onNodeWithTag("roam-card").performTouchInput {
            swipe(start = Offset(centerX, bottom - 20f * density), end = Offset(centerX, top + 20f * density), durationMillis = 200)
        }
        compose.waitForIdle()
        assertEquals(1, s.pendingDelete.size())
        assertEquals(1, s.cursor)
    }
}
