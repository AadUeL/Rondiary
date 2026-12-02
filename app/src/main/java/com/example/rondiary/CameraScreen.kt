package com.example.rondiary

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.ExperimentalPersistentRecording
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import com.example.rondiary.ui.theme.LocalRd

import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.ui.graphics.vector.ImageVector

// None = не пишем, Holding = палец зажат, Locked = запись зафиксирована (после свайпа вверх)
enum class RecMode { None, Holding, Locked }

// Send = закончить и оставить запись, Cancel = выбросить запись
enum class StopRequest { Send, Cancel }

internal val PanelColor = Color(0xE61E2329)
internal val BlueColor = Color(0xFF2B8CDA)

// Максимальная длина кружочка; по ней же считается кольцо прогресса
private const val MAX_CIRCLE_MS = 60_000L

private fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

// [КНОПКА] Касание = переключить 🎤/📹. Зажми и держи = запись.
// Свайп вверх = зафиксировать, свайп влево = отмена, отпустил = конец записи
@Composable
fun HoldToRecordButton(
    video: Boolean,
    onTap: () -> Unit,
    onPressStart: () -> Boolean,   // true = можно начинать запись
    onLock: () -> Unit,
    onRelease: () -> Unit,
    onSlideCancel: () -> Unit
) {
    val tap by rememberUpdatedState(onTap)
    val start by rememberUpdatedState(onPressStart)
    val lock by rememberUpdatedState(onLock)
    val release by rememberUpdatedState(onRelease)
    val cancel by rememberUpdatedState(onSlideCancel)
    val density = LocalDensity.current
    val lockPx = with(density) { 70.dp.toPx() }
    val cancelPx = with(density) { 90.dp.toPx() }

    val rd = LocalRd.current
    Box(
        Modifier
            .size(44.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    // быстро отпустила: это касание, переключаем режим
                    val up = withTimeoutOrNull(250L) { waitForUpOrCancellation() }
                    if (up != null) {
                        up.consume()
                        tap()
                        return@awaitEachGesture
                    }
                    // держит дольше: начинаем запись
                    val accepted = start()
                    var locked = false
                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            if (accepted && !locked && !cancelled) release()
                            break
                        }
                        if (accepted && !locked && !cancelled) {
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (dy < -lockPx) { locked = true; lock() }
                            else if (dx < -cancelPx) { cancelled = true; cancel() }
                        }
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (video) Icons.Outlined.Videocam else Icons.Outlined.Mic,
            null, tint = rd.accent, modifier = Modifier.size(28.dp)
        )
    }
}

// [ПАНЕЛЬ ЗАПИСИ] красная точка, таймер, подсказка или «ОТМЕНА», кнопка ■ после фиксации.
// Используется и для кружочков, и для голосовых
@Composable
fun RecordingBottomPanel(
    locked: Boolean,
    elapsedMs: Long,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rd = LocalRd.current
    Row(modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp))
                .background(rd.card).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val blink by rememberInfiniteTransition(label = "blink").animateFloat(
                initialValue = 1f,
                targetValue = 0.2f,
                animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
                label = "dot"
            )
            Box(Modifier.size(10.dp).alpha(blink).clip(CircleShape).background(Color(0xFFFF4D4D)))
            Spacer(Modifier.width(10.dp))
            Text(formatTime(elapsedMs), color = rd.text, fontSize = 16.sp)
            Spacer(Modifier.weight(1f))
            if (locked) {
                Text(
                    "Отмена", color = rd.accent, fontWeight = FontWeight.Medium,
                    modifier = Modifier.rdClick(onCancel).padding(8.dp)
                )
            } else {
                Text("Влево — отмена", color = rd.hint, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        if (locked) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(rd.accent).rdClick(onStop),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.Stop, "Стоп", tint = rd.onAccent, modifier = Modifier.size(28.dp)) }
        } else {
            Spacer(Modifier.size(48.dp))
        }
    }
}

// Замочек над кнопкой: потяни вверх, чтобы зафиксировать запись
@Composable
fun LockBadge(modifier: Modifier = Modifier) {
    val rd = LocalRd.current
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(rd.card).padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Outlined.Lock, null, tint = rd.text, modifier = Modifier.size(20.dp))
        Icon(Icons.Outlined.KeyboardArrowUp, null, tint = rd.hint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun OverlayIconButton(icon: ImageVector, active: Boolean = false, onClick: () -> Unit) {
    val rd = LocalRd.current
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .background(if (active) rd.accent else rd.card)
            .rdClick(onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = if (active) rd.onAccent else rd.text, modifier = Modifier.size(24.dp)) }
}


