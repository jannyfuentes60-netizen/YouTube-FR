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
 * Las alturas salen de los formatos avc1 reales (los que el A07
 * decodifica por hardware), no de una lista inventada.
 */
data class ResolvedStreams(
    val videoId: String,
    val title: String? = null,
    val durationSec: Long = 0,
    val videoFormats: List<StreamFormat> = emptyList(),
    val audioFormats: List<StreamFormat> = emptyList(),
    val progressive: List<StreamFormat> = emptyList(),
    val clientUsed: String = "",
    val resolvedAtMs: Long = System.currentTimeMillis(),
) {
    /** Alturas reales disponibles (avc1 primero; si no hay, las que haya). */
    fun heights(): List<Int> {
        val avc = videoFormats.filter { it.isAvc1 }.map { it.height }
        val all = if (avc.isNotEmpty()) avc
        else videoFormats.map { it.height } + progressive.map { it.height }
        return all.filter { it > 0 }.distinct().sorted()
    }

    /**
     * Mejor video ≤ [cap] (avc1 preferido por hardware en gama baja)
     * + mejor audio mp4a (AAC, compatible con mux MP4); si no hay
     * adaptivo, progresivo. Devuelve (video, audio?) — audio null =
     * progresivo con sonido incluido.
     */
    fun pick(cap: Int): Pair<StreamFormat, StreamFormat?>? {
        val audio = bestAudio()
        val video = pickVideo(cap)
        if (video != null && audio != null) return video to audio
        val prog = progressive
            .filter { it.height in 1..cap }
            .maxByOrNull { it.height }
            ?: progressive.minByOrNull { it.height }
        if (prog != null) return prog to null
        if (video != null && audio != null) return video to audio
        return null
    }

    fun pickVideo(cap: Int): StreamFormat? {
        val avc = videoFormats.filter { it.isAvc1 && it.height > 0 }
        val pool = if (avc.isNotEmpty()) avc else videoFormats.filter { it.height > 0 }
        return pool.filter { it.height <= cap }.maxByOrNull { it.height }
            ?: pool.minByOrNull { it.height }
    }

    fun bestAudio(): StreamFormat? =
        audioFormats.filter { it.isMp4a }.maxByOrNull { it.bitrate }
            ?: audioFormats.maxByOrNull { it.bitrate }
}

/**
 * Resolve de streams. Causa raíz de la 0.1.0 Flutter (probada en
 * vivo 2026-12-17): VISIONOS/ANDROID_VR dan LOGIN_REQUIRED en
 * videos reales y casi no dan progresivo. La ruta que SÍ dio URL
 * directa sin cipher: IOS 20.11.6 anónimo y ANDROID 20.10.38
 * anónimo (adaptiveFormats avc1 hasta 1080p, mp4a/opus, Range 206).
 * Escalera: IOS anónimo → ANDROID anónimo → ANDROID con sesión →
 * IOS con sesión → ANDROID_VR → VISIONOS. Cada URL elegida se
 * prueba con Range antes de entregarla: nada de entregar un stream
 * que truena al primer byte.
 */
object StreamResolver {
    private const val KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val CACHE_MS = 3 * 60 * 60 * 1000L
    private val cache = ConcurrentHashMap<String, ResolvedStreams>()

    private data class Client(
        val name: String,
        val context: JSONObject,
        val userAgent: String,
        val clientNameHeader: String,
        val clientVersion: String,
    )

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

    fun cached(videoId: String): ResolvedStreams? {
        val hit = cache[videoId] ?: return null
        if (System.currentTimeMillis() - hit.resolvedAtMs > CACHE_MS) {
            cache.remove(videoId); return null
        }
        return hit
    }

