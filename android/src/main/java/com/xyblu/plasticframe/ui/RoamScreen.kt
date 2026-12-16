package com.xyblu.plasticframe.ui

import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xyblu.plasticframe.data.AppState
import com.xyblu.plasticframe.data.Fmt
import com.xyblu.plasticframe.data.LiveClip
import com.xyblu.plasticframe.data.LivePhoto
import com.xyblu.plasticframe.data.RoamOrder
import com.xyblu.plasticframe.data.Shot
import com.xyblu.plasticframe.data.Thumbs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

enum class SwipeDir { LEFT, RIGHT, UP, DOWN }

/** 往后预取几张（下一张 + 下下张）。 */
private const val PREFETCH_AHEAD = 2

@Composable
fun RoamScreen(
    state: AppState,
    onOpenScope: (() -> Unit)?,
    onOpenMemories: (() -> Unit)? = null,
    onPreview: ((Shot) -> Unit)? = null,
) {
    val palette = P
    val ctx = LocalContext.current
    var hint by remember { mutableStateOf<String?>(null) }
    var playing by remember(state.current?.id) { mutableStateOf(false) }

    LaunchedEffect(hint) {
        if (hint != null) {
            delay(1500)
            hint = null
        }
    }

    // 计数只算当前筛选范围内的照片（类型 + 月份 + 相册组合筛选后）
    val seenStamp = state.seen.stamp
    val delStamp = state.pendingDelete.stamp
    val seenLive = remember(
        seenStamp, delStamp, state.shots,
        state.showImages, state.showVideos, state.filterMonths, state.filterAlbums,
    ) {
        state.filtered().count { state.seen.contains(it.id) }
    }

    // 预加载：接下来两张的 1280px 预览图 + 实况检测。不随滑动取消，滑走后照样能落进缓存。
    LaunchedEffect(state.cursor, state.queue) {
        val ahead = (1..PREFETCH_AHEAD).mapNotNull { state.queue.getOrNull(state.cursor + it) }
        if (ahead.isEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO + NonCancellable) {
            ahead.forEach { s ->
                runCatching { LivePhoto.detect(ctx, s) }
                runCatching { Thumbs.load(ctx, s, 1280) }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(palette.bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 14.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "可塑帧",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.text,
                        )
                        Spacer(Modifier.width(8.dp))
                        // 复合范围筛选按钮：放在标题旁边
                        val filterOn = state.filterActive()
                        Row(
                            Modifier
                                .testTag("scope-button")
                                .clip(RoundedCornerShape(50))
                                .background(if (filterOn) palette.accent else palette.surface)
                                .border(
                                    1.dp,
                                    if (filterOn) palette.accent else palette.line,
                                    RoundedCornerShape(50),
                                )
                                .clickable { onOpenScope?.invoke() }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "范围",
                                fontSize = 11.5.sp,
                                color = if (filterOn) palette.accentOn else palette.sub,
                                fontWeight = if (filterOn) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                    Text(
                        "已看 $seenLive / ${state.total}",
                        fontSize = 12.sp,
                        color = palette.sub,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (onOpenMemories != null) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .border(1.dp, palette.line, RoundedCornerShape(50))
                            .clickable { onOpenMemories() }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Text(
                            "今日回忆",
                            fontSize = 12.sp,
                            color = palette.accent,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                val canUndo = state.cursor > 0
                val undoBg = if (canUndo) palette.surfaceAlt else palette.surface
                val undoTint = if (canUndo) palette.text else palette.line
                val undoLine = if (canUndo) palette.accent else palette.line
                Row(
                    Modifier
                        .testTag("undo-button")
                        .clip(RoundedCornerShape(50))
                        .background(undoBg)
                        .border(1.dp, undoLine, RoundedCornerShape(50))
                        .clickable(enabled = canUndo) {
                            if (state.undo() != null) hint = "已撤回上一张"
                            playing = false
                        }
                        .padding(start = 10.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(GlyphKind.UNDO, undoTint, 16.dp, 2.dp)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "撤销",
                        fontSize = 12.5.sp,
                        color = undoTint,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // 顺序切换：倒序（默认）/ 随机 / 正序
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RoamOrder.Mode.values().forEach { mode ->
                    Chip(mode.label, state.orderMode == mode) { state.chooseOrder(mode) }
                }
            }
            if (state.filterActive()) {
                Text(
                    "已筛：" + scopeSummary(state),
                    fontSize = 10.5.sp,
                    color = palette.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 5.dp),
                )
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                val cur = state.current
                if (cur == null) {
                    EmptyRoam(
                        albumEmpty = state.shots.isEmpty(),
                        filterActive = state.filterActive(),
                        onRestart = { state.rebuild() },
                        onOpenScope = onOpenScope,
                    )
                } else if (state.privacyShield) {
                    PrivacyShield { state.privacyShield = false }
                } else {
                    val peek = state.peek
                    if (peek != null) {
                        ShotVisual(
                            shot = peek,
                            playing = false,
                            onTogglePlay = {},
                            px = 360,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 14.dp, end = 14.dp, top = 14.dp)
                                .graphicsLayer { alpha = 0.35f },
                        )
                    }
                    key(cur.id) {
                        RoamCard(
                            shot = cur,
                            playing = playing,
                            // 订阅 store.stamp：设置页改灵敏度后能立刻触发重组
                            sensitivity = state.store.stamp.let { state.store.sensitivity },
                            onTogglePlay = { playing = !playing },
                            onSwipe = { dir ->
                                playing = false
                                when (dir) {
                                    SwipeDir.UP -> {
                                        state.toDelete(cur)
                                        hint = "已放进待删除"
                                    }
                                    else -> state.advance()
                                }
                            },
                            onDoubleTap = { onPreview?.invoke(cur) },
                        )
                    }
                    if (onPreview != null) {
                        PreviewButton(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 8.dp, end = 10.dp),
                        ) { onPreview(cur) }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp, start = 18.dp, end = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                HintItem(GlyphKind.TRASH, "上滑 待删除", palette.sub)
                HintItem(GlyphKind.CARDS, "左右滑 保留", palette.sub)
                HintItem(GlyphKind.ZOOM, "双击 预览", palette.sub)
            }
        }

        if (hint != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 54.dp)
                    .clip(RoundedCornerShape(50))
                    .background(palette.text.copy(alpha = 0.9f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(hint!!, color = palette.bg, fontSize = 12.5.sp)
            }
        }
    }
}

/** 当前生效的筛选摘要（漫游页标题下显示）。 */
fun scopeSummary(state: AppState): String {
    val parts = ArrayList<String>(3)
    if (!state.showImages || !state.showVideos) {
        parts += when {
            state.showImages -> "仅图片"
            state.showVideos -> "仅视频"
            else -> "未选类型"
        }
    }
    state.filterMonths?.let { m ->
        parts += when {
            m.isEmpty() -> "未选月份"
            m.size == 1 -> m.first()
            else -> "${m.size} 个月"
        }
    }
    state.filterAlbums?.let { a ->
        parts += when {
            a.isEmpty() -> "未选相册"
            a.size == 1 -> a.first()
            else -> "${a.size} 个相册"
        }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun HintItem(kind: GlyphKind, text: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Glyph(kind, tint, 14.dp, 1.4.dp)
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 11.sp, color = tint)
    }
}

/** 启动后的隐私遮挡卡：不渲染照片，也不渲染下一张的预览，点一下解除。 */
@Composable
private fun PrivacyShield(onDismiss: () -> Unit) {
    val palette = P
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surface)
            .border(1.dp, palette.line, RoundedCornerShape(16.dp))
            .testTag("privacy-shield")
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 26.dp),
        ) {
            Glyph(GlyphKind.SHIELD, palette.accent, 52.dp, 2.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                "已遮挡第一张",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.text,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "防止打开应用时，不小心把隐私照片展示给旁边的人。\n确认周围安全后，点一下这里再查看。",
                fontSize = 12.sp,
                lineHeight = 19.sp,
                color = palette.sub,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.accent)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(
                    "点击解除遮挡",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.accentOn,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "每次重新打开应用都会先遮挡",
                fontSize = 10.5.sp,
                color = palette.sub,
            )
        }
    }
}

