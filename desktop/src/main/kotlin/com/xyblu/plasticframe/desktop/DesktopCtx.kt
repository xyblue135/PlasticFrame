package com.xyblu.plasticframe.desktop

import java.io.File

/** 电脑版的固定目录：配置与记录放在 %APPDATA%/PlasticFrame，备份放 下载/可塑帧。 */
object DesktopCtx {
    const val VERSION = "1.1.1"

    /** 可在测试里改到临时目录。 */
    var dataDir: File = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "PlasticFrame")
        private set
    var backupDirOverride: File? = null
    var picturesDirOverride: File? = null

    fun init(dir: File) {
        dataDir = dir
        dir.mkdirs()
    }

    val cacheDir: File get() = File(dataDir, "cache").apply { mkdirs() }

    val backupDir: File
        get() = backupDirOverride ?: run {
            val home = File(System.getProperty("user.home"))
            val downloads = File(home, "Downloads").takeIf { it.isDirectory } ?: home
            File(downloads, "可塑帧").apply { mkdirs() }
        }

    val picturesDir: File
        get() = picturesDirOverride ?: File(System.getProperty("user.home"), "Pictures").apply { mkdirs() }

    val defaultPictures: File
        get() = File(System.getProperty("user.home"), "Pictures")
}
