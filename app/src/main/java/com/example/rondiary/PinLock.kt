package com.example.rondiary

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.UUID

import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.rondiary.ui.theme.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

// [PIN] хранение: в настройках приложения лежит только соль и хэш
object PinStore {
    private fun prefs(c: Context) = c.getSharedPreferences("rondiary_pin", Context.MODE_PRIVATE)

    private fun hash(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun hasPin(c: Context) = prefs(c).contains("hash")

    fun save(c: Context, pin: String) {
        val salt = UUID.randomUUID().toString()
        prefs(c).edit().putString("salt", salt).putString("hash", hash(salt, pin)).apply()
    }

    fun check(c: Context, pin: String): Boolean {
        val p = prefs(c)
        val salt = p.getString("salt", null) ?: return false
        return p.getString("hash", null) == hash(salt, pin)
    }

    fun clear(c: Context) {
        prefs(c).edit().clear().apply()
    }
}

// [ЭКРАН PIN] step: 0 = ввод, 1 = придумать, 2 = повторить
@Composable
fun PinScreen(onUnlocked: () -> Unit) {
    val c = LocalRd.current
    val context = LocalContext.current
    var step by remember { mutableStateOf(if (PinStore.hasPin(context)) 0 else 1) }
    var input by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var showForgot by remember { mutableStateOf(false) }

    LaunchedEffect(input) {
        if (input.length < 4) return@LaunchedEffect
        when (step) {
            0 -> if (PinStore.check(context, input)) onUnlocked()
            else { error = "Неверный PIN"; delay(300); input = "" }
            1 -> { firstPin = input; step = 2; error = null; input = "" }
            2 -> if (input == firstPin) {
                PinStore.save(context, input)
                onUnlocked()
            } else {
                error = "PIN не совпал, попробуйте снова"
                delay(300); input = ""; firstPin = ""; step = 1
            }
        }
    }

    // цифры фиолетовые в тёмной теме и оранжевые в светлой
    val digitColor = if (c.isDark) c.hint else c.accent
    val bubble = if (c.isDark) Color(0xFF1D2029) else c.card
    val pressedBubble = if (c.isDark) Color(0xFF2C3040) else Color(0xFFD5DAE8)
    val emptyDot = if (c.isDark) Color(0xFF004646) else Color(0xFF9AA5C1)

    Column(
        Modifier.fillMaxSize().background(c.bg).pointerInput(Unit) { detectTapGestures { } },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painterResource(c.logo), null,
            Modifier.fillMaxWidth().padding(horizontal = 80.dp), contentScale = ContentScale.FillWidth
        )
        Spacer(Modifier.height(24.dp))
        Text(
            when (step) {
                0 -> "Введите PIN-код"
                1 -> "Придумайте PIN-код (4 цифры)"
                else -> "Повторите PIN-код"
            },
            fontSize = 15.sp, color = c.hint
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            repeat(4) { i ->
                Box(Modifier.size(12.dp).clip(CircleShape).background(if (i < input.length) c.accent else emptyDot))
            }
        }
        Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) {
            error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 13.sp) }
        }

        val rows = listOf(
            listOf("1", "2", "3"), listOf("4", "5", "6"),
            listOf("7", "8", "9"), listOf("", "0", "⌫")
        )
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                row.forEach { k ->
                    if (k.isEmpty()) {
                        Spacer(Modifier.size(64.dp))
                    } else {
                        PinKey(bubble, pressedBubble, onClick = {
                            error = null
                            if (k == "⌫") input = input.dropLast(1)
                            else if (input.length < 4) input += k
                        }) {
                            if (k == "⌫") {
                                Icon(
                                    Icons.AutoMirrored.Outlined.Backspace, null,
                                    tint = if (c.isDark) c.hint else c.text, modifier = Modifier.size(26.dp)
                                )
                            } else {
                                Text(k, fontSize = 26.sp, color = digitColor)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (step == 0) {
            TextButton(onClick = { showForgot = true }) {
                Text("Забыли PIN?", color = c.link, textDecoration = TextDecoration.Underline)
            }
        }
    }

    if (showForgot) {
        ForgotPinDialog(
            onReset = { step = 1; input = ""; firstPin = ""; error = null; showForgot = false },
            onDismiss = { showForgot = false }
        )
    }
}

// кнопка клавиатуры: при касании уменьшается, темнеет и даёт лёгкую вибрацию
@Composable
private fun PinKey(bg: Color, pressedBg: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, tween(90), label = "keyScale")
    Box(
        Modifier.size(64.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (pressed) pressedBg else bg)
            .clickable(interactionSource = source, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) { content() }
}


// [ЗАБЫЛИ PIN] проверяем пароль от аккаунта на сервере; если верный, PIN сбрасывается
@Composable
private fun ForgotPinDialog(onReset: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сброс PIN-кода") },
        text = {
            Column {
                Text("Введите пароль от аккаунта ${Session.email ?: ""}", fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    label = { Text("Пароль") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = !loading && password.isNotEmpty(), onClick = {
                loading = true
                error = null
                scope.launch {
                    val (resp, err) = authCall(false, Session.email ?: "", password)
                    loading = false
                    if (resp != null) {
                        PinStore.clear(context)
                        onReset()
                    } else error = err
                }
            }) { Text(if (loading) "Проверяю..." else "Сбросить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}