@Composable
private fun PreviewButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .testTag("roam-preview")
            .clip(RoundedCornerShape(50))
            .background(Color(0xA6000000))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(GlyphKind.ZOOM, Color.White, 14.dp, 1.8.dp)
        Spacer(Modifier.width(4.dp))
        Text("预览放大", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun EmptyRoam(
    albumEmpty: Boolean,
    filterActive: Boolean,
    onRestart: () -> Unit,
    onOpenScope: (() -> Unit)?,
) {
    val palette = P
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Glyph(GlyphKind.CARDS, palette.line, 46.dp, 2.dp)
            Spacer(Modifier.height(14.dp))
            Text(
                when {
                    albumEmpty -> "相册里还没读到照片"
                    filterActive -> "这个范围里没有照片"
                    else -> "这个范围都看完了"
                },
                color = palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    albumEmpty -> "确认已授权访问照片和视频"
                    filterActive -> "调整一下类型 / 月份 / 相册筛选"
                    else -> "换一个范围，或者重新随机一轮"
                },
                color = palette.sub,
                fontSize = 12.sp,
            )
            if (!albumEmpty) {
                Spacer(Modifier.height(16.dp))
                if (filterActive && onOpenScope != null) {
                    PrimaryButton("调整范围") { onOpenScope() }
                } else {
                    PrimaryButton("重新开始") { onRestart() }
                }
            }
        }
    }
}

