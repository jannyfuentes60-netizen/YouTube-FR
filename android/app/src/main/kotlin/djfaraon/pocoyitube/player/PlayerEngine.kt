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
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.engine.StreamResolver
import io.flutter.plugin.common.EventChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var currentSource: String? = null
        private set
    var currentVideoItag: Int? = null
        private set
    var currentAudioItag: Int? = null
        private set

    /**
     * Último error EXACTO (resolve o ExoPlayer), persistente en el
     * estado: antes el error viajaba solo en el emit de
     * onPlayerError y el siguiente onEvents lo pisaba con null, así
     * que Watch/Shorts se quedaban sin el motivo. Se limpia al
     * reproducir algo nuevo.
     */
    var lastError: String? = null
        private set
    var backgroundEnabled: Boolean = true

    // Auto-reintento 403: clientes ya probados para el video
    // actual y parámetros para re-resolver sin que él pique nada.
    private val triedSources = mutableSetOf<String>()
    private var retrying = false
    private var lastLoop = false
    private var lastCap = 1080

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

            override fun onPlaybackStateChanged(playbackState: Int) {
                val name = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "$playbackState"
                }
                AppLog.playback(
                    context,
                    "player $currentVideoId estado=$name " +
                        "pos=${created.currentPosition}ms",
                )
            }

            override fun onPlayerError(error: PlaybackException) {
                // Error EXACTO en pantalla y en el log: código de
                // Media3 + causa raíz (HTTP 403, decoder, red...),
                // sin URLs completas.
                var cause: Throwable = error
                while (cause.cause != null && cause.cause !== cause) {
                    cause = cause.cause!!
                }
                val detail = "${error.errorCodeName} (${error.errorCode}): " +
                    "${cause.javaClass.simpleName} " +
                    cause.message.orEmpty()
                        .replace(Regex("https?://\\S+"), "<url>")
                AppLog.playback(
                    context,
                    "player $currentVideoId ERROR $detail " +
                        "vía $currentSource itags=" +
                        "$currentVideoItag/$currentAudioItag " +
                        "headers=UA+Origin+Referer rangos=1MB",
                )
                val httpCode = Regex("Response code: (\\d+)")
                    .find(detail)?.groupValues?.get(1)?.toIntOrNull()
                val videoId = currentVideoId
                if (videoId != null && !retrying &&
                    (httpCode != null ||
                        error.errorCode ==
                        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
                ) {
                    retrying = true
                    currentSource?.let { triedSources += it }
                    StreamResolver.invalidate(videoId)
                    val position = created.currentPosition
                    AppLog.playback(
                        context,
                        "player $videoId HTTP $httpCode: reintento " +
                            "automático siguiente cliente, excluidos=" +
                            "$triedSources pos=${position}ms",
                    )
                    CoroutineScope(Dispatchers.Main).launch {
                        try {
                            val resolved = StreamResolver.resolve(
                                context, videoId, lastCap,
                                force = true, exclude = triedSources.toSet(),
                            )
                            retrying = false
                            play(
                                context, resolved, currentTitle,
                                currentAuthor, currentThumbnail,
                                position, lastLoop,
                            )
                        } catch (e: Exception) {
                            retrying = false
                            lastError =
                                "Este video no se pudo reproducir. " +
                                    "$detail · Reintentos: ${e.message}"
                            AppLog.playback(
                                context,
                                "player $videoId reintentos agotados: " +
                                    "${e.message}",
                            )
                            emitState()
                        }
                    }
                    return
                }
                lastError = "Este video no se pudo reproducir. $detail"
                AppLog.logAction(context, "player ERROR: $detail")
                emitState()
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
        if (currentVideoId != resolved.videoId) triedSources.clear()
        triedSources += resolved.source
        lastLoop = loop
        lastCap = resolved.height ?: 1080
        currentVideoId = resolved.videoId
        currentTitle = title ?: resolved.title
        currentAuthor = author ?: resolved.author
        currentThumbnail = thumbnail
        currentHeight = resolved.height
        currentHeights = resolved.heights
        currentSource = resolved.source
        currentVideoItag = resolved.videoItag ?: resolved.progressiveItag
        currentAudioItag = resolved.audioItag
        lastError = null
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
        val sourceFactory = ProgressiveMediaSource.Factory(
            DataSource.Factory { ChunkedHttpDataSource(httpFactory) }
        )
        val metadata = MediaMetadata.Builder()
            .setTitle(currentTitle)
            .setArtist(currentAuthor)
            .setArtworkUri(thumbnail?.let { Uri.parse(it) })
            .build()
        // Ids DISTINTOS por fuente: con el mismo mediaId en video
        // y audio, MergingMediaSource puede quedarse con una sola
        // pista. El UA ya viene en resolved.headers: es el del
        // cliente que resolvió (googlevideo ata la URL a él).
        fun item(url: String, suffix: String, mime: String?): MediaItem =
            MediaItem.Builder()
                .setUri(url)
                .setMediaId(resolved.videoId + suffix)
                .apply {
                    mime?.substringBefore(';')?.trim()
                        ?.takeIf { it.isNotEmpty() }?.let { setMimeType(it) }
                }
                .setMediaMetadata(metadata)
                .build()
        val mediaSource = when {
            !resolved.videoUrl.isNullOrBlank() && !resolved.audioUrl.isNullOrBlank() ->
                MergingMediaSource(
                    sourceFactory.createMediaSource(
                        item(resolved.videoUrl, "-video", resolved.videoMime)
                    ),
                    sourceFactory.createMediaSource(
                        item(resolved.audioUrl, "-audio", resolved.audioMime)
                    ),
                )
            !resolved.progressiveUrl.isNullOrBlank() ->
                sourceFactory.createMediaSource(
                    item(resolved.progressiveUrl, "", resolved.progressiveMime)
                )
            !resolved.videoUrl.isNullOrBlank() ->
                sourceFactory.createMediaSource(
                    item(resolved.videoUrl, "-video", resolved.videoMime)
                )
            else -> {
                val message = "Stream sin URL reproducible " +
                    "(vía ${resolved.source})"
                lastError = message
                AppLog.playback(context, "play ${resolved.videoId} ERROR $message")
                throw IllegalStateException(message)
            }
        }
        exo.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exo.setMediaSource(mediaSource, startPositionMs)
        exo.prepare()
        exo.playWhenReady = true
        AppLog.playback(
            context,
            "play ${resolved.videoId} ${resolved.height}p " +
                "video itag=${resolved.videoItag ?: resolved.progressiveItag} " +
                "audio itag=${resolved.audioItag} vía ${resolved.source} " +
                "headers=${resolved.headers.keys} rangos=1MB " +
                "loop=$loop desde=${startPositionMs}ms",
        )
        if (backgroundEnabled) startService(context)
        emitState()
    }

    /**
     * Deja el error EXACTO de un resolve/play fallido en el estado
     * del reproductor (Watch y Shorts lo leen de ahí) y en el log
     * de reproducción. Sin esto, el fallo solo viajaba como
     * excepción del MethodChannel y la pantalla podía quedarse
     * con un genérico o sin nada.
     */
    fun reportError(
        context: Context,
        videoId: String,
        title: String?,
        author: String?,
        thumbnail: String?,
        message: String,
    ) {
        currentVideoId = videoId
        if (title != null) currentTitle = title
        if (author != null) currentAuthor = author
        if (thumbnail != null) currentThumbnail = thumbnail
        lastError = message
        AppLog.playback(context, "play $videoId ERROR $message")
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
        currentSource = null
        currentVideoItag = null
        currentAudioItag = null
        lastError = null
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
            "source" to currentSource,
            "videoItag" to currentVideoItag,
            "audioItag" to currentAudioItag,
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
            "error" to (error ?: lastError),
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

/**
 * Causa confirmada en vivo 2026-12-17 (0.3.0, 403 en el A07):
 * googlevideo rechaza Range abierto (bytes=0-) y sin Range con
 * 403; Range cerrado acotado da 206. La sonda del resolver usa
 * rango cerrado y pasaba, pero ExoPlayer pide abierto y recibía
 * 403. Igual que PocoyiTUBE Music: cada lectura larga se parte
 * en rangos cerrados de 1 MB y se encadenan sin que el extractor
 * note el corte. Headers UA+Origin+Referer del cliente que
 * resolvió van en el factory delegado.
 */
@OptIn(UnstableApi::class)
private class ChunkedHttpDataSource(
    private val httpFactory: DefaultHttpDataSource.Factory,
) : DataSource {
    private var delegate: HttpDataSource? = null
    private var originalSpec: DataSpec? = null
    private var openedUri: android.net.Uri? = null
    private var chunked = false
    private var specRemaining = C.LENGTH_UNSET.toLong()
    private var specOffset = 0L
    private var chunkRemaining = 0L
    private var chunkRead = 0L
    private val pendingListeners = mutableListOf<TransferListener>()

    private fun openChunk(): Long {
        val spec = originalSpec ?: return C.LENGTH_UNSET.toLong()
        val chunkLength = when {
            !chunked -> specRemaining
            specRemaining == C.LENGTH_UNSET.toLong() -> CHUNK_BYTES
            else -> minOf(CHUNK_BYTES, specRemaining)
        }
        val subSpec = DataSpec.Builder()
            .setUri(spec.uri)
            .setHttpRequestHeaders(spec.httpRequestHeaders)
            .setPosition(spec.position + specOffset)
            .setLength(chunkLength)
            .setKey(spec.key)
            .setFlags(spec.flags)
            .setCustomData(spec.customData)
            .build()
        val created = httpFactory.createDataSource()
        pendingListeners.forEach { created.addTransferListener(it) }
        delegate = created
        val result = try {
            created.open(subSpec)
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (specOffset > 0 && e.responseCode == 416) {
                chunkRemaining = 0L
                return 0L
            }
            throw e
        }
        chunkRead = 0L
        chunkRemaining = when {
            result != C.LENGTH_UNSET.toLong() -> result
            chunkLength != C.LENGTH_UNSET.toLong() -> chunkLength
            else -> Long.MAX_VALUE
        }
        return result
    }

    override fun open(dataSpec: DataSpec): Long {
        originalSpec = dataSpec
        openedUri = dataSpec.uri
        specOffset = 0L
        specRemaining = dataSpec.length
        val host = dataSpec.uri.host.orEmpty()
        chunked = host.endsWith("googlevideo.com") &&
            (dataSpec.length == C.LENGTH_UNSET.toLong() ||
                dataSpec.length > CHUNK_BYTES)
        val result = openChunk()
        if (!chunked) return result
        if (dataSpec.length != C.LENGTH_UNSET.toLong()) return dataSpec.length
        val contentRange = delegate?.responseHeaders
            ?.entries?.firstOrNull { it.key.equals("Content-Range", true) }
            ?.value?.firstOrNull()
        val total = contentRange?.substringAfterLast('/')?.toLongOrNull()
        return if (total != null && total > dataSpec.position) {
            total - dataSpec.position
        } else {
            C.LENGTH_UNSET.toLong()
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        while (true) {
            if (chunkRemaining <= 0L) {
                if (specRemaining == 0L) return C.RESULT_END_OF_INPUT
                specOffset += chunkRead
                if (specRemaining != C.LENGTH_UNSET.toLong()) {
                    specRemaining -= chunkRead
                    if (specRemaining <= 0L) return C.RESULT_END_OF_INPUT
                }
                runCatching { delegate?.close() }
                delegate = null
                if (openChunk() == 0L) return C.RESULT_END_OF_INPUT
                continue
            }
            val toRead = minOf(length.toLong(), chunkRemaining)
                .coerceAtLeast(1L).toInt()
            val n = delegate?.read(buffer, offset, toRead) ?: -1
            if (n == C.RESULT_END_OF_INPUT) {
                chunkRemaining = 0L
                continue
            }
            if (n > 0) {
                chunkRemaining -= n
                chunkRead += n
            }
            return n
        }
    }

    override fun getUri(): android.net.Uri? = openedUri

    override fun getResponseHeaders(): Map<String, List<String>> =
        delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        delegate?.close()
        delegate = null
        openedUri = null
        originalSpec = null
    }

    override fun addTransferListener(transferListener: TransferListener) {
        pendingListeners += transferListener
        delegate?.addTransferListener(transferListener)
    }

    companion object {
        private const val CHUNK_BYTES = 1024L * 1024L
    }
}
