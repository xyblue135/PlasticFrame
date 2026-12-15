package com.xyblu.plasticframe

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.desktop.DesktopCtx
import com.xyblu.plasticframe.ui.PlasticFrameApp
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class DesktopUiTest {

    private lateinit var tmp: File
    private lateinit var dataDir: File
    private lateinit var album: File

    private fun pngBytes(rgb: Int): ByteArray {
        val img = java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (y in 0 until 32) for (x in 0 until 32) img.setRGB(x, y, rgb xor (x * 5) xor (y * 3))
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "png", out)
        return out.toByteArray()
    }

    @Before
    fun setUp() {
        tmp = Files.createTempDirectory("pf-desktop-ui").toFile()
        dataDir = File(tmp, "data")
        album = File(tmp, "album").apply { mkdirs() }
        DesktopCtx.init(dataDir)
        DesktopCtx.backupDirOverride = File(tmp, "backups").apply { mkdirs() }
        DesktopCtx.picturesDirOverride = File(tmp, "pictures").apply { mkdirs() }
        for (i in 1..3) {
            File(album, "IMG_000$i.png").apply {
                writeBytes(pngBytes(0x111111 * i))
                setLastModified(1_700_000_000_000L + i * 1000L)
            }
        }
        val state = AppState(dataDir)
        state.store.folders = listOf(album.absolutePath)
        state.flushAll()
    }

    @After
    fun tearDown() {
        DesktopCtx.backupDirOverride = null
        DesktopCtx.picturesDirOverride = null
        runCatching { tmp.deleteRecursively() }
    }

    @Test
    fun mainScreensRenderAndExportOffersMetadataOnly() = runComposeUiTest {
        setContent { PlasticFrameApp() }
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("我的").fetchSemanticsNodes().isNotEmpty() &&
                onAllNodesWithText("已看 0 / 3").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("我的").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("导出备份").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("导出备份").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("只导出整理记录（仅元数据，不含照片）").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("只导出整理记录（仅元数据，不含照片）").performClick()
        waitUntil(timeoutMillis = 3_000) { onAllNodesWithText("将导出 3 项整理记录（仅元数据，不含照片）").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("从备份还原整理记录").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("从备份还原").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun clickExportActuallyWritesMetadataOnlyZip() = runComposeUiTest {
        setContent { PlasticFrameApp() }
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("我的").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("我的").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("导出备份").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("导出备份").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("只导出整理记录（仅元数据，不含照片）").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("只导出整理记录（仅元数据，不含照片）").performClick()
        waitUntil(timeoutMillis = 3_000) { onAllNodesWithText("开始导出").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("开始导出").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("已导出").fetchSemanticsNodes().isNotEmpty() }
        val zips = DesktopCtx.backupDir.listFiles { f -> f.name.endsWith(".zip") }?.toList().orEmpty()
        assertEquals(1, zips.size)
        assertTrue(zips[0].name.startsWith("可塑帧元数据-"))
    }
}