@Composable
private fun RoamCard(
    shot: Shot,
    playing: Boolean,
    sensitivity: Int = com.xyblu.plasticframe.data.Store.SENSITIVITY_DEFAULT,
    onTogglePlay: () -> Unit,
    onSwipe: (SwipeDir) -> Unit,
    onDoubleTap: () -> Unit,
) {
    val palette = P
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val liveClip = rememberLiveClip(shot)
    val playable = shot.isVideo || liveClip != null

    val dragState = remember(shot.id) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var settling by remember(shot.id) { mutableStateOf(false) }

    val cbSwipe = rememberUpdatedState(onSwipe)
    val cbDouble = rememberUpdatedState(onDoubleTap)
    val cbTap = rememberUpdatedState(onTogglePlay)
    val cbPlayable = rememberUpdatedState(playable)
    // 灵敏度按档位缩放触发距离，默认档恒为 84dp（与 1.3.0 手感一致）
    val thresholdDp = com.xyblu.plasticframe.data.Store.sensitivityDp(sensitivity)
    val threshold = with(density) { thresholdDp.dp.toPx() }

    fun settle(dir: SwipeDir) {
        if (settling) return
        settling = true
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val w = size.width.coerceAtLeast(1).toFloat()
        val h = size.height.coerceAtLeast(1).toFloat()
        val target = when (dir) {
            SwipeDir.UP -> Offset(dragState.value.x, -h * 1.25f)
            SwipeDir.DOWN -> Offset(dragState.value.x, h * 1.25f)
            SwipeDir.LEFT -> Offset(-w * 1.25f, dragState.value.y)
            SwipeDir.RIGHT -> Offset(w * 1.25f, dragState.value.y)
        }
        scope.launch {
            animate(
                initialValue = dragState.value,
                targetValue = target,
                typeConverter = Offset.VectorConverter,
                animationSpec = tween(170, easing = FastOutLinearInEasing),
            ) { v, _ -> dragState.value = v }
            cbSwipe.value(dir)
        }
    }

    fun springBack() {
        scope.launch {
            animate(
                initialValue = dragState.value,
                targetValue = Offset.Zero,
                typeConverter = Offset.VectorConverter,
                animationSpec = tween(180),
            ) { v, _ -> dragState.value = v }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .padding(bottom = 10.dp)
            .onSizeChanged { size = it }
            .graphicsLayer {
                translationX = dragState.value.x
                translationY = dragState.value.y
                rotationZ = dragState.value.x / size.width.coerceAtLeast(1) * 7f
            }
            .testTag("roam-card")
            .pointerInput(shot.id, threshold) {
                detectDragGestures(
                    onDragStart = {},
                    onDragEnd = {
                        val d = dragState.value
                        val dir = if (d.getDistance() > threshold) {
                            if (abs(d.y) > abs(d.x)) {
                                if (d.y < 0) SwipeDir.UP else SwipeDir.DOWN
                            } else {
                                if (d.x < 0) SwipeDir.LEFT else SwipeDir.RIGHT
                            }
                        } else {
                            null
                        }
                        if (dir != null) settle(dir) else springBack()
                    },
                    onDragCancel = { springBack() },
                    onDrag = { change, amount ->
                        if (!settling) {
                            change.consume()
                            dragState.value += amount
                        }
                    },
                )
            }
            .pointerInput(shot.id) {
                detectTapGestures(
                    onDoubleTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        cbDouble.value()
                    },
                    onTap = { if (cbPlayable.value) cbTap.value() },
                )
            },
    ) {
        ShotVisual(
            shot = shot,
            playing = playing,
            onTogglePlay = onTogglePlay,
            modifier = Modifier.fillMaxSize(),
            liveClip = liveClip,
        )
        SwipeStamp(dragState, threshold)
    }
}

