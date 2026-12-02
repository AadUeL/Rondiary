package com.example.rondiary

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.rondiary.ui.theme.LocalRd
import java.io.File

const val MAX_ATTACHMENTS = 10

// [ВЛОЖЕНИЯ] выбранные фото/файлы ждут над полем ввода
@Composable
fun PendingMediaBar(files: List<File>, onRemove: (File) -> Unit) {
    val c = LocalRd.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp)).background(c.card).padding(10.dp)
    ) {
        Text("Вложения: ${files.size} из $MAX_ATTACHMENTS", color = c.text, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        Text("Добавьте подпись и отправьте", color = c.hint, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(files, key = { it.absolutePath }) { f -> PendingThumb(f) { onRemove(f) } }
        }
    }
}

@Composable
private fun PendingThumb(file: File, onRemove: () -> Unit) {
    val c = LocalRd.current
    val kind = remember(file) { mediaKindOf(file.absolutePath) }
    var bmp by remember(file) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file) {
        if (kind != MediaKind.Other) bmp = loadPreview(file.absolutePath, kind, 200)
    }
    Box(Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(c.bg)) {
        bmp?.let {
            Image(
                bitmap = it.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        if (kind == MediaKind.Other) {
            Column(Modifier.padding(6.dp)) {
                Icon(Icons.Outlined.Description, null, tint = c.hint, modifier = Modifier.size(20.dp))
                Text(file.name, color = c.text, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (kind == MediaKind.Video) {
            Icon(
                Icons.Outlined.PlayArrow, null, tint = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(18.dp)
            )
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp).clip(CircleShape)
                .background(Color(0x99000000)).rdClick(onRemove),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Outlined.Close, "Убрать", tint = Color.White, modifier = Modifier.size(14.dp)) }
    }
}