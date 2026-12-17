package djfaraon.pocoyitube.engine

import android.content.Context
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.session.YouTubeSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolve de streams de VIDEO sin anuncios (cliente propio).
 *
 * Causa raíz de la 0.1.0 (probada en vivo 2026-12-17): InnerTubeX
 * wantVideo + rotación VISIONOS→ANDROID_VR daba LOGIN_REQUIRED en
 * videos reales y casi nunca progresivo. La ruta que SÍ da URL
 * directa sin cipher es la escalera de clientes InnerTube de la
 * app Kotlin nativa, portada tal cual:
 *
 *   IOS anónimo → ANDROID anónimo → ANDROID con sesión →
 *   IOS con sesión → ANDROID_VR → VISIONOS
 *
 * (los pasos con sesión se saltan si no hay login). Cada cliente
 * devuelve adaptiveFormats con URL directa: se descarta todo lo
 * que traiga cipher/signatureCipher, se elige avc1 ≤ cap (1080
 * por defecto; el A07 lo decodifica por hardware) + mejor mp4a,
 * y ExoPlayer los fusiona con MergingMediaSource. El progresivo
 * queda de respaldo (y de archivo descargable). Antes de
 * entregar, video y audio se prueban con Range bytes=0-65535 y
 * el UA del cliente que resolvió; si la sonda falla, la escalera
 * sigue. Si todo falla, el error dice EXACTO qué respondió cada
 * cliente (p. ej. «IOS: LOGIN_REQUIRED · ANDROID: …»), nunca un
 * genérico, y queda en Descargas/PocoyiTUBE/pocoyitube-playback.log.
 */
object StreamResolver {

    data class Resolved(
        val videoId: String,
        val videoUrl: String?,
        val audioUrl: String?,
        val progressiveUrl: String?,
        val headers: Map<String, String>,
        val height: Int?,
        val heights: List<Int>,
        val source: String,
        val title: String? = null,
        val author: String? = null,
        val durationSeconds: Long? = null,
        val videoItag: Int? = null,
        val audioItag: Int? = null,
        val progressiveItag: Int? = null,
        val videoMime: String? = null,
        val audioMime: String? = null,
        val progressiveMime: String? = null,
    ) {
        fun toMap(): Map<String, Any?> = mapOf(
            "videoId" to videoId,
            "videoUrl" to videoUrl,
            "audioUrl" to audioUrl,
            "progressiveUrl" to progressiveUrl,
            "headers" to headers,
            "height" to height,
            "heights" to heights,
            "source" to source,
            "title" to title,
            "author" to author,
            "durationSeconds" to durationSeconds,
            "videoItag" to videoItag,
            "audioItag" to audioItag,
            "progressiveItag" to progressiveItag,
        )
    }

    /** Un formato con URL directa (sin cipher). */
    private data class StreamFormat(
        val itag: Int,
        val url: String,
        val mimeType: String,
        val height: Int = 0,
        val bitrate: Long = 0,
    ) {
        val isVideo: Boolean get() = mimeType.startsWith("video/")
        val isAudio: Boolean get() = mimeType.startsWith("audio/")
        val isAvc1: Boolean get() = mimeType.contains("avc1")
        val isMp4a: Boolean get() = mimeType.contains("mp4a")
    }

    private data class Streams(
        val videoId: String,
        val title: String?,
        val author: String?,
        val durationSec: Long,
        val videoFormats: List<StreamFormat>,
        val audioFormats: List<StreamFormat>,
        val progressive: List<StreamFormat>,
        val clientUsed: String,
        val userAgent: String,
    ) {
        /** Alturas reales avc1 ≤1080 (las que el equipo reproduce). */
        fun heights(): List<Int> {
            val avc = videoFormats.filter { it.isAvc1 }.map { it.height }
            val pool = if (avc.isNotEmpty()) avc
            else videoFormats.map { it.height } + progressive.map { it.height }
            val capped = pool.filter { it in 1..1080 }
            return (if (capped.isNotEmpty()) capped else pool.filter { it > 0 })
                .distinct().sorted()
        }

        /**
         * Mejor video avc1 ≤ [cap] + mejor audio mp4a; si no hay
         * adaptivo completo, progresivo. Audio null = progresivo
         * con sonido incluido.
         */
        fun pick(cap: Int): Pair<StreamFormat, StreamFormat?>? {
            val audio = audioFormats.filter { it.isMp4a }
                .maxByOrNull { it.bitrate }
                ?: audioFormats.maxByOrNull { it.bitrate }
            val avc = videoFormats.filter { it.isAvc1 && it.height > 0 }
            val pool = if (avc.isNotEmpty()) avc
            else videoFormats.filter { it.height > 0 }
            val video = pool.filter { it.height <= cap }
                .maxByOrNull { it.height }
                ?: pool.minByOrNull { it.height }
            if (video != null && audio != null) return video to audio
            val prog = bestProgressive(cap)
            if (prog != null) return prog to null
            return null
        }

        fun bestProgressive(cap: Int): StreamFormat? =
            progressive.filter { it.height in 1..cap }
                .maxByOrNull { it.height }
                ?: progressive.minByOrNull { it.height }
    }