@Composable
private fun SwipeStamp(dragState: State<Offset>, threshold: Float) {
    val palette = P
    val d = dragState.value
    // 角标出现在触发距离的约 4/5 处，手感上「看到字就快可以松手了」
    val mark = threshold * 0.8f
    val stamp = when {
        d.y < -mark -> "待删除" to palette.danger
        abs(d.x) > mark || d.y > mark -> "下一张" to palette.accent
        else -> null
    }
    if (stamp == null) return
    Box(
        Modifier
            .fillMaxSize()
            .padding(top = 18.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.graphicsLayer { rotationZ = -6f }) {
            Text(
                stamp.first,
                color = stamp.second,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .border(2.dp, stamp.second, RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun ShotVisual(
    shot: Shot,
    playing: Boolean,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    px: Int = 1280,
    liveClip: LiveClip? = null,
    /** 看大图时的双指缩放：只作用在图片本身，不缩放按钮和文字。 */
    zoomScale: Float = 1f,
    zoomOffset: Offset = Offset.Zero,
    /** 大图页顶部已经显示完整路径时，底部栏不再重复显示。 */
    showPath: Boolean = true,
) {
    val ctx = LocalContext.current
    val palette = P
    val bmp = rememberShotBitmap(shot, px)
    val image = remember(bmp) { bmp?.asImageBitmap() }
    val live = liveClip != null && liveClip.isLive
    val playable = shot.isVideo || live

    // 实况照片：真正要播的时候才把内嵌视频抽到缓存
    var liveFile by remember(shot.id) { mutableStateOf<File?>(null) }
    LaunchedEffect(shot.id, playing, live) {
        val c = liveClip
        if (playing && c != null && c.isLive && liveFile == null) {
            liveFile = LivePhoto.extract(ctx, shot, c)
        }
    }
    val videoSrc: Any? = when {
        shot.isVideo && playing -> shot.uri
        live && playing -> liveFile
        else -> null
    }

    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0D0E12)),
    ) {
        if (videoSrc != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    VideoView(c).apply {
                        if (videoSrc is File) setVideoPath(videoSrc.absolutePath) else setVideoURI(videoSrc as Uri)
                        setOnPreparedListener { mp: MediaPlayer ->
                            mp.isLooping = true
                            start()
                        }
                    }
                },
                onRelease = { vv -> runCatching { vv.stopPlayback() } },
            )
        } else if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = zoomOffset.x
                        translationY = zoomOffset.y
                    },
                contentScale = ContentScale.Fit,
            )
        }

        if (playable) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x99000000))
                    .clickable { onTogglePlay() }
                    .padding(
                        horizontal = if (playing) 10.dp else 16.dp,
                        vertical = if (playing) 10.dp else 12.dp,
                    ),
            ) {
                Glyph(
                    if (playing) GlyphKind.CLOSE else GlyphKind.PLAY,
                    Color.White,
                    if (playing) 16.dp else 22.dp,
                )
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x00000000), Color(0xCC000000)),
                    ),
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(
                Fmt.day(shot.dateMs),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    shot.bucketName,
                    color = Color(0xFFBBBBBB),
                    fontSize = 11.sp,
                )
                if (live) {
                    Text(" · ", color = Color(0xFF888888), fontSize = 11.sp)
                    Text("实况", color = Color(0xFFE0BC77), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                Text(" · ", color = Color(0xFF888888), fontSize = 11.sp)
                Text(
                    if (shot.isVideo) Fmt.duration(shot.durationMs) else Fmt.bytes(shot.sizeBytes),
                    color = Color(0xFFBBBBBB),
                    fontSize = 11.sp,
                )
            }
            val pathLabel = shot.path.ifBlank { shot.name }
            if (showPath && pathLabel.isNotEmpty()) {
                MarqueeText(
                    text = pathLabel,
                    color = Color(0xFF9A9A9A),
                    fontSize = 10.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
        }
    }
}
