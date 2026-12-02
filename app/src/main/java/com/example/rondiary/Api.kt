package com.example.rondiary

import okhttp3.Interceptor
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

// [СЕРВЕР] Копия JSON объектов с сервера
data class Mood(val id: Int, val name: String, val iconKey: String)

enum class EntryType { Text, Video, Photo, Audio, File }

data class Entry(
    val id: String,
    val type: EntryType,
    val mediaUrl: String?,
    val content: String?,
    val moodId: Int?,
    val parentEntryId: String?,
    val createdAt: String,
    val repliesCount: Int,
    val isEdited: Boolean = false,
    val replyToEntryId: String? = null,
    val categoryId: String? = null,
    val albumId: String? = null
)

data class Category(val id: String, val name: String)
data class CreateCategoryRequest(val id: String?, val name: String)

// [ВХОД] регистрация и вход
data class AuthRequest(val email: String, val password: String)
data class AuthResponse(val token: String, val userId: String, val email: String)
data class ApiMessage(val message: String?)

data class CreateEntryRequest(
    val type: EntryType,
    val content: String?,
    val parentEntryId: String?,
    val moodId: Int?,
    val id: String? = null,
    val replyToEntryId: String? = null,
    val categoryId: String? = null
)

data class UpdateEntryRequest(
    val content: String?,
    val moodId: Int?,
    val isEdited: Boolean = false,
    val categoryId: String? = null
)

// [СЕРВЕР] Описание эндпоинтов бэкенда ASP.NET Core
interface RondiaryApi {
    @POST("api/auth/register")
    suspend fun register(@Body request: AuthRequest): Response<AuthResponse>

    @POST("api/auth/login")
    suspend fun login(@Body request: AuthRequest): Response<AuthResponse>

    @GET("api/moods")
    suspend fun getMoods(): List<Mood>

    @GET("api/entries")
    suspend fun getEntries(
        @Query("parentId") parentId: String? = null,
        @Query("moodId") moodId: Int? = null,
        @Query("categoryId") categoryId: String? = null,
        @Query("search") search: String? = null
    ): List<Entry>

    // Вся история (для загрузки на телефон)
    @GET("api/entries/all")
    suspend fun getAllEntries(): List<Entry>

    @POST("api/entries")
    suspend fun createEntry(@Body request: CreateEntryRequest): Entry

    @Multipart
    @POST("api/entries/video")
    suspend fun createVideoEntry(
        @Part file: MultipartBody.Part,
        @Part("description") description: RequestBody?,
        @Part("moodId") moodId: RequestBody?,
        @Part("parentEntryId") parentEntryId: RequestBody?,
        @Part("id") id: RequestBody?,
        @Part("replyToEntryId") replyToEntryId: RequestBody?,
        @Part("categoryId") categoryId: RequestBody?
    ): Entry

    // Голосовое, фото или файл: type = "Audio", "Photo" или "File"
    @Multipart
    @POST("api/entries/media")
    suspend fun createMediaEntry(
        @Part file: MultipartBody.Part,
        @Part("type") type: RequestBody,
        @Part("description") description: RequestBody?,
        @Part("moodId") moodId: RequestBody?,
        @Part("parentEntryId") parentEntryId: RequestBody?,
        @Part("id") id: RequestBody?,
        @Part("replyToEntryId") replyToEntryId: RequestBody?,
        @Part("categoryId") categoryId: RequestBody?,
        @Part("albumId") albumId: RequestBody?
    ): Entry

    @PUT("api/entries/{id}")
    suspend fun updateEntry(@Path("id") id: String, @Body request: UpdateEntryRequest): Response<Unit>

    @DELETE("api/entries/{id}")
    suspend fun deleteEntry(@Path("id") id: String): Response<Unit>

    @GET("api/categories")
    suspend fun getCategories(): List<Category>

    @POST("api/categories")
    suspend fun createCategory(@Body request: CreateCategoryRequest): Category

    @DELETE("api/categories/{id}")
    suspend fun deleteCategory(@Path("id") id: String): Response<Unit>
}

object Api {
    // localhost работает через USB-тоннель (adb reverse tcp:5062 tcp:5062)
    // На Render заменить на https://адрес-сервера/
    private const val BASE_URL = "http://localhost:5062/"

    // [ВХОД] к каждому запросу добавляем токен; если сервер ответил 401, токен устарел
    private val authInterceptor = Interceptor { chain ->
        val token = Session.token
        val request = if (token != null)
            chain.request().newBuilder().header("Authorization", "Bearer $token").build()
        else chain.request()
        val response = chain.proceed(request)
        if (response.code == 401 && token != null) Session.expire()
        response
    }

    private val client = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.MINUTES)
        .writeTimeout(2, TimeUnit.MINUTES)
        .build()

    val service: RondiaryApi = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(RondiaryApi::class.java)
}