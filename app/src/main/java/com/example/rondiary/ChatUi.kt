package com.example.rondiary

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.example.rondiary.ui.theme.LocalRd
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// имена категорий по id (для плашек в сообщениях)
val LocalCatNames = staticCompositionLocalOf<Map<String, String>> { emptyMap() }

// [НАЖАТИЕ] уменьшение 0.9 за 90 мс, затемнение и лёгкая вибрация. Ставить ПЕРВЫМ в цепочке модификаторов
fun Modifier.rdClick(onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, tween(90), label = "press")
    LaunchedEffect(pressed) {
        if (pressed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    Modifier
        .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (pressed) 0.7f else 1f }
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}

// [ФОН] узор плиткой
@Composable
fun PatternBackground(modifier: Modifier = Modifier) {
    val c = LocalRd.current
    val bmp = ImageBitmap.imageResource(R.drawable.bg_pattern)
    val brush = remember(bmp) { ShaderBrush(ImageShader(bmp, TileMode.Repeated, TileMode.Repeated)) }
    Canvas(modifier) {
        drawRect(
            brush = brush,
            alpha = if (c.isDark) 0.07f else 0.09f,
            colorFilter = ColorFilter.tint(c.pattern, BlendMode.SrcIn)
        )
    }
}

// [ФОРМА] плашка сообщения с «хвостиком» слева внизу
class BubbleShape(private val radius: Dp = 16.dp, private val tail: Dp = 9.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { radius.toPx() }
        val t = with(density) { tail.toPx() }
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(r, 0f)
            lineTo(w - r, 0f)
            arcTo(Rect(w - 2 * r, 0f, w, 2 * r), -90f, 90f, false)
            lineTo(w, h - r)
            arcTo(Rect(w - 2 * r, h - 2 * r, w, h), 0f, 90f, false)
            lineTo(-t, h)
            lineTo(0f, h - t * 1.6f)
            lineTo(0f, r)
            arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
            close()
        }
        return Outline.Generic(p)
    }
}

@Composable
fun CatChip(name: String, modifier: Modifier = Modifier) {
    val c = LocalRd.current
    Text(
        name, color = c.chipText, fontSize = 12.sp, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(c.chip)
            .padding(horizontal = 12.dp, vertical = 2.dp)
    )
}

// «Открыть тред (N) >» с иконкой облачка (внутри текстовой плашки)
@Composable
fun ThreadLink(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalRd.current
    val col = if (c.isDark) c.link else c.accent
    Row(modifier.rdClick(onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ChatBubbleOutline, null, tint = col, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = col, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Icon(Icons.Outlined.ChevronRight, null, tint = col, modifier = Modifier.size(16.dp))
    }
}

// компактная «таблетка» треда рядом с кружочком: облачко, число, стрелка
@Composable
fun ThreadPill(replies: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalRd.current
    val col = if (c.isDark) c.link else c.accent
    Row(
        modifier.rdClick(onClick).clip(RoundedCornerShape(50)).background(c.card)
            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.ChatBubbleOutline, null, tint = col, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("$replies", color = col, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Icon(Icons.Outlined.ChevronRight, null, tint = col, modifier = Modifier.size(18.dp))
    }
}

// «изменено, 23:10» + галочка: серая = только на телефоне, зелёная = на сервере
@Composable
fun Meta(e: LocalEntry, modifier: Modifier = Modifier) {
    val c = LocalRd.current
    val time = remember(e.createdAt) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(e.createdAt))
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (e.pinned) {
            Icon(Icons.Outlined.PushPin, null, tint = c.time, modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(3.dp))
        }
        Text(if (e.edited) "изменено, $time" else time, fontSize = 11.sp, color = c.time)
        Spacer(Modifier.width(3.dp))
        Text(
            "✓", fontSize = 11.sp, fontWeight = FontWeight.Bold,
            color = if (e.synced && !e.dirty) GreenCheck else GrayCheck
        )
    }
}

// [ТЕКСТОВАЯ ПЛАШКА] по ширине текста, как в Telegram
@Composable
fun TextBubble(
    e: LocalEntry,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    quote: (@Composable () -> Unit)? = null,
    replies: Int = 0,
    onOpenThread: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null
) {
    val c = LocalRd.current
    val catName = e.categoryId?.let { LocalCatNames.current[it] }
    Column(
        Modifier
            .widthIn(min = if (onOpenThread != null) 180.dp else 0.dp, max = 340.dp)
            .width(IntrinsicSize.Max)
            .background(c.card, BubbleShape(radius = 14.dp, tail = 7.dp))
            .tapAndLong(e.id, onTap, onLongPress)
            .padding(start = 9.dp, end = 9.dp, top = 5.dp, bottom = 1.dp)
    ) {
        if (catName != null) {
            CatChip(catName, Modifier.padding(bottom = 4.dp))
        }
        if (quote != null) {
            quote()
            Spacer(Modifier.height(4.dp))
        }
        Text(e.content ?: "", color = c.text, fontSize = 14.sp, lineHeight = 18.sp)
        Meta(e, Modifier.align(Alignment.End))
        if (onOpenThread != null) {
            Spacer(Modifier.height(2.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.5f)))
            ThreadLink("Открыть тред ($replies)", onOpenThread)
        } else {
            Spacer(Modifier.height(4.dp))
        }
    }
}

