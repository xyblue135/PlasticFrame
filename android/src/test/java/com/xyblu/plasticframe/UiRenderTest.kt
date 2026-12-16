package com.xyblu.plasticframe

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.xyblu.plasticframe.ui.MemoryViewer
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.ExportScope
import com.xyblu.plasticframe.data.Shot
import com.xyblu.plasticframe.ui.ExportScreen
import com.xyblu.plasticframe.ui.MeScreen
import com.xyblu.plasticframe.ui.RestoreScreen
import com.xyblu.plasticframe.ui.ReviewScreen
import com.xyblu.plasticframe.ui.RoamScreen
import com.xyblu.plasticframe.ui.PlasticFrameApp
import com.xyblu.plasticframe.ui.PlasticFrameTheme
import com.xyblu.plasticframe.ui.SimilarScreen
import com.xyblu.plasticframe.ui.TodayMemoryScreen
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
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
class UiRenderTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shots(): List<Shot> {
        val now = System.currentTimeMillis()
        return listOf(
            Shot(1, Uri.parse("content://media/external/images/media/1"), false, now, 1001, "相机", 0, 4_200_000),
            Shot(2, Uri.parse("content://media/external/video/media/2"), true, now - 86_400_000L, 1002, "屏幕录制", 42_000, 88_000_000),
            Shot(3, Uri.parse("content://media/external/images/media/3"), false, now - 3L * 86_400_000L, 1001, "相机", 0, 3_100_000),
        )
    }

    private fun state(): AppState {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots())
        return s
    }

    @Test
    fun permissionGate() {
        compose.setContent { PlasticFrameApp() }
        compose.waitForIdle()
        shoot("01-授权页")
    }

    @Test
    fun roamLight() {
        val s = state()
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {}, onOpenMemories = {})
            }
        }
        compose.waitForIdle()
        shoot("02-漫游-浅色")
    }

    @Test
    fun roamDark() {
        val s = state()
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("dark", 2) {
                RoamScreen(s, onOpenScope = {}, onOpenMemories = {})
            }
        }
        compose.waitForIdle()
        shoot("03-漫游-深色")
    }

    @Test
    fun reviewEmpty() {
        val s = state()
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                ReviewScreen(s, onDelete = {}, onShare = {})
            }
        }
        compose.waitForIdle()
        shoot("04-待办-空")
    }

    @Test
    fun reviewWithItems() {
        val s = state()
        s.pendingDelete.add(1L)
        s.pendingDelete.add(3L)
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                ReviewScreen(s, onDelete = {}, onShare = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("待删除 2").assertExists()
        compose.onNodeWithText("已完成 0").assertExists()
        compose.onNodeWithText("待处理", substring = true).assertDoesNotExist()
        // 最近标入的 3 在最前
        assertEquals(listOf(3L, 1L), s.pendingDeleteShots().map { it.id })
        shoot("05-待办-有待删")
    }

    private fun at(y: Int, m: Int, d: Int, h: Int = 12): Long =
        Calendar.getInstance().apply {
            clear()
            set(y, m - 1, d, h, 0, 0)
        }.timeInMillis

    @Test
    fun todayMemory() {
        val s = AppState(compose.activity)
        val now = at(2026, 12, 14)
        s.seedShotsForTest(
            listOf(
                Shot(11, Uri.parse("content://media/external/images/media/11"), false, at(2025, 12, 14, 9), 1001, "相机", 0, 4_100_000),
                Shot(12, Uri.parse("content://media/external/images/media/12"), false, at(2024, 12, 14, 18), 1001, "相机", 0, 3_200_000),
                Shot(13, Uri.parse("content://media/external/images/media/13"), false, at(2025, 12, 13, 10), 1001, "相机", 0, 2_000_000),
                Shot(14, Uri.parse("content://media/external/video/media/14"), true, at(2024, 12, 14, 8), 1002, "屏幕录制", 12_000, 9_000_000),
            ),
        )
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                TodayMemoryScreen(s, nowMs = now, onBack = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("2 年前的今天").assertExists()
        compose.onNodeWithText("1 年前的今天").assertExists()
        shoot("09-今日回忆")
    }

    @Test
    fun todayMemoryEmpty() {
        val s = state()
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                TodayMemoryScreen(s, nowMs = at(2030, 1, 1), onBack = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("往年今天还没拍过照片").assertExists()
        shoot("10-今日回忆-空")
    }

    @Test
    fun similarIdle() {
        val s = state()
        compose.setContent {
            PlasticFrameTheme("light", 1) {
                SimilarScreen(s, onDelete = {})
            }
        }
        compose.waitForIdle()
        shoot("06-相似-未扫描")
    }

    @Test
    fun mePage() {
        val s = state()
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                MeScreen(
                    state = s,
                    themeMode = "system",
                    accentIdx = 0,
                    hapticOn = true,
                    onTheme = {},
                    onAccent = {},
                    onHaptic = {},
                    onCompress = {},
                    onTrash = {},
                    onExport = {},
                    onClearSeen = {},
                    onRestore = {},
                )
            }
        }
        compose.waitForIdle()
        shoot("07-我的")
    }

    @Test
    fun restoreScreen() {
        val s = state()
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RestoreScreen(s, onBack = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("从备份还原").assertExists()
        compose.onNodeWithText("用文件选择器挑一个 zip").assertExists()
        shoot("17-从备份还原")
    }

    @Test
    fun reviewDoneTab() {
        val s = state()
        s.seen.add(1L)
        s.seen.add(2L)
        s.seen.add(3L)
        s.doneOrder.add(1L)
        s.doneOrder.add(2L)
        s.doneOrder.add(3L)
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                ReviewScreen(s, onDelete = {}, onShare = {}, onExport = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("已完成 3").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("最新完成").assertExists()
        compose.onNodeWithText("按拍摄时间").assertExists()
        compose.onNodeWithText("导出备份").assertExists()
        // 默认按完成顺序，最新完成的 3 排第一
        assertEquals(listOf(3L, 2L, 1L), s.completedShots().map { it.id })
        shoot("11-待办-已完成")
    }

    @Test
    fun doneCanBeRemarkedAsPendingDelete() {
        val s = state()
        listOf(1L, 2L, 3L).forEach {
            s.seen.add(it)
            s.doneOrder.add(it)
        }
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                ReviewScreen(s, onDelete = {}, onShare = {}, onExport = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("已完成 3").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("done-pick-2").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("已选 1 项").assertExists()
        compose.onNodeWithText("移入待删除").assertExists()
        shoot("15-待办-已完成-勾选")

        compose.onNodeWithText("移入待删除").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("已完成 2").assertExists()
        assertTrue(s.pendingDelete.contains(2L))
        assertEquals(listOf(3L, 1L), s.completedShots().map { it.id })
        assertEquals(listOf(2L), s.pendingDeleteShots().map { it.id })

        compose.onNodeWithText("待删除 1").performClick()
        compose.waitForIdle()
        shoot("16-待办-已改标待删除")
    }

    @Test
    fun exportScreen() {
        val s = state()
        s.seen.add(1L)
        s.seen.add(2L)
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                ExportScreen(s, initialScope = ExportScope.ALL, onBack = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("全部照片").assertExists()
        compose.onNodeWithText("已完成照片").assertExists()
        shoot("12-导出备份-全部")
        compose.onNodeWithText("已完成照片").performClick()
        compose.waitForIdle()
        shoot("13-导出备份-已完成")
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp-mdpi")
    fun narrowScreenWithScope() {
        val s = AppState(compose.activity)
        s.seedShotsForTest(shots().map { it.copy(bucketName = "qq") })
        s.privacyShield = false
        s.chooseBucket("qq")
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {}, onOpenMemories = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("scope-button").assertExists()
        compose.onNodeWithText("已筛：qq").assertExists()
        shoot("14-窄屏-范围")
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp-mdpi")
    fun narrowScreen() {
        val s = state()
        s.privacyShield = false
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                RoamScreen(s, onOpenScope = {}, onOpenMemories = {})
            }
        }
        compose.waitForIdle()
        shoot("08-窄屏320")
    }

    @Test
    fun memoryViewerShowsPathAndPinchZooms() {
        val shot = shots().first().copy(path = "/storage/emulated/0/Pictures/可塑帧示例/demo_01.jpg")
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                MemoryViewer(shot, onClose = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("/storage/emulated/0/Pictures/可塑帧示例/demo_01.jpg").assertExists()
        compose.onNodeWithText("双指放大 · 双击还原").assertExists()
        compose.onNodeWithTag("memory-viewer").performTouchInput {
            // 双指从中间向两侧拉开（Compose 测试里直接操作两个 pointer）
            down(0, center + Offset(-40f, 0f))
            down(1, center + Offset(40f, 0f))
            moveTo(0, center + Offset(-70f, 0f))
            moveTo(1, center + Offset(70f, 0f))
            moveTo(0, center + Offset(-110f, 0f))
            moveTo(1, center + Offset(110f, 0f))
            moveTo(0, center + Offset(-140f, 0f))
            moveTo(1, center + Offset(140f, 0f))
            up(0)
            up(1)
        }
        compose.waitForIdle()
        compose.onNodeWithText("双击还原").assertExists()
    }

    @Test
    fun similarShowsPathAndHowItCompares() {
        val s = AppState(compose.activity)
        val seeded = shots().mapIndexed { i, sh ->
            sh.copy(path = "/storage/emulated/0/Pictures/可塑帧示例/demo_$i.jpg")
        }
        s.seedShotsForTest(seeded)
        // 1 和 3 指纹相同 → 一组
        s.simHashes = mapOf(1L to 1234L, 3L to 1234L)
        s.simScanned = true
        s.simThreshold = 8
        compose.setContent {
            PlasticFrameTheme("light", 0) {
                SimilarScreen(s, onDelete = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("找到 1 组 · 共 2 张").assertExists()
        compose.onNodeWithText("怎么比较的？").assertExists()
        compose.onNodeWithText("/storage/emulated/0/Pictures/可塑帧示例/demo_0.jpg").assertExists()
        compose.onNodeWithText("dHash 感知哈希 · 仅本机比对").assertExists()
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        val v: View = compose.activity.window.decorView
        if (v.width == 0 || v.height == 0) {
            v.measure(
                View.MeasureSpec.makeMeasureSpec(1179, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2553, View.MeasureSpec.EXACTLY),
            )
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val out = File("build/screenshots/$name.png")
        out.parentFile?.mkdirs()
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
