package djfaraon.pocoyitube.player

import android.content.Context
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.session.YouTubeSession
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** Un formato de stream con URL directa (sin cipher). */
data class StreamFormat(
    val itag: Int,
    val url: String,
    val mimeType: String,
    val height: Int = 0,
    val width: Int = 0,
    val bitrate: Long = 0,
    val contentLength: Long = 0,
    val fps: Int = 0,
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")
    val isAudio: Boolean get() = mimeType.startsWith("audio/")
    val isAvc1: Boolean get() = mimeType.contains("avc1")
    val isMp4a: Boolean get() = mimeType.contains("mp4a")
    val isOpus: Boolean get() = mimeType.contains("opus")
}

/**
 * Streams resueltos de un video: adaptivos (video+audio separados,
 * se unen con MergingMediaSource) y progresivos de respaldo.
 * Las alturas salen de los formatos avc1 reales ≤1080 (los que el
 * A07 decodifica por hardware), no de una lista inventada.
 */
data class ResolvedStreams(
    val videoId: String,
    val title: String? = null,
    val author: String? = null,
    val durationSec: Long = 0,
    val videoFormats: List<StreamFormat> = emptyList(),
    val audioFormats: List<StreamFormat> = emptyList(),
    val progressive: List<StreamFormat> = emptyList(),
    val clientUsed: String = "",
    val userAgent: String = "",
    val resolvedAtMs: Long = System.currentTimeMillis(),
) {
    /**
     * Headers con los que se piden los bytes a googlevideo: UA del
     * cliente que resolvió (la URL va atada a ese cliente) +
     * Origin + Referer. Igual que la Flutter 0.3.1/0.4.0 que ya
     * reproduce en el A07. Nunca cookies: los bytes van anónimos.
     */
    fun headers(): Map<String, String> = mapOf(
        "User-Agent" to userAgent.ifBlank {
            StreamResolver.userAgentFor(this)
        },
        "Origin" to "https://www.youtube.com",
        "Referer" to "https://www.youtube.com/",
    )

    /** Alturas reales disponibles: avc1 ≤1080 primero. */
    fun heights(): List<Int> {
        val avc = videoFormats.filter { it.isAvc1 }.map { it.height }
        val pool = if (avc.isNotEmpty()) avc
        else videoFormats.map { it.height } + progressive.map { it.height }
        val capped = pool.filter { it in 1..MAX_HEIGHT }
        return (if (capped.isNotEmpty()) capped else pool.filter { it > 0 })
            .distinct().sorted()
    }

    /**
     * Mejor video avc1 ≤ [cap] (cap acotado a 1080: es lo que el
     * hardware gama baja decodifica y lo probado en la Flutter)
     * + mejor audio mp4a (AAC, compatible con mux MP4); si no hay
     * adaptivo completo, progresivo. Devuelve (video, audio?) —
     * audio null = progresivo con sonido incluido.
     */
    fun pick(cap: Int): Pair<StreamFormat, StreamFormat?>? {
        val effectiveCap = cap.coerceIn(1, MAX_HEIGHT)
        val audio = bestAudio()
        val video = pickVideo(effectiveCap)
        if (video != null && audio != null) return video to audio
        val prog = bestProgressive(effectiveCap)
        if (prog != null) return prog to null
        return null
    }

    fun pickVideo(cap: Int): StreamFormat? {
        val effectiveCap = cap.coerceIn(1, MAX_HEIGHT)
        val avc = videoFormats.filter { it.isAvc1 && it.height > 0 }
        val pool = if (avc.isNotEmpty()) avc
        else videoFormats.filter { it.height > 0 }
        // Nunca por encima de 1080 aunque el cap pida más («la
        // mejor» en Ajustes manda 2160): si todo el pool supera
        // 1080 se devuelve null y pick() cae a progresivo.
        val within = pool.filter { it.height <= MAX_HEIGHT }
        if (within.isEmpty()) return null
        return within.filter { it.height <= effectiveCap }
            .maxByOrNull { it.height }
            ?: within.minByOrNull { it.height }
    }

    fun bestProgressive(cap: Int): StreamFormat? {
        val effectiveCap = cap.coerceIn(1, MAX_HEIGHT)
        val within = progressive.filter { it.height in 1..MAX_HEIGHT }
        return within.filter { it.height <= effectiveCap }
            .maxByOrNull { it.height }
            ?: within.minByOrNull { it.height }
    }

    fun bestAudio(): StreamFormat? =
        audioFormats.filter { it.isMp4a }.maxByOrNull { it.bitrate }
            ?: audioFormats.maxByOrNull { it.bitrate }

    companion object {
        const val MAX_HEIGHT = 1080
    }
}

