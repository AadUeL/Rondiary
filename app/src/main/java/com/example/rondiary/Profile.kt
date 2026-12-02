package com.example.rondiary

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.rondiary.ui.theme.LocalRd
import com.example.rondiary.ui.theme.ThemeState
import kotlinx.coroutines.launch

private val Danger = Color(0xFFFF6B6B)

// [ПРОФИЛЬ] экран на всю страницу: почта, тема, обновить, сменить PIN, выйти
@Composable
fun ProfileScreen(onBack: () -> Unit, onChangePin: () -> Unit, onLoggedOut: () -> Unit) {
    val c = LocalRd.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { LocalDb.get(context).entries() }
    var busy by remember { mutableStateOf(false) }
    var loggingOut by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    Column(
        Modifier.fillMaxSize().background(c.bg).pointerInput(Unit) { detectTapGestures { } }
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.rdClick(onBack).size(44.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад", tint = c.text)
            }
            Text(
                "Профиль", color = c.text, fontSize = 18.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 4.dp)
            )
        }

        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.size(88.dp).clip(CircleShape)
                    .background(if (c.isDark) c.accent.copy(alpha = 0.15f) else c.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.PersonOutline, null,
                    tint = if (c.isDark) c.accent else c.onAccent, modifier = Modifier.size(52.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(Session.email ?: "", color = c.text, fontSize = 17.sp)
            Text("Аккаунт", color = c.hint, fontSize = 13.sp)
            Spacer(Modifier.height(24.dp))

            // тема
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card)
                    .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Тема", color = c.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Row(Modifier.clip(RoundedCornerShape(50)).background(c.bg).padding(3.dp)) {
                    ThemeOption(Icons.Outlined.DarkMode, c.isDark) { ThemeState.set(context, true) }
                    ThemeOption(Icons.Outlined.LightMode, !c.isDark) { ThemeState.set(context, false) }
                }
            }
            Spacer(Modifier.height(12.dp))

            // действия
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card)) {
                ProfileRow(Icons.Outlined.Sync, if (busy) "Обновляю..." else "Обновить с сервера", c.text, busy) {
                    busy = true
                    scope.launch {
                        Sync.run(dao)
                        val n = Pull.run(context, dao)
                        busy = false
                        Toast.makeText(
                            context,
                            if (n > 0) "Загружено с сервера: $n" else "Новых записей на сервере нет",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                Box(Modifier.fillMaxWidth().padding(start = 56.dp).height(1.dp).background(c.hint.copy(alpha = 0.15f)))
                ProfileRow(Icons.Outlined.Lock, "Сменить PIN-код", c.text, false, onChangePin)
                Box(Modifier.fillMaxWidth().padding(start = 56.dp).height(1.dp).background(c.hint.copy(alpha = 0.15f)))
                ProfileRow(Icons.AutoMirrored.Outlined.Logout, "Выйти из аккаунта", Danger, false) {
                    confirmLogout = true
                }
            }
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { if (!loggingOut) confirmLogout = false },
            containerColor = c.card, titleContentColor = c.text, textContentColor = c.text,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Выйти из аккаунта?") },
            text = {
                Text("Сначала приложение попробует отправить всё на сервер. Затем все данные на этом телефоне будут удалены. Войдя снова, вы получите записи с сервера.")
            },
            confirmButton = {
                TextButton(enabled = !loggingOut, onClick = {
                    loggingOut = true
                    scope.launch {
                        Sync.run(dao)
                        wipeLocalData(context)
                        Session.logout()
                        onLoggedOut()
                    }
                }) { Text(if (loggingOut) "Выхожу..." else "Выйти", color = Danger) }
            },
            dismissButton = {
                TextButton(enabled = !loggingOut, onClick = { confirmLogout = false }) {
                    Text("Отмена", color = c.hint)
                }
            }
        )
    }
}

@Composable
private fun ThemeOption(icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val c = LocalRd.current
    Box(
        Modifier.rdClick(onClick).size(width = 44.dp, height = 34.dp).clip(RoundedCornerShape(50))
            .background(if (selected) c.accent else Color.Transparent),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (selected) c.onAccent else c.hint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ProfileRow(icon: ImageVector, label: String, tint: Color, busy: Boolean, onClick: () -> Unit) {
    val c = LocalRd.current
    Row(
        Modifier.fillMaxWidth().rdClick { if (!busy) onClick() }.padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(24.dp), color = c.accent, strokeWidth = 2.dp)
        } else {
            Icon(icon, null, tint = if (tint == c.text) c.accent else tint, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Text(label, color = tint, fontSize = 16.sp)
    }
}