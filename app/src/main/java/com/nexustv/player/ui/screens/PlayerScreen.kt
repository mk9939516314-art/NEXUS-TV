package com.nexustv.player.ui.screens

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import com.nexustv.player.data.player.PlaybackError
import com.nexustv.player.data.player.PlaybackState
import com.nexustv.player.data.player.TrackOption
import com.nexustv.player.di.AppContainer
import com.nexustv.player.domain.PlaybackErrorKind
import com.nexustv.player.domain.model.AppSettings
import com.nexustv.player.domain.model.AspectMode
import com.nexustv.player.domain.model.Channel
import com.nexustv.player.ui.LocalContainer
import com.nexustv.player.ui.appViewModel
import com.nexustv.player.ui.components.*
import com.nexustv.player.ui.findActivity
import com.nexustv.player.ui.theme.Brand
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
class PlayerViewModel(private val c: AppContainer) : ViewModel() {
    val state = c.playback.state
    val queue = c.playback.queue
    val player = c.playback.player
    val settings: StateFlow<AppSettings> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val isFavourite: StateFlow<Boolean> = combine(c.playback.state, c.channelRepo.favouriteIds) { s, ids -> s.channel?.id?.let { it in ids } ?: false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val notFound = MutableStateFlow(false)

    fun start(id: String) {
        viewModelScope.launch {
            val ch = c.channelRepo.get(id)
            if (ch == null) { notFound.value = true; return@launch }
            if (c.playback.queue.value.isEmpty()) c.playback.setQueue(listOf(ch))
            c.playback.play(ch)
        }
    }

    fun playChannel(ch: Channel) = c.playback.play(ch)
    fun togglePlay() = c.playback.togglePlayPause()
    fun next() = c.playback.next()
    fun previous() = c.playback.previous()
    fun retry() = c.playback.retry()
    fun toggleMute() = c.playback.toggleMute()
    fun seekBy(ms: Long) = c.playback.seekBy(ms)
    fun selectTrack(t: TrackOption) = c.playback.selectTrack(t)
    fun videoAuto() = c.playback.setVideoAuto()
    fun subtitlesOff() = c.playback.disableSubtitles()
    fun onBackground() = c.playback.onBackground()
    fun onForeground() = c.playback.onForeground()
    fun toggleFavourite() { state.value.channel?.let { ch -> viewModelScope.launch { c.channelRepo.toggleFavourite(ch.id) } } }

    override fun onCleared() { c.playback.release() }
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(channelId: String, nav: NavController) {
    val container = LocalContainer.current
    val vm = appViewModel { PlayerViewModel(it) }
    val ui by vm.state.collectAsStateWithLifecycle()
    val queue by vm.queue.collectAsStateWithLifecycle()
    val exo by vm.player.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isFav by vm.isFavourite.collectAsStateWithLifecycle()
    val notFound by vm.notFound.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = context.findActivity()
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val fullscreen = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    var aspectOverride by remember { mutableStateOf<AspectMode?>(null) }
    val aspect = aspectOverride ?: settings.aspect
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var tracksOpen by remember { mutableStateOf(false) }
    var hud by remember { mutableStateOf<String?>(null) }

    fun currentVolume(): Float = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    var volume by remember { mutableFloatStateOf(currentVolume()) }

    fun setVolume(v: Float) {
        volume = v.coerceIn(0f, 1f)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volume * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(), 0)
    }

    fun adjust(side: Int, delta: Float) {
        if (side == 0) {
            val w = activity?.window ?: return
            val lp = w.attributes
            val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
            val v = (cur + delta * 1.3f).coerceIn(0.02f, 1f)
            lp.screenBrightness = v
            w.attributes = lp
            hud = "Brightness ${(v * 100).roundToInt()}%"
        } else {
            setVolume(volume + delta * 1.3f)
            hud = "Volume ${(volume * 100).roundToInt()}%"
        }
    }

    fun setOrientation(landscape: Boolean) {
        activity?.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    LaunchedEffect(channelId) {
        vm.start(channelId)
        activity?.requestedOrientation = if (container.settings.current().autoFullscreen) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    LaunchedEffect(hud) { if (hud != null) { delay(1000); hud = null } }
    LaunchedEffect(controlsVisible) { if (controlsVisible) volume = currentVolume() }
    LaunchedEffect(ui.error) { if (ui.error != null) controlsVisible = true }
    LaunchedEffect(controlsVisible, interaction, ui.isPlaying, tracksOpen) {
        if (controlsVisible && ui.isPlaying && !tracksOpen) { delay(4000); controlsVisible = false }
    }

    // background/foreground handling
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) vm.onBackground()
            if (e == Lifecycle.Event.ON_START) vm.onForeground()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // immersive mode in landscape
    DisposableEffect(fullscreen) {
        val w = activity?.window
        val ctrl = w?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (fullscreen) {
            ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        } else ctrl?.show(WindowInsetsCompat.Type.systemBars())
        onDispose { ctrl?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    // restore the user's brightness when leaving
    DisposableEffect(Unit) {
        val original = activity?.window?.attributes?.screenBrightness
        onDispose {
            activity?.window?.let { w -> val lp = w.attributes; lp.screenBrightness = original ?: -1f; w.attributes = lp }
        }
    }
    BackHandler(enabled = fullscreen) { setOrientation(false) }

    fun touch(block: () -> Unit): () -> Unit = { interaction++; block() }

    val videoArea: @Composable (Modifier) -> Unit = { mod ->
        Box(
            mod.background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible; interaction++ },
                        onDoubleTap = { off ->
                            val forward = off.x >= size.width / 2f
                            hud = if (vm.seekBy(if (forward) 10_000 else -10_000)) (if (forward) "+10 s" else "−10 s") else "Seeking isn't available on this live stream"
                        }
                    )
                }
                .pointerInput(Unit) {
                    var side = 0
                    detectVerticalDragGestures(
                        onDragStart = { off -> side = if (off.x < size.width / 2f) 0 else 1; volume = currentVolume() },
                        onVerticalDrag = { change, amount -> change.consume(); adjust(side, -amount / size.height) }
                    )
                }
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setKeepContentOnPlayerReset(true)
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    }
                },
                update = { v ->
                    v.player = exo
                    v.resizeMode = when (aspect) {
                        AspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        AspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        AspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                    v.keepScreenOn = settings.keepScreenOn
                },
                onRelease = { it.player = null }
            )

            if (ui.isBuffering && ui.error == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Brand.Cyan, strokeWidth = 3.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (ui.retryAttempt > 0) "Reconnecting (${ui.retryAttempt}/3)…" else "Buffering…",
                        style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
            ui.error?.let { err ->
                PlayerErrorCard(err, canSkip = queue.size > 1, onRetry = vm::retry, onNext = vm::next, modifier = Modifier.align(Alignment.Center))
            }
            AnimatedVisibility(controlsVisible, enter = fadeIn(), exit = fadeOut()) {
                PlayerControls(
                    ui = ui, isFav = isFav, fullscreen = fullscreen, volume = volume, aspect = aspect,
                    onBack = { if (fullscreen) setOrientation(false) else nav.popBackStack() },
                    onPlayPause = touch(vm::togglePlay), onNext = touch(vm::next), onPrev = touch(vm::previous),
                    onMute = touch(vm::toggleMute),
                    onVolume = { interaction++; setVolume(it) },
                    onAspect = touch { aspectOverride = AspectMode.entries[(aspect.ordinal + 1) % AspectMode.entries.size]; hud = "Aspect: ${aspectOverride?.label}" },
                    onTracks = { tracksOpen = true },
                    onFavourite = touch(vm::toggleFavourite),
                    onFullscreen = touch { setOrientation(!fullscreen) }
                )
            }
            hud?.let { m ->
                Text(m, Modifier.align(Alignment.Center).glass(RoundedCornerShape(50), 0.18f).padding(horizontal = 18.dp, vertical = 10.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            notFound -> EmptyState(Icons.Filled.ErrorOutline, "Channel not found", "This channel is no longer in your list.", actionLabel = "Go back", onAction = { nav.popBackStack() }, modifier = Modifier.align(Alignment.Center))
            fullscreen -> videoArea(Modifier.fillMaxSize())
            else -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.background(Color.Black).statusBarsPadding()) { videoArea(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) }
                QueuePanel(
                    ui = ui, queue = queue, isFav = isFav,
                    onFavourite = vm::toggleFavourite, onPlay = vm::playChannel,
                    modifier = Modifier.weight(1f).background(MaterialTheme.colorScheme.background)
                )
            }
        }
    }

    if (tracksOpen) TracksDialog(ui, vm::selectTrack, vm::videoAuto, vm::subtitlesOff) { tracksOpen = false }
}

@Composable
private fun QueuePanel(ui: PlaybackState, queue: List<Channel>, isFav: Boolean, onFavourite: () -> Unit, onPlay: (Channel) -> Unit, modifier: Modifier) {
    val current = ui.channel
    val upNext = remember(queue, current?.id) {
        val i = queue.indexOfFirst { it.id == current?.id }
        if (i < 0) queue.take(100) else queue.drop(i + 1).take(100)
    }
    LazyColumn(modifier, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (current != null) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(current, Modifier.size(56.dp), 14.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(current.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(current.countryName, current.primaryCategory).joinToString(" · ").ifEmpty { "Live channel" },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onFavourite) {
                    Icon(if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (isFav) "Remove favourite" else "Add favourite", tint = if (isFav) Brand.Cyan else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        if (upNext.isNotEmpty()) {
            item { Text("Up next", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(upNext, key = { it.id }) { c -> ChannelRow(c, { onPlay(c) }, {}) }
        }
    }
}

@Composable
private fun PlayerErrorCard(err: PlaybackError, canSkip: Boolean, onRetry: () -> Unit, onNext: () -> Unit, modifier: Modifier) {
    Column(modifier.padding(24.dp).glass(RoundedCornerShape(24.dp), 0.16f).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(if (err.kind == PlaybackErrorKind.NO_NETWORK) Icons.Filled.WifiOff else Icons.Filled.ErrorOutline, null, tint = Brand.Warning, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(8.dp))
        Text(err.kind.title, style = MaterialTheme.typography.titleMedium, color = Color.White)
        Spacer(Modifier.height(4.dp))
        Text(err.kind.message, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Retry", onRetry, icon = Icons.Filled.Refresh)
            if (canSkip) TextButton(onClick = onNext) { Text("Next channel", color = Color.White) }
        }
    }
}

@Composable
private fun PlayerControls(
    ui: PlaybackState, isFav: Boolean, fullscreen: Boolean, volume: Float, aspect: AspectMode,
    onBack: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit, onPrev: () -> Unit, onMute: () -> Unit,
    onVolume: (Float) -> Unit, onAspect: () -> Unit, onTracks: () -> Unit, onFavourite: () -> Unit, onFullscreen: () -> Unit
) {
    val hasQueue = ui.queueSize > 1
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(96.dp).align(Alignment.TopCenter).background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))))
        Box(Modifier.fillMaxWidth().height(110.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000)))))

        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(ui.channel?.name ?: "", color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ui.channel?.primaryCategory?.let { Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall) }
            }
            if (ui.error == null) Text(
                if (ui.isSeekable) "VOD" else "LIVE", color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(end = 12.dp).clip(RoundedCornerShape(6.dp)).background(if (ui.isSeekable) Color(0x66FFFFFF) else Brand.Danger.copy(alpha = 0.85f)).padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }

        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            if (hasQueue) RoundIcon(Icons.Filled.SkipPrevious, "Previous channel", 48.dp, onPrev)
            if (ui.error == null && !ui.isBuffering) RoundIcon(if (ui.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (ui.isPlaying) "Pause" else "Play", 64.dp, onPlayPause)
            if (hasQueue) RoundIcon(Icons.Filled.SkipNext, "Next channel", 48.dp, onNext)
        }

        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMute) { Icon(if (ui.muted || volume == 0f) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp, if (ui.muted) "Unmute" else "Mute", tint = Color.White) }
            Slider(
                value = volume, onValueChange = onVolume, modifier = Modifier.widthIn(max = 150.dp),
                colors = SliderDefaults.colors(thumbColor = Brand.Cyan, activeTrackColor = Brand.Cyan, inactiveTrackColor = Color(0x44FFFFFF))
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onAspect) { Icon(Icons.Filled.AspectRatio, "Aspect ratio: ${aspect.label}", tint = Color.White) }
            if (ui.audioTracks.size > 1 || ui.textTracks.isNotEmpty() || ui.videoTracks.size > 1) {
                IconButton(onClick = onTracks) { Icon(Icons.Filled.Subtitles, "Audio, video and subtitles", tint = Color.White) }
            }
            IconButton(onClick = onFavourite) { Icon(if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favourite", tint = if (isFav) Brand.Cyan else Color.White) }
            IconButton(onClick = onFullscreen) { Icon(if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, if (fullscreen) "Exit fullscreen" else "Fullscreen", tint = Color.White) }
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, desc: String, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(Color(0x66000000)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(size * 0.6f))
    }
}

@Composable
private fun TracksDialog(ui: PlaybackState, onSelect: (TrackOption) -> Unit, onVideoAuto: () -> Unit, onSubsOff: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Audio, video & subtitles") },
        text = {
            LazyColumn {
                if (ui.videoTracks.size > 1) {
                    item { TrackHeader("Video quality") }
                    item { TrackItem("Auto", ui.videoAuto) { onVideoAuto(); onDismiss() } }
                    items(ui.videoTracks) { t -> TrackItem(t.label, !ui.videoAuto && t.selected) { onSelect(t); onDismiss() } }
                }
                if (ui.audioTracks.size > 1) {
                    item { TrackHeader("Audio") }
                    items(ui.audioTracks) { t -> TrackItem(t.label, t.selected) { onSelect(t); onDismiss() } }
                }
                if (ui.textTracks.isNotEmpty()) {
                    item { TrackHeader("Subtitles") }
                    item { TrackItem("Off", ui.textDisabled) { onSubsOff(); onDismiss() } }
                    items(ui.textTracks) { t -> TrackItem(t.label, !ui.textDisabled && t.selected) { onSelect(t); onDismiss() } }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable private fun TrackHeader(t: String) = Text(t.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))

@Composable
private fun TrackItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
