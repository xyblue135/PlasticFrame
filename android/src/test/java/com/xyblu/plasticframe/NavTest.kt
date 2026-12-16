package com.xyblu.plasticframe

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.xyblu.plasticframe.ui.PlasticFrameApp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 页面跳转回归：导出备份页的「从备份还原整理记录」曾经因为分支顺序点不开（v1.0.0 的 bug）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun exportPageRestoreButtonOpensRestoreScreen() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        compose.setContent { PlasticFrameApp() }
        compose.waitForIdle()

        // 底部导航 → 我的 → 导出备份 → 从备份还原整理记录
        compose.onNodeWithText("我的").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("导出备份").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("从备份还原整理记录").performScrollTo().performClick()
        compose.waitForIdle()

        // 还原页确实打开了（导出页的说明文字不再显示）
        compose.onNodeWithText("从备份还原").assertIsDisplayed()
        compose.onNodeWithText("用文件选择器挑一个 zip").assertIsDisplayed()
    }
}
