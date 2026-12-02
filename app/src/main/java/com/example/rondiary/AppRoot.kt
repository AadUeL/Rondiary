package com.example.rondiary

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.animation.AnimatedVisibility

// после стольких миллисекунд в фоне приложение снова просит PIN
private const val RELOCK_AFTER_MS = 30_000L

// [НАВИГАЦИЯ] загрузка → вход (нет токена) → PIN → чат. Экраны меняются с плавным появлением.
// Пока заблокировано, чат вообще не рисуется (поэтому клавиатура не вылезает)
@Composable
fun AppRoot(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    remember { Session.init(context); true }   // читаем токен с телефона (один раз)

    var threadId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedCat by rememberSaveable { mutableStateOf<String?>(null) }
    var unlocked by rememberSaveable { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var pulledFor by remember { mutableStateOf<String?>(null) }
    var splash by rememberSaveable { mutableStateOf(true) }

    val token = Session.token

    // при запуске: отправляем неотправленное и загружаем недостающее с сервера
    LaunchedEffect(token, unlocked) {
        if (token != null && unlocked && pulledFor != token) {
            pulledFor = token
            val dao = LocalDb.get(context).entries()
            Sync.run(dao)
            Pull.run(context, dao)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var stoppedAt = 0L
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) stoppedAt = SystemClock.elapsedRealtime()
            if (event == Lifecycle.Event.ON_START && stoppedAt != 0L &&
                SystemClock.elapsedRealtime() - stoppedAt > RELOCK_AFTER_MS
            ) unlocked = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 0 = загрузка, 1 = вход, 2 = PIN, 3 = чат
    val stage = when {
        splash -> 0
        token == null -> 1
        !unlocked -> 2
        else -> 3
    }

    Box(modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = stage,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (fadeIn(tween(400)) + slideInVertically(tween(400)) { it / 24 }) togetherWith
                        fadeOut(tween(200))
            },
            label = "stage"
        ) { s ->
            when (s) {
                0 -> SplashScreen { splash = false }
                1 -> AuthScreen()
                2 -> PinScreen { unlocked = true }
                else -> CompositionLocalProvider(LocalOpenSettings provides { showSettings = true }) {
                    key(threadId) {
                        ChatScreen(
                            parentId = threadId,
                            selectedCat = selectedCat,
                            onSelectCat = { selectedCat = it },
                            onOpenThread = { threadId = it },
                            onBack = { threadId = null }
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = showSettings && token != null,
            enter = fadeIn(tween(250)) + slideInVertically(tween(250)) { it / 24 },
            exit = fadeOut(tween(200))
        ) {
            ProfileScreen(
                onBack = { showSettings = false },
                onChangePin = {
                    PinStore.clear(context)   // без PIN экран сам предложит придумать новый
                    showSettings = false
                    unlocked = false
                },
                onLoggedOut = {
                    showSettings = false
                    unlocked = false
                    threadId = null
                    selectedCat = null
                }
            )
        }
    }

}