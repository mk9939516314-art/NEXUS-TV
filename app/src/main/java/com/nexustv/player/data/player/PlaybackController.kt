package com.nexustv.player.data.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.nexustv.player.data.db.ChannelDao
import com.nexustv.player.data.network.ConnectivityObserver
import com.nexustv.player.data.settings.SettingKeys
import com.nexustv.player.data.settings.SettingsRepository
import com.nexustv.player.domain.PlaybackErrorKind
import com.nexustv.player.domain.RetryDecision
import com.nexustv.player.domain.RetryPolicy
import com.nexustv.player.domain.model.AppSettings
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.domain.model.SubtitleMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale

data class TrackOption(val type: Int, val groupIndex: Int, val trackIndex: Int, val label: String, val selected: Boolean)
data class PlaybackError(val kind: PlaybackErrorKind, val detail: String? = null)

data class PlaybackState(
    val channel: Channel? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val error: PlaybackError? = null,
    val retryAttempt: Int = 0,
    val muted: Boolean = false,
    val videoTracks: List<TrackOption> = emptyList(),
    val audioTracks: List<TrackOption> = emptyList(),
    val textTracks: List<TrackOption> = emptyList(),
    val videoAuto: Boolean = true,
    val textDisabled: Boolean = true,
    val isSeekable: Boolean = false,
    val queueIndex: Int = -1,
    val queueSize: Int = 0
)

/**
 * Owns the single ExoPlayer. All methods must be called on the main thread.
 * Guarantees: obsolete play requests are cancelled, duplicate requests are ignored,
 * retries are bounded (see [RetryPolicy]) and a stuck stream times out.
 */