/**
 * Resolve de streams, calcado de la Flutter 0.3.1/0.4.0 que ya
 * reproduce en el Galaxy A07 (probado en vivo 2026-12-17 y de
 * nuevo desde la VM 2026-12-18):
 *
 *   IOS anónimo → ANDROID anónimo → ANDROID con sesión →
 *   IOS con sesión → ANDROID_VR → VISIONOS
 *
 * (los pasos con sesión se saltan sin login; VR/VISIONOS dan
 * LOGIN_REQUIRED anónimos en videos reales, quedan de último
 * recurso). URL directa sin cipher, avc1 ≤1080 + mp4a, y cada
 * pick se prueba con sonda Range cerrada bytes=0-65535 con
 * UA+Origin+Referer del cliente que resolvió antes de entregarlo.
 * Si ExoPlayer truena con error HTTP, PlayerEngine invalida la
 * caché y re-resuelve excluyendo el cliente que falló: la
 * escalera sigue con el siguiente, no repite el mismo.
 */
object StreamResolver {
    private const val KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val CACHE_MS = 3 * 60 * 60 * 1000L
    private const val DEADLINE_MS = 45_000L

    private data class Cached(
        val streams: ResolvedStreams,
        val probedVideoItag: Int,
        val probedAudioItag: Int?,
    )

    private val cache = ConcurrentHashMap<String, Cached>()

    private data class Client(
        val name: String,
        val context: JSONObject,
        val userAgent: String,
        val clientNameHeader: String,
        val clientVersion: String,
    ) {
        fun tag(auth: Boolean): String =
            name + if (auth) "+sesión" else ""
    }

    private fun clientJson(vararg pairs: Pair<String, Any>): JSONObject =
        JSONObject().apply { pairs.forEach { put(it.first, it.second) } }

    private val IOS = Client(
        name = "IOS",
        context = clientJson(
            "clientName" to "IOS", "clientVersion" to "20.11.6",
            "deviceMake" to "Apple", "deviceModel" to "iPhone16,2",
            "osName" to "iOS", "osVersion" to "18.3.2.22D82",
            "hl" to "es", "gl" to "MX",
        ),
        userAgent = "com.google.ios.youtube/20.11.6 " +
            "(iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X; es_MX)",
        clientNameHeader = "5", clientVersion = "20.11.6",
    )
    private val ANDROID = Client(
        name = "ANDROID",
        context = clientJson(
            "clientName" to "ANDROID", "clientVersion" to "20.10.38",
            "osName" to "Android", "osVersion" to "14",
            "androidSdkVersion" to 34, "hl" to "es", "gl" to "MX",
        ),
        userAgent = "com.google.android.youtube/20.10.38 " +
            "(Linux; U; Android 14) gzip",
        clientNameHeader = "3", clientVersion = "20.10.38",
    )
    private val ANDROID_VR = Client(
        name = "ANDROID_VR",
        context = clientJson(
            "clientName" to "ANDROID_VR", "clientVersion" to "1.65.10",
            "deviceMake" to "Oculus", "deviceModel" to "Quest 3",
            "osName" to "Android", "osVersion" to "12L",
            "androidSdkVersion" to 32, "hl" to "es", "gl" to "MX",
        ),
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 " +
            "(Linux; U; Android 12L; Quest 3) gzip",
        clientNameHeader = "28", clientVersion = "1.65.10",
    )
    private val VISIONOS = Client(
        name = "VISIONOS",
        context = clientJson(
            "clientName" to "VISIONOS", "clientVersion" to "1.02",
            "deviceMake" to "Apple", "deviceModel" to "RealityDevice17,1",
            "osName" to "visionOS", "osVersion" to "26.5.23O471",
            "hl" to "es", "gl" to "MX",
        ),
        userAgent = "Mozilla/5.0 (Apple Vision Pro; U; CPU visionOS 26_5 " +
            "like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) " +
            "Version/26.5 Safari/605.1.15",
        clientNameHeader = "101", clientVersion = "1.02",
    )

