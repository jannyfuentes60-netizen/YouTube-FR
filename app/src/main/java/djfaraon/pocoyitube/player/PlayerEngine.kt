package djfaraon.pocoyitube.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Rational
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.core.YtVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reproductor único de la app (Media3/ExoPlayer), con el motor
 * que ya reproduce en la Flutter 0.3.1/0.4.0 en el A07:
 * video+audio adaptivos avc1 ≤1080/mp4a unidos con
 * MergingMediaSource, bytes en rangos cerrados de 1 MiB
 * encadenados ([ChunkedHttpDataSource]; Range abierto o sin
 * Range = 403 de googlevideo), headers UA+Origin+Referer del
 * cliente que resolvió, y ante error HTTP de ExoPlayer se
 * invalida la caché y se re-resuelve con el SIGUIENTE cliente de
 * la escalera conservando posición, calidad y velocidad.
 * El servicio PlaybackService lo expone como MediaSession
 * (notificación + segundo plano); PiP lo maneja MainActivity
 * sobre este mismo player (aquí queda el estado y el aspect).
 */
@OptIn(UnstableApi::class)
object PlayerEngine {
    private var exo: ExoPlayer? = null
    private var appContext: Context? = null
    private var lastStreams: ResolvedStreams? = null
    private var lastCap: Int = ResolvedStreams.MAX_HEIGHT
    /** Clientes ya probados para el video actual (reintento). */
    private val triedSources = mutableSetOf<String>()
    private var retrying = false
    private var qualityResolving = false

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
    var currentWidth by mutableStateOf<Int?>(null)
        private set
    /** Alturas reales avc1 ≤1080 del cliente que resolvió. */
    var currentHeights by mutableStateOf<List<Int>>(emptyList())
        private set
    var currentSource by mutableStateOf<String?>(null)
        private set
    var playbackSpeed by mutableFloatStateOf(1f)
        private set
    /** Lo pone MainActivity al entrar/salir de PiP. */
    var isInPip by mutableStateOf(false)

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
        created.setPlaybackSpeed(playbackSpeed)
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
                // Media3 + causa raíz (HTTP 403, decoder, red...),
                // sin URLs completas.
                var cause: Throwable = error
                while (cause.cause != null && cause.cause !== cause) {
                    cause = cause.cause!!
                }
                val detail = "${error.errorCodeName} " +
                    "(${error.errorCode}): " +
                    "${cause.javaClass.simpleName} " +
                    cause.message.orEmpty()
                        .replace(Regex("https?://\\S+"), "<url>")
                AppLog.playback(
                    app,
                    "player ${currentVideo?.id} ERROR $detail " +
                        "vía $currentSource " +
                        "headers=UA+Origin+Referer rangos=1MB",
                )
                isBuffering = false
                val httpCode = Regex("Response code: (\\d+)")
                    .find(detail)?.groupValues?.get(1)?.toIntOrNull()
                val video = currentVideo
                val isHttp = httpCode != null ||
                    error.errorCode ==
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                if (video == null || !isHttp || retrying) {
                    errorMessage =
                        "Este video no se pudo reproducir. $detail"
                    return
                }
                // Siguiente cliente de la escalera: se invalida la
                // caché y se excluyen los ya probados. Posición,
                // cap y velocidad se conservan; nada de bajar a
                // 720 a escondidas ni repetir el cliente que tronó.
                retrying = true
                currentSource?.let { triedSources += it }
                StreamResolver.invalidate(video.id)
                val resumeMs = positionMs()
                val cap = lastCap
                errorMessage = "Reintentando con otro cliente… " +
                    "($detail)"
                AppLog.playback(
                    app,
                    "player ${video.id} HTTP $httpCode: reintento " +
                        "automático siguiente cliente, " +
                        "excluidos=$triedSources pos=${resumeMs}ms",
                )
                CoroutineScope(Dispatchers.IO).launch {
                    val fresh = runCatching {
                        StreamResolver.resolve(
                            app, video.id,
                            force = true, cap = cap,
                            exclude = triedSources.toSet(),
                        )
                    }
                    withContext(Dispatchers.Main) {
                        retrying = false
                        if (currentVideo?.id != video.id) {
                            return@withContext
                        }
                        fresh.onSuccess { streams ->
                            play(
                                app, video, streams, cap, resumeMs,
                                autoRetry = true,
                            )
                        }.onFailure { e ->
                            errorMessage =
                                "Este video no se pudo reproducir. " +
                                    "$detail · Reintentos: ${e.message}"
                            AppLog.playback(
                                app,
                                "player ${video.id} reintentos " +
                                    "agotados: ${e.message}",
                            )
                        }
                    }
                }
            }
        })
        exo = created
        return created
    }

    /**
     * Reproduce [video] con los streams ya resueltos y sondeados.
     * [cap] = altura máxima (acotada a 1080); [startMs] para
     * retomar al volver del miniplayer, cambiar calidad o
     * reintentar con otro cliente.
     */
    fun play(
        context: Context,
        video: YtVideo,
        streams: ResolvedStreams,
        cap: Int,
        startMs: Long = 0,
        autoRetry: Boolean = false,
        playWhenReady: Boolean = true,
    ) {
        val app = context.applicationContext
        val player = player(app)
        val effectiveCap = cap.coerceIn(1, ResolvedStreams.MAX_HEIGHT)
        if (currentVideo?.id != video.id) {
            triedSources.clear()
            retrying = false
        }
        if (!autoRetry && currentVideo?.id == video.id &&
            streams.clientUsed !in triedSources
        ) {
            // Play nuevo del mismo video (p. ej. reabrir Watch):
            // la escalera vuelve a estar disponible completa.
            triedSources.clear()
        }
        triedSources += streams.clientUsed
        val pick = streams.pick(effectiveCap)
            ?: run {
                errorMessage = "Este video no se pudo reproducir: " +
                    "sin formatos (vía ${streams.clientUsed})."
                AppLog.playback(
                    app, "play ${video.id} sin pick vía ${streams.clientUsed}",
                )
                return
            }
        val (videoFormat, audioFormat) = pick
        // Headers del cliente que resolvió: googlevideo ata la
        // URL a ese cliente; pedir con otro UA puede dar 403.
        val headers = streams.headers()
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(headers["User-Agent"])
            .setDefaultRequestProperties(
                headers.filterKeys { it != "User-Agent" }
            )
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)
        // Rangos cerrados de 1 MiB encadenados: sin esto ExoPlayer
        // pide Range abierto y googlevideo responde 403.
        val sourceFactory = ProgressiveMediaSource.Factory(
            DataSource.Factory { ChunkedHttpDataSource(httpFactory) }
        )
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
                        .setArtworkUri(Uri.parse(video.thumbUrl))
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
        currentWidth = videoFormat.width.takeIf { it > 0 }
        currentHeights = streams.heights()
        currentSource = streams.clientUsed
        lastStreams = streams
        lastCap = effectiveCap
        player.repeatMode = if (video.isShort) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }
        player.setPlaybackSpeed(playbackSpeed)
        player.setMediaSource(source, startMs.coerceAtLeast(0))
        player.prepare()
        player.playWhenReady = playWhenReady
        AppLog.playback(
            app,
            "play ${video.id} ${videoFormat.height}p " +
                "itag=${videoFormat.itag} (${videoFormat.mimeType}) " +
                "audio itag=${audioFormat?.itag} " +
                "(${audioFormat?.mimeType}) vía ${streams.clientUsed} " +
                "headers=${headers.keys} rangos=1MB cap=$effectiveCap " +
                "velocidad=$playbackSpeed desde=${startMs}ms",
        )
        // Segundo plano/PiP: servicio en primer plano con
        // notificación, si el ajuste lo permite.
        if (Prefs.backgroundPlayback || Prefs.pipAuto) {
            startService(app)
        }
    }

    fun startService(context: Context) {
        val app = context.applicationContext
        runCatching {
            ContextCompat.startForegroundService(
                app, Intent(app, PlaybackService::class.java)
            )
        }.onFailure {
            AppLog.log(app, "PlaybackService no arrancó: ${it.message}")
            AppLog.playback(
                app, "PlaybackService no arrancó: ${it.message}",
            )
        }
    }

    /**
     * Cambia a una altura exacta de las reales avc1 ≤1080 sin
     * perder posición, velocidad ni play/pausa. Si la altura no
     * está en los streams actuales (otro cliente la puede dar),
     * re-resuelve excluyendo nada y busca ahí; si ningún cliente
     * la da, error exacto y se sigue en la calidad actual.
     */
    fun setQuality(context: Context, height: Int) {
        val app = context.applicationContext
        val video = currentVideo ?: return
        if (currentHeight == height || qualityResolving) return
        val target = height.coerceIn(1, ResolvedStreams.MAX_HEIGHT)
        val resumeMs = positionMs()
        val wasPlaying = exo?.playWhenReady == true
        val streams = lastStreams
        if (streams != null && target in streams.heights()) {
            play(
                app, video, streams, target, resumeMs,
                playWhenReady = wasPlaying,
            )
            return
        }
        qualityResolving = true
        AppLog.playback(
            app,
            "calidad ${video.id} ${target}p no está vía " +
                "$currentSource alturas=$currentHeights: re-resolve",
        )
        CoroutineScope(Dispatchers.IO).launch {
            val fresh = runCatching {
                StreamResolver.resolve(
                    app, video.id, force = true, cap = target,
                )
            }
            withContext(Dispatchers.Main) {
                qualityResolving = false
                if (currentVideo?.id != video.id) return@withContext
                fresh.onSuccess { resolved ->
                    if (target in resolved.heights()) {
                        triedSources.clear()
                        play(
                            app, video, resolved, target, resumeMs,
                            playWhenReady = wasPlaying,
                        )
                    } else {
                        errorMessage = "La calidad ${target}p no " +
                            "está disponible para este video " +
                            "(alturas: ${resolved.heights()})."
                        AppLog.playback(
                            app,
                            "calidad ${video.id} ${target}p no " +
                                "disponible alturas=" +
                                "${resolved.heights()} vía " +
                                resolved.clientUsed,
                        )
                    }
                }.onFailure { e ->
                    errorMessage = "No se pudo cambiar a " +
                        "${target}p. ${e.message}"
                    AppLog.playback(
                        app,
                        "calidad ${video.id} ${target}p re-resolve " +
                            "falló: ${e.message}",
                    )
                }
            }
        }
    }

    /** Velocidad 0.25x–2x; se conserva entre videos/calidades. */
    fun setSpeed(speed: Float) {
        playbackSpeed = speed.coerceIn(0.25f, 2f)
        exo?.setPlaybackSpeed(playbackSpeed)
        appContext?.let {
            AppLog.playback(
                it, "player ${currentVideo?.id} velocidad=$playbackSpeed",
            )
        }
    }

    /** Aspect real del video para PiP (16:9 si aún no se sabe). */
    fun pipAspectRatio(): Rational {
        val w = currentWidth
        val h = currentHeight
        if (w == null || h == null || w <= 0 || h <= 0) {
            return Rational(16, 9)
        }
        // PiP exige aspect entre ~0.42 y ~2.39; fuera de eso el
        // sistema lanza IllegalArgumentException.
        val ratio = w.toFloat() / h.toFloat()
        return when {
            ratio > 2.39f -> Rational(239, 100)
            ratio < 0.42f -> Rational(42, 100)
            else -> Rational(w, h)
        }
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

    fun bufferedMs(): Long = exo?.bufferedPosition?.coerceAtLeast(0) ?: 0

    fun stopAndClear(context: Context) {
        exo?.stop()
        exo?.clearMediaItems()
        currentVideo = null
        currentHeight = null
        currentWidth = null
        currentHeights = emptyList()
        currentSource = null
        isPlaying = false
        isBuffering = false
        isInPip = false
        errorMessage = null
        lastStreams = null
        triedSources.clear()
        retrying = false
        runCatching {
            context.applicationContext.stopService(
                Intent(context.applicationContext, PlaybackService::class.java)
            )
        }
    }
}
