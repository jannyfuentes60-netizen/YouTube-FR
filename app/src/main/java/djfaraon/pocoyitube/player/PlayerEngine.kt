package djfaraon.pocoyitube.player

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.core.YtVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reproductor único de la app (Media3/ExoPlayer). Une video+audio
 * adaptivos con MergingMediaSource; si solo hay progresivo, lo usa
 * tal cual. El servicio PlaybackService lo expone como MediaSession
 * (notificación + segundo plano); PiP lo maneja MainActivity.
 * Estado Compose para que la UI (Watch/Shorts/miniplayer) reaccione
 * sin callbacks manuales.
 */
object PlayerEngine {
    private var exo: ExoPlayer? = null
    private var appContext: Context? = null
    private var lastStreams: ResolvedStreams? = null
    private var lastCap: Int = 1080
    /** Video ya reintentado solo tras error (una vez por video). */
    private var autoRetriedFor: String? = null

    var currentVideo by mutableStateOf<YtVideo?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var currentHeight by mutableStateOf<Int?>(null)
        private set

    /** La UI de Watch lo pone para autoplay del siguiente. */
    var onEnded: (() -> Unit)? = null

    fun player(context: Context): ExoPlayer {
        exo?.let { return it }
        val app = context.applicationContext
        appContext = app
        val created = ExoPlayer.Builder(app)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setHandleAudioBecomingNoisy(true)
            // Colchón más grande que el default: en 4G gama baja
            // evita que arranque y se congele a los pocos segundos.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 50_000, 2_500, 5_000)
                    .build()
            )
            .build()
        created.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                val name = when (state) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "$state"
                }
                AppLog.playback(
                    app,
                    "player ${currentVideo?.id} estado=$name " +
                        "pos=${positionMs()}ms",
                )
                if (state == Player.STATE_ENDED) onEnded?.invoke()
            }

            override fun onPlayerError(error: PlaybackException) {
                // Error EXACTO en pantalla y en el log: código de
                // Media3 + causa raíz (HTTP 403, decoder, red...).
                var cause: Throwable = error
                while (cause.cause != null && cause.cause !== cause) {
                    cause = cause.cause!!
                }
                val detail = "${error.errorCodeName}: " +
                    "${cause.javaClass.simpleName} ${cause.message.orEmpty()}"
                AppLog.playback(
                    app, "player ${currentVideo?.id} ERROR $detail",
                )
                isBuffering = false
                // Un reintento solo: re-resolver forzado (URL nueva,
                // quizá otro cliente) y bajar a 720p, misma posición.
                val video = currentVideo
                if (video != null && autoRetriedFor != video.id) {
                    autoRetriedFor = video.id
                    val resumeMs = positionMs()
                    errorMessage = "Reintentando… ($detail)"
                    AppLog.playback(
                        app,
                        "player ${video.id} reintento automático " +
                            "re-resolve + 720p desde ${resumeMs}ms",
                    )
                    CoroutineScope(Dispatchers.IO).launch {
                        val fresh = runCatching {
                            StreamResolver.resolve(app, video.id, force = true)
                        }.getOrNull()
                        withContext(Dispatchers.Main) {
                            if (currentVideo?.id != video.id) {
                                return@withContext
                            }
                            if (fresh != null) {
                                play(
                                    app, video, fresh,
                                    minOf(lastCap, 720), resumeMs,
                                    autoRetry = true,
                                )
                            } else {
                                errorMessage =
                                    "Este video no se pudo reproducir. $detail"
                            }
                        }
                    }
                } else {
                    errorMessage =
                        "Este video no se pudo reproducir. $detail"
                }
            }
        })
        exo = created
        return created
    }

    /**
     * Reproduce [video] con los streams ya resueltos y probados.
     * [cap] = altura máxima (Prefs.qualityCap); [startMs] para
     * retomar al volver del miniplayer o cambiar calidad.
     */
    fun play(
        context: Context,
        video: YtVideo,
        streams: ResolvedStreams,
        cap: Int,
        startMs: Long = 0,
        autoRetry: Boolean = false,
    ) {
        val app = context.applicationContext
        val player = player(app)
        if (!autoRetry) autoRetriedFor = null
        val pick = streams.pick(cap)
            ?: run {
                errorMessage = "Este video no se pudo reproducir: " +
                    "sin formatos (vía ${streams.clientUsed})."
                AppLog.playback(
                    app, "play ${video.id} sin pick vía ${streams.clientUsed}",
                )
                return
            }
        val (videoFormat, audioFormat) = pick
        // UA del cliente que resolvió: googlevideo ata la URL a
        // ese cliente; pedir con otro UA puede dar 403.
        val ua = StreamResolver.userAgentFor(streams)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
        val sourceFactory = ProgressiveMediaSource.Factory(httpFactory)
        fun item(format: StreamFormat, suffix: String): MediaItem =
            MediaItem.Builder()
                .setUri(format.url)
                // Ids DISTINTOS por fuente: con el mismo mediaId
                // en video y audio, MergingMediaSource puede
                // quedarse con una sola pista.
                .setMediaId(video.id + suffix)
                .setMimeType(format.mimeType.substringBefore(';').trim())
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(video.title)
                        .setArtist(video.channelName)
                        .setArtworkUri(
                            android.net.Uri.parse(video.thumbUrl)
                        )
                        .build()
                )
                .build()
        val source = if (audioFormat != null) {
            MergingMediaSource(
                sourceFactory.createMediaSource(item(videoFormat, "-video")),
                sourceFactory.createMediaSource(item(audioFormat, "-audio")),
            )
        } else {
            sourceFactory.createMediaSource(item(videoFormat, ""))
        }
        errorMessage = null
        currentVideo = video
        currentHeight = videoFormat.height.takeIf { it > 0 }
        lastStreams = streams
        lastCap = cap
        player.repeatMode = if (video.isShort) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }
        player.setMediaSource(source)
        if (startMs > 0) player.seekTo(startMs)
        player.prepare()
        player.play()
        AppLog.playback(
            app,
            "play ${video.id} ${videoFormat.height}p " +
                "itag=${videoFormat.itag} (${videoFormat.mimeType}) " +
                "audio itag=${audioFormat?.itag} " +
                "(${audioFormat?.mimeType}) vía ${streams.clientUsed} " +
                "cap=$cap desde=${startMs}ms",
        )
        // Servicio en primer plano: notificación + segundo plano.
        runCatching {
            ContextCompat.startForegroundService(
                app, Intent(app, PlaybackService::class.java)
            )
        }.onFailure {
            AppLog.log(app, "PlaybackService no arrancó: ${it.message}")
        }
    }

    /** Cambia a una altura exacta de las reales, sin perder posición. */
    fun setQuality(context: Context, height: Int) {
        val video = currentVideo ?: return
        val streams = lastStreams ?: return
        if (currentHeight == height) return
        play(context, video, streams, height, positionMs())
        lastCap = height
    }

    fun togglePlayPause() {
        val player = exo ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekTo(ms: Long) {
        exo?.seekTo(ms.coerceAtLeast(0))
    }

    fun positionMs(): Long = exo?.currentPosition?.coerceAtLeast(0) ?: 0

    fun durationMs(): Long =
        exo?.duration?.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0

    fun stopAndClear(context: Context) {
        exo?.stop()
        exo?.clearMediaItems()
        currentVideo = null
        currentHeight = null
        isPlaying = false
        isBuffering = false
        errorMessage = null
        lastStreams = null
        runCatching {
            context.applicationContext.stopService(
                Intent(context.applicationContext, PlaybackService::class.java)
            )
        }
    }
}