    /** Resuelve (bloqueante: llamar en IO). Lanza con mensaje legible. */
    fun resolve(
        context: Context,
        videoId: String,
        force: Boolean = false,
    ): ResolvedStreams {
        if (!force) cached(videoId)?.let { return it }
        val hasSession = YouTubeSession.isConnected(context)
        // Con sesión, primero con sesión: en la red del teléfono
        // el anónimo puede caer en LOGIN_REQUIRED («confirma que
        // no eres un bot») aunque desde otra IP dé OK, y la
        // cuenta ya probó jalar en su equipo (feed/login). Sin
        // sesión, la ruta anónima probada en vivo. VR/VISIONOS
        // también con sesión antes que anónimos.
        val ladder = buildList {
            if (hasSession) {
                add(ANDROID to true)
                add(IOS to true)
            }
            add(IOS to false)
            add(ANDROID to false)
            if (hasSession) {
                add(VISIONOS to true)
                add(ANDROID_VR to true)
            }
            add(ANDROID_VR to false)
            add(VISIONOS to false)
        }
        val startedMs = System.currentTimeMillis()
        AppLog.playback(
            context,
            "resolve $videoId sesión=$hasSession force=$force",
        )
        val reasons = mutableListOf<String>()
        for ((client, auth) in ladder) {
            // Deadline total: la escalera completa no puede
            // colgar el reproductor minutos en 4G mala. Cada
            // cliente ya trae timeouts propios; esto corta la
            // suma y el error sale con lo que alcanzó a decir.
            if (System.currentTimeMillis() - startedMs > 45_000) {
                reasons += "timeout total 45 s"
                AppLog.playback(
                    context,
                    "resolve $videoId timeout total tras " +
                        "${System.currentTimeMillis() - startedMs}ms",
                )
                break
            }
            val tag = "${client.name}${if (auth) "+sesión" else ""}"
            val resolved = runCatching {
                fetchPlayer(context, videoId, client, auth)
            }.onFailure {
                reasons += "$tag: ${it.javaClass.simpleName} ${it.message}"
                AppLog.playback(
                    context,
                    "resolve $videoId $tag excepción: " +
                        "${it.javaClass.simpleName} ${it.message}",
                )
            }.getOrNull() ?: continue
            val (streams, reason) = resolved
            if (streams == null) {
                reasons += "$tag: $reason"
                AppLog.playback(
                    context, "resolve $videoId $tag sin streams: $reason",
                )
                continue
            }
            // Probe Range de lo que se va a reproducir (tope 1080 por
            // defecto de Prefs; el probe valida la URL, no la calidad).
            val pick = streams.pick(1080)
            if (pick == null) {
                reasons += "$tag: sin formatos reproducibles"
                AppLog.playback(
                    context,
                    "resolve $videoId $tag sin formatos reproducibles",
                )
                continue
            }
            val (video, audio) = pick
            val ua = client.userAgent
            val videoProbe = probeRange(video.url, ua)
            val audioProbe = audio?.let { probeRange(it.url, ua) }
            AppLog.playback(
                context,
                "resolve $videoId $tag pick video itag=${video.itag} " +
                    "${video.height}p sonda=${videoProbe.first}" +
                    (if (videoProbe.second.isNotEmpty()) {
                        " (${videoProbe.second})"
                    } else {
                        ""
                    }) +
                    " audio itag=${audio?.itag} sonda=${audioProbe?.first}" +
                    " alturas=${streams.heights()}",
            )
            val videoOk = videoProbe.first == 206 || videoProbe.first == 200
            val audioOk = audioProbe == null ||
                audioProbe.first == 206 || audioProbe.first == 200
            if (!videoOk || !audioOk) {
                reasons += "$tag: sonda Range video=${videoProbe.first} " +
                    "audio=${audioProbe?.first}"
                continue
            }
            AppLog.playback(
                context,
                "resolve $videoId OK vía $tag en " +
                    "${System.currentTimeMillis() - startedMs}ms",
            )
            cache[videoId] = streams
            return streams
        }
        // Error EXACTO en pantalla y en log: qué dijo cada
        // cliente, no un genérico. Si es LOGIN_REQUIRED en
        // todos (anónimo sin sesión), se ve y queda registrado.
        AppLog.playback(
            context,
            "resolve $videoId FALLÓ en " +
                "${System.currentTimeMillis() - startedMs}ms: " +
                reasons.distinct().joinToString(" · "),
        )
        error(
            "No se pudo obtener el stream. " +
                reasons.distinct().joinToString(" · ")
        )
    }

    /** Pre-resuelve en segundo plano (siguiente de Shorts/related). */
    fun prefetch(context: Context, videoId: String) {
        if (cached(videoId) != null) return
        runCatching { resolve(context, videoId) }
    }

    private fun fetchPlayer(
        context: Context,
        videoId: String,
        client: Client,
        auth: Boolean,
    ): Pair<ResolvedStreams?, String> {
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
                return null to "HTTP ${conn.responseCode}"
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
            return null to reason.ifBlank { "sin streamingData" }
        }
        fun formats(key: String): List<StreamFormat> {
            val arr = streaming.optJSONArray(key) ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    val direct = f.optString("url").takeIf { it.isNotBlank() }
                        ?: continue // cipher: no se puede usar sin descifrar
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
        val details = root.optJSONObject("videoDetails")
        val streams = ResolvedStreams(
            videoId = videoId,
            title = details?.optString("title")?.takeIf { it.isNotBlank() },
            durationSec = details?.optString("lengthSeconds")
                ?.toLongOrNull() ?: 0,
            videoFormats = adaptive.filter { it.isVideo },
            audioFormats = adaptive.filter { it.isAudio },
            progressive = formats("formats").filter { it.isVideo },
            clientUsed = client.name + if (auth) "+sesión" else "",
        )
        if (streams.pick(2160) == null) {
            val total = streaming.optJSONArray("adaptiveFormats")?.length() ?: 0
            return null to listOf(
                statusName,
                statusReason,
                "adaptivos directos=${adaptive.size}/$total",
            ).filter { it.isNotBlank() }.joinToString(": ")
        }
        return streams to ""
    }

    /**
     * Range bytes=0-65535 con el UA del cliente que resolvió:
     * devuelve (HTTP, detalle). 206/200 con bytes = URL viva.
     * El código exacto va al log de reproducción: un 403 aquí
     * dice otra cosa que un timeout.
     */
    internal fun probeRange(
        url: String,
        userAgent: String,
    ): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000; readTimeout = 8000
            setRequestProperty("User-Agent", userAgent)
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
    fun userAgentFor(streams: ResolvedStreams): String = when {
        streams.clientUsed.startsWith("IOS") -> IOS.userAgent
        streams.clientUsed.startsWith("ANDROID_VR") -> ANDROID_VR.userAgent
        streams.clientUsed.startsWith("VISIONOS") -> VISIONOS.userAgent
        else -> ANDROID.userAgent
    }
}
