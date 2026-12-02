package com.example.rondiary

import android.util.Log
import android.webkit.MimeTypeMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException

// [СИНХРОНИЗАЦИЯ] Отправляет на сервер всё неотправленное.
// Порядок: категории, новые записи, правки, удаления

object Sync {
    internal val lock = Mutex()
    private val textType = "text/plain".toMediaTypeOrNull()
    private fun form(s: String): RequestBody = s.toRequestBody(textType)

    suspend fun run(dao: EntryDao) {
        lock.withLock {
            try {
                sendCategories(dao)
                sendNew(dao)
                sendChanges(dao)
                sendDeletes(dao)
                sendCategoryDeletes(dao)
            } catch (ex: IOException) {
                Log.e("Sync", "Нет связи с сервером: ${ex.message}")
            }
        }
    }

    suspend fun deleteEntry(dao: EntryDao, e: LocalEntry) {
        if (!e.synced) e.mediaPath?.let { File(it).delete() }
        dao.removeUnsyncedTree(e.id)
        dao.markDeletedTree(e.id)
        run(dao)
    }

    suspend fun deleteCategory(dao: EntryDao, c: LocalCategory) {
        dao.clearCategory(c.id)
        if (!c.synced) dao.purgeCategory(c.id) else dao.markCategoryDeleted(c.id)
        run(dao)
    }

    // ---------- категории ----------
    private suspend fun sendCategories(dao: EntryDao) {
        for (c in dao.unsyncedCategories()) {
            try {
                Api.service.createCategory(CreateCategoryRequest(c.id, c.name))
                dao.markCategorySynced(c.id)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: IOException) {
                throw ex
            } catch (ex: Exception) {
                Log.e("Sync", "Категория отклонена: ${ex.message}")
            }
        }
    }

    private suspend fun sendCategoryDeletes(dao: EntryDao) {
        for (c in dao.deletedCategories()) {
            try {
                val r = Api.service.deleteCategory(c.id)
                if (r.isSuccessful || r.code() == 404) dao.purgeCategory(c.id)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: IOException) {
                throw ex
            } catch (ex: Exception) {
                Log.e("Sync", "Ошибка удаления категории: ${ex.message}")
            }
        }
    }

    // ---------- новые записи ----------
    private suspend fun sendNew(dao: EntryDao) {
        for (e in dao.unsynced()) {
            try {
                if (upload(e)) dao.markSynced(e.id)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: IOException) {
                throw ex
            } catch (ex: Exception) {
                Log.e("Sync", "Сервер отклонил запись: ${ex.message}")
            }
        }
    }

    private suspend fun upload(e: LocalEntry): Boolean {
        val parent = e.parentEntryId?.let { form(it) }
        val mood = e.moodId?.let { form(it.toString()) }
        val reply = e.replyToId?.let { form(it) }
        val cat = e.categoryId?.let { form(it) }
        when (e.type) {
            "Video" -> {
                val file = File(e.mediaPath ?: return false)
                if (!file.exists()) return false
                val part = MultipartBody.Part.createFormData(
                    "file", file.name, file.asRequestBody("video/mp4".toMediaTypeOrNull())
                )
                val desc = form(e.content?.takeIf { it.isNotBlank() && it != "Video" } ?: "Кружочек")
                Api.service.createVideoEntry(part, desc, mood, parent, form(e.id), reply, cat)
            }
            "Audio", "File", "Photo" -> {
                val file = File(e.mediaPath ?: return false)
                if (!file.exists()) return false
                val mime = when (e.type) {
                    "Audio" -> "audio/mp4"
                    "Photo" -> MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(file.extension.lowercase()) ?: "image/jpeg"
                    else -> "application/octet-stream"
                }
                val part = MultipartBody.Part.createFormData(
                    "file", file.name, file.asRequestBody(mime.toMediaTypeOrNull())
                )
                val caption = e.content?.takeIf { it.isNotBlank() }?.let { form(it) }
                val album = e.albumId?.let { form(it) }
                Api.service.createMediaEntry(part, form(e.type), caption, mood, parent, form(e.id), reply, cat, album)
            }
            else -> Api.service.createEntry(
                CreateEntryRequest(EntryType.Text, e.content, e.parentEntryId, e.moodId, e.id, e.replyToId, e.categoryId)
            )
        }
        return true
    }

    // ---------- правки ----------
    private suspend fun sendChanges(dao: EntryDao) {
        for (e in dao.dirtyList()) {
            try {
                val r = Api.service.updateEntry(
                    e.id, UpdateEntryRequest(e.content, e.moodId, e.edited, e.categoryId)
                )
                if (r.isSuccessful || r.code() == 404) dao.markClean(e.id)
                else Log.e("Sync", "Правка отклонена: ${r.code()}")
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: IOException) {
                throw ex
            } catch (ex: Exception) {
                Log.e("Sync", "Ошибка правки: ${ex.message}")
            }
        }
    }

    // ---------- удаления ----------
    private suspend fun sendDeletes(dao: EntryDao) {
        for (e in dao.deletedList()) {
            try {
                val r = Api.service.deleteEntry(e.id)
                if (r.isSuccessful || r.code() == 404) {
                    e.mediaPath?.let { File(it).delete() }
                    dao.purge(e.id)
                } else Log.e("Sync", "Удаление отклонено: ${r.code()}")
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: IOException) {
                throw ex
            } catch (ex: Exception) {
                Log.e("Sync", "Ошибка удаления: ${ex.message}")
            }
        }
    }
}