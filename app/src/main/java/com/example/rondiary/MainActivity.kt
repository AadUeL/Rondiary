package com.example.rondiary

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.activity.SystemBarStyle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.rondiary.ui.theme.LocalRd
import com.example.rondiary.ui.theme.RondiaryTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID


internal val BubbleColor = Color(0xFF2B5278)
internal val GrayCheck = Color(0xFF8A94A0)
internal val GreenCheck = Color(0xFF4CAF50)
internal val CaptionColor = Color(0xFF1F4E5F)
internal val AccentColor = Color(0xFF4DD0E1)
internal val ThreadBg = Color(0xFF0F1D2A)
internal val ThreadHeaderBg = Color(0xFF16293A)


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            RondiaryTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(Modifier.systemBarsPadding())
                }
            }
        }
    }
}

private fun repliesWord(n: Int): String = when {
    n % 100 in 11..14 -> "ответов"
    n % 10 == 1 -> "ответ"
    n % 10 in 2..4 -> "ответа"
    else -> "ответов"
}

// id первой записи альбома (по ней альбом показывается одним сообщением)
private fun albumHeadId(map: Map<String, List<LocalEntry>>, albumId: String?): String? =
    albumId?.let { map[it]?.firstOrNull()?.id }

// [ЭКРАН-ЧАТ] один экран для ленты (parentId = null) и для треда
@Composable
fun ChatScreen(
    parentId: String?,
    selectedCat: String?,
    onSelectCat: (String?) -> Unit,
    onOpenThread: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rd = LocalRd.current
    val context = LocalContext.current
    val dao = LocalDb.get(context).entries()
    val inThread = parentId != null

    // данные из Room
    val listFlow = remember { if (parentId == null) dao.feed() else dao.thread(parentId) }
    val entries by listFlow.collectAsState(initial = emptyList())
    val parentFlow = remember { if (parentId == null) flowOf(emptyList<LocalEntry>()) else dao.observeOne(parentId) }
    val parentRows: List<LocalEntry>? by parentFlow.collectAsState(initial = null)
    val countsFlow = remember { dao.replyCounts() }
    val counts by countsFlow.collectAsState(initial = emptyList())
    val pendingFlow = remember { dao.pendingCount() }
    val notSent by pendingFlow.collectAsState(initial = 0)
    val allFlow = remember { dao.all() }
    val allEntries by allFlow.collectAsState(initial = emptyList())
    val catFlow = remember { dao.categories() }
    val categories by catFlow.collectAsState(initial = emptyList())
    val pinnedFlow = remember { dao.pinned() }
    val pinned by pinnedFlow.collectAsState(initial = emptyList())

    val countMap = remember(counts) { counts.associate { it.parentId to it.cnt } }
    val entryMap = remember(allEntries) { allEntries.associateBy { it.id } }
    val catNames = remember(categories) { categories.associate { it.id to it.name } }
    val allAlbums = remember(allEntries) {
        allEntries.filter { it.albumId != null }.groupBy { it.albumId!! }
    }
    fun groupOf(e: LocalEntry): List<LocalEntry> = e.albumId?.let { allAlbums[it] } ?: listOf(e)

    val parent = parentRows?.firstOrNull()
    val activeCat = selectedCat?.takeIf { id -> categories.any { it.id == id } }

    // [ПОИСК + КАТЕГОРИЯ] что показываем; альбом показывается одним сообщением
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val visible = remember(entries, allEntries, query, activeCat, inThread) {
        val q = query.trim()
        var list = if (q.isNotEmpty() && !inThread) allEntries else entries
        if (q.isNotEmpty()) list = list.filter { it.content?.contains(q, ignoreCase = true) == true }
        if (!inThread && activeCat != null) list = list.filter { it.categoryId == activeCat }
        list
    }
    val display = remember(visible, allAlbums) {
        visible.filter { it.albumId == null || albumHeadId(allAlbums, it.albumId) == it.id }
    }

    LaunchedEffect(parentRows) {
        val rows = parentRows
        if (inThread && rows != null && rows.isEmpty()) onBack()
    }

    var text by remember { mutableStateOf(Drafts.get(context, parentId ?: "feed")) }
    var stash by remember { mutableStateOf("") }          // черновик, пока правим сообщение
    var quickFor by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<LocalEntry?>(null) }
    var confirmDelete by remember { mutableStateOf<List<LocalEntry>?>(null) }
    var editing by remember { mutableStateOf<LocalEntry?>(null) }
    var replyTo by remember { mutableStateOf<LocalEntry?>(null) }
    var showAttach by remember { mutableStateOf(false) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var recMode by remember { mutableStateOf(RecMode.None) }
    var videoMode by remember { mutableStateOf(true) }
    var recIsVideo by remember { mutableStateOf(true) }
    var stopRequest by remember { mutableStateOf<StopRequest?>(null) }
    var pendingVideo by remember { mutableStateOf<File?>(null) }
    var pendingMedia by remember { mutableStateOf<List<File>>(emptyList()) }
    var photoFile by remember { mutableStateOf<File?>(null) }
    var showNewCat by remember { mutableStateOf(false) }
    var catToDelete by remember { mutableStateOf<LocalCategory?>(null) }
    var pickCatFor by remember { mutableStateOf<LocalEntry?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }   // выбранные сообщения
    var pinCursor by remember { mutableStateOf(0) }
    var pendingJump by remember { mutableStateOf<String?>(null) }
    var composeCat by remember { mutableStateOf(selectedCat) }             // категория нового сообщения
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val selecting = selected.isNotEmpty()

    // категория нового сообщения следует за открытой вкладкой, но её можно сменить в поле ввода
    LaunchedEffect(activeCat) { composeCat = activeCat }
    val sendCat = composeCat?.takeIf { id -> categories.any { it.id == id } }

    // [ЧЕРНОВИК] сохраняем недописанный текст
    LaunchedEffect(text, editing, pendingVideo, pendingMedia) {
        if (editing == null && pendingVideo == null && pendingMedia.isEmpty()) {
            Drafts.save(context, parentId ?: "feed", text)
        }
    }

    BackHandler(enabled = inThread) { onBack() }
    BackHandler(enabled = searching) { searching = false; query = "" }
    BackHandler(enabled = selecting) { selected = emptySet() }

    // [РАЗРЕШЕНИЯ] камера и микрофон
    val perms = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    fun hasPermissions() = perms.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    LaunchedEffect(Unit) { if (!hasPermissions()) permLauncher.launch(perms) }

    // [СИНХРОНИЗАЦИЯ] при открытии и каждые 15 секунд
    LaunchedEffect(Unit) {
        while (true) {
            Sync.run(dao)
            delay(15_000)
        }
    }

    val headerCount = if (inThread) 2 else 0

    // при новом сообщении или смене вкладки прокручиваем вниз (если не идёт переход к сообщению)
    LaunchedEffect(display.size, activeCat) {
        if (pendingJump != null) return@LaunchedEffect
        val total = headerCount + display.size
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    // [ПЕРЕХОД К СООБЩЕНИЮ] после смены вкладки список обновляется, и тогда прокручиваем
    LaunchedEffect(pendingJump, display) {
        val id = pendingJump ?: return@LaunchedEffect
        val idx = display.indexOfFirst { it.id == id }
        if (idx >= 0) {
            listState.animateScrollToItem(headerCount + idx)
            pendingJump = null
        }
    }

    fun jumpTo(id: String) {
        if (inThread && id == parentId) {
            scope.launch { listState.animateScrollToItem(0) }
            return
        }
        val t = entryMap[id]
        if (t == null || t.parentEntryId != parentId) {
            Toast.makeText(context, "Сообщение удалено или в другом списке", Toast.LENGTH_SHORT).show()
            return
        }
        val key = albumHeadId(allAlbums, t.albumId) ?: t.id
        if (searching || query.isNotBlank()) { searching = false; query = "" }
        if (activeCat != null && t.categoryId != activeCat) onSelectCat(null)
        pendingJump = key
    }

    fun targetOf(e: LocalEntry): LocalEntry? = e.replyToId?.let { entryMap[it] }

    // в треде новые записи становятся ответами; в ленте записи получают выбранную категорию
    fun newEntry(type: String, path: String?, content: String?, reply: String?, album: String? = null) = LocalEntry(
        id = UUID.randomUUID().toString(), type = type, mediaPath = path, content = content,
        moodId = null, parentEntryId = parentId, createdAt = System.currentTimeMillis(), synced = false,
        replyToId = reply, categoryId = if (inThread) null else sendCat, albumId = album
    )

    // если выбрана не открытая вкладка, говорим, куда попало сообщение
    fun afterSend() {
        val cid = sendCat
        if (!inThread && cid != null && activeCat != null && cid != activeCat) {
            val name = categories.firstOrNull { it.id == cid }?.name.orEmpty()
            Toast.makeText(context, "Добавлено в категорию «$name»", Toast.LENGTH_SHORT).show()
        }
    }

    fun react(m: LocalEntry, moodId: Int) {
        scope.launch {
            dao.setMood(m.id, if (m.moodId == moodId) null else moodId)
            Sync.run(dao)
        }
    }

    fun sendText() {
        val msg = text.trim()
        if (msg.isEmpty()) return
        val reply = replyTo?.id
        text = ""
        replyTo = null
        afterSend()
        scope.launch {
            dao.insert(newEntry("Text", null, msg, reply))
            Sync.run(dao)
        }
    }

    fun sendVideo() {
        val file = pendingVideo ?: return
        val desc = text.trim()
        val reply = replyTo?.id
        pendingVideo = null
        text = ""
        replyTo = null
        afterSend()
        scope.launch {
            dao.insert(newEntry("Video", file.absolutePath, desc, reply))
            Sync.run(dao)
        }
    }

    fun discardVideo() {
        pendingVideo?.delete()
        pendingVideo = null
        text = ""
    }

    fun sendVoice(file: File) {
        val reply = replyTo?.id
        replyTo = null
        afterSend()
        scope.launch {
            dao.insert(newEntry("Audio", file.absolutePath, null, reply))
            Sync.run(dao)
        }
    }

    // [ВЛОЖЕНИЯ] кладём в плашку (максимум 10), отправка отдельно кнопкой
    fun addPending(files: List<File>) {
        val room = (MAX_ATTACHMENTS - pendingMedia.size).coerceAtLeast(0)
        if (files.size > room) {
            Toast.makeText(context, "Максимум $MAX_ATTACHMENTS вложений", Toast.LENGTH_SHORT).show()
            files.drop(room).forEach { it.delete() }
        }
        pendingMedia = pendingMedia + files.take(room)
    }

    fun addPickedUris(uris: List<Uri>) {
        scope.launch {
            val imported = uris.mapNotNull { importPickedFile(context, it) }
            if (imported.size < uris.size) {
                Toast.makeText(context, "Часть файлов не добавлена (максимум 50 МБ)", Toast.LENGTH_LONG).show()
            }
            addPending(imported)
        }
    }

    fun removePending(f: File) {
        f.delete()
        pendingMedia = pendingMedia - f
    }

    // [АЛЬБОМ] 2+ фото/видео отправляются как один альбом (общий albumId);
    // подпись и ответ достаются первому фото альбома
    fun sendPending() {
        val files = pendingMedia
        if (files.isEmpty()) return
        val caption = text.trim().take(200)
        val reply = replyTo?.id
        val isMedia = { f: File -> mediaKindOf(f.absolutePath) != MediaKind.Other }
        val album = if (files.count(isMedia) >= 2) UUID.randomUUID().toString() else null
        val capIdx = if (album != null) files.indexOfFirst(isMedia) else 0
        pendingMedia = emptyList()
        text = ""
        replyTo = null
        afterSend()
        scope.launch {
            files.forEachIndexed { i, f ->
                val type = if (mediaKindOf(f.absolutePath) == MediaKind.Image) "Photo" else "File"
                dao.insert(
                    newEntry(
                        type, f.absolutePath,
                        if (i == capIdx) caption else "",
                        if (i == capIdx) reply else null,
                        if (album != null && isMedia(f)) album else null
                    )
                )
                delay(2) // чтобы у записей было разное время
            }
            Sync.run(dao)
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) addPickedUris(uris)
    }

    // снимок с камеры попадает в плашку вложений, а не отправляется сразу
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = photoFile
        photoFile = null
        if (ok && f != null && f.length() > 0) addPending(listOf(f)) else f?.delete()
    }
    fun takePhoto() {
        if (pendingMedia.size >= MAX_ATTACHMENTS) {
            Toast.makeText(context, "Максимум $MAX_ATTACHMENTS вложений", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val dir = File(context.filesDir, "files/${UUID.randomUUID()}").apply { mkdirs() }
            val f = File(dir, "photo_${System.currentTimeMillis()}.jpg")
            photoFile = f
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(context, "Не удалось открыть камеру", Toast.LENGTH_SHORT).show()
        }
    }

    // [ОТВЕТ]
    fun startReply(e: LocalEntry) {
        editing = null
        replyTo = e
        quickFor = null
    }

    // [РЕДАКТИРОВАНИЕ] черновик откладываем и возвращаем после правки
    fun startEdit(e: LocalEntry) {
        if (pendingVideo != null || pendingMedia.isNotEmpty()) {
            Toast.makeText(context, "Сначала отправьте или отмените вложения", Toast.LENGTH_SHORT).show()
            return
        }
        replyTo = null
        stash = text
        editing = e
        val cont = e.content.orEmpty()
        text = if (e.type == "Video" && cont == "Video") "" else cont
    }
    fun saveEdit() {
        val e = editing ?: return
        val msg = text.trim()
        if (e.type == "Text" && msg.isEmpty()) {
            Toast.makeText(context, "Текст не может быть пустым", Toast.LENGTH_SHORT).show()
            return
        }
        editing = null
        text = stash
        stash = ""
        val old = if (e.type == "Video" && e.content == "Video") "" else e.content.orEmpty()
        if (old == msg) return
        scope.launch {
            dao.updateContent(e.id, msg)
            Sync.run(dao)
        }
    }
    fun cancelEdit() {
        editing = null
        text = stash
        stash = ""
    }

    // [КАТЕГОРИЯ] новая вкладка; сразу открываем её
    fun addCategory(name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        if (categories.any { it.name.equals(n, ignoreCase = true) }) {
            Toast.makeText(context, "Такая категория уже есть", Toast.LENGTH_SHORT).show()
            return
        }
        val cat = LocalCategory(UUID.randomUUID().toString(), n, System.currentTimeMillis())
        showNewCat = false
        scope.launch {
            dao.insertCategory(cat)
            onSelectCat(cat.id)
            Sync.run(dao)
        }
    }

    // [ВЫДЕЛЕНИЕ]
    fun toggleSelect(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }
    fun selectedEntries(): List<LocalEntry> = display.filter { it.id in selected }.flatMap { groupOf(it) }

    val pinShown = if (inThread || pinned.isEmpty()) null else pinned[pinCursor.mod(pinned.size)]

    CompositionLocalProvider(LocalCatNames provides catNames) {
        Box(modifier = modifier.fillMaxSize()) {
            PatternBackground(Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize().imePadding()) {
                // [ШАПКА]
                if (selecting) {
                    SelectionBar(
                        count = selected.size,
                        onClose = { selected = emptySet() },
                        onCopy = {
                            copyToClipboard(
                                context,
                                selectedEntries().map { captionOf(it) }.filter { it.isNotEmpty() }.joinToString("\n")
                            )
                        },
                        onShare = { shareEntries(context, selectedEntries()) },
                        onDelete = { confirmDelete = selectedEntries() }
                    )
                } else if (searching) {
                    SearchBar(query, { query = it }, onClose = { searching = false; query = "" })
                } else if (inThread) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.rdClick { onBack() }.size(44.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Назад", tint = rd.text)
                        }
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            Text("Тред", color = rd.text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                            Text("${entries.size} ${repliesWord(entries.size)}", color = rd.hint, fontSize = 12.sp)
                        }
                        if (notSent > 0) NotSentLabel(notSent) { scope.launch { Sync.run(dao) } }
                        Box(Modifier.rdClick { searching = true }.size(44.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Search, "Поиск", tint = rd.hint)
                        }
                    }
                } else {
                    FeedHeader(
                        notSent = notSent,
                        onSync = { scope.launch { Sync.run(dao) } },
                        query = query,
                        onQuery = { query = it },
                        categories = categories,
                        activeCat = activeCat,
                        onSelectCat = onSelectCat,
                        onAddCat = { showNewCat = true },
                        onLongCat = { catToDelete = it }
                    )
                }

                // [ЗАКРЕП] плашка закреплённого сообщения
                pinShown?.let { p ->
                    PinnedBanner(
                        e = p,
                        position = pinCursor.mod(pinned.size) + 1,
                        total = pinned.size,
                        onClick = { jumpTo(p.id); pinCursor++ },
                        onUnpin = { scope.launch { dao.setPinned(p.id, false) } }
                    )
                }

                // [ЭКРАН] переписка
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (inThread) {
                        item(key = "thread_parent") {
                            if (parent != null) {
                                Column(Modifier.fillMaxWidth()) {
                                    MessageItem(
                                        e = parent, group = groupOf(parent), replies = 0,
                                        replyTarget = targetOf(parent),
                                        expanded = expandedId == parent.id,
                                        showQuick = quickFor == parent.id,
                                        selecting = false, selected = false, onToggleSelect = {},
                                        onTap = { quickFor = if (quickFor == parent.id) null else parent.id },
                                        onLongPress = { quickFor = null; menuFor = parent },
                                        onToggleExpand = { expandedId = if (expandedId == parent.id) null else parent.id },
                                        onQuickReact = { moodId -> quickFor = null; react(parent, moodId) },
                                        onQuickDismiss = { quickFor = null },
                                        onOpenThread = null,
                                        onReply = { startReply(parent) },
                                        onQuote = { parent.replyToId?.let { jumpTo(it) } },
                                        onEdit = { startEdit(parent) }
                                    )
                                }
                            }
                        }
                        item(key = "thread_label") {
                            Text(
                                if (entries.isEmpty()) "Ответов пока нет" else "${entries.size} ${repliesWord(entries.size)}",
                                color = rd.link, fontSize = 13.sp,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    if (display.isEmpty() && query.isNotBlank()) {
                        item(key = "nothing_found") {
                            Text(
                                "Ничего не найдено", color = rd.hint, fontSize = 14.sp,
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    itemsIndexed(display, key = { _, e -> e.id }) { index, e ->
                        Column {
                            val prev = display.getOrNull(index - 1)
                            if (prev == null || dayOf(prev.createdAt) != dayOf(e.createdAt)) {
                                DayChip(e.createdAt)
                            }
                            MessageItem(
                                e = e,
                                group = groupOf(e),
                                replies = countMap[e.id] ?: 0,
                                replyTarget = targetOf(e),
                                expanded = expandedId == e.id,
                                showQuick = quickFor == e.id,
                                selecting = selecting,
                                selected = e.id in selected,
                                onToggleSelect = { toggleSelect(e.id) },
                                onTap = { quickFor = if (quickFor == e.id) null else e.id },
                                // долгое нажатие: сообщение сразу выбрано, открыто меню
                                onLongPress = { quickFor = null; selected = setOf(e.id); menuFor = e },
                                onToggleExpand = { expandedId = if (expandedId == e.id) null else e.id },
                                onQuickReact = { moodId -> quickFor = null; react(e, moodId) },
                                onQuickDismiss = { quickFor = null },
                                onOpenThread = if (inThread) null else ({ onOpenThread(e.id) }),
                                onReply = { startReply(e) },
                                onQuote = { e.replyToId?.let { jumpTo(it) } },
                                onEdit = { startEdit(e) }
                            )
                        }
                    }
                }

                // плашки над полем ввода
                pendingVideo?.let { PendingVideoBar(it, onDiscard = { discardVideo() }) }
                if (pendingMedia.isNotEmpty()) PendingMediaBar(pendingMedia, onRemove = { removePending(it) })
                editing?.let { EditBar(it, onCancel = { cancelEdit() }) }
                replyTo?.let { ReplyBar(it, onCancel = { replyTo = null }) }

                InputBar(
                    showCategories = !inThread && editing == null,
                    categories = categories,
                    selectedCat = sendCat,
                    onSelectCat = { composeCat = it },
                    onAddCat = { showNewCat = true },
                    text = text,
                    onText = { v ->
                        val limit = when {
                            pendingVideo != null || pendingMedia.isNotEmpty() -> 200
                            editing != null && editing?.type != "Text" -> 200
                            else -> 5000
                        }
                        text = v.take(limit)
                    },
                    placeholder = when {
                        editing != null -> "Изменить..."
                        pendingVideo != null -> "Добавить описание..."
                        pendingMedia.isNotEmpty() -> "Добавить подпись..."
                        replyTo != null -> "Ответить..."
                        inThread -> "Ответить в треде..."
                        else -> "Введите текст..."
                    },
                    showAttach = pendingVideo == null && editing == null,
                    showSend = pendingVideo != null || pendingMedia.isNotEmpty() || editing != null || text.isNotBlank(),
                    sendIsCheck = editing != null,
                    onSend = {
                        when {
                            editing != null -> saveEdit()
                            pendingVideo != null -> sendVideo()
                            pendingMedia.isNotEmpty() -> sendPending()
                            else -> sendText()
                        }
                    },
                    onAttach = {
                        if (pendingMedia.size >= MAX_ATTACHMENTS) {
                            Toast.makeText(context, "Максимум $MAX_ATTACHMENTS вложений", Toast.LENGTH_SHORT).show()
                        } else showAttach = true
                    },
                    recordButton = {
                        HoldToRecordButton(
                            video = videoMode,
                            onTap = { videoMode = !videoMode },
                            onPressStart = {
                                if (hasPermissions()) {
                                    stopRequest = null
                                    recIsVideo = videoMode
                                    recMode = RecMode.Holding
                                    true
                                } else {
                                    permLauncher.launch(perms)
                                    false
                                }
                            },
                            onLock = { if (recMode == RecMode.Holding) recMode = RecMode.Locked },
                            onRelease = { if (recMode == RecMode.Holding) stopRequest = StopRequest.Send },
                            onSlideCancel = { stopRequest = StopRequest.Cancel }
                        )
                    }
                )
            }

            if (recMode != RecMode.None) {
                val finish: (File?) -> Unit = { file ->
                    val wasCancel = stopRequest == StopRequest.Cancel
                    val wasVideo = recIsVideo
                    recMode = RecMode.None
                    stopRequest = null
                    if (file != null) {
                        if (wasVideo) pendingVideo = file else sendVoice(file)
                    } else if (!wasCancel) {
                        Toast.makeText(context, "Зажмите кнопку и держите, чтобы записать", Toast.LENGTH_SHORT).show()
                    }
                }
                if (recIsVideo) {
                    RecordingOverlay(
                        locked = recMode == RecMode.Locked,
                        stopRequest = stopRequest,
                        onStop = { stopRequest = StopRequest.Send },
                        onCancel = { stopRequest = StopRequest.Cancel },
                        onResult = finish
                    )
                } else {
                    VoiceRecordingOverlay(
                        locked = recMode == RecMode.Locked,
                        stopRequest = stopRequest,
                        onStop = { stopRequest = StopRequest.Send },
                        onCancel = { stopRequest = StopRequest.Cancel },
                        onResult = finish
                    )
                }
            }
        }
    }

    // [ШТОРКА СКРЕПКИ]
    if (showAttach) {
        AttachSheet(
            limit = MAX_ATTACHMENTS - pendingMedia.size,
            onDismiss = { showAttach = false },
            onConfirm = { uris -> showAttach = false; addPickedUris(uris) },
            onTakePhoto = { showAttach = false; takePhoto() },
            onPickFile = { showAttach = false; filePicker.launch(arrayOf("*/*")) }
        )
    }

    // [МЕНЮ] долгое нажатие. Закрыли меню без действия: выбор остаётся, можно дотапать другие.
    // Любое действие из меню снимает выбор
    menuFor?.let { m ->
        val group = groupOf(m)
        val groupText = group.map { captionOf(it) }.filter { it.isNotEmpty() }.joinToString("\n")
        MessageMenu(
            e = m,
            canEdit = m.type != "Audio",
            canThread = !inThread && m.parentEntryId == null,
            canCategory = m.parentEntryId == null,
            canPin = m.parentEntryId == null,
            canCopy = groupText.isNotEmpty(),
            onReact = { moodId -> menuFor = null; selected = emptySet(); react(m, moodId) },
            onReply = { menuFor = null; selected = emptySet(); startReply(m) },
            onCopy = { menuFor = null; selected = emptySet(); copyToClipboard(context, groupText) },
            onPin = { menuFor = null; selected = emptySet(); scope.launch { dao.setPinned(m.id, !m.pinned) } },
            onEdit = { menuFor = null; selected = emptySet(); startEdit(m) },
            onThread = { menuFor = null; selected = emptySet(); onOpenThread(m.id) },
            onCategory = { menuFor = null; selected = emptySet(); pickCatFor = m },
            onShare = { menuFor = null; selected = emptySet(); shareEntries(context, group) },
            onDelete = { menuFor = null; confirmDelete = group },
            onDismiss = { menuFor = null }
        )
    }

    pickCatFor?.let { m ->
        CategoryPickerDialog(
            current = m.categoryId,
            categories = categories,
            onPick = { id ->
                pickCatFor = null
                scope.launch {
                    groupOf(m).forEach { dao.setCategory(it.id, id) }
                    Sync.run(dao)
                }
            },
            onDismiss = { pickCatFor = null }
        )
    }

    if (showNewCat) NewCategoryDialog(onCreate = { addCategory(it) }, onDismiss = { showNewCat = false })

    catToDelete?.let { cat ->
        AlertDialog(
            onDismissRequest = { catToDelete = null },
            containerColor = rd.card, titleContentColor = rd.text, textContentColor = rd.text,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Удалить категорию «${cat.name}»?") },
            text = { Text("Записи останутся, просто будут без категории.") },
            confirmButton = {
                TextButton(onClick = {
                    catToDelete = null
                    if (activeCat == cat.id) onSelectCat(null)
                    scope.launch { Sync.deleteCategory(dao, cat) }
                }) { Text("Удалить", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = { TextButton(onClick = { catToDelete = null }) { Text("Отмена", color = rd.hint) } }
        )
    }

    // [УДАЛЕНИЕ] одно сообщение, альбом или несколько выбранных
    confirmDelete?.let { list ->
        val hasThreads = list.any { (countMap[it.id] ?: 0) > 0 }
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = rd.card, titleContentColor = rd.text, textContentColor = rd.text,
            shape = RoundedCornerShape(24.dp),
            title = { Text(if (list.size > 1) "Удалить сообщений: ${list.size}?" else "Удалить сообщение?") },
            text = { if (hasThreads) Text("Вместе с ними удалятся и треды.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    selected = emptySet()
                    scope.launch { list.forEach { Sync.deleteEntry(dao, it) } }
                }) { Text("Удалить", color = Color(0xFFFF6B6B)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Отмена", color = rd.hint) } }
        )
    }
}

private fun dayOf(ms: Long): LocalDate =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayLabel(ms: Long): String {
    val d = dayOf(ms)
    val today = LocalDate.now()
    return when (d) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        else -> d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))
    }
}

@Composable
fun NotSentLabel(count: Int, onClick: () -> Unit) {
    val rd = LocalRd.current
    Row(Modifier.rdClick(onClick), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Schedule, null, tint = rd.hint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text("Не отправлено: $count", fontSize = 12.sp, color = rd.hint)
    }
}

// [ПОИСК] в треде
@Composable
fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val rd = LocalRd.current
    val focus = remember { FocusRequester() }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(52.dp)
            .clip(RoundedCornerShape(16.dp)).background(rd.card).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text("Поиск...", color = rd.hint, fontSize = 17.sp)
            BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = rd.text, fontSize = 17.sp),
                cursorBrush = SolidColor(rd.accent),
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
        }
        Box(Modifier.rdClick(onClose).size(44.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, "Закрыть", tint = rd.hint, modifier = Modifier.size(20.dp))
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

// разделитель даты по центру
@Composable
fun DayChip(millis: Long) {
    val rd = LocalRd.current
    val label = remember(millis) { dayLabel(millis) }
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(
            label, color = rd.time, fontSize = 12.sp,
            modifier = Modifier.clip(RoundedCornerShape(50))
                .background(rd.hint.copy(alpha = 0.12f))
                .padding(horizontal = 10.dp, vertical = 3.dp)
        )
    }
}

// чип категории в поле ввода: выбранная подсвечена
@Composable
private fun ComposerChip(name: String, active: Boolean, onClick: () -> Unit) {
    val rd = LocalRd.current
    Text(
        name, fontSize = 13.sp, maxLines = 1,
        color = if (active) rd.chipText else rd.hint,
        modifier = Modifier.rdClick(onClick).clip(RoundedCornerShape(50))
            .background(if (active) rd.chip else rd.bg)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

@Composable
private fun ComposerPlus(onClick: () -> Unit) {
    val rd = LocalRd.current
    Box(Modifier.rdClick(onClick).size(26.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.AddCircleOutline, "Новая категория", tint = rd.hint, modifier = Modifier.size(20.dp))
    }
}

// [ПОЛЕ ВВОДА] карточка: категории, текст, скрепка, отправка или запись
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InputBar(
    showCategories: Boolean,
    categories: List<LocalCategory>,
    selectedCat: String?,
    onSelectCat: (String?) -> Unit,
    onAddCat: () -> Unit,
    text: String,
    onText: (String) -> Unit,
    placeholder: String,
    showAttach: Boolean,
    showSend: Boolean,
    sendIsCheck: Boolean,
    onSend: () -> Unit,
    onAttach: () -> Unit,
    recordButton: @Composable () -> Unit
) {
    val rd = LocalRd.current
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
            .animateContentSize(tween(200))
            .clip(RoundedCornerShape(20.dp)).background(rd.card)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 4.dp)
    ) {
        if (showCategories) {
            Row(verticalAlignment = Alignment.Top) {
                if (expanded) {
                    FlowRow(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { cat ->
                            ComposerChip(cat.name, selectedCat == cat.id) {
                                onSelectCat(if (selectedCat == cat.id) null else cat.id)
                            }
                        }
                        ComposerPlus(onAddCat)
                    }
                } else {
                    LazyRow(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(categories, key = { it.id }) { cat ->
                            ComposerChip(cat.name, selectedCat == cat.id) {
                                onSelectCat(if (selectedCat == cat.id) null else cat.id)
                            }
                        }
                        item { ComposerPlus(onAddCat) }
                    }
                }
                Box(Modifier.rdClick { expanded = !expanded }.size(26.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        if (expanded) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                        null, tint = rd.hint, modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                if (text.isEmpty()) Text(placeholder, color = rd.hint, fontSize = 17.sp)
                BasicTextField(
                    value = text, onValueChange = onText,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = rd.text, fontSize = 17.sp),
                    cursorBrush = SolidColor(rd.accent),
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (showAttach) {
                Box(Modifier.rdClick(onAttach).size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AttachFile, "Прикрепить", tint = rd.hint, modifier = Modifier.size(24.dp))
                }
            }
            Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                if (showSend) {
                    Box(Modifier.rdClick(onSend).size(44.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            if (sendIsCheck) Icons.Outlined.Check else Icons.AutoMirrored.Outlined.Send,
                            "Отправить", tint = rd.accent, modifier = Modifier.size(28.dp)
                        )
                    }
                } else recordButton()
            }
        }
    }
}

@Composable
fun RoundButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF2B8CDA)).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontSize = 20.sp) }
}

