package com.example.rondiary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.rondiary.ui.theme.LocalRd
import java.io.File
import androidx.compose.ui.graphics.Color

// [ЧЕРНОВИКИ] недописанный текст хранится на телефоне отдельно для ленты и для каждого треда
object Drafts {
    private fun prefs(c: Context) = c.getSharedPreferences("rondiary_drafts", Context.MODE_PRIVATE)

    fun get(c: Context, key: String): String = prefs(c).getString(key, "") ?: ""

    fun save(c: Context, key: String, text: String) {
        val ed = prefs(c).edit()
        if (text.isBlank()) ed.remove(key) else ed.putString(key, text)
        ed.apply()
    }
}

// Текст или подпись сообщения (служебное слово "Video" не считаем)
fun captionOf(e: LocalEntry): String =
    e.content.orEmpty().takeIf { it.isNotBlank() && !(e.type == "Video" && it == "Video") } ?: ""

fun copyToClipboard(context: Context, text: String) {
    if (text.isBlank()) {
        Toast.makeText(context, "Нет текста для копирования", Toast.LENGTH_SHORT).show()
        return
    }
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("RonDiary", text))
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
}

private fun mimeOf(f: File): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"

// [ПОДЕЛИТЬСЯ] системное окно «Отправить через…»: текст и/или файлы
fun shareEntries(context: Context, list: List<LocalEntry>) {
    val text = list.map { captionOf(it) }.filter { it.isNotEmpty() }.joinToString("\n")
    val files = list.mapNotNull { e -> e.mediaPath?.let { File(it) }?.takeIf { it.exists() } }
    if (files.isEmpty() && text.isEmpty()) {
        Toast.makeText(context, "Нечем делиться", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val intent: Intent
        if (files.isEmpty()) {
            intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        } else {
            val uris = ArrayList<Uri>(files.map {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
            })
            intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
            val mimes = files.map { mimeOf(it) }.distinct()
            intent.setType(if (mimes.size == 1) mimes[0] else "*/*")
            if (text.isNotEmpty()) intent.putExtra(Intent.EXTRA_TEXT, text)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Поделиться"))
    } catch (e: Exception) {
        Toast.makeText(context, "Не удалось поделиться", Toast.LENGTH_SHORT).show()
    }
}

// [ЗАКРЕП] плашка под шапкой. Нажатие прокручивает к сообщению (и переключает на следующее)
@Composable
fun PinnedBanner(e: LocalEntry, position: Int, total: Int, onClick: () -> Unit, onUnpin: () -> Unit) {
    val c = LocalRd.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
            .background(c.card, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .rdClick(onClick).padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.PushPin, null, tint = c.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (total > 1) "Закреплено $position/$total" else "Закреплённое сообщение",
                color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium
            )
            Text(
                previewText(e).ifBlank { "…" }, color = c.text,
                fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Box(Modifier.rdClick(onUnpin).size(40.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, "Открепить", tint = c.hint, modifier = Modifier.size(20.dp))
        }
    }
}

// [ВЫДЕЛЕНИЕ] шапка в режиме выбора нескольких сообщений
@Composable
fun SelectionBar(count: Int, onClose: () -> Unit, onCopy: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    val c = LocalRd.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.rdClick(onClose).size(44.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, "Отмена", tint = c.text)
        }
        Text(
            "Выбрано: $count", color = c.text, fontSize = 18.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f).padding(start = 4.dp)
        )
        Box(Modifier.rdClick(onCopy).size(44.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.ContentCopy, "Копировать", tint = c.text)
        }
        Box(Modifier.rdClick(onShare).size(44.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Share, "Поделиться", tint = c.text)
        }
        Box(Modifier.rdClick(onDelete).size(44.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Delete, "Удалить", tint = Color(0xFFFF6B6B))
        }
    }
}