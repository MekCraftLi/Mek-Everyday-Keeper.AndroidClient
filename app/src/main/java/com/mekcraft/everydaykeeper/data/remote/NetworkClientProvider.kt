package com.mekcraft.everydaykeeper.data.remote

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.mekcraft.everydaykeeper.data.local.SettingsStore
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Process-wide HTTP and ImageLoader singletons.
 * Prevents SyncWorker / UI screens from allocating redundant OkHttp connection & thread pools,
 * and configures Coil with Bearer token auth + bounded memory/disk LRU caches.
 */
object NetworkClientProvider {
    val sharedOkHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    val apiClient: KeeperApiClient by lazy {
        KeeperApiClient(sharedOkHttp)
    }

    @Volatile
    private var cachedImageLoader: ImageLoader? = null

    fun imageLoader(context: Context): ImageLoader {
        return cachedImageLoader ?: synchronized(this) {
            cachedImageLoader ?: buildImageLoader(context.applicationContext).also {
                cachedImageLoader = it
            }
        }
    }

    private fun buildImageLoader(appContext: Context): ImageLoader {
        val settingsStore = SettingsStore(appContext)
        val authedClient = sharedOkHttp.newBuilder()
            .addInterceptor { chain ->
                val req = chain.request()
                val token = settingsStore.load().authToken.trim()
                val hasAuth = req.header("Authorization") != null
                val nextReq = if (!hasAuth && token.isNotEmpty() && req.url.encodedPath.startsWith("/api/")) {
                    req.newBuilder().header("Authorization", "Bearer $token").build()
                } else {
                    req
                }
                chain.proceed(nextReq)
            }
            .build()

        return ImageLoader.Builder(appContext)
            .okHttpClient(authedClient)
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(appContext.cacheDir, "keeper_image_cache"))
                    .maxSizeBytes(96L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
