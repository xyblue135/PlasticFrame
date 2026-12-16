package com.xyblu.plasticframe

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.xyblu.plasticframe.data.LiveClip
import com.xyblu.plasticframe.data.LivePhoto
import com.xyblu.plasticframe.data.Shot
import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** 实况照片：从合成的「JPEG 头 + XMP + MP4 尾巴」里检测、抽取（走 Robolectric 的 ContentResolver 流）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LivePhotoTest {

    private fun bytes(live: Boolean): ByteArray {
        val mp4 = ByteArray(6000).also { b ->
            "0000ftypisom".toByteArray().copyInto(b, 0)
            for (i in 12 until b.size) b[i] = (i % 251).toByte()
        }
        val prefix = if (live) {
            val head = ByteArray(2048) { 0x11 }
            val xmp = """<x:xmpmeta xmlns:GCamera="http://ns.google.com/photos/1.0/camera/" GCamera:MicroVideo="1" GCamera:MicroVideoVersion="1" GCamera:MicroVideoOffset="${mp4.size}"/>"""
                .toByteArray(Charsets.ISO_8859_1)
            head + xmp
        } else {
            ByteArray(4096) { 0x22 }
        }
        return prefix + mp4
    }

    @Test
    fun detectAndExtractMotionPhoto() {
        runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val uri = Uri.parse("content://media/external/images/media/9001")
        val data = bytes(live = true)
        Shadows.shadowOf(ctx.contentResolver)
            .registerInputStreamSupplier(uri) { ByteArrayInputStream(data) }
        val shot = Shot(9001, uri, isVideo = false, dateMs = 0, bucketId = 1, bucketName = "相机", durationMs = 0, sizeBytes = data.size.toLong())

        val clip = LivePhoto.detect(ctx, shot)
        assertNotNull(clip)
        assertEquals(6000L, clip!!.length)
        assertEquals((data.size - 6000).toLong(), clip.offset)
        assertEquals(clip, LivePhoto.cached(shot))

        val out = LivePhoto.extract(ctx, shot, clip)
        assertNotNull(out)
        assertTrue(out!!.isFile)
        assertEquals(6000L, out.length())
        val got = out.readBytes()
        assertEquals("ftyp", String(got, 4, 4, Charsets.ISO_8859_1))
        // 第二次直接复用缓存文件
        val again = LivePhoto.extract(ctx, shot, clip)
        assertEquals(out.absolutePath, again?.absolutePath)
        out.delete()
        }
    }

    @Test
    fun plainImageIsNotLive() {
        runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val uri = Uri.parse("content://media/external/images/media/9002")
        val data = bytes(live = false)
        Shadows.shadowOf(ctx.contentResolver)
            .registerInputStreamSupplier(uri) { ByteArrayInputStream(data) }
        val shot = Shot(9002, uri, isVideo = false, dateMs = 0, bucketId = 1, bucketName = "相机", durationMs = 0, sizeBytes = data.size.toLong())
        assertNull(LivePhoto.detect(ctx, shot))
        assertNull(LivePhoto.extract(ctx, shot, LiveClip(3000, 0)))
        }
    }
}
