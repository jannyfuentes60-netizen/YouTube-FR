package djfaraon.pocoyitube.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.engine.StreamResolver
import io.flutter.plugin.common.EventChannel

/**
 * Reproductor único de la app (ExoPlayer). Video y audio adaptativos
 * se fusionan con MergingMediaSource; el progresivo va directo.
 * El estado viaja a Dart por EventChannel; los controles de Dart
 * mandan por MethodChannel. Segundo plano: PlaybackService
 * (MediaSession) mantiene la reproducción y la notificación.
 */
@OptIn(UnstableApi::class)
object PlayerEngine {
    private var player: ExoPlayer? = null
    private var appContext: Context? = null
    var eventSink: EventChannel.EventSink? = null

    var currentVideoId: String? = null
        private set
    var currentTitle: String? = null
        private set
    var currentAuthor: String? = null
        private set
    var currentThumbnail: String? = null
        private set
    var currentHeight: Int? = null
        private set
    var currentHeights: List<Int> = emptyList()
        private set
    var backgroundEnabled: Boolean = true

    fun player(context: Context): ExoPlayer {
        appContext = context.applicationContext
        player?.let { return it }
        val created = ExoPlayer.Builder(context.applicationContext)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        created.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                emitState()
            }

            override fun onPlayerError(error: PlaybackException) {
                AppLog.logAction(context, "player ERROR: ${error.errorCodeName} ${error.message}")
                emitState(error = error.message ?: error.errorCodeName)
            }
        })
        player = created
        return created
    }

    fun play(
        context: Context,
        resolved: StreamResolver.Resolved,
        title: String?,
        author: String?,
        thumbnail: String?,
        startPositionMs: Long = 0L,
        loop: Boolean = false,
    ) {
        val exo = player(context)
        currentVideoId = resolved.videoId
        currentTitle = title ?: resolved.title
        currentAuthor = author ?: resolved.author
        currentThumbnail = thumbnail
        currentHeight = resolved.height
        currentHeights = resolved.heights
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(
                resolved.headers["User-Agent"]
                    ?: "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131 Mobile Safari/537.36"
            )
            .setDefaultRequestProperties(
                resolved.headers.filterKeys { it != "User-Agent" }
            )
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
        val sourceFactory = ProgressiveMediaSource.Factory(httpFactory)
        val metadata = MediaMetadata.Builder()
            .setTitle(currentTitle)
            .setArtist(currentAuthor)
            .setArtworkUri(thumbnail?.let { Uri.parse(it) })
            .build()
        fun item(url: String): MediaItem =
            MediaItem.Builder().setUri(url).setMediaMetadata(metadata).build()
        val mediaSource = when {
            !resolved.videoUrl.isNullOrBlank() && !resolved.audioUrl.isNullOrBlank() ->
                MergingMediaSource(
                    sourceFactory.createMediaSource(item(resolved.videoUrl)),
                    sourceFactory.createMediaSource(item(resolved.audioUrl)),
                )
            !resolved.progressiveUrl.isNullOrBlank() ->
                sourceFactory.createMediaSource(item(resolved.progressiveUrl))
            !resolved.videoUrl.isNullOrBlank() ->
                sourceFactory.createMediaSource(item(resolved.videoUrl))
            else -> throw IllegalStateException("Stream sin URL reproducible")
        }
        exo.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exo.setMediaSource(mediaSource, startPositionMs)
        exo.prepare()
        exo.playWhenReady = true
        if (backgroundEnabled) startService(context)
        emitState()
    }

    fun startService(context: Context) {
        runCatching {
            val intent = Intent(context, PlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }.onFailure {
            AppLog.logAction(context, "PlaybackService no arrancó: ${it.message}")
        }
    }

    fun pause() {
        player?.pause()
        emitState()
    }

    fun resume() {
        player?.play()
        emitState()
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs)
        emitState()
    }

    fun setSpeed(speed: Float) {
        player?.setPlaybackSpeed(speed)
        emitState()
    }

    fun setLoop(loop: Boolean) {
        player?.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    fun stop(context: Context) {
        player?.stop()
        player?.clearMediaItems()
        currentVideoId = null
        runCatching { context.stopService(Intent(context, PlaybackService::class.java)) }
        emitState()
    }

    fun stateMap(error: String? = null): Map<String, Any?> {
        val exo = player
        return mapOf(
            "videoId" to currentVideoId,
            "title" to currentTitle,
            "author" to currentAuthor,
            "thumbnail" to currentThumbnail,
            "height" to currentHeight,
            "heights" to currentHeights,
            "playing" to (exo?.isPlaying == true),
            "playWhenReady" to (exo?.playWhenReady == true),
            "buffering" to (exo?.playbackState == Player.STATE_BUFFERING),
            "ended" to (exo?.playbackState == Player.STATE_ENDED),
            "positionMs" to (exo?.currentPosition ?: 0L),
            "durationMs" to (exo?.duration?.takeIf { it > 0 } ?: 0L),
            "bufferedMs" to (exo?.bufferedPosition ?: 0L),
            "speed" to (exo?.playbackParameters?.speed?.toDouble() ?: 1.0),
            "videoWidth" to (exo?.videoSize?.width ?: 0),
            "videoHeight" to (exo?.videoSize?.height ?: 0),
            "error" to error,
        )
    }

    fun emitState(error: String? = null) {
        val sink = eventSink ?: return
        val state = stateMap(error)
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { sink.success(state) }
        }
    }
}
