package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.local.GoatXrDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.repository.HallOfFameRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class GoatXrApplication : Application(), ImageLoaderFactory {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database: GoatXrDatabase by lazy { GoatXrDatabase.getInstance(this) }
    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(this) }
    val hallOfFameRepository: HallOfFameRepository by lazy { HallOfFameRepository(database) }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            GoatXrDatabase.seedDefaults(database)
            runCatching { hallOfFameRepository.recoverOrphanedSessionsOnStartup() }
        }
    }

    override fun newImageLoader(): ImageLoader {
        val flagHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        return ImageLoader.Builder(this)
            .components {
                add(SvgDecoder.Factory())
            }
            .okHttpClient(flagHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "svg_flags_cache"))
                    .maxSizeBytes(24L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
    }
}