    private const val KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val CACHE_MS = 3 * 60 * 60 * 1000L
    private const val DEADLINE_MS = 45_000L

    private data class Cached(
        val streams: Streams,
        val probedVideoItag: Int,
        val probedAudioItag: Int?,
        val atMs: Long,
    )

    private val cache = ConcurrentHashMap<String, Cached>()
    @Volatile private var prewarmLogged = false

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

    /**
     * Ya no hay InnerTubeX que precalentar: la escalera es HTTP
     * directo. Queda el método porque MainActivity lo llama al
     * arrancar; deja una línea en el log de reproducción para que
     * se vea qué build/resolver está corriendo.
     */
    suspend fun prewarm(context: Context) {
        if (prewarmLogged) return
        prewarmLogged = true
        AppLog.playback(
            context,
            "resolver listo: escalera IOS→ANDROID→ANDROID+sesión→" +
                "IOS+sesión→ANDROID_VR→VISIONOS (sin InnerTubeX)",
        )
    }

    /**
     * Resuelve [videoId] con altura máxima [maxHeight] (cap de
     * Ajustes; 1080 si es «auto»). Lanza IllegalStateException con
     * el motivo exacto de cada cliente si la escalera completa
     * falla. Corre en IO; el llamador puede estar en Main.
     */
    suspend fun resolve(
        context: Context,
        videoId: String,
        maxHeight: Int = 1080,
        force: Boolean = false,
        exclude: Set<String> = emptySet(),
    ): Resolved = withContext(Dispatchers.IO) {
        resolveBlocking(
            context, videoId, maxHeight.coerceIn(144, 1080), force, exclude,
        )
    }

    /** Invalida la caché de un video (403 de ExoPlayer). */
    fun invalidate(videoId: String) {
        cache.remove(videoId)
    }