// [ЭКРАН ЗАПИСИ КРУЖОЧКА] поверх чата: большой круг с камерой и кольцом прогресса,
// кнопки слева внизу, панель с таймером
@OptIn(ExperimentalPersistentRecording::class)
@Composable
fun RecordingOverlay(
    locked: Boolean,
    stopRequest: StopRequest?,
    onStop: () -> Unit,
    onCancel: () -> Unit,
    onResult: (File?) -> Unit      // файл готов, либо null (отмена или слишком коротко)
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // COMPATIBLE нужен, чтобы превью можно было обрезать в круг
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val preview = remember { Preview.Builder().build() }
    val videoCapture = remember {
        val recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.from(Quality.SD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
            )
            .build()
        VideoCapture.withOutput(recorder)
    }
    // [ТЕЛЕФОН] видео лежит в постоянной папке приложения
    val outFile = remember {
        val dir = File(context.filesDir, "videos").apply { mkdirs() }
        File(dir, "circle_${System.currentTimeMillis()}.mp4")
    }

    var frontCamera by remember { mutableStateOf(true) }
    var torchOn by remember { mutableStateOf(false) }   // фонарик (задняя) или подсветка экраном (фронтальная)
    var camera by remember { mutableStateOf<Camera?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var elapsedMs by remember { mutableStateOf(0L) }
    var cancelled by remember { mutableStateOf(false) }

    // на фронтальной камере «свет» = белый экран на полной яркости, как в Telegram
    val screenFlash = torchOn && frontCamera
    DisposableEffect(screenFlash) {
        val window = context.findActivity()?.window
        if (screenFlash && window != null) {
            val attrs = window.attributes
            attrs.screenBrightness = 1f
            window.attributes = attrs
        }
        onDispose {
            if (screenFlash && window != null) {
                val attrs = window.attributes
                attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = attrs
            }
        }
    }

    // Подключаем камеру (и переподключаем при перевороте)
    LaunchedEffect(frontCamera) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                preview.surfaceProvider = previewView.surfaceProvider
                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    if (frontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    videoCapture
                )
                torchOn = false
                cameraReady = true
            } catch (e: Exception) {
                Log.e("Camera", "Не удалось запустить камеру", e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun startRecording() {
        if (recording != null || stopRequest != null) return
        val options = FileOutputOptions.Builder(outFile).setDurationLimitMillis(MAX_CIRCLE_MS).build()
        recording = videoCapture.output
            .prepareRecording(context, options)
            .withAudioEnabled()
            .asPersistentRecording() // запись не прерывается при перевороте камеры
            .start(ContextCompat.getMainExecutor(context)) { event ->
                when (event) {
                    is VideoRecordEvent.Status -> {
                        elapsedMs = event.recordingStats.recordedDurationNanos / 1_000_000
                    }
                    is VideoRecordEvent.Finalize -> {
                        val ok = event.error == VideoRecordEvent.Finalize.ERROR_NONE ||
                                event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED ||
                                event.error == VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED
                        if (cancelled || !ok || elapsedMs < 1000) {
                            if (!ok) Log.e("Camera", "Ошибка записи: ${event.error}")
                            outFile.delete()
                            onResult(null)
                        } else {
                            onResult(outFile)
                        }
                    }
                    else -> {}
                }
            }
    }

    // Как только камера готова, начинаем писать
    LaunchedEffect(cameraReady) { if (cameraReady) startRecording() }

    // Пришла команда «закончить» или «отменить»
    LaunchedEffect(stopRequest) {
        if (stopRequest != null) {
            cancelled = stopRequest == StopRequest.Cancel
            val r = recording
            if (r != null) r.stop() else onResult(null) // камера не успела запуститься
        }
    }

    // Настоящий фонарик только у задней камеры
    LaunchedEffect(torchOn, camera, frontCamera) {
        if (!frontCamera) camera?.cameraControl?.enableTorch(torchOn)
    }

    DisposableEffect(Unit) {
        onDispose {
            recording?.stop()
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }

    BackHandler { onCancel() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(if (screenFlash) Color.White else Color.Black.copy(alpha = 0.7f))
            .pointerInput(Unit) { detectTapGestures { } } // чат под экраном записи не нажимается
    ) {
        // Круг с камерой крупнее прежнего (почти во всю ширину экрана) и кольцо прогресса вокруг него
        val ringSize = minOf(maxWidth - 16.dp, 400.dp)
        val ringStroke = 5.dp
        Box(Modifier.align(Alignment.Center).size(ringSize)) {
            Box(
                Modifier.fillMaxSize().padding(ringStroke + 5.dp)
                    .clip(CircleShape).background(Color.DarkGray)
            ) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            }
            ProgressRing(
                progress = elapsedMs.toFloat() / MAX_CIRCLE_MS,
                modifier = Modifier.fillMaxSize(),
                color = LocalRd.current.accent,
                trackColor = if (screenFlash) Color(0x33000000) else Color(0x40FFFFFF),
                strokeWidth = ringStroke
            )
        }

        // Слева внизу: перевернуть камеру и свет
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 76.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OverlayIconButton(Icons.Outlined.Cameraswitch) { frontCamera = !frontCamera }
            OverlayIconButton(Icons.Outlined.FlashOn, active = torchOn) {
                if (frontCamera) torchOn = !torchOn
                else if (camera?.cameraInfo?.hasFlashUnit() == true) torchOn = !torchOn
                else Toast.makeText(context, "У этой камеры нет вспышки", Toast.LENGTH_SHORT).show()
            }
        }

        if (!locked) {
            LockBadge(Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 68.dp))
        }

        RecordingBottomPanel(
            locked = locked,
            elapsedMs = elapsedMs,
            onStop = onStop,
            onCancel = onCancel,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}



// Формат таймера как в Telegram: 0:01,1
internal fun formatTime(ms: Long): String {
    val s = ms / 1000
    return String.format(Locale.getDefault(), "%d:%02d,%d", s / 60, s % 60, (ms % 1000) / 100)
}