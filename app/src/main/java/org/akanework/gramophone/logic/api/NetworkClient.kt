package org.akanework.gramophone.logic.api

import android.content.Context
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

interface TokenStorage {
    fun getToken(): String?
    fun saveToken(token: String?)
    fun clearToken()
}

object NetworkClient {
    private const val BASE_URL = "http://185.196.41.31/" // Твой IP

    private var retrofit: Retrofit? = null
    private var tokenStorage: TokenStorage? = null
    @Volatile
    private var currentContext: Context? = null

    fun setTokenStorage(storage: TokenStorage) {
        tokenStorage = storage
    }

    fun getApi(context: Context? = null): GramophoneApi {
        context?.applicationContext?.let { currentContext = it }
        if (retrofit == null) {
            // Создаем перехватчик (Interceptor), который добавляет токен
            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val original = chain.request()
                    val builder = original.newBuilder()

                    // Достаем токен через TokenStorage или fallback на AuthManager динамически
                    val ctx = currentContext ?: context?.applicationContext
                    val token = tokenStorage?.getToken() ?: ctx?.let { AuthManager.getToken(it) }

                    if (!token.isNullOrEmpty()) {
                        builder.header("Authorization", "Bearer $token")
                    }

                    val response = chain.proceed(builder.build())
                    if (response.code == 401) {
                        val ctx = currentContext ?: context?.applicationContext
                        if (ctx != null) {
                            AuthManager.clearToken(ctx)
                            val loginIntent = android.content.Intent(ctx, org.akanework.gramophone.ui.LoginActivity::class.java).apply {
                                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                            }
                            ctx.startActivity(loginIntent)
                        }
                    }
                    response
                }
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()

            retrofit = Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(client) // Подключаем наш умный HTTP клиент
                .addConverterFactory(GsonConverterFactory.create())
                .build()
        }
        return retrofit!!.create(GramophoneApi::class.java)
    }

    /**
     * Загружает весь список избранного постранично (сервер ограничивает limit до 200 на страницу),
     * чтобы при размере медиатеки > 200 (например, 1391 трек) клиенты получали полную коллекцию без обрезки.
     */
    fun fetchAllFavorites(
        context: Context,
        query: String? = null,
        sortMode: String = "newest",
        startSkip: Int = 0,
        pageSize: Int = 200
    ): List<Track> {
        val api = getApi(context)
        val effectivePageSize = pageSize.coerceIn(1, 200)
        val result = mutableListOf<Track>()
        val seenIds = HashSet<String>()
        var skip = startSkip.coerceAtLeast(0)

        for (pageIndex in 0 until 200) {
            val response = api.getFavorites(
                skip = skip,
                limit = effectivePageSize,
                query = query,
                sortMode = sortMode
            ).execute()

            if (!response.isSuccessful) {
                break
            }

            val page = response.body().orEmpty()
            if (page.isEmpty()) {
                break
            }

            var addedAny = false
            for (track in page) {
                if (seenIds.add(track.id)) {
                    result.add(track)
                    addedAny = true
                }
            }
            if (!addedAny) {
                break
            }

            skip += page.size
            val totalCount = response.headers()["X-Total-Count"]?.toIntOrNull()
            val hasMoreHeader = response.headers()["X-Has-More"]?.lowercase()
            if (hasMoreHeader == "false") {
                break
            }
            if (totalCount != null && skip >= totalCount) {
                break
            }
            if (page.size < effectivePageSize && hasMoreHeader != "true") {
                break
            }
        }
        return result
    }
}