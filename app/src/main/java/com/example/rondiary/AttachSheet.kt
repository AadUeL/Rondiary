package com.example.rondiary

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.rondiary.ui.theme.LocalRd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GalleryItem(val uri: Uri, val isVideo: Boolean)

private enum class GalleryAccess { None, Partial, Full }

private fun galleryPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun galleryAccess(context: Context): GalleryAccess {
    fun ok(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    val full = when {
        Build.VERSION.SDK_INT >= 33 ->
            ok(Manifest.permission.READ_MEDIA_IMAGES) || ok(Manifest.permission.READ_MEDIA_VIDEO)
        else -> ok(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    return when {
        full -> GalleryAccess.Full
        Build.VERSION.SDK_INT >= 34 && ok("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") -> GalleryAccess.Partial
        else -> GalleryAccess.None
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun loadGallery(context: Context, limit: Int = 600): List<GalleryItem> {
    val result = mutableListOf<GalleryItem>()
    val idCol = MediaStore.Files.FileColumns._ID
    val typeCol = MediaStore.Files.FileColumns.MEDIA_TYPE
    context.contentResolver.query(
        MediaStore.Files.getContentUri("external"),
        arrayOf(idCol, typeCol),
        "$typeCol IN (?, ?)",
        arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        ),
        "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
    )?.use { c ->
        val iId = c.getColumnIndexOrThrow(idCol)
        val iType = c.getColumnIndexOrThrow(typeCol)
        while (c.moveToNext() && result.size < limit) {
            val isVideo = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
            val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            result.add(GalleryItem(ContentUris.withAppendedId(base, c.getLong(iId)), isVideo))
        }
    }
    return result
}

// [ШТОРКА СКРЕПКИ] выбери фото (до limit штук, с номерами), «Добавить» кладёт их в плашку над полем ввода
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachSheet(
    limit: Int,
    onDismiss: () -> Unit,
    onConfirm: (List<Uri>) -> Unit,
    onTakePhoto: () -> Unit,
    onPickFile: () -> Unit
) {
    val c = LocalRd.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState()
    var access by remember { mutableStateOf(galleryAccess(context)) }
    var reloadKey by remember { mutableStateOf(0) }
    var media by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }
    var selected by remember { mutableStateOf<List<Uri>>(emptyList()) }

    fun toggle(uri: Uri) {
        selected = when {
            uri in selected -> selected - uri
            selected.size < limit -> selected + uri
            else -> {
                Toast.makeText(context, "Можно выбрать не больше $limit", Toast.LENGTH_SHORT).show()
                selected
            }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = galleryAccess(context)
        reloadKey++
    }
    LaunchedEffect(Unit) { if (access == GalleryAccess.None) permLauncher.launch(galleryPermissions()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                access = galleryAccess(context)
                reloadKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(access, reloadKey) {
        media = if (access == GalleryAccess.None) emptyList()
        else withContext(Dispatchers.IO) { runCatching { loadGallery(context) }.getOrDefault(emptyList()) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheetState,
        containerColor = c.card, contentColor = c.text
    ) {
        Column(Modifier.fillMaxWidth().height(480.dp)) {
            Column(Modifier.weight(1f).fillMaxWidth()) {
                if (access == GalleryAccess.None) {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("Нет доступа к галерее", fontSize = 16.sp, color = c.text)
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { permLauncher.launch(galleryPermissions()) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
                        ) { Text("Разрешить доступ") }
                        TextButton(onClick = { openAppSettings(context) }) {
                            Text("Открыть настройки", color = c.link)
                        }
                    }
                } else {
                    if (access == GalleryAccess.Partial) {
                        Row(
                            Modifier.fillMaxWidth().background(c.accent.copy(alpha = 0.15f))
                                .padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Доступны только выбранные фото", fontSize = 13.sp, color = c.text,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { openAppSettings(context) }) {
                                Text("Все фото", color = c.accent)
                            }
                        }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item { CameraTile(onTakePhoto) }
                        items(media, key = { it.uri.toString() }) { m ->
                            val idx = selected.indexOf(m.uri)
                            GalleryThumb(m, if (idx >= 0) idx + 1 else null) { toggle(m.uri) }
                        }
                    }
                }
            }
            if (selected.isNotEmpty()) {
                Button(
                    onClick = { onConfirm(selected) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp).height(48.dp)
                ) { Text("Добавить: ${selected.size}", fontSize = 16.sp) }
            } else {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    BarItem(Icons.Outlined.PhotoLibrary, "Галерея", selected = true) { }
                    BarItem(Icons.Outlined.CameraAlt, "Камера", selected = false, onClick = onTakePhoto)
                    BarItem(Icons.Outlined.Description, "Файл", selected = false, onClick = onPickFile)
                }
            }
        }
    }
}

@Composable
private fun BarItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalRd.current
    val col = if (selected) c.accent else c.hint
    Column(
        Modifier.rdClick(onClick).padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = col, modifier = Modifier.size(26.dp))
        Text(label, fontSize = 12.sp, color = col)
    }
}

@Composable
private fun CameraTile(onClick: () -> Unit) {
    val c = LocalRd.current
    Box(
        Modifier.aspectRatio(1f).background(c.bg).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.CameraAlt, null, tint = c.hint, modifier = Modifier.size(32.dp))
            Text("Камера", fontSize = 12.sp, color = c.hint)
        }
    }
}

// Миниатюра; справа сверху кружок: пустой или с номером выбора
@Composable
private fun GalleryThumb(item: GalleryItem, number: Int?, onClick: () -> Unit) {
    val c = LocalRd.current
    val context = LocalContext.current
    var bmp by remember(item.uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.uri) {
        if (Build.VERSION.SDK_INT >= 29) {
            bmp = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.loadThumbnail(item.uri, Size(256, 256), null) }.getOrNull()
            }
        }
    }

    Box(Modifier.aspectRatio(1f).background(c.bg).clickable { onClick() }) {
        bmp?.let {
            Image(
                bitmap = it.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        if (item.isVideo) {
            Icon(
                Icons.Outlined.PlayArrow, null, tint = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(20.dp)
            )
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape)
                .background(if (number != null) c.accent else Color(0x55000000))
                .border(1.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) { if (number != null) Text("$number", color = c.onAccent, fontSize = 12.sp) }
    }
}