@UnstableApi
class PlaybackController(
    private val context: Context,
    private val client: OkHttpClient,
    private val settings: SettingsRepository,
    private val channelDao: ChannelDao,
    private val connectivity: ConnectivityObserver,
    private val scope: CoroutineScope,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()
    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()
    private val _queue = MutableStateFlow<List<Channel>>(emptyList())
    val queue: StateFlow<List<Channel>> = _queue.asStateFlow()

    private var httpFactory: OkHttpDataSource.Factory? = null
    private var hardwarePref: Boolean? = null
    private var requestId = 0L
    private var attempt = 0
    private var markedWatched = false
    private var resumeOnForeground = false
    private var retryJob: Job? = null
    private var watchdog: Job? = null
    private var networkJob: Job? = null

    fun setQueue(list: List<Channel>) {
        _queue.value = list
        syncQueueIndex()
    }

    private fun syncQueueIndex() {
        val id = _state.value.channel?.id
        val idx = if (id == null) -1 else _queue.value.indexOfFirst { it.id == id }
        _state.update { it.copy(queueIndex = idx, queueSize = _queue.value.size) }
    }

    /** Starts playing [channel]. Ignored if it is already loaded and healthy; supersedes any earlier request. */
    fun play(channel: Channel) {
        val cur = _state.value
        if (cur.channel?.id == channel.id && _player.value != null && cur.error == null) {
            _player.value?.playWhenReady = true
            return
        }
        val id = ++requestId
        retryJob?.cancel(); watchdog?.cancel()
        scope.launch {
            val s = settings.current()
            if (id != requestId) return@launch // a newer request replaced this one
            start(channel, s)
        }
    }

    private fun start(channel: Channel, s: AppSettings) {
        val exo = ensurePlayer(s)
        attempt = 0
        markedWatched = false
        applyTrackPreferences(exo, s)
        _state.update {
            PlaybackState(channel = channel, isBuffering = true, muted = it.muted, queueSize = _queue.value.size)
        }
        syncQueueIndex()
        exo.volume = if (_state.value.muted) 0f else 1f
        load(exo, channel, s.autoPlay)
        scope.launch { settings.set(SettingKeys.LAST_CHANNEL, channel.id) }
    }

    private fun load(exo: ExoPlayer, channel: Channel, autoPlay: Boolean) {
        httpFactory?.let { f ->
            f.setDefaultRequestProperties(buildMap { channel.referrer?.let { put("Referer", it) } })
            f.setUserAgent(channel.userAgent ?: DEFAULT_UA)
        }
        exo.setMediaItem(MediaItem.fromUri(channel.streamUrl))
        exo.prepare()
        exo.playWhenReady = autoPlay
        armWatchdog()
    }

    private fun armWatchdog() {
        watchdog?.cancel()
        val id = requestId
        watchdog = scope.launch {
            delay(STARTUP_TIMEOUT_MS)
            val exo = _player.value ?: return@launch
            if (id == requestId && exo.playbackState != Player.STATE_READY) handleFailure(PlaybackErrorKind.TIMEOUT, null)
        }
    }

    private fun ensurePlayer(s: AppSettings): ExoPlayer {
        _player.value?.let { if (hardwarePref == s.preferHardware) return it }
        releasePlayer()
        hardwarePref = s.preferHardware
        val preferHw = s.preferHardware
        val selector = MediaCodecSelector { mime, secure, tunneling ->
            val infos = MediaCodecUtil.getDecoderInfos(mime, secure, tunneling)
            if (preferHw) infos else infos.sortedBy { it.hardwareAccelerated }
        }
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(selector)
        val factory = OkHttpDataSource.Factory(client).setUserAgent(DEFAULT_UA)
        httpFactory = factory
        val exo = ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(factory))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 2_500, 5_000).build())
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exo.addListener(listener)
        _player.value = exo
        watchNetwork()
        return exo
    }

    private fun applyTrackPreferences(exo: ExoPlayer, s: AppSettings) {
        val b = exo.trackSelectionParameters.buildUpon().clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, s.subtitleMode == SubtitleMode.OFF)
        if (s.subtitleMode == SubtitleMode.AUTO) b.setPreferredTextLanguage(Locale.getDefault().language)
        exo.trackSelectionParameters = b.build()
    }

    private fun watchNetwork() {
        networkJob?.cancel()
        networkJob = scope.launch {
            connectivity.changes.collect { online ->
                if (online && _state.value.error?.kind == PlaybackErrorKind.NO_NETWORK) retry()
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val exo = _player.value ?: return
            _state.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING, isSeekable = exo.isCurrentMediaItemSeekable) }
            if (playbackState == Player.STATE_READY) onReady()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val exo = _player.value ?: return
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                exo.seekToDefaultPosition(); exo.prepare(); return
            }
            val http = generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
            handleFailure(PlaybackErrors.classify(error.errorCode, http), error.errorCodeName)
        }

        override fun onTracksChanged(tracks: Tracks) = updateTracks(tracks)
    }

    private fun onReady() {
        watchdog?.cancel(); retryJob?.cancel()
        attempt = 0
        _state.update { it.copy(error = null, retryAttempt = 0) }
        val ch = _state.value.channel ?: return
        if (!markedWatched) {
            markedWatched = true
            scope.launch(Dispatchers.IO) { channelDao.markWatched(ch.id, now()) }
        }
    }

    private fun handleFailure(rawKind: PlaybackErrorKind, detail: String?) {
        val exo = _player.value ?: return
        val ch = _state.value.channel ?: return
        watchdog?.cancel()
        val kind = if (rawKind.temporary && !connectivity.isOnlineNow()) PlaybackErrorKind.NO_NETWORK else rawKind
        when (val d = RetryPolicy.decide(kind, attempt)) {
            is RetryDecision.Retry -> {
                attempt++
                _state.update { it.copy(retryAttempt = attempt, isBuffering = true, error = null) }
                val id = requestId
                retryJob?.cancel()
                retryJob = scope.launch {
                    delay(d.delayMs)
                    if (id == requestId) { exo.seekToDefaultPosition(); exo.prepare(); armWatchdog() }
                }
            }
            RetryDecision.WaitForNetwork ->
                _state.update { it.copy(isBuffering = false, error = PlaybackError(kind, detail)) }
            RetryDecision.GiveUp -> {
                _state.update { it.copy(isBuffering = false, error = PlaybackError(kind, detail)) }
                exo.pause()
                scope.launch(Dispatchers.IO) { channelDao.setBroken(ch.id, true, now()) }
            }
        }
    }

    /** User-initiated retry: resets the attempt counter. */
    fun retry() {
        val exo = _player.value ?: return
        retryJob?.cancel()
        attempt = 0
        _state.update { it.copy(error = null, isBuffering = true, retryAttempt = 0) }
        exo.seekToDefaultPosition()
        exo.prepare()
        exo.playWhenReady = true
        armWatchdog()
    }

    fun togglePlayPause() {
        val exo = _player.value ?: return
        if (_state.value.error != null) { retry(); return }
        if (exo.playWhenReady) exo.pause() else exo.play()
    }

    fun toggleMute() {
        val exo = _player.value ?: return
        val muted = !_state.value.muted
        exo.volume = if (muted) 0f else 1f
        _state.update { it.copy(muted = muted) }
    }

    fun next() = step(+1)
    fun previous() = step(-1)

    private fun step(dir: Int) {
        val q = _queue.value
        if (q.size < 2) return
        val idx = _state.value.queueIndex
        val target = if (idx < 0) 0 else (idx + dir + q.size) % q.size
        play(q[target])
    }

    /** Relative seek; returns false when the stream isn't seekable (typical for live TV). */
    fun seekBy(ms: Long): Boolean {
        val exo = _player.value ?: return false
        if (!exo.isCurrentMediaItemSeekable) return false
        val target = (exo.currentPosition + ms).coerceAtLeast(0)
        exo.seekTo(if (exo.duration != C.TIME_UNSET) target.coerceAtMost(exo.duration) else target)
        return true
    }

    fun selectTrack(option: TrackOption) {
        val exo = _player.value ?: return
        val group = exo.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        val b = exo.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
        if (option.type == C.TRACK_TYPE_TEXT) b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        exo.trackSelectionParameters = b.build()
    }

    fun setVideoAuto() {
        val exo = _player.value ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
    }

    fun disableSubtitles() {
        val exo = _player.value ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    private fun updateTracks(tracks: Tracks) {
        val exo = _player.value ?: return
        val video = ArrayList<TrackOption>(); val audio = ArrayList<TrackOption>(); val text = ArrayList<TrackOption>()
        tracks.groups.forEachIndexed { gi, g ->
            val list = when (g.type) { C.TRACK_TYPE_VIDEO -> video; C.TRACK_TYPE_AUDIO -> audio; C.TRACK_TYPE_TEXT -> text; else -> return@forEachIndexed }
            for (ti in 0 until g.length) {
                if (!g.isTrackSupported(ti)) continue
                val f = g.getTrackFormat(ti)
                val label = when (g.type) {
                    C.TRACK_TYPE_VIDEO -> if (f.height > 0) "${f.height}p" + (if (f.frameRate > 0) " ${f.frameRate.toInt()}fps" else "") else "Video ${ti + 1}"
                    else -> f.label ?: f.language?.let { l -> Locale.forLanguageTag(l).getDisplayLanguage(Locale.ENGLISH).ifBlank { l } }
                        ?: "Track ${list.size + 1}"
                }
                list += TrackOption(g.type, gi, ti, label, g.isTrackSelected(ti))
            }
        }
        val params = exo.trackSelectionParameters
        _state.update {
            it.copy(
                videoTracks = video.sortedByDescending { t -> t.label.takeWhile(Char::isDigit).toIntOrNull() ?: 0 },
                audioTracks = audio, textTracks = text,
                videoAuto = params.overrides.values.none { o -> o.type == C.TRACK_TYPE_VIDEO },
                textDisabled = C.TRACK_TYPE_TEXT in params.disabledTrackTypes,
                isSeekable = exo.isCurrentMediaItemSeekable
            )
        }
    }

    fun onBackground() {
        val exo = _player.value ?: return
        resumeOnForeground = exo.playWhenReady
        exo.pause()
    }

    fun onForeground() {
        val exo = _player.value ?: return
        if (resumeOnForeground && _state.value.error == null) {
            exo.playWhenReady = true
            if (exo.playbackState == Player.STATE_IDLE) { exo.prepare(); armWatchdog() }
        }
        resumeOnForeground = false
    }

    private fun releasePlayer() {
        _player.value?.let { it.removeListener(listener); it.release() }
        _player.value = null
    }

    fun release() {
        requestId++
        retryJob?.cancel(); watchdog?.cancel(); networkJob?.cancel()
        releasePlayer()
        _queue.value = emptyList()
        _state.value = PlaybackState()
    }

    companion object {
        const val STARTUP_TIMEOUT_MS = 25_000L
        const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android 13) NexusTV/1.0"
    }
}
