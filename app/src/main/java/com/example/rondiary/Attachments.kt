package com.example.rondiary

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import com.example.rondiary.ui.theme.LocalRd

private const val MAX_FILE_BYTES = 50L * 1024 * 1024

// ---------- ГОЛОСОВЫЕ: запись ----------

@Suppress("DEPRECATION")
@Composable
fun VoiceRecordingOverlay(
    locked: Boolean,
    stopRequest: StopRequest?,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    onResult: (File?) -> Unit
) {
    val context = LocalContext.current
    val outFile = remember {
        val dir = File(context.filesDir, "voices").apply { mkdirs() }
        File(dir, "voice_${System.currentTimeMillis()}.m4a")
    }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var elapsedMs by remember { mutableStateOf(0L) }

    LaunchedEffect(Unit) {
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(outFile.absolutePath)
            r.prepare()
            r.start()
            recorder = r
        } catch (e: Exception) {
            Log.e("Voice", "Не удалось начать запись", e)
            runCatching { r.release() }
            onResult(null)
            return@LaunchedEffect
        }
        val startedAt = SystemClock.elapsedRealtime()
        while (true) {
            elapsedMs = SystemClock.elapsedRealtime() - startedAt
            if (elapsedMs >= 300_000) { onStop(); break } // не дольше 5 минут
            delay(100)
        }
    }

    LaunchedEffect(stopRequest) {
        val req = stopRequest ?: return@LaunchedEffect
        val r = recorder
        recorder = null
        var ok = false
        if (r != null) {
            try { r.stop(); ok = true } catch (e: RuntimeException) { /* слишком коротко */ }
            runCatching { r.release() }
        }
        if (req == StopRequest.Send && ok && elapsedMs >= 1000) {
            onResult(outFile)
        } else {
            outFile.delete()
            onResult(null)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            recorder?.let {
                runCatching { it.stop() }
                runCatching { it.release() }
            }
        }
    }

    BackHandler { onCancel() }

    Box(Modifier.fillMaxSize()) {
        if (!locked) {
            LockBadge(Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 68.dp))
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
        ) {
            RecordingBottomPanel(locked, elapsedMs, onStop, onCancel)
        }
    }
}

// ---------- ГОЛОСОВЫЕ: проигрывание ----------

fun audioDuration(path: String?): Long {
    if (path == null) return 0
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(path)
        r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
    } catch (e: Exception) {
        0
    } finally {
        runCatching { r.release() }
    }
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return String.format(Locale.getDefault(), "%d:%02d", s / 60, s % 60)
}

// [ГОЛОСОВОЕ В ЧАТЕ] кнопка ▶/⏸, полоска, длительность. quote = цитата, если это ответ
@Composable
fun VoiceBubble(
    e: LocalEntry,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    quote: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val c = LocalRd.current
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var positionMs by remember { mutableStateOf(0L) }
    val totalMs = remember(e.mediaPath) { audioDuration(e.mediaPath) }

    DisposableEffect(Unit) { onDispose { player?.release() } }

    LaunchedEffect(playing) {
        while (playing) {
            val p = player
            if (p != null && p.duration > 0) {
                positionMs = p.currentPosition
                progress = (p.currentPosition.toFloat() / p.duration).coerceIn(0f, 1f)
            }
            delay(100)
        }
    }

    fun toggle() {
        val path = e.mediaPath ?: return
        val p = player ?: ExoPlayer.Builder(context).build().also { pl ->
            pl.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            pl.prepare()
            pl.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) {
                        playing = false
                        progress = 0f
                        positionMs = 0
                        pl.seekTo(0)
                        pl.pause()
                    }
                }
            })
            player = pl
        }
        if (playing) { p.pause(); playing = false } else { p.play(); playing = true }
    }

    Column(
        Modifier
            .widthIn(min = 230.dp, max = 280.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.card)
            .tapAndLong(e.id, onTap, onLongPress)
            .padding(10.dp)
    ) {
        if (quote != null) {
            quote()
            Spacer(Modifier.height(6.dp))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(c.accent).clickable { toggle() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    null, tint = c.onAccent, modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = c.accent,
                    trackColor = c.line
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatDuration(if (playing) positionMs else totalMs),
                        fontSize = 12.sp, color = c.time
                    )
                    Spacer(Modifier.weight(1f))
                    Meta(e)
                }
            }
        }
    }
}

// ---------- ФАЙЛЫ ----------

suspend fun importPickedFile(context: Context, uri: Uri): File? = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    var name = "file"
    var size = -1L
    resolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val si = c.getColumnIndex(OpenableColumns.SIZE)
            if (ni >= 0) name = c.getString(ni) ?: name
            if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
        }
    }
    if (size > MAX_FILE_BYTES) return@withContext null

    name = name.replace(Regex("[\\\\/]"), "_").trim()
    if (name.isBlank() || name.all { it == '.' }) name = "file"

    if (!name.contains('.')) {
        val ext = resolver.getType(uri)?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        if (ext != null) name = "$name.$ext"
    }

    val dir = File(context.filesDir, "files/${UUID.randomUUID()}").apply { mkdirs() }
    val out = File(dir, name)
    try {
        val input = resolver.openInputStream(uri) ?: return@withContext null
        input.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
    } catch (e: Exception) {
        Log.e("Files", "Не удалось скопировать файл", e)
        out.delete()
        return@withContext null
    }
    if (out.length() > MAX_FILE_BYTES) {
        out.delete()
        return@withContext null
    }
    out
}

fun openFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = context.contentResolver.getType(uri) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Нет приложения, чтобы открыть этот файл", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Log.e("Files", "Не удалось открыть файл", e)
        Toast.makeText(context, "Не удалось открыть файл", Toast.LENGTH_SHORT).show()
    }
}

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes Б"
    bytes < 1024 * 1024 -> "${bytes / 1024} КБ"
    else -> String.format(Locale.getDefault(), "%.1f МБ", bytes / 1024.0 / 1024.0)
}

// [ФАЙЛ В ЧАТЕ] значок, имя, размер, подпись. quote = цитата, если это ответ
@Composable
fun FileBubble(
    e: LocalEntry,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    quote: (@Composable () -> Unit)? = null
) {
    val c = LocalRd.current
    val context = LocalContext.current
    val file = remember(e.mediaPath) { e.mediaPath?.let { File(it) } }
    val sizeText = remember(file) { formatSize(file?.length() ?: 0L) }

    Column(
        Modifier.width(280.dp).clip(RoundedCornerShape(16.dp)).background(c.card)
    ) {
        if (quote != null) {
            Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp)) { quote() }
        }
        Row(
            Modifier.fillMaxWidth()
                .tapAndLong(e.id, onTap = { file?.let { openFile(context, it) } }, onLongPress = onLongPress)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(c.accent),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.Description, null, tint = c.onAccent, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    file?.name ?: "Файл", color = c.text, fontSize = 15.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Text(sizeText, color = c.hint, fontSize = 12.sp)
            }
        }
        Column(
            Modifier.fillMaxWidth()
                .tapAndLong(e.id, onTap, onLongPress)
                .padding(start = 10.dp, end = 10.dp, bottom = 6.dp)
        ) {
            val caption = e.content.orEmpty()
            if (caption.isNotBlank()) {
                Text(caption, color = c.text, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
            }
            Meta(e, Modifier.align(Alignment.End))
        }
    }
}