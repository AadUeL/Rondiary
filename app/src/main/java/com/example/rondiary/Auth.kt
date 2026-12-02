package com.example.rondiary

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.animation.core.*
import com.example.rondiary.ui.theme.*

import androidx.compose.animation.Crossfade
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.delay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle

import androidx.compose.ui.draw.shadow

// [СЕССИЯ] токен и почта хранятся на телефоне. token — состояние Compose:
// как только он становится null, приложение показывает экран входа
object Session {
    private lateinit var app: Context
    private fun prefs() = app.getSharedPreferences("rondiary_session", Context.MODE_PRIVATE)

    var token by mutableStateOf<String?>(null)
        private set
    var email by mutableStateOf<String?>(null)
        private set
    var userId: String? = null
        private set

    fun init(c: Context) {
        if (::app.isInitialized) return
        app = c.applicationContext
        val p = prefs()
        token = p.getString("token", null)
        email = p.getString("email", null)
        userId = p.getString("userId", null)
    }

    fun save(r: AuthResponse) {
        prefs().edit().putString("token", r.token).putString("email", r.email)
            .putString("userId", r.userId).apply()
        email = r.email
        userId = r.userId
        token = r.token
    }

    // токен устарел: просим войти снова, но данные на телефоне не трогаем
    fun expire() {
        prefs().edit().remove("token").apply()
        token = null
    }

    fun logout() {
        prefs().edit().clear().apply()
        token = null
        email = null
        userId = null
    }
}

// Запрос на регистрацию/вход. Возвращает (ответ, текст ошибки)
suspend fun authCall(register: Boolean, email: String, password: String): Pair<AuthResponse?, String?> {
    return try {
        val req = AuthRequest(email, password)
        val r = if (register) Api.service.register(req) else Api.service.login(req)
        val body = r.body()
        if (r.isSuccessful && body != null) {
            body to null
        } else {
            val msg = try {
                Gson().fromJson(r.errorBody()?.string(), ApiMessage::class.java)?.message
            } catch (e: Exception) {
                null
            }
            null to (msg ?: "Ошибка сервера (${r.code()})")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        null to "Нет связи с сервером"
    } catch (e: Exception) {
        null to "Ошибка: ${e.message}"
    }
}

// Стираем всё локальное: база, файлы, PIN, черновики
suspend fun wipeLocalData(context: Context) = withContext(Dispatchers.IO) {
    LocalDb.get(context).clearAllTables()
    listOf("files", "videos", "voices").forEach { File(context.filesDir, it).deleteRecursively() }
    PinStore.clear(context)
    context.getSharedPreferences("rondiary_drafts", Context.MODE_PRIVATE).edit().clear().apply()
}

// После успешного входа: если это другой аккаунт, чем раньше, чистим данные прошлого
suspend fun completeLogin(context: Context, resp: AuthResponse) {
    val old = Session.userId
    if (old != null && old != resp.userId) wipeLocalData(context)
    Session.save(resp)
}


/// [ЭКРАН ЗАГРУЗКИ] сначала логотип, затем маскот бежит по линии.
// Когда доберётся до конца, вызывается onDone
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val c = LocalRd.current
    val done by rememberUpdatedState(onDone)
    var showRun by remember { mutableStateOf(false) }
    val logoAlpha = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        logoAlpha.animateTo(1f, tween(600))
        delay(700)
        showRun = true
        progress.animateTo(1f, tween(1700, easing = FastOutSlowInEasing))
        delay(150)
        done()
    }

    // лёгкое подпрыгивание на бегу
    val hop = rememberInfiniteTransition(label = "hop")
    val hopY by hop.animateFloat(
        0f, -6f,
        infiniteRepeatable(tween(240, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "hopY"
    )

    Box(Modifier.fillMaxSize().background(c.bg), contentAlignment = Alignment.Center) {
        Crossfade(targetState = showRun, modifier = Modifier.offset(y = (-56).dp), animationSpec = tween(400), label = "splash") { run ->
            if (!run) {
                Image(
                    painterResource(c.logo), null,
                    Modifier.fillMaxWidth().padding(horizontal = 76.dp).alpha(logoAlpha.value),
                    contentScale = ContentScale.FillWidth
                )
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 64.dp).height(48.dp)) {
                    val track = maxWidth
                    val mascotW = 32.dp
                    Box(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp)
                            .clip(RoundedCornerShape(2.dp)).background(c.hint.copy(alpha = 0.25f))
                    )
                    Box(
                        Modifier.align(Alignment.BottomStart).width(track * progress.value).height(3.dp)
                            .clip(RoundedCornerShape(2.dp)).background(c.accent)
                    )
                    Image(
                        painterResource(c.mascot), null,
                        Modifier.align(Alignment.BottomStart).size(width = mascotW, height = 39.dp)
                            .offset(x = (track - mascotW) * progress.value, y = hopY.dp - 3.dp),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
    }
}

// поле с линией снизу; у пароля есть глазок «показать»
@Composable
private fun RdField(
    value: String, onChange: (String) -> Unit, hint: String,
    password: Boolean = false, imeAction: ImeAction = ImeAction.Next, onDone: () -> Unit = {}
) {
    val c = LocalRd.current
    val focus = LocalFocusManager.current
    var visible by remember { mutableStateOf(false) }
    val eye: (@Composable () -> Unit)? = if (password) ({
        IconButton(onClick = { visible = !visible }) {
            Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, null, tint = c.hint)
        }
    }) else null

    TextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text(hint, color = c.hint) },
        visualTransformation = if (password && !visible) PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        trailingIcon = eye,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else KeyboardType.Email,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onNext = { focus.moveFocus(FocusDirection.Down) },
            onDone = { focus.clearFocus(); onDone() }
        ),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedTextColor = c.text, unfocusedTextColor = c.text, cursorColor = c.accent,
            focusedIndicatorColor = c.accent, unfocusedIndicatorColor = c.line
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

