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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.core.YtVideo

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
            .build()
        created.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) onEnded?.invoke()
            }

            override fun onPlayerError(error: PlaybackException) {
                AppLog.log(app, "player error ${error.errorCodeName}: " +
                    error.message.orEmpty())
                errorMessage = "Este video no se pudo reproducir. " +
                    "Inténtalo otra vez."
                isBuffering = false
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
    ) {
        val app = context.applicationContext
        val player = player(app)
        val pick = streams.pick(cap)
            ?: run {
                errorMessage = "Este video no se pudo reproducir. " +
                    "Inténtalo otra vez."
                return
            }
        val (videoFormat, audioFormat) = pick
        val ua = StreamResolver.userAgentFor(streams)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
        val sourceFactory = ProgressiveMediaSource.Factory(httpFactory)
        fun item(url: String): MediaItem = MediaItem.Builder()
            .setUri(url)
            .setMediaId(video.id)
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
                sourceFactory.createMediaSource(item(videoFormat.url)),
                sourceFactory.createMediaSource(item(audioFormat.url)),
            )
        } else {
            sourceFactory.createMediaSource(item(videoFormat.url))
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
        AppLog.log(app, "play ${video.id} ${videoFormat.height}p " +
            "itag=${videoFormat.itag} audio=${audioFormat?.itag} " +
            "vía ${streams.clientUsed}")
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
