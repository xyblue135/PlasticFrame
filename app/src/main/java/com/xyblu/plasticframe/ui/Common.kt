package com.xyblu.plasticframe.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xyblu.plasticframe.data.LiveClip
import com.xyblu.plasticframe.data.LivePhoto
import com.xyblu.plasticframe.data.Shot
import com.xyblu.plasticframe.data.Thumbs

@Composable
fun rememberShotBitmap(shot: Shot?, px: Int): Bitmap? {
    val ctx = LocalContext.current
    var bmp by remember(shot?.id, px) { mutableStateOf(shot?.let { Thumbs.cached(it.id, px) }) }
    LaunchedEffect(shot?.id, px) {
        if (shot != null && bmp == null) {
            bmp = Thumbs.load(ctx, shot, px)
        }
    }
    return bmp
}

/** 这张图是不是实况照片；先读内存里已查过的结果，没有再去读文件头。 */
@Composable
fun rememberLiveClip(shot: Shot?): LiveClip? {
    val ctx = LocalContext.current
    var clip by remember(shot?.id) { mutableStateOf(shot?.let { LivePhoto.cached(it) }) }
    LaunchedEffect(shot?.id) {
        if (shot != null && clip == null) {
            clip = LivePhoto.detect(ctx, shot)
        }
    }
    return clip
}

@Composable
fun ShotThumb(
    shot: Shot,
    modifier: Modifier = Modifier,
    px: Int = 240,
    radius: Dp = 8.dp,
    badge: String? = null,
) {
    val palette = P
    val bmp = rememberShotBitmap(shot, px)
    val image = remember(bmp) { bmp?.asImageBitmap() }
    Box(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(palette.surfaceAlt),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (shot.isVideo) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x66000000))
                    .padding(6.dp),
            ) {
                Glyph(GlyphKind.PLAY, Color.White, 14.dp, 1.4.dp)
            }
        }
        if (badge != null) {
            Text(
                text = badge,
                color = Color.White,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0x99000000))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
fun Chip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = P
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) palette.accent else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) palette.accent else palette.line,
                shape = RoundedCornerShape(50),
            )
            .clickable { onClick() }
            .padding(horizontal = 13.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            color = if (selected) palette.accentOn else palette.sub,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun Tag(text: String, color: Color, bg: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = color,
        fontSize = 11.sp,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
