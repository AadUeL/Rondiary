package com.example.rondiary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.rondiary.ui.theme.LocalRd

// Короткое описание сообщения для цитаты, плашки ответа и закрепа
fun previewText(e: LocalEntry): String {
    val c = e.content.orEmpty().takeIf { it.isNotBlank() && !(e.type == "Video" && it == "Video") }
    val tail = if (c != null) ": $c" else ""
    return when (e.type) {
        "Video" -> "Кружочек$tail"
        "Audio" -> "Голосовое сообщение"
        "Photo" -> "Фото$tail"
        "File" -> {
            val name = e.mediaPath?.substringAfterLast('/') ?: "Файл"
            when (mediaKindOf(e.mediaPath)) {
                MediaKind.Image -> "Фото$tail"
                MediaKind.Video -> "Видео$tail"
                else -> name
            }
        }
        else -> c ?: ""
    }
}

// [СВАЙП] потяни вправо: слева появляется стрелка ответа
@Composable
fun SwipeToReply(enabled: Boolean, onReply: () -> Unit, content: @Composable () -> Unit) {
    val c = LocalRd.current
    val density = LocalDensity.current
    val trigger = with(density) { 64.dp.toPx() }
    val maxPull = with(density) { 90.dp.toPx() }
    val reply by rememberUpdatedState(onReply)
    var pull by remember { mutableFloatStateOf(0f) }

    Box(
        Modifier.fillMaxWidth().pointerInput(enabled) {
            if (!enabled) return@pointerInput
            detectHorizontalDragGestures(
                onDragEnd = { if (pull >= trigger) reply(); pull = 0f },
                onDragCancel = { pull = 0f },
                onHorizontalDrag = { change, amount ->
                    change.consume()
                    pull = (pull + amount).coerceIn(0f, maxPull)
                }
            )
        }
    ) {
        Box(
            Modifier.align(Alignment.CenterStart).padding(start = 4.dp).size(34.dp)
                .graphicsLayer {
                    val p = (pull / trigger).coerceIn(0f, 1f)
                    alpha = p
                    scaleX = 0.5f + 0.5f * p
                    scaleY = 0.5f + 0.5f * p
                }
                .clip(CircleShape).background(c.hint.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.AutoMirrored.Outlined.Reply, null, tint = c.text, modifier = Modifier.size(18.dp)) }
        content()
    }
}

// [ЦИТАТА] внутри сообщения; нажатие прокручивает к оригиналу
@Composable
fun QuoteInBubble(target: LocalEntry?, onClick: () -> Unit) {
    val c = LocalRd.current
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(8.dp)).background(c.accent.copy(alpha = 0.12f))
            .clickable(enabled = target != null) { onClick() }
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(c.accent))
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Text("Вы", color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(
                if (target == null) "Сообщение удалено" else previewText(target),
                color = c.text.copy(alpha = 0.8f), fontSize = 13.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// [ПЛАШКА ОТВЕТА] над полем ввода
@Composable
fun ReplyBar(e: LocalEntry, onCancel: () -> Unit) {
    val c = LocalRd.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp)).background(c.card).padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.AutoMirrored.Outlined.Reply, null, tint = c.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.width(2.dp).height(34.dp).background(c.accent))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Ответ", color = c.accent, fontWeight = FontWeight.Medium, fontSize = 13.sp)
            Text(previewText(e), color = c.hint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(40.dp).rdClick(onClick = onCancel), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, null, tint = c.hint)
        }
    }
}