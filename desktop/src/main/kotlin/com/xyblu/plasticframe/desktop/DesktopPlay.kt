package com.xyblu.plasticframe.desktop

import java.awt.Desktop
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** 用系统默认程序打开文件 / 在资源管理器里定位文件。 */
object DesktopPlay {
    fun open(file: File) {
        if (!file.exists()) return
        val ok = runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(file)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!ok) runCatching { ProcessBuilder("explorer.exe", file.absolutePath).start() }
    }

    fun showInExplorer(files: List<File>) {
        val first = files.firstOrNull() ?: return
        val ok = runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(first.parentFile)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!ok) runCatching { ProcessBuilder("explorer.exe", first.parentFile?.absolutePath ?: ".").start() }
    }
}

/** 系统文件选择框（Swing）。在 Compose Desktop 的主线程里直接弹模态框即可。 */
object DesktopDialogs {
    fun chooseFolder(start: File? = null): File? {
        val chooser = JFileChooser(
            start?.takeIf { it.isDirectory }
                ?: DesktopCtx.defaultPictures.takeIf { it.isDirectory }
                ?: File(System.getProperty("user.home") ?: "."),
        )
        chooser.dialogTitle = "选择照片文件夹"
        chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        chooser.isMultiSelectionEnabled = false
        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }

    fun chooseZip(start: File? = null): File? {
        val chooser = JFileChooser(
            start?.takeIf { it.isDirectory } ?: DesktopCtx.backupDir,
        )
        chooser.dialogTitle = "选择「可塑帧」备份 zip"
        chooser.fileSelectionMode = JFileChooser.FILES_ONLY
        chooser.isMultiSelectionEnabled = false
        chooser.fileFilter = FileNameExtensionFilter("可塑帧备份 (*.zip)", "zip")
        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }
}
