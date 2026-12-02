package com.nexustv.player.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nexustv.player.NexusApp
import com.nexustv.player.data.repository.RefreshResult

class PlaylistRefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as NexusApp).container
        return when (c.playlist.refresh(force = false)) {
            RefreshResult.NoInternet, RefreshResult.Timeout, is RefreshResult.Failure -> Result.retry()
            else -> {
                if (c.settings.current().let { it.epgUrl.isNotBlank() || it.playlistEpgUrl.isNotBlank() }) c.epg.refresh()
                Result.success()
            }
        }
    }

    companion object { const val NAME = "playlist_refresh" }
}
