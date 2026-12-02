package com.example.rondiary

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.LayoutInflater
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import com.example.rondiary.ui.theme.LocalRd

// ---------- определяем, что за файл ----------

enum class MediaKind { Image, Video, Other }

private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp")
private val VIDEO_EXT = setOf("mp4", "mov", "3gp", "mkv", "webm", "m4v")

fun mediaKindOf(path: String?): MediaKind {
    val ext = path?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) ?: return MediaKind.Other
    return when (ext) {
        in IMAGE_EXT -> MediaKind.Image
        in VIDEO_EXT -> MediaKind.Video
        else -> MediaKind.Other
    }
}

// ---------- жесты: лёгкое нажатие и долгое зажатие ----------

fun Modifier.tapAndLong(key: Any?, onTap: () -> Unit, onLongPress: () -> Unit): Modifier = composed {
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)
    pointerInput(key) {
        detectTapGestures(onTap = { tap() }, onLongPress = { long() })
    }
}

// ---------- кольцо прогресса ----------

@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier,
    color: Color,
    trackColor: Color,
    strokeWidth: Dp = 4.dp
) {
    Canvas(modifier) {
        val stroke = strokeWidth.toPx()
        val topLeft = Offset(stroke / 2, stroke / 2)
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(
            color = trackColor, startAngle = 0f, sweepAngle = 360f, useCenter = false,
            topLeft = topLeft, size = arcSize, style = Stroke(stroke)
        )
        drawArc(
            color = color, startAngle = -90f, sweepAngle = 360f * progress.coerceIn(0f, 1f), useCenter = false,
            topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round)
        )
    }
}

// ---------- миниатюры ----------