// [КРУЖОЧЕК как в Telegram] в ленте крутится без звука; нажатие: растёт и играет со звуком,
// второе нажатие: пауза, третье: продолжить; в конце сам уменьшается
@Composable
fun VideoMessage(
    e: LocalEntry,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    replies: Int = 0,
    onOpenThread: (() -> Unit)? = null
) {
    val c = LocalRd.current
    var paused by remember(e.id, expanded) { mutableStateOf(false) }
    var progress by remember(e.id) { mutableStateOf(0f) }
    val total = remember(e.mediaPath) { formatDuration(audioDuration(e.mediaPath)) }

    BoxWithConstraints {
        val small = (maxWidth * 0.7f).coerceAtMost(280.dp)
        val size by animateDpAsState(if (expanded) maxWidth else small, tween(250), label = "circleSize")
        val ringPad by animateDpAsState(if (expanded) 6.dp else 0.dp, label = "ringPad")

        val circle: @Composable () -> Unit = {
            Box(Modifier.size(size)) {
                Box(Modifier.fillMaxSize().padding(ringPad).clip(CircleShape).background(Color.DarkGray)) {
                    CirclePlayer(
                        path = e.mediaPath, sound = expanded, paused = paused,
                        onProgress = { progress = it },
                        onEnded = { onToggleExpand() }
                    )
                    Box(
                        Modifier.fillMaxSize().tapAndLong(
                            e.id,
                            { if (expanded) paused = !paused else onToggleExpand() },
                            onLongPress
                        )
                    )
                }
                if (expanded) {
                    ProgressRing(
                        progress = progress,
                        modifier = Modifier.fillMaxSize(),
                        color = c.accent,
                        trackColor = c.line,
                        strokeWidth = 4.dp
                    )
                }
                if (expanded && paused) {
                    Box(
                        Modifier.align(Alignment.Center).size(64.dp).clip(CircleShape)
                            .background(Color(0x66000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                }
                Text(
                    total, color = c.time, fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 14.dp)
                )
                Meta(e, Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 14.dp))
            }
        }

        Column(horizontalAlignment = Alignment.Start) {
            if (onOpenThread != null && !expanded) {
                Row(verticalAlignment = Alignment.Bottom) {
                    circle()
                    ThreadPill(replies, onOpenThread, Modifier.offset(x = (-22).dp, y = 4.dp))
                }
            } else {
                circle()
                if (onOpenThread != null) {
                    Spacer(Modifier.height(6.dp))
                    ThreadPill(replies, onOpenThread, Modifier.align(Alignment.End))
                }
            }
            val desc = e.content.orEmpty()
            if (desc.isNotBlank() && desc != "Video") {
                Spacer(Modifier.height(6.dp))
                val captionBg = if (c.isDark) lerp(c.card, c.chip, 0.3f) else lerp(c.card, c.accent, 0.1f)
                Text(
                    desc, color = c.text, fontSize = 14.sp,
                    modifier = Modifier.widthIn(max = size)
                        .background(captionBg, RoundedCornerShape(12.dp))
                        .tapAndLong(e.id, onTap, onLongPress)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

// [ШАПКА ЛЕНТЫ] логотип, профиль, поиск с воронкой-фильтром
@Composable
fun FeedHeader(
    notSent: Int,
    onSync: () -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    categories: List<LocalCategory>,
    activeCat: String?,
    onSelectCat: (String?) -> Unit,
    onAddCat: () -> Unit,
    onLongCat: (LocalCategory) -> Unit
) {
    val c = LocalRd.current
    val openSettings = LocalOpenSettings.current
    var menu by remember { mutableStateOf(false) }
    val activeName = categories.firstOrNull { it.id == activeCat }?.name

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(c.logo), null,
                modifier = Modifier.width(110.dp), contentScale = ContentScale.FillWidth
            )
            Spacer(Modifier.weight(1f))
            if (notSent > 0) {
                NotSentLabel(notSent, onSync)
                Spacer(Modifier.width(12.dp))
            }
            Box(
                Modifier.rdClick(openSettings).size(44.dp).clip(CircleShape)
                    .background(if (c.isDark) c.accent.copy(alpha = 0.15f) else c.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.PersonOutline, "Профиль",
                    tint = if (c.isDark) c.accent else c.onAccent,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp)).background(c.card)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        if (activeName != null) "Поиск в «$activeName»..." else "Поиск...",
                        color = c.hint, fontSize = 17.sp, maxLines = 1
                    )
                }
                BasicTextField(
                    value = query, onValueChange = onQuery, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text, fontSize = 17.sp),
                    cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Box(Modifier.rdClick { onQuery("") }.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Close, "Очистить", tint = c.hint, modifier = Modifier.size(20.dp))
                }
            }
            Box {
                Box(Modifier.rdClick { menu = true }.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Outlined.FilterAlt, "Фильтр",
                        tint = if (activeCat != null) c.accent else c.hint,
                        modifier = Modifier.size(26.dp)
                    )
                }
                DropdownMenu(
                    expanded = menu, onDismissRequest = { menu = false },
                    containerColor = c.card, shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilterChipItem("Главная", activeCat == null) { menu = false; onSelectCat(null) }
                        categories.forEach { cat ->
                            val on = cat.id == activeCat
                            Text(
                                cat.name, fontSize = 15.sp, maxLines = 1,
                                color = if (on) c.onAccent else c.chipText,
                                modifier = Modifier.clip(RoundedCornerShape(50))
                                    .background(if (on) c.accent else c.chip)
                                    .tapAndLong(
                                        "f_${cat.id}",
                                        { menu = false; onSelectCat(cat.id) },
                                        { menu = false; onLongCat(cat) }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 5.dp)
                            )
                        }
                        Row(
                            Modifier.clickable { menu = false; onAddCat() }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Add, null, tint = c.link, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Новая категория", color = c.link, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipItem(label: String, on: Boolean, onClick: () -> Unit) {
    val c = LocalRd.current
    Text(
        label, fontSize = 15.sp, maxLines = 1,
        color = if (on) c.onAccent else c.chipText,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (on) c.accent else c.chip)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 5.dp)
    )
}