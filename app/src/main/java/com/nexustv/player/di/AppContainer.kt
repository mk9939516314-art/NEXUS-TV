package com.nexustv.player.di

import android.app.Application
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.nexustv.player.data.db.AppDatabase
import com.nexustv.player.data.network.ConnectivityObserver
import com.nexustv.player.data.player.PlaybackController
import com.nexustv.player.data.repository.ChannelRepository
import com.nexustv.player.data.repository.EpgRepository
import com.nexustv.player.data.repository.PlaylistRepository
import com.nexustv.player.data.settings.SettingsRepository
import com.nexustv.player.work.PlaylistRefreshWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Manual dependency container: one instance for the process, created in [com.nexustv.player.NexusApp]. */
@UnstableApi
class AppContainer(val app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settings = SettingsRepository(app)
    val db: AppDatabase = Room.databaseBuilder(app, AppDatabase::class.java, "nexus.db")
        .fallbackToDestructiveMigration().build()
    val channelDao = db.channelDao()
    val epgDao = db.epgDao()

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Tighter timeouts for live streams so dead streams fail fast. */
    val playerHttpClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    val imageLoader: ImageLoader = ImageLoader.Builder(app)
        .okHttpClient(httpClient.newBuilder().callTimeout(20, TimeUnit.SECONDS).build())
        .crossfade(true)
        .respectCacheHeaders(false)
        .memoryCache { MemoryCache.Builder(app).maxSizePercent(0.2).build() }
        .diskCache { DiskCache.Builder().directory(app.cacheDir.resolve("logos")).maxSizeBytes(100L * 1024 * 1024).build() }
        .build()

    val connectivity = ConnectivityObserver(app)
    val online: StateFlow<Boolean> = connectivity.changes.stateIn(appScope, SharingStarted.Eagerly, connectivity.isOnlineNow())

    val channelRepo = ChannelRepository(channelDao, appScope)
    val playlist = PlaylistRepository(httpClient, channelDao, settings)
    val epg = EpgRepository(httpClient, epgDao, channelDao, settings)
    val playback = PlaybackController(app, playerHttpClient, settings, channelDao, connectivity, mainScope)

    fun start() {
        appScope.launch { playlist.bootstrap() }
        appScope.launch {
            settings.settings.map { it.autoRefresh to it.refreshIntervalHours }.distinctUntilChanged()
                .collect { (enabled, hours) -> scheduleAutoRefresh(enabled, hours) }
        }
    }

    private fun scheduleAutoRefresh(enabled: Boolean, hours: Int) {
        val wm = WorkManager.getInstance(app)
        if (!enabled) { wm.cancelUniqueWork(PlaylistRefreshWorker.NAME); return }
        val req = PeriodicWorkRequestBuilder<PlaylistRefreshWorker>(hours.toLong().coerceAtLeast(1), TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(PlaylistRefreshWorker.NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** Clears logo caches (temporary data). */
    fun clearImageCache() {
        imageLoader.memoryCache?.clear()
        imageLoader.diskCache?.clear()
    }

    suspend fun resetAllData() {
        playback.release()
        kotlinx.coroutines.withContext(Dispatchers.IO) { db.clearAllTables() }
        settings.reset()
        clearImageCache()
        playlist.refresh(force = true)
    }
}
