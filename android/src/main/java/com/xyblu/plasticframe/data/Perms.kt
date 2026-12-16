package com.xyblu.plasticframe.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

enum class MediaKind { ALL, IMAGE, VIDEO }

object Perms {

    fun needed(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    fun has(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 34) {
            // 选了「部分照片」时只给 VISUAL_USER_SELECTED，也要能用
            if (check(ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)) return true
        }
        if (Build.VERSION.SDK_INT >= 33) {
            return check(ctx, Manifest.permission.READ_MEDIA_IMAGES) ||
                check(ctx, Manifest.permission.READ_MEDIA_VIDEO)
        }
        return check(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun check(ctx: Context, p: String): Boolean =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
}
