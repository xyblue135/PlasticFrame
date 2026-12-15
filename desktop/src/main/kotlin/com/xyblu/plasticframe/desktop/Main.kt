package com.xyblu.plasticframe.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.xyblu.plasticframe.ui.PlasticFrameApp
import java.awt.Dimension
import java.io.File
import javax.swing.UIManager
import org.jetbrains.skia.Image

private fun defaultDataDir(): File {
    System.getProperty("plasticframe.dataDir")?.takeIf { it.isNotBlank() }?.let { return File(it) }
    val appData = System.getenv("APPDATA")
    return if (!appData.isNullOrBlank()) {
        File(appData, "PlasticFrame")
    } else {
        File(System.getProperty("user.home") ?: ".", ".plasticframe")
    }
}

fun main() {
    DesktopCtx.init(defaultDataDir())
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    application {
        val icon = remember {
            runCatching {
                val bytes = Thread.currentThread().contextClassLoader.getResourceAsStream("icon.jpg")?.use { it.readBytes() }
                    ?: error("no icon")
                BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
            }.getOrNull()
        }
        val state = rememberWindowState(width = 430.dp, height = 900.dp)
        Window(
            onCloseRequest = ::exitApplication,
            title = "可塑帧 PlasticFrame",
            icon = icon,
            state = state,
        ) {
            javax.swing.SwingUtilities.invokeLater {
                runCatching { window.minimumSize = Dimension(360, 560) }
            }
            PlasticFrameApp()
        }
    }
}