// [ЭКРАН ВХОДА / РЕГИСТРАЦИИ]
@Composable
fun AuthScreen() {
    val c = LocalRd.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var registerMode by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var password2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun submit() {
        if (loading) return
        val e = email.trim()
        if (e.isEmpty() || password.isEmpty()) { error = "Заполните почту и пароль"; return }
        if (registerMode && password != password2) { error = "Пароли не совпадают"; return }
        loading = true
        error = null
        scope.launch {
            val (resp, err) = authCall(registerMode, e, password)
            loading = false
            if (resp != null) completeLogin(context, resp) else error = err
        }
    }

    Column(
        Modifier.fillMaxSize().background(c.bg).imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painterResource(c.logo), null,
            Modifier.fillMaxWidth().padding(horizontal = 48.dp), contentScale = ContentScale.FillWidth
        )
        Spacer(Modifier.height(28.dp))

        // карточка с формой
        Column(
            Modifier.fillMaxWidth()
                .shadow(if (c.isDark) 0.dp else 6.dp, RoundedCornerShape(20.dp), clip = false)
                .clip(RoundedCornerShape(20.dp)).background(c.card)
                .padding(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Text(
                if (registerMode) "Регистрация" else "Вход",
                color = if (c.isDark) c.accent else c.text,
                fontSize = 26.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
            )

            RdField(email, { email = it }, "Электронная почта")
            RdField(
                password, { password = it }, "Пароль", password = true,
                imeAction = if (registerMode) ImeAction.Next else ImeAction.Done, onDone = { submit() }
            )
            AnimatedVisibility(registerMode) {
                RdField(
                    password2, { password2 = it }, "Повторите пароль", password = true,
                    imeAction = ImeAction.Done, onDone = { submit() }
                )
            }

            // ошибка или «Забыли пароль?»
            Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterEnd) {
                if (error != null) {
                    Text(
                        error!!, color = Color(0xFFFF6B6B), fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp)
                    )
                } else if (!registerMode) {
                    TextButton(onClick = {
                        Toast.makeText(context, "Восстановление пароля появится позже", Toast.LENGTH_SHORT).show()
                    }) { Text("Забыли пароль?", color = c.link, fontSize = 14.sp) }
                }
            }

            Button(
                onClick = { submit() }, enabled = !loading,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.accent, contentColor = c.onAccent,
                    disabledContainerColor = c.accent, disabledContentColor = c.onAccent
                ),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                if (loading) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = c.onAccent, strokeWidth = 2.dp)
                } else {
                    Text(
                        if (registerMode) "Зарегистрироваться" else "Войти",
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = { registerMode = !registerMode; error = null; password2 = "" },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = c.hint)) { append(if (registerMode) "Уже есть аккаунт? " else "Нет аккаунта? ") }
                        withStyle(SpanStyle(color = c.accent, fontWeight = FontWeight.SemiBold)) {
                            append(if (registerMode) "Войти" else "Зарегистрироваться")
                        }
                    },
                    fontSize = 15.sp
                )
            }
        }
    }
}

// [ОКНО «АККАУНТ»] обновить с сервера, сменить PIN, выйти
@Composable
fun SettingsDialog(onDismiss: () -> Unit, onChangePin: () -> Unit, onLoggedOut: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { LocalDb.get(context).entries() }
    var confirmLogout by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Выйти из аккаунта?") },
            text = {
                Text("Сначала приложение попробует отправить всё на сервер. Затем все данные на этом телефоне будут удалены. Войдя снова, вы получите записи с сервера.")
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        Sync.run(dao)
                        wipeLocalData(context)
                        Session.logout()
                        onLoggedOut()
                    }
                }) { Text(if (busy) "Выхожу..." else "Выйти") }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Отмена") } }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Аккаунт") },
        text = {
            Column {
                Text(Session.email ?: "", fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                TextButton(enabled = !busy, onClick = {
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
                }) { Text(if (busy) "Обновляю..." else "🔄 Обновить с сервера") }
                TextButton(onClick = onChangePin) { Text("🔒 Сменить PIN-код") }
                TextButton(onClick = { confirmLogout = true }) {
                    Text("🚪 Выйти из аккаунта", color = Color(0xFFFF6B6B))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}