@Composable
fun PendingVideoBar(file: File, onDiscard: () -> Unit) {
    val rd = LocalRd.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp)).background(rd.card).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(rd.bg)) {
            CirclePlayer(path = file.absolutePath, sound = false)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Кружочек записан", color = rd.text, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text("Добавьте описание и отправьте", color = rd.hint, fontSize = 12.sp)
        }
        Box(Modifier.rdClick(onDiscard).size(40.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, "Отменить", tint = rd.hint)
        }
    }
}

// [ЭКРАН] одно сообщение: плашка или альбом, реакция. Свайп вправо = ответ.
// В режиме выбора поверх лежит галочка
@Composable
fun MessageItem(
    e: LocalEntry,
    group: List<LocalEntry>,
    replies: Int,
    replyTarget: LocalEntry?,
    expanded: Boolean,
    showQuick: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onToggleExpand: () -> Unit,
    onQuickReact: (Int) -> Unit,
    onQuickDismiss: () -> Unit,
    onOpenThread: (() -> Unit)?,
    onReply: () -> Unit,
    onQuote: () -> Unit,
    onEdit: () -> Unit
) {
    val c = LocalRd.current
    val reaction = MOODS.find { it.id == e.moodId }
    // для текста и кружочка ссылка на тред лежит внутри самой плашки
    val showBadge = replies > 0 && onOpenThread != null && e.type != "Text" && e.type != "Video"
    val albumItems = remember(group) { group.filter { mediaKindOf(it.mediaPath) != MediaKind.Other } }
    val isAlbum = e.albumId != null && albumItems.size >= 2
    val quoteContent: @Composable () -> Unit = { QuoteInBubble(replyTarget, onQuote) }
    val quote = if (e.replyToId != null) quoteContent else null
    val inFeed = onOpenThread != null

    SwipeToReply(enabled = !selecting, onReply = onReply) {
        Box {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = if (inFeed) Alignment.Start else Alignment.End
            ) {
                Box {
                    when (e.type) {
                        "Video" -> Column(horizontalAlignment = Alignment.Start) {
                            if (quote != null) {
                                Box(
                                    Modifier.widthIn(max = 280.dp).width(IntrinsicSize.Max)
                                        .clip(RoundedCornerShape(12.dp)).background(c.card).padding(6.dp)
                                ) { quote() }
                                Spacer(Modifier.height(4.dp))
                            }
                            VideoMessage(e, expanded, onToggleExpand, onTap, onLongPress, replies, onOpenThread)
                        }
                        "Audio" -> VoiceBubble(e, onTap, onLongPress, quote)
                        "Photo", "File" ->
                            if (isAlbum) {
                                AlbumBubble(
                                    items = albumItems,
                                    metaEntry = e.copy(
                                        synced = group.all { it.synced },
                                        dirty = group.any { it.dirty }
                                    ),
                                    onTap = onTap, onLongPress = onLongPress, quote = quote
                                )
                            } else if (mediaKindOf(e.mediaPath) != MediaKind.Other) {
                                MediaBubble(e, onTap, onLongPress, quote)
                            } else {
                                FileBubble(e, onTap, onLongPress, quote)
                            }
                        else -> TextBubble(e, onTap, onLongPress, quote, replies, if (replies > 0) onOpenThread else null, onEdit)
                    }
                    if (showQuick) QuickReactions(e, onQuickReact, onQuickDismiss)
                }
                if (showBadge || reaction != null) {
                    Row(
                        Modifier.padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showBadge) onOpenThread?.let { open -> ThreadPill(replies, open) }
                        if (reaction != null) {
                            Text(
                                emoji(reaction.iconKey), fontSize = 16.sp,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(c.card)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            if (selecting) {
                // прозрачный слой ловит нажатия: тап ставит или снимает галочку
                Box(
                    Modifier.matchParentSize()
                        .background(if (selected) c.accent.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { onToggleSelect() }
                ) {
                    Box(
                        Modifier.align(Alignment.CenterStart).padding(start = 4.dp).size(24.dp)
                            .clip(CircleShape)
                            .background(if (selected) c.accent else Color(0x55000000))
                            .border(1.5.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

private class AboveAnchorPositionProvider(private val gapPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, maxX)
        val above = anchorBounds.top - popupContentSize.height - gapPx
        val y = if (above >= 0) above else anchorBounds.bottom + gapPx
        return IntOffset(x, y)
    }
}

@Composable
private fun QuickReactions(e: LocalEntry, onReact: (Int) -> Unit, onDismiss: () -> Unit) {
    val rd = LocalRd.current
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val provider = remember(gap) { AboveAnchorPositionProvider(gap) }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Row(Modifier.clip(RoundedCornerShape(28.dp)).background(rd.card).padding(4.dp)) {
            MOODS.forEach { m ->
                Text(
                    emoji(m.iconKey), fontSize = 22.sp,
                    modifier = Modifier.clip(CircleShape)
                        .background(if (e.moodId == m.id) rd.accent.copy(alpha = 0.3f) else Color.Transparent)
                        .clickable { onReact(m.id) }
                        .padding(5.dp)
                )
            }
        }
    }
}

// sound = кружочек раскрыт: играет со звуком с начала, без повтора; paused = пауза;
// onEnded вызывается, когда ролик доиграл (кружочек сам уменьшается)
@Composable
fun CirclePlayer(
    path: String?,
    sound: Boolean,
    paused: Boolean = false,
    onProgress: (Float) -> Unit = {},
    onEnded: () -> Unit = {}
) {
    val context = LocalContext.current
    val player = remember(path) {
        ExoPlayer.Builder(context).build().apply {
            if (path != null) setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            prepare()
            playWhenReady = true
        }
    }
    val endedCb by rememberUpdatedState(onEnded)
    val soundNow by rememberUpdatedState(sound)
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && soundNow) endedCb()
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }

    LaunchedEffect(sound) {
        player.volume = if (sound) 1f else 0f
        player.repeatMode = if (sound) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ALL
        player.seekTo(0)
        player.playWhenReady = true
    }
    LaunchedEffect(paused) { player.playWhenReady = !paused }

    val report by rememberUpdatedState(onProgress)
    LaunchedEffect(sound, player) {
        if (!sound) {
            report(0f)
            return@LaunchedEffect
        }
        while (true) {
            val d = player.duration
            if (d > 0) report((player.currentPosition.toFloat() / d).coerceIn(0f, 1f))
            delay(50)
        }
    }

    AndroidView(
        factory = { ctx ->
            LayoutInflater.from(ctx).inflate(R.layout.circle_player, null) as PlayerView
        },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize()
    )
}

fun emoji(key: String) = when (key) {
    "joy" -> "😊"
    "calm" -> "😌"
    "sad" -> "😢"
    "angry" -> "😡"
    "tired" -> "😴"
    "inspired" -> "🤩"
    "love" -> "❤️"
    else -> "❔"
}