    /**
     * Orden EXACTO de la escalera probada. Puro y testeable: los
     * tags son los que viajan en clientUsed/exclude.
     */
    internal fun ladderTags(
        hasSession: Boolean,
        exclude: Set<String> = emptySet(),
    ): List<String> = buildList {
        add(IOS.tag(false))
        add(ANDROID.tag(false))
        if (hasSession) {
            add(ANDROID.tag(true))
            add(IOS.tag(true))
        }
        add(ANDROID_VR.tag(false))
        add(VISIONOS.tag(false))
    }.filter { it !in exclude }

    private fun ladder(
        hasSession: Boolean,
        exclude: Set<String>,
    ): List<Pair<Client, Boolean>> {
        val byTag = listOf(
            IOS to false, ANDROID to false,
            ANDROID to true, IOS to true,
            ANDROID_VR to false, VISIONOS to false,
        ).associateBy { (client, auth) -> client.tag(auth) }
        return ladderTags(hasSession, exclude).mapNotNull { byTag[it] }
    }

    fun cached(videoId: String): ResolvedStreams? {
        val hit = cache[videoId] ?: return null
        if (System.currentTimeMillis() - hit.streams.resolvedAtMs >
            CACHE_MS
        ) {
            cache.remove(videoId); return null
        }
        return hit.streams
    }

    /** Invalida la caché de un video (error HTTP de ExoPlayer). */
    fun invalidate(videoId: String) {
        cache.remove(videoId)
    }

    /**
     * Resuelve (bloqueante: llamar en IO). [cap] acota la sonda al
     * pick que de verdad se va a reproducir; [exclude] salta los
     * clientes que ya fallaron en reproducción (reintento
     * siguiente-cliente). Lanza con el motivo exacto por cliente.
     */
    fun resolve(
        context: Context,
        videoId: String,
        force: Boolean = false,
        cap: Int = ResolvedStreams.MAX_HEIGHT,
        exclude: Set<String> = emptySet(),
    ): ResolvedStreams {
        val effectiveCap = cap.coerceIn(1, ResolvedStreams.MAX_HEIGHT)
        val startedMs = System.currentTimeMillis()
        if (!force && exclude.isEmpty()) {
            cached(videoId)?.let { streams ->
                val pick = streams.pick(effectiveCap)
                if (pick != null) {
                    val (video, audio) = pick
                    val hit = cache[videoId]
                    // Mismo pick ya sondeado: directo (Shorts
                    // precarga y el play no paga otra sonda).
                    // Pick distinto por cap/calidad: se sondea
                    // ese antes de entregar, igual que Flutter.
                    if (hit != null &&
                        video.itag == hit.probedVideoItag &&
                        audio?.itag == hit.probedAudioItag
                    ) {
                        AppLog.playback(
                            context,
                            "resolve $videoId caché vía " +
                                "${streams.clientUsed} video " +
                                "itag=${video.itag} ${video.height}p " +
                                "audio itag=${audio?.itag} " +
                                "cap=$effectiveCap",
                        )
                        return streams
                    }
                    val headers = streams.headers()
                    val videoProbe = probeRange(video.url, headers)
                    val audioProbe = audio?.let {
                        probeRange(it.url, headers)
                    }
                    AppLog.playback(
                        context,
                        "resolve $videoId caché vía " +
                            "${streams.clientUsed} pick nuevo " +
                            "cap=$effectiveCap video itag=${video.itag} " +
                            "${video.height}p sonda=${videoProbe.first} " +
                            "audio itag=${audio?.itag} " +
                            "sonda=${audioProbe?.first}",
                    )
                    if (probeOk(videoProbe) &&
                        (audioProbe == null || probeOk(audioProbe))
                    ) {
                        cache[videoId] = Cached(
                            streams, video.itag, audio?.itag,
                        )
                        return streams
                    }
                    cache.remove(videoId)
                }
            }
        }
        val hasSession = YouTubeSession.isConnected(context)
        AppLog.playback(
            context,
            "resolve $videoId sesión=$hasSession cap=$effectiveCap " +
                "force=$force excluidos=$exclude",
        )
        val reasons = mutableListOf<String>()
        for ((client, auth) in ladder(hasSession, exclude)) {
            // Deadline total: la escalera completa no puede colgar
            // el reproductor minutos en 4G mala.
            if (System.currentTimeMillis() - startedMs > DEADLINE_MS) {
                reasons += "timeout total ${DEADLINE_MS / 1000} s"
                AppLog.playback(
                    context,
                    "resolve $videoId timeout total tras " +
                        "${System.currentTimeMillis() - startedMs}ms",
                )
                break
            }
            val tag = client.tag(auth)
            val fetched = runCatching {
                fetchPlayer(context, videoId, client, auth)
            }.onFailure {
                reasons += "$tag: ${it.javaClass.simpleName} ${it.message}"
                AppLog.playback(
                    context,
                    "resolve $videoId $tag excepción: " +
                        "${it.javaClass.simpleName} ${it.message}",
                )
            }.getOrNull() ?: continue
            val streams = fetched.streams
            if (streams == null) {
                reasons += "$tag: ${fetched.reason}"
                AppLog.playback(
                    context,
                    "resolve $videoId $tag ${fetched.detail} " +
                        "sin streams: ${fetched.reason}",
                )
                continue
            }
            val pick = streams.pick(effectiveCap)
            if (pick == null) {
                reasons += "$tag: sin formatos reproducibles " +
                    "(${fetched.detail})"
                AppLog.playback(
                    context,
                    "resolve $videoId $tag ${fetched.detail} " +
                        "sin formatos reproducibles",
                )
                continue
            }
            val (video, audio) = pick
            val headers = streams.headers()
            val videoProbe = probeRange(video.url, headers)
            val audioProbe = audio?.let { probeRange(it.url, headers) }
            AppLog.playback(
                context,
                "resolve $videoId $tag ${fetched.detail} " +
                    "pick video itag=${video.itag} ${video.height}p " +
                    "sonda=${videoProbe.first}" +
                    (if (videoProbe.second.isNotEmpty()) {
                        " (${videoProbe.second})"
                    } else {
                        ""
                    }) +
                    " audio itag=${audio?.itag} " +
                    "sonda=${audioProbe?.first}" +
                    (if (!audioProbe?.second.isNullOrEmpty()) {
                        " (${audioProbe?.second})"
                    } else {
                        ""
                    }) +
                    " alturas=${streams.heights()}",
            )
            if (!probeOk(videoProbe) ||
                (audioProbe != null && !probeOk(audioProbe))
            ) {
                reasons += "$tag: sonda Range video=${videoProbe.first} " +
                    "audio=${audioProbe?.first}"
                continue
            }
            AppLog.playback(
                context,
                "resolve $videoId OK vía $tag en " +
                    "${System.currentTimeMillis() - startedMs}ms",
            )
            cache[videoId] = Cached(streams, video.itag, audio?.itag)
            return streams
        }
        // Error EXACTO en pantalla y en log: qué dijo cada cliente,
        // no un genérico. Si es LOGIN_REQUIRED en todos, se ve.
        val exact = reasons.distinct().joinToString(" · ")
            .ifBlank { "escalera vacía (excluidos=$exclude)" }
        AppLog.playback(
            context,
            "resolve $videoId FALLÓ en " +
                "${System.currentTimeMillis() - startedMs}ms: $exact",
        )
        error("No se pudo obtener el stream. $exact")
    }

