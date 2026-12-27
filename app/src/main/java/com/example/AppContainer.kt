package com.example

import android.content.Context
import com.example.data.QuranRepository
import com.example.data.local.TilawaDatabase
import com.example.data.local.UserPreferences
import com.example.data.remote.Mp3QuranApi
import com.example.download.TilawaDownloadManager
import com.example.player.PlayerController
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: TilawaDatabase by lazy {
        TilawaDatabase.getInstance(appContext)
    }

    val userPreferences: UserPreferences by lazy {
        UserPreferences(appContext)
    }

    val apiHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val downloadHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private val api: Mp3QuranApi by lazy {
        Retrofit.Builder()
            .baseUrl(Mp3QuranApi.BASE_URL)
            .client(apiHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(Mp3QuranApi::class.java)
    }

    private val archiveApi: com.example.data.remote.ArchiveOrgApi by lazy {
        Retrofit.Builder()
            .baseUrl(com.example.data.remote.ArchiveOrgApi.BASE_URL)
            .client(apiHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(com.example.data.remote.ArchiveOrgApi::class.java)
    }

    val repository: QuranRepository by lazy {
        QuranRepository(
            api = api,
            archiveApi = archiveApi,
            httpClient = apiHttpClient,
            catalogDao = database.catalogDao(),
            favoriteDao = database.favoriteDao(),
            downloadDao = database.downloadDao(),
            historyDao = database.playbackHistoryDao()
        )
    }

    val downloadManager: TilawaDownloadManager by lazy {
        TilawaDownloadManager(
            context = appContext,
            downloadDao = database.downloadDao()
        )
    }

    val playerController: PlayerController by lazy {
        PlayerController(
            context = appContext,
            repository = repository
        )
    }
}
