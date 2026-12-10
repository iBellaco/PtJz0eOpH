package com.example

import android.app.Application
import android.widget.Toast
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.sync.GlobalMetaSyncService
import com.example.service.MetaScrapingWorker
import com.example.util.AppLogger
import com.example.util.DynamicTranslations
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient


open class WildRiftApp : Application(), ImageLoaderFactory {
    companion object {
        var instance: WildRiftApp? = null
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        com.example.util.AppLanguage.initialize(this)
        com.example.util.CrashLogger.init(this)

        // --- Firebase App Check (Play Integrity) ---
        try {
            com.google.firebase.FirebaseApp.initializeApp(this)
            val firebaseAppCheck = com.google.firebase.appcheck.FirebaseAppCheck.getInstance()
            firebaseAppCheck.installAppCheckProviderFactory(
                com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
            )
            AppLogger.d("APP", "Firebase App Check (Play Integrity) initialized.")
        } catch (e: Exception) {
            AppLogger.e("APP", "Error initializing Firebase App Check", e)
        }

        // CrashLogger retries only reports that could not be sent during the
        // original crash. The direct attempt is bounded and private.
        Handler(Looper.getMainLooper()).postDelayed({
            com.example.util.CrashLogger.flushPending(this@WildRiftApp)
        }, 2500L)

        try {
            com.example.data.local.WildRiftLocalCache.loadFromLocalCache(this)
        } catch (e: Exception) {
            AppLogger.e("WildRiftApp", "Error cargando caché inicial", e)
        }

        // La caché puede contener un catálogo de una versión anterior. Recargar el
        // catálogo empaquetado en cada arranque garantiza que win/pick/ban y la tier
        // publicada en la aplicación no queden congelados tras una actualización.
        com.example.data.WildRiftRepository.initChampions(this, forceReload = true)
        AppLogger.d("WildRiftApp", "Catálogo canónico de campeones actualizado desde los assets.")

        try {
            GlobalMetaSyncService.loadRegion(this)
        } catch (e: Exception) {
            AppLogger.e("WildRiftApp", "Error inicializando región de meta", e)
        }

        try {
            DynamicTranslations.loadSync(this)
        } catch (e: Exception) {
            AppLogger.e("WildRiftApp", "Error cargando traducciones dinámicas", e)
        }

        try {
            com.example.data.AppNoticeManager.init(this)
            com.example.data.AppNoticeAnalyticsManager.init(this)
            com.example.data.GlobalAnnouncementManager.init(this)
            com.example.data.local.CustomChampionBuildsManager.init(this)
            com.example.util.CreatorSubscriptionManager.init(this)
        } catch (e: Exception) {
            AppLogger.e("WildRiftApp", "Error inicializando gestores de avisos, analíticas y anuncios", e)
        }


        setupInstantAndPeriodicScraping()
        AppLogger.d("APP", "Application started successfully.")
    }

    private fun setupInstantAndPeriodicScraping() {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val instantWorkRequest = OneTimeWorkRequestBuilder<MetaScrapingWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(this).enqueueUniqueWork(
                "InstantMetaScrape",
                ExistingWorkPolicy.REPLACE,
                instantWorkRequest
            )

            val periodicWorkRequest = PeriodicWorkRequestBuilder<MetaScrapingWorker>(
                15, TimeUnit.MINUTES,
                5, TimeUnit.MINUTES
            )
            .setConstraints(constraints)
            .build()

            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "PeriodicMetaScrape",
                ExistingPeriodicWorkPolicy.UPDATE,
                periodicWorkRequest
            )
        } catch (e: Exception) {
            AppLogger.e("WildRiftApp", "Error inicializando WorkManager", e)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    // El catálogo y los avisos comparten imágenes; 64 MB provocaba
                    // expulsiones frecuentes y descargas repetidas en listas largas.
                    .maxSizeBytes(128L * 1024 * 1024)
                    .build()
            }
            .allowHardware(true)

            .okHttpClient {
                OkHttpClient.Builder()
                    .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .addInterceptor { chain ->
                        val request = chain.request().newBuilder()
                            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                            .header("Accept", "image/webp,image/apng,image/*,*/*;q=0.8")
                            .build()
                        chain.proceed(request)
                    }
                    .build()
            }




            // Las pantallas de catálogo y draft deben mostrar el bitmap en cuanto
            // Coil termina; la animación global hacía que pareciera que faltaban.
            .crossfade(false)
            .build()
    }
}
