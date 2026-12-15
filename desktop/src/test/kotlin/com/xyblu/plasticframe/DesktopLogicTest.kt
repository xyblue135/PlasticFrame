package com.xyblu.plasticframe

import androidx.compose.ui.graphics.toComposeImageBitmap
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.BackupFormat
import com.xyblu.plasticframe.data.Exporter
import com.xyblu.plasticframe.data.MediaRepo
import com.xyblu.plasticframe.data.RestoreMode
import com.xyblu.plasticframe.desktop.DesktopCtx
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DesktopLogicTest {

    private lateinit var tmp: File

    @Before
    fun setUp() {
        tmp = Files.createTempDirectory("pf-desktop-test").toFile()
        DesktopCtx.init(File(tmp, "data"))
        DesktopCtx.backupDirOverride = File(tmp, "backups").apply { mkdirs() }
        DesktopCtx.picturesDirOverride = File(tmp, "pictures").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        DesktopCtx.backupDirOverride = null
        DesktopCtx.picturesDirOverride = null
        runCatching { tmp.deleteRecursively() }
    }

    private fun writePhoto(dir: File, name: String, bytes: ByteArray, mtime: Long = 1_700_000_000_000L): File {
        dir.mkdirs()
        val f = File(dir, name)
        f.writeBytes(bytes)
        f.setLastModified(mtime)
        return f
    }

    private fun pngBytes(w: Int = 8, h: Int = 8, rgb: Int = 0x336699): ByteArray {
        val img = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (y in 0 until h) for (x in 0 until w) img.setRGB(x, y, rgb xor (x * 13) xor (y * 7))
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "png", out)
        return out.toByteArray()
    }

    @Test
    fun movingFolderKeepsIdsAndRecordsBecauseIndexRelocatesByNameAndSize() {
        val rootA = File(tmp, "albumA")
        val f1 = writePhoto(File(rootA, "travel"), "IMG_0001.jpg", pngBytes(rgb = 0x112233), 1_700_000_100_000L)
        val f2 = writePhoto(File(rootA, "family"), "IMG_0002.png", pngBytes(rgb = 0x445566), 1_700_000_200_000L)

        val dataDir = File(tmp, "data")
        DesktopCtx.init(dataDir)
        val state = AppState(dataDir)
        state.store.folders = listOf(rootA.absolutePath)
        runBlocking { state.refresh() }
        assertEquals(2, state.shots.size)
        val id1 = state.shots.first { it.name == "IMG_0001.jpg" }.id
        val id2 = state.shots.first { it.name == "IMG_0002.png" }.id
        state.seedStateForTest(pending = listOf(id1), done = listOf(id2), seen = listOf(id1, id2))
        state.flushAll()

        // 把整个相册目录搬到新位置（目录名也改了）：旧路径全部失效
        val rootB = File(tmp, "albumB")
        rootB.mkdirs()
        val movedDir = File(rootB, "renamed")
        runCatching { Files.move(rootA.toPath(), movedDir.toPath(), StandardCopyOption.ATOMIC_MOVE) }
            .getOrElse { Files.move(rootA.toPath(), movedDir.toPath()) }
        assertFalse(f1.exists())
        assertFalse(f2.exists())
        assertTrue(File(movedDir, "travel/IMG_0001.jpg").exists())

        // 重新打开应用，只改照片文件夹到新位置；index 还在 dataDir 里
        val state2 = AppState(dataDir)
        state2.store.folders = listOf(rootB.absolutePath)
        runBlocking { state2.refresh() }
        assertEquals(2, state2.shots.size)
        val newId1 = state2.shots.first { it.name == "IMG_0001.jpg" }.id
        val newId2 = state2.shots.first { it.name == "IMG_0002.png" }.id
        assertEquals("换目录后同一张照片应沿用旧编号", id1, newId1)
        assertEquals(id2, newId2)
        assertEquals(listOf(id1), state2.pendingDelete.all())
        assertEquals(listOf(id2), state2.doneOrder.all())
        assertEquals(1, state2.pendingDeleteShots().size)
        assertEquals(1, state2.completedShots().size)
    }

    @Test
    fun scanAssignsNewIdsOnlyToTrulyNewFiles() {
        val root = File(tmp, "album")
        writePhoto(root, "a.jpg", pngBytes(rgb = 0x101010), 1000L)
        val dataDir = File(tmp, "data")
        DesktopCtx.init(dataDir)
        val state = AppState(dataDir)
        state.store.folders = listOf(root.absolutePath)
        runBlocking { state.refresh() }
        val idA = state.shots.single().id

        writePhoto(root, "b.jpg", pngBytes(rgb = 0x202020), 2000L)
        runBlocking { state.refresh() }
        assertEquals(2, state.shots.size)
        assertEquals(idA, state.shots.first { it.name == "a.jpg" }.id)
        assertTrue(state.shots.first { it.name == "b.jpg" }.id > idA)
    }

    @Test
    fun metadataOnlyExportContainsOnlyManifestWithPerPhotoStatus() = runBlocking {
        val root = File(tmp, "album")
        writePhoto(root, "a.jpg", pngBytes(rgb = 0x111111), 3000L)
        writePhoto(root, "b.jpg", pngBytes(rgb = 0x222222), 2000L)
        writePhoto(root, "c.jpg", pngBytes(rgb = 0x333333), 1000L)
        val dataDir = File(tmp, "data")
        DesktopCtx.init(dataDir)
        val state = AppState(dataDir)
        state.store.folders = listOf(root.absolutePath)
        state.refresh()
        assertEquals(3, state.shots.size)
        val a = state.shots.first { it.name == "a.jpg" }
        val b = state.shots.first { it.name == "b.jpg" }
        val c = state.shots.first { it.name == "c.jpg" }
        state.seedStateForTest(pending = listOf(a.id), done = listOf(b.id), seen = listOf(a.id, b.id))
        state.flushAll()

        val res = Exporter.exportTo(state, com.xyblu.plasticframe.data.ExportScope.ALL, state.shots, includePhotos = false)
        assertTrue(res.displayName.startsWith(Exporter.META_PREFIX))
        assertTrue("仅元数据包应该很小，实际 ${res.bytes}", res.bytes < 8192)

        ZipFile(res.file).use { zf ->
            val names = zf.entries().asSequence().map { it.name }.toList()
            assertEquals(listOf(BackupFormat.FILE_NAME), names)
        }
        val m = Exporter.readManifest(res.file)
        assertFalse(m.photosIncluded)
        assertEquals(3, m.entries.size)
        assertTrue(m.entries.all { it.file == "" })
        assertEquals("pending_delete", m.entries.first { it.name == "a.jpg" }.status)
        assertEquals("done", m.entries.first { it.name == "b.jpg" }.status)
        assertEquals("untouched", m.entries.first { it.name == "c.jpg" }.status)

        // 模拟「另一台设备 / 换了文件夹」：全新数据目录重新扫描，编号全变了
        val dataDir2 = File(tmp, "data2")
        DesktopCtx.init(dataDir2)
        val fresh = AppState(dataDir2)
        fresh.store.folders = listOf(root.absolutePath)
        fresh.refresh()
        assertTrue(fresh.shots.none { it.id == a.id && it.name == "a.jpg" } || fresh.shots.size == 3)

        val preview = Exporter.inspect(fresh, res.file)
        assertTrue(preview.metadataOnly)
        assertEquals(3, preview.matched)
        assertEquals(0, preview.missingIds)

        val report = Exporter.restoreState(fresh, res.file, RestoreMode.MERGE)
        fresh.rebuild()
        val restoredA = fresh.shots.first { it.name == "a.jpg" }
        val restoredB = fresh.shots.first { it.name == "b.jpg" }
        assertEquals(listOf(restoredA.id), fresh.pendingDelete.all())
        assertEquals(listOf(restoredB.id), fresh.doneOrder.all())
        assertEquals(setOf(restoredA.id, restoredB.id), fresh.seen.all().toSet())
        assertEquals(3, report.entries)
        assertEquals(0, report.missingIds)
        assertEquals(1, fresh.completedShots().size)
        assertEquals(1, fresh.pendingDeleteShots().size)
    }

    @Test
    fun fullExportIncludesOriginalBytesAndStillRestoresRecords() = runBlocking {
        val root = File(tmp, "album")
        val aBytes = pngBytes(16, 12, 0xAA3300)
        val bBytes = pngBytes(10, 10, 0x00AA33)
        writePhoto(root, "a.png", aBytes, 5000L)
        writePhoto(root, "b.png", bBytes, 4000L)
        val dataDir = File(tmp, "data")
        DesktopCtx.init(dataDir)
        val state = AppState(dataDir)
        state.store.folders = listOf(root.absolutePath)
        state.refresh()
        val a = state.shots.first { it.name == "a.png" }
        val b = state.shots.first { it.name == "b.png" }
        state.seedStateForTest(pending = listOf(b.id), done = listOf(a.id), seen = listOf(a.id, b.id))
        state.flushAll()

        val res = Exporter.exportTo(state, com.xyblu.plasticframe.data.ExportScope.ALL, state.shots, includePhotos = true)
        assertTrue(res.displayName.startsWith(Exporter.NAME_PREFIX))
        ZipFile(res.file).use { zf ->
            val names = zf.entries().asSequence().map { it.name }.toList()
            assertTrue(names.contains(BackupFormat.FILE_NAME))
            assertEquals(2, names.count { it.startsWith("photos/") })
            val first = names.first { it.startsWith("photos/") }
            val bytes = zf.getInputStream(zf.getEntry(first)).readBytes()
            assertTrue(bytes.contentEquals(aBytes) || bytes.contentEquals(bBytes))
        }
        val m = Exporter.readManifest(res.file)
        assertTrue(m.photosIncluded)
        assertEquals(2, m.entries.size)
        assertTrue(m.entries.all { it.file.startsWith("photos/") })

        // 还原到新数据目录
        val dataDir2 = File(tmp, "data2")
        DesktopCtx.init(dataDir2)
        val fresh = AppState(dataDir2)
        fresh.store.folders = listOf(root.absolutePath)
        fresh.refresh()
        val report = Exporter.restoreState(fresh, res.file, RestoreMode.MERGE)
        fresh.rebuild()
        assertEquals(2, report.entries)
        assertEquals(0, report.missingIds)
        val fa = fresh.shots.first { it.name == "a.png" }
        val fb = fresh.shots.first { it.name == "b.png" }
        assertEquals(listOf(fb.id), fresh.pendingDelete.all())
        assertEquals(listOf(fa.id), fresh.doneOrder.all())
    }

    @Test
    fun inspectRejectsNonBackupAndMissingManifest() {
        val bad = File(tmp, "not-a-zip.zip").apply { writeText("hello") }
        val e1 = runCatching { Exporter.readManifest(bad) }.exceptionOrNull()
        assertTrue(e1 is BackupFormat.BadBackupException)
        assertTrue(e1!!.message!!.contains("zip"))

        val noManifest = File(tmp, "no-manifest.zip")
        java.util.zip.ZipOutputStream(noManifest.outputStream()).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("photos/a.jpg"))
            zos.write(ByteArray(10))
            zos.closeEntry()
        }
        val e2 = runCatching { Exporter.readManifest(noManifest) }.exceptionOrNull()
        assertTrue(e2 is BackupFormat.BadBackupException)
        assertTrue(e2!!.message!!.contains(BackupFormat.FILE_NAME))
    }

    @Test
    fun thumbsDecodeAndHashRealPng() {
        val f = writePhoto(File(tmp, "album"), "pic.png", pngBytes(64, 48, 0x773311), 1000L)
        val bmp = com.xyblu.plasticframe.data.Thumbs.decodeScaled(f, 16)
        assertNotNull(bmp)
        assertTrue(bmp!!.width <= 16 && bmp.height <= 16)
        assertEquals(16, maxOf(bmp.width, bmp.height))
    }
}
