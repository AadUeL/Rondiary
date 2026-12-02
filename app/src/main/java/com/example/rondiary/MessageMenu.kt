package com.example.rondiary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.rondiary.ui.theme.LocalRd

private val Danger = Color(0xFFFF6B6B)

// [МЕНЮ] долгое нажатие на сообщение: сверху реакции, ниже список действий
@Composable
fun MessageMenu(
    e: LocalEntry,
    canEdit: Boolean,
    canThread: Boolean,
    canCategory: Boolean,
    canPin: Boolean,
    canCopy: Boolean,
    onReact: (Int) -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onThread: () -> Unit,
    onCategory: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalRd.current
    Dialog(onDismissRequest = onDismiss) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.clip(RoundedCornerShape(28.dp)).background(c.card).padding(4.dp)) {
                MOODS.forEach { m ->
                    Text(
                        emoji(m.iconKey), fontSize = 24.sp,
                        modifier = Modifier.clip(CircleShape)
                            .background(if (e.moodId == m.id) c.accent.copy(alpha = 0.3f) else Color.Transparent)
                            .rdClick { onReact(m.id) }
                            .padding(6.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.width(270.dp).clip(RoundedCornerShape(16.dp)).background(c.card)) {
                MenuRow(Icons.AutoMirrored.Outlined.Reply, "Ответить", c.text, onReply)
                if (canCopy) MenuRow(Icons.Outlined.ContentCopy, "Копировать", c.text, onCopy)
                if (canPin) MenuRow(
                    Icons.Outlined.PushPin, if (e.pinned) "Открепить" else "Закрепить", c.text, onPin
                )
                if (canEdit) MenuRow(Icons.Outlined.Edit, "Изменить", c.text, onEdit)
                MenuRow(Icons.Outlined.Share, "Поделиться", c.text, onShare)
                if (canThread || canCategory) MenuDivider()
                if (canThread) MenuRow(Icons.Outlined.ChatBubbleOutline, "Перейти в тред", c.text, onThread)
                if (canCategory) MenuRow(Icons.Outlined.Folder, "Поместить в категорию", c.text, onCategory)
                MenuDivider()
                MenuRow(Icons.Outlined.Delete, "Удалить", Danger, onDelete)
            }
        }
    }
}

@Composable
private fun MenuDivider() {
    val c = LocalRd.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(c.hint.copy(alpha = 0.15f)))
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    val c = LocalRd.current
    Row(
        Modifier.fillMaxWidth().rdClick(onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (color == Danger) Danger else c.hint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = color, fontSize = 16.sp)
    }
}

// [РЕДАКТИРОВАНИЕ] плашка над полем ввода, пока правим сообщение
@Composable
fun EditBar(e: LocalEntry, onCancel: () -> Unit) {
    val c = LocalRd.current
    val preview = when (e.type) {
        "Video" -> "Описание кружочка"
        "File", "Photo" -> "Подпись к файлу"
        else -> e.content.orEmpty()
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp)).background(c.card)
            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Edit, null, tint = c.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.width(2.dp).height(34.dp).background(c.accent))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Редактирование", color = c.accent, fontWeight = FontWeight.Medium, fontSize = 13.sp)
            Text(preview, color = c.hint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(40.dp).rdClick(onCancel), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, "Отменить", tint = c.hint)
        }
    }
}