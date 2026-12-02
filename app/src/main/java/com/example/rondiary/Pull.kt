package com.example.rondiary

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.TimeUnit

// [ЗАГРУЗКА С СЕРВЕРА] берёт с сервера записи и категории, которых нет на телефоне.
// Работает под тем же замком, что и отправка (Sync.lock), чтобы они не мешали друг другу
object Pull {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.MINUTES)
        .build()

    // сколько записей добавлено (0 при ошибке или если нового нет)
    suspend fun run(context: Context, dao: EntryDao): Int = Sync.lock.withLock {
        try {
            load(context, dao)
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            Log.e("Pull", "Не удалось загрузить с сервера: ${ex.message}")
            0
        }
    }

    private suspend fun load(context: Context, dao: EntryDao): Int {
        // категории
        val knownCats = dao.allCategoryIds().map { it.lowercase() }.toHashSet()
        var t = System.currentTimeMillis()
        for (c in Api.service.getCategories()) {
            if (c.id.lowercase() !in knownCats) {
                dao.insertCategory(LocalCategory(c.id, c.name, t++, synced = true))
            }
        }

        // записи (в том числе удалённые локально, но ещё не стёртые: они есть в allIds)
        val known = dao.allIds().map { it.lowercase() }.toHashSet()
        var added = 0
        for (e in Api.service.getAllEntries()) {
            if (e.id.lowercase() in known) continue

            var path: String? = null
            if (e.mediaUrl != null) {
                path = download(context, e) ?: continue
            }
            // «Кружочек» — служебное описание, которое сервер ставит, если подписи нет
            val content = if (e.type == EntryType.Video && e.content == "Кружочек") "Video" else e.content

            dao.insert(
                LocalEntry(
                    id = e.id, type = e.type.name, mediaPath = path, content = content,
                    moodId = e.moodId, parentEntryId = e.parentEntryId,
                    createdAt = parseTime(e.createdAt), synced = true,
                    edited = e.isEdited, replyToId = e.replyToEntryId,
                    categoryId = e.categoryId, albumId = e.albumId
                )
            )
            added++
        }
        return added
    }

    // Скачивает файл по временной ссылке в папку приложения. null = не получилось
    private suspend fun download(context: Context, e: Entry): String? = withContext(Dispatchers.IO) {
        val url = e.mediaUrl ?: return@withContext null
        var name = (Uri.parse(url).lastPathSegment ?: "file").replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (!name.contains('.')) {
            name += when (e.type) {
                EntryType.Video -> ".mp4"
                EntryType.Audio -> ".m4a"
                EntryType.Photo -> ".jpg"
                else -> ""
            }
        }
        val dir = File(context.filesDir, "files/${UUID.randomUUID()}").apply { mkdirs() }
        val out = File(dir, name)
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) {
                    out.delete()
                    return@withContext null
                }
                r.body!!.byteStream().use { input -> out.outputStream().use { input.copyTo(it) } }
            }
            out.absolutePath
        } catch (ex: Exception) {
            Log.e("Pull", "Не удалось скачать файл: ${ex.message}")
            out.delete()
            null
        }
    }

    // время с сервера приходит строкой; с «Z» или без неё считаем его UTC
    private fun parseTime(s: String): Long = try {
        Instant.parse(s).toEpochMilli()
    } catch (e: Exception) {
        try {
            LocalDateTime.parse(s).toInstant(ZoneOffset.UTC).toEpochMilli()
        } catch (e2: Exception) {
            System.currentTimeMillis()
        }
    }
}