    /** Pre-resuelve en segundo plano (siguiente de Shorts/related). */
    fun prefetch(context: Context, videoId: String) {
        if (cached(videoId) != null) return
        runCatching { resolve(context, videoId) }
    }

    private data class Fetched(
        val streams: ResolvedStreams?,
        val reason: String,
        val detail: String,
    )

    private fun fetchPlayer(
        context: Context,
        videoId: String,
        client: Client,
        auth: Boolean,
    ): Fetched {
        val body = JSONObject().apply {
            put("context", JSONObject().put("client", client.context))
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            put("playbackContext", JSONObject().apply {
                put("contentPlaybackContext", JSONObject().apply {
                    put("html5Preference", "HTML5_PREF_WANTS")
                })
            })
        }
        val url = URL(
            "https://www.youtube.com/youtubei/v1/player" +
                "?key=$KEY&prettyPrint=false"
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000; readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", client.userAgent)
            setRequestProperty("X-YouTube-Client-Name", client.clientNameHeader)
            setRequestProperty("X-YouTube-Client-Version", client.clientVersion)
            setRequestProperty("Origin", "https://www.youtube.com")
        }
        if (auth) YouTubeSession.applyAuth(context, conn)
        val root = try {
            conn.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }
            if (conn.responseCode !in 200..299) {
                return Fetched(
                    null,
                    "HTTP ${conn.responseCode}",
                    "status=HTTP${conn.responseCode}",
                )
            }
            JSONObject(
                conn.inputStream.bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            )
        } finally {
            conn.disconnect()
        }
        val status = root.optJSONObject("playabilityStatus")
        val statusName = status?.optString("status").orEmpty()
        val statusReason = status?.optString("reason")
            ?.takeIf { it.isNotBlank() }.orEmpty()
        val streaming = root.optJSONObject("streamingData")
        if (streaming == null) {
            val reason = listOf(statusName, statusReason)
                .filter { it.isNotBlank() }.joinToString(": ")
            return Fetched(
                null,
                reason.ifBlank { "sin streamingData" },
                "status=${statusName.ifBlank { "?" }}",
            )
        }
        fun formats(key: String): List<StreamFormat> {
            val arr = streaming.optJSONArray(key) ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    // Solo URL directa: cipher/signatureCipher se
                    // descarta (sin descifrar no reproduce).
                    val direct = f.optString("url").takeIf { it.isNotBlank() }
                        ?: continue
                    add(
                        StreamFormat(
                            itag = f.optInt("itag"),
                            url = direct,
                            mimeType = f.optString("mimeType"),
                            height = f.optInt("height"),
                            width = f.optInt("width"),
                            bitrate = f.optLong("bitrate"),
                            contentLength = f.optString("contentLength")
                                .toLongOrNull() ?: f.optLong("contentLength"),
                            fps = f.optInt("fps"),
                        )
                    )
                }
            }
        }
        val adaptive = formats("adaptiveFormats")
        val progressive = formats("formats").filter { it.isVideo }
        val totalAdaptive =
            streaming.optJSONArray("adaptiveFormats")?.length() ?: 0
        val detail = "status=${statusName.ifBlank { "?" }} " +
            "adaptivos directos=${adaptive.size}/$totalAdaptive " +
            "progresivos directos=${progressive.size}"
        val details = root.optJSONObject("videoDetails")
        val streams = ResolvedStreams(
            videoId = videoId,
            title = details?.optString("title")?.takeIf { it.isNotBlank() },
            author = details?.optString("author")
                ?.takeIf { it.isNotBlank() },
            durationSec = details?.optString("lengthSeconds")
                ?.toLongOrNull() ?: 0,
            videoFormats = adaptive.filter { it.isVideo },
            audioFormats = adaptive.filter { it.isAudio },
            progressive = progressive,
            clientUsed = client.tag(auth),
            userAgent = client.userAgent,
        )
        if (streams.pick(ResolvedStreams.MAX_HEIGHT) == null) {
            val reason = listOf(
                statusName,
                statusReason,
                "adaptivos directos=${adaptive.size}/$totalAdaptive",
            ).filter { it.isNotBlank() }.joinToString(": ")
            return Fetched(null, reason, detail)
        }
        return Fetched(streams, "", detail)
    }

    internal fun probeOk(probe: Pair<Int, String>): Boolean =
        (probe.first == 206 || probe.first == 200) &&
            probe.second != "sin bytes"

    /**
     * Sonda Range cerrada bytes=0-65535 con UA+Origin+Referer del
     * cliente que resolvió: devuelve (HTTP, detalle). 206/200 con
     * bytes = URL viva; 200 sin bytes NO cuenta como buena.
     */
    internal fun probeRange(
        url: String,
        headers: Map<String, String>,
    ): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000; readTimeout = 8000
            headers.forEach { (name, value) ->
                setRequestProperty(name, value)
            }
            setRequestProperty("Range", "bytes=0-65535")
        }
        return try {
            val code = conn.responseCode
            if (code != 206 && code != 200) {
                code to conn.responseMessage.orEmpty()
            } else {
                val read = conn.inputStream.use {
                    it.read(ByteArray(8192))
                }
                if (read > 0) code to "" else code to "sin bytes"
            }
        } catch (e: Exception) {
            0 to "${e.javaClass.simpleName} ${e.message.orEmpty()}"
        } finally {
            conn.disconnect()
        }
    }

    /** UA con el que se resolvió, para que ExoPlayer pida igual. */
    fun userAgentFor(streams: ResolvedStreams): String =
        streams.userAgent.ifBlank {
            when {
                streams.clientUsed.startsWith("IOS") -> IOS.userAgent
                streams.clientUsed.startsWith("ANDROID_VR") ->
                    ANDROID_VR.userAgent
                streams.clientUsed.startsWith("VISIONOS") ->
                    VISIONOS.userAgent
                else -> ANDROID.userAgent
            }
        }
}