suspend fun loadPreview(path: String, kind: MediaKind, maxPx: Int): Bitmap? = withContext(Dispatchers.IO) {
    try {
        when (kind) {
            MediaKind.Image -> decodeImage(path, maxPx)
            MediaKind.Video -> videoFrame(path, maxPx)
            MediaKind.Other -> null
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }
}

@Suppress("DEPRECATION")
private fun decodeImage(path: String, maxPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
    val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    val degrees = try {
        when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (e: Exception) {
        0f
    }
    if (degrees == 0f) return bmp
    val m = Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
}

private fun videoFrame(path: String, maxPx: Int): Bitmap? {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(path)
        val frame = r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
        val scale = maxPx.toFloat() / maxOf(frame.width, frame.height)
        if (scale >= 1f) frame
        else Bitmap.createScaledBitmap(
            frame, (frame.width * scale).toInt().coerceAtLeast(1), (frame.height * scale).toInt().coerceAtLeast(1), true
        )
    } catch (e: Exception) {
        null
    } finally {
        runCatching { r.release() }
    }
}

// ---------- одно фото / видео из галереи в чате ----------

// [ФОТО В ЧАТЕ] нажатие на картинку открывает на весь экран, на подпись — реакции. quote = цитата
@Composable
fun MediaBubble(
    e: LocalEntry,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    quote: (@Composable () -> Unit)? = null
) {
    val c = LocalRd.current
    val kind = remember(e.mediaPath) { mediaKindOf(e.mediaPath) }
    var bmp by remember(e.mediaPath) { mutableStateOf<Bitmap?>(null) }
    var open by remember { mutableStateOf(false) }

    LaunchedEffect(e.mediaPath) {
        val p = e.mediaPath
        if (p != null) bmp = loadPreview(p, kind, 720)
    }

    val ratio = bmp?.let { (it.width.toFloat() / it.height).coerceIn(0.7f, 1.5f) } ?: 1f

    Column(
        Modifier.width(260.dp).clip(RoundedCornerShape(16.dp)).background(c.card).padding(4.dp)
    ) {
        if (quote != null) {
            Box(Modifier.padding(bottom = 4.dp)) { quote() }
        }
        Box(
            Modifier.fillMaxWidth().aspectRatio(ratio)
                .clip(RoundedCornerShape(12.dp)).background(c.bg)
                .tapAndLong(e.id, onTap = { open = true }, onLongPress = onLongPress)
        ) {
            bmp?.let {
                Image(
                    bitmap = it.asImageBitmap(), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
            }
            if (kind == MediaKind.Video) {
                Box(
                    Modifier.align(Alignment.Center).size(48.dp).clip(CircleShape).background(Color(0x99000000)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
            }
        }
        Column(
            Modifier.fillMaxWidth().tapAndLong(e.id, onTap, onLongPress)
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            val caption = e.content.orEmpty()
            if (caption.isNotBlank()) Text(caption, color = c.text, fontSize = 15.sp)
            Meta(e, Modifier.align(Alignment.End))
        }
    }

    val path = e.mediaPath
    if (open && path != null) FullScreenMedia(path, kind) { open = false }
}

// ---------- АЛЬБОМ: несколько фото одной сеткой ----------

// сколько картинок в каждом ряду сетки
private fun albumRows(n: Int): List<Int> = when (n) {
    1 -> listOf(1)
    2 -> listOf(2)
    3 -> listOf(1, 2)
    4 -> listOf(2, 2)
    5 -> listOf(2, 3)
    6 -> listOf(3, 3)
    7 -> listOf(1, 3, 3)
    8 -> listOf(2, 3, 3)
    9 -> listOf(3, 3, 3)
    else -> listOf(2, 2, 3, 3)
}

private fun albumRowHeight(count: Int): Dp = when (count) {
    1 -> 180.dp
    2 -> 140.dp
    else -> 96.dp
}

// [АЛЬБОМ] items = фото/видео по порядку; metaEntry = запись для времени и галочки (общая на альбом).
// Подпись одна на весь альбом
@Composable
fun AlbumBubble(
    items: List<LocalEntry>,
    metaEntry: LocalEntry,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    quote: (@Composable () -> Unit)? = null
) {
    var open by remember { mutableStateOf<LocalEntry?>(null) }
    val rows = remember(items.size) { albumRows(items.size) }
    val caption = items.firstOrNull { !it.content.isNullOrBlank() }?.content.orEmpty()

    Column(
        Modifier.width(260.dp).clip(RoundedCornerShape(16.dp)).background(LocalRd.current.card).padding(4.dp)
    ) {
        if (quote != null) {
            Box(Modifier.padding(bottom = 4.dp)) { quote() }
        }
        var index = 0
        rows.forEachIndexed { r, count ->
            if (r > 0) Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(count) {
                    val item = items[index++]
                    AlbumCell(
                        item, Modifier.weight(1f).height(albumRowHeight(count)),
                        onOpen = { open = item }, onLongPress = onLongPress
                    )
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().tapAndLong(metaEntry.id, onTap, onLongPress)
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            if (caption.isNotBlank()) Text(caption, color = LocalRd.current.text, fontSize = 15.sp)
            Meta(metaEntry, Modifier.align(Alignment.End))
        }
    }

    open?.let { o ->
        o.mediaPath?.let { p -> FullScreenMedia(p, mediaKindOf(p)) { open = null } }
    }
}

@Composable
private fun AlbumCell(e: LocalEntry, modifier: Modifier, onOpen: () -> Unit, onLongPress: () -> Unit) {
    val kind = remember(e.mediaPath) { mediaKindOf(e.mediaPath) }
    var bmp by remember(e.mediaPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(e.mediaPath) {
        e.mediaPath?.let { bmp = loadPreview(it, kind, 480) }
    }
    Box(
        modifier.clip(RoundedCornerShape(6.dp)).background(Color.DarkGray)
            .tapAndLong(e.id, onOpen, onLongPress)
    ) {
        bmp?.let {
            Image(
                bitmap = it.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        if (kind == MediaKind.Video) {
            Box(
                Modifier.align(Alignment.Center).size(36.dp).clip(CircleShape).background(Color(0x99000000)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
        }
    }
}

// ---------- на весь экран ----------

@Composable
fun FullScreenMedia(path: String, kind: MediaKind, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            when (kind) {
                MediaKind.Image -> ZoomableImage(path)
                MediaKind.Video -> FullScreenVideo(path)
                MediaKind.Other -> {}
            }
            Box(
                Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)
                    .rdClick(onClose).size(44.dp),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.Close, "Закрыть", tint = Color.White) }
        }
    }
}

@Composable
private fun ZoomableImage(path: String) {
    var bmp by remember(path) { mutableStateOf<Bitmap?>(null) }
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(path) { bmp = loadPreview(path, MediaKind.Image, 2048) }

    bmp?.let {
        Image(
            bitmap = it.asImageBitmap(), contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .graphicsLayer(
                    scaleX = scale, scaleY = scale,
                    translationX = offset.x, translationY = offset.y
                )
        )
    }
}

@Composable
private fun FullScreenVideo(path: String) {
    val context = LocalContext.current
    val player = remember(path) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }

    AndroidView(
        factory = { ctx ->
            LayoutInflater.from(ctx).inflate(R.layout.fullscreen_player, null) as PlayerView
        },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize()
    )
}