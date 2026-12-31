package com.bumbuhabang.kossaku

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.bumbuhabang.kossaku.data.local.KosSakuDatabase
import com.bumbuhabang.kossaku.data.remote.FirebaseSyncManager
import com.bumbuhabang.kossaku.data.repository.KosSakuRepository
import com.bumbuhabang.kossaku.util.AppPreferences
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

class KosSakuApp : Application(), ImageLoaderFactory {
    val database by lazy { KosSakuDatabase.getDatabase(this) }
    val firebaseSyncManager by lazy { FirebaseSyncManager(this) }
    val repository by lazy {
        val savedUserId = AppPreferences.getActiveUserIdOrGuest(this)
        KosSakuRepository(
            dao = database.kosSakuDao(),
            firebaseSync = firebaseSyncManager,
            initialUserId = savedUserId
        )
    }

    override fun onCreate() {
        super.onCreate()
        AppPreferences.applyTheme(this)
    }

    override fun newImageLoader(): ImageLoader {
        val dispatcher = Dispatcher().apply {
            maxRequestsPerHost = 4
        }
        val okHttpClient = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header(
                        "User-Agent",
                        "KosSakuAndroidApp/1.0 (https://kossaku.app; dev@kossaku.app)"
                    )
                    .build()
                chain.proceed(request)
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("menu_image_cache"))
                    .maxSizeBytes(50L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }
}