    private fun resolveBlocking(
        context: Context,
        videoId: String,
        cap: Int,
        force: Boolean,
        exclude: Set<String> = emptySet(),
    ): Resolved {
        val startedMs = System.currentTimeMillis()
        if (!force && exclude.isEmpty()) {
            cache[videoId]?.let { hit ->
                if (System.currentTimeMillis() - hit.atMs > CACHE_MS) {
                    cache.remove(videoId)
                } else {
                    val pick = hit.streams.pick(cap)
                    if (pick != null) {
                        val (video, audio) = pick
                        // Mismo pick ya sondeado: entregar directo
                        // (Shorts precarga con resolve y luego play
                        // no debe pagar otra sonda). Pick distinto
                        // por cap: sondear ese antes de entregar.
                        if (video.itag == hit.probedVideoItag &&
                            audio?.itag == hit.probedAudioItag
                        ) {
                            AppLog.playback(
                                context,
                                "resolve $videoId caché vía " +
                                    "${hit.streams.clientUsed} " +
                                    "video itag=${video.itag} ${video.height}p " +
                                    "audio itag=${audio?.itag} cap=$cap",
                            )
                            return toResolved(hit.streams, pick, cap)
                        }
                        val videoProbe = probeRange(video.url, hit.streams.userAgent)
                        val audioProbe = audio?.let {
                            probeRange(it.url, hit.streams.userAgent)
                        }
                        AppLog.playback(
                            context,
                            "resolve $videoId caché vía ${hit.streams.clientUsed} " +
                                "pick nuevo cap=$cap video itag=${video.itag} " +
                                "${video.height}p sonda=${videoProbe.first} " +
                                "audio itag=${audio?.itag} sonda=${audioProbe?.first}",
                        )
                        if (probeOk(videoProbe) &&
                            (audioProbe == null || probeOk(audioProbe))
                        ) {
                            cache[videoId] = hit.copy(
                                probedVideoItag = video.itag,
                                probedAudioItag = audio?.itag,
                            )
                            return toResolved(hit.streams, pick, cap)
                        }
                        cache.remove(videoId)
                    }
                }
            }
        }

        val hasSession = YouTubeSession.isConnected(context)
        val ladder = buildList {
            add(IOS to false)
            add(ANDROID to false)
            if (hasSession) {
                add(ANDROID to true)
                add(IOS to true)
            }
            add(ANDROID_VR to false)
            add(VISIONOS to false)
        }.filter { (client, auth) ->
            (client.name + if (auth) "+sesión" else "") !in exclude
        }
        AppLog.playback(
            context,
            "resolve $videoId sesión=$hasSession cap=$cap force=$force",
        )
        val reasons = mutableListOf<String>()
        for ((client, auth) in ladder) {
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
            val tag = client.name + if (auth) "+sesión" else ""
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
                    "resolve $videoId $tag ${fetched.detail} sin streams: " +
                        fetched.reason,
                )
                continue
            }
            val pick = streams.pick(cap)
            if (pick == null) {
                reasons += "$tag: sin formatos reproducibles (${fetched.detail})"
                AppLog.playback(
                    context,
                    "resolve $videoId $tag ${fetched.detail} " +
                        "sin formatos reproducibles",
                )
                continue
            }
            val (video, audio) = pick
            val videoProbe = probeRange(video.url, client.userAgent)
            val audioProbe = audio?.let { probeRange(it.url, client.userAgent) }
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
                    " audio itag=${audio?.itag} sonda=${audioProbe?.first}" +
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
            cache[videoId] = Cached(
                streams = streams,
                probedVideoItag = video.itag,
                probedAudioItag = audio?.itag,
                atMs = System.currentTimeMillis(),
            )
            return toResolved(streams, pick, cap)
        }
        // Error EXACTO en pantalla y en log: qué dijo cada
        // cliente, no un genérico.
        val exact = reasons.distinct().joinToString(" · ")
        AppLog.playback(
            context,
            "resolve $videoId FALLÓ en " +
                "${System.currentTimeMillis() - startedMs}ms: $exact",
        )
        throw IllegalStateException("No se pudo obtener el stream. $exact")
    }

    private fun toResolved(
        streams: Streams,
        pick: Pair<StreamFormat, StreamFormat?>,
        cap: Int,
    ): Resolved {
        val (video, audio) = pick
        // Con adaptivo, el progresivo (si el cliente lo dio) se
        // conserva como respaldo/descargable; PlayerEngine manda
        // el MergingMediaSource cuando hay video+audio.
        val progressive = if (audio != null) streams.bestProgressive(cap) else video
        return Resolved(
            videoId = streams.videoId,
            videoUrl = if (audio != null) video.url else null,
            audioUrl = audio?.url,
            progressiveUrl = progressive?.url,
            // UA del cliente que resolvió: googlevideo ata la URL
            // a ese cliente; pedir con otro UA puede dar 403.
            headers = mapOf(
                "User-Agent" to streams.userAgent,
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/",
            ),
            height = video.height.takeIf { it > 0 },
            heights = streams.heights(),
            source = streams.clientUsed,
            title = streams.title,
            author = streams.author,
            durationSeconds = streams.durationSec.takeIf { it > 0 },
            videoItag = if (audio != null) video.itag else null,
            audioItag = audio?.itag,
            progressiveItag = progressive?.itag,
            videoMime = if (audio != null) video.mimeType else null,
            audioMime = audio?.mimeType,
            progressiveMime = progressive?.mimeType,
        )
    }

    private data class Fetched(
        val streams: Streams?,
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
                            bitrate = f.optLong("bitrate"),
                        )
                    )
                }
            }
        }
        val adaptive = formats("adaptiveFormats")
        val progressive = formats("formats").filter { it.isVideo }
        val totalAdaptive = streaming.optJSONArray("adaptiveFormats")?.length() ?: 0
        val detail = "status=${statusName.ifBlank { "?" }} " +
            "adaptivos directos=${adaptive.size}/$totalAdaptive " +
            "progresivos directos=${progressive.size}"
        val details = root.optJSONObject("videoDetails")
        val streams = Streams(
            videoId = videoId,
            title = details?.optString("title")?.takeIf { it.isNotBlank() },
            author = details?.optString("author")?.takeIf { it.isNotBlank() },
            durationSec = details?.optString("lengthSeconds")?.toLongOrNull() ?: 0,
            videoFormats = adaptive.filter { it.isVideo },
            audioFormats = adaptive.filter { it.isAudio },
            progressive = progressive,
            clientUsed = client.name + if (auth) "+sesión" else "",
            userAgent = client.userAgent,
        )
        if (streams.pick(1080) == null) {
            val reason = listOf(
                statusName,
                statusReason,
                "adaptivos directos=${adaptive.size}/$totalAdaptive",
            ).filter { it.isNotBlank() }.joinToString(": ")
            return Fetched(null, reason, detail)
        }
        return Fetched(streams, "", detail)
    }

    private fun probeOk(probe: Pair<Int, String>): Boolean =
        (probe.first == 206 || probe.first == 200) && probe.second != "sin bytes"

    /**
     * Range bytes=0-65535 con el UA del cliente que resolvió:
     * devuelve (HTTP, detalle). 206/200 con bytes = URL viva.
     */
    private fun probeRange(url: String, userAgent: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000; readTimeout = 8000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Origin", "https://www.youtube.com")
            setRequestProperty("Referer", "https://www.youtube.com/")
            setRequestProperty("Range", "bytes=0-65535")
        }
        return try {
            val code = conn.responseCode
            if (code != 206 && code != 200) {
                code to conn.responseMessage.orEmpty()
            } else {
                val read = conn.inputStream.use { it.read(ByteArray(8192)) }
                if (read > 0) code to "" else code to "sin bytes"
            }
        } catch (e: Exception) {
            0 to "${e.javaClass.simpleName} ${e.message.orEmpty()}"
        } finally {
            conn.disconnect()
        }
